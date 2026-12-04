package ru.craftradar.mobile;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** The selected site's public profile and its verified owner's equipped card style. */
final class PlayerProfilePanel extends LinearLayout {
    private static final String SITE = "https://craftradar.ru";
    private static final ExecutorService NETWORK = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final long accountId;
    private final String savedName;
    private final Uri profilePage;
    private final FrameLayout portrait;
    private final TextView name, subtitle, styleCaption;
    private final LinearLayout details;
    private Load current;

    PlayerProfilePanel(Context context, long accountId, String accountName) {
        super(context);
        if (accountId <= 0) throw new IllegalArgumentException("Expected a site account ID");
        this.accountId = accountId;
        savedName = accountName == null || accountName.trim().isEmpty() ? "Игрок #" + accountId : accountName.trim();
        profilePage = Uri.parse(SITE + "/profile.php?id=" + accountId);
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(16), dp(16), dp(12));
        setBackground(shape(0xff17212d, 15));
        LinearLayout identity = new LinearLayout(context);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        portrait = new FrameLayout(context);
        portrait.setBackground(shape(0xff263c55, 12));
        portrait.setClipToOutline(true);
        portrait.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatar.setImageResource(R.drawable.craftradar);
        portrait.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        LobbySkin.bind(avatar, accountId, texture -> {
            if (texture.head != null) avatar.setImageDrawable(texture.headDrawable(getResources()));
            else avatar.setImageResource(R.drawable.craftradar);
        });
        identity.addView(portrait, new LayoutParams(dp(54), dp(54)));
        LinearLayout names = new LinearLayout(context);
        names.setOrientation(VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        identity.addView(names, new LayoutParams(0, -2, 1));
        name = text(23, true);
        subtitle = text(15, false);
        names.addView(name);
        names.addView(subtitle);
        addView(identity);
        styleCaption = text(14, false);
        styleCaption.setPadding(0, dp(9), 0, 0);
        styleCaption.setVisibility(GONE);
        addView(styleCaption);
        setIdentity(savedName, "");
        action(this, "Открыть профиль на сайте", v -> open(profilePage));
        details = new LinearLayout(context);
        details.setOrientation(VERTICAL);
        addView(details);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        if (current != null) current.cancel();
        current = null;
        super.onDetachedFromWindow();
    }

    private void refresh() {
        if (current != null) current.cancel();
        setIdentity(savedName, "");
        details.removeAllViews();
        showStyle(null);
        detail("Загружаем профиль…");
        current = new Load();
        NETWORK.execute(current);
        Load load = current;
        NETWORK.execute(() -> {
            if (load.cancelled) return;
            try {
                PlayerCardStyle style = PlayerCardStyleSource.own(getContext().getApplicationContext(), accountId);
                if (style == null) return;
                load.deliver(() -> {
                    android.content.SharedPreferences entry = getContext().getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
                    if (entry.getBoolean("site", false) && entry.getLong("identityId", 0) == accountId) showStyle(style);
                });
            } catch (Exception unavailable) { /* Public profile is independently available. */ }
        });
    }

    private void showStyle(PlayerCardStyle style) {
        int base = 0xff17212d;
        int accent = style == null ? base : style.bannerColor();
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.BL_TR,
                new int[]{base, base, accent});
        surface.setCornerRadius(dp(15));
        setBackground(surface);
        GradientDrawable border = shape(0x00000000, 12);
        if (style != null) border.setStroke(dp(3), style.frameColor());
        portrait.setForeground(border);
        name.setTextColor(style == null ? 0xffeff6ff : style.nameColor());
        styleCaption.setText(style == null ? "" : style.caption);
        styleCaption.setVisibility(style == null ? GONE : VISIBLE);
    }

    private void setIdentity(String displayName, String minecraftNick) {
        name.setText(displayName);
        subtitle.setText(minecraftNick.isEmpty() ? "ID " + accountId : "Minecraft · " + minecraftNick);
    }

    private void show(JSONObject profile) {
        details.removeAllViews();
        String display = string(profile, "username");
        setIdentity(display.isEmpty() ? savedName : display, string(profile, "minecraft_nick"));
        String registered = string(profile, "created_at");
        if (!registered.isEmpty()) {
            try {
                String date = LocalDate.parse(registered).format(
                        DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("ru")));
                detail("На CraftRadar с " + date);
            } catch (DateTimeParseException ignored) { /* Optional display field. */ }
        }
        JSONObject stats = profile.optJSONObject("stats");
        if (stats != null && stats.opt("votes") instanceof Number && stats.optLong("votes") >= 0)
            detail("Голосов за серверы · " + stats.optLong("votes"));
        Uri skinPreview = siteLink(string(profile, "skin_preview_url"));
        if (skinPreview != null && "/skin_texture.php".equals(skinPreview.getPath()))
            action(details, "Посмотреть скин", v -> open(skinPreview));
        JSONArray servers = profile.optJSONArray("servers");
        long count = stats != null && stats.opt("servers") instanceof Number ? stats.optLong("servers") : -1;
        if (count < 0 && (servers == null || servers.length() == 0)) return;
        TextView heading = text(18, true);
        heading.setPadding(0, dp(16), 0, 0);
        heading.setText(count < 0 ? "Опубликованные серверы" : "Опубликованные серверы · " + count);
        details.addView(heading);
        if (servers == null) return;
        int shown = 0;
        for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server == null || server.optLong("id", 0) <= 0) continue;
            String title = string(server, "name");
            Uri url = siteLink(string(server, "url"));
            if (title.isEmpty() || url == null) continue;
            String path = url.getPath();
            if (path == null || !(path.startsWith("/server/") || path.equals("/server.php"))) continue;
            action(details, title, v -> open(url));
            shown++;
        }
        if (shown > 0 && count > shown)
            action(details, "Все серверы игрока", v -> open(profilePage.buildUpon().fragment("pfSrvTitle").build()));
    }

    private void showFailure() {
        details.removeAllViews();
        detail("Сайт пока не вернул данные профиля.");
        action(details, "Повторить загрузку", v -> refresh());
    }

    private final class Load implements Runnable {
        private volatile boolean cancelled;
        private HttpURLConnection connection;

        synchronized void cancel() {
            cancelled = true;
            if (connection != null) connection.disconnect();
        }

        private void deliver(Runnable update) {
            main.post(() -> { if (current == this && isAttachedToWindow()) update.run(); });
        }

        @Override public void run() {
            JSONObject profile;
            try {
                byte[] json = read(SITE + "/api/v1/players/" + accountId, 128 * 1024);
                profile = new JSONObject(new String(json, StandardCharsets.UTF_8)).getJSONObject("data");
                if (profile.getLong("id") != accountId) throw new IOException("Unexpected account");
            } catch (Exception failure) {
                deliver(PlayerProfilePanel.this::showFailure);
                return;
            }
            deliver(() -> show(profile));
        }

        private byte[] read(String url, int limit) throws IOException {
            HttpURLConnection conn = (HttpURLConnection)new URL(url).openConnection();
            synchronized (this) {
                if (cancelled) throw new IOException("Cancelled");
                connection = conn;
            }
            try {
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(6000);
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                if (conn.getResponseCode() != 200) throw new IOException("Profile response unavailable");
                try (InputStream input = conn.getInputStream()) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    byte[] chunk = new byte[4096];
                    int n;
                    while ((n = input.read(chunk)) != -1) {
                        if (output.size() + n > limit) throw new IOException("Response too large");
                        output.write(chunk, 0, n);
                    }
                    return output.toByteArray();
                }
            } finally {
                conn.disconnect();
                synchronized (this) { connection = null; }
            }
        }
    }

    private static Uri siteLink(String url) {
        Uri uri = Uri.parse(url);
        return "https".equals(uri.getScheme()) && "craftradar.ru".equals(uri.getHost()) && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443) ? uri : null;
    }

    private static String string(JSONObject data, String key) {
        Object value = data.opt(key);
        return value instanceof String ? ((String)value).trim() : "";
    }

    private void open(Uri url) {
        try { getContext().startActivity(new Intent(Intent.ACTION_VIEW, url)); }
        catch (ActivityNotFoundException unavailable) {
            CrNotice.show(getContext(), "Браузер недоступен.", Toast.LENGTH_SHORT);
        }
    }

    private TextView text(int size, boolean prominent) {
        TextView label = new TextView(getContext());
        label.setTextSize(size);
        label.setTextColor(prominent ? 0xffeff6ff : 0xffb5c7d8);
        if (prominent) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    private void detail(String value) {
        TextView line = text(15, false);
        line.setPadding(0, dp(9), 0, 0);
        line.setText(value);
        details.addView(line);
    }

    private void action(LinearLayout container, String title, OnClickListener listener) {
        Button btn = new Button(getContext());
        btn.setText(title);
        btn.setTextSize(15);
        btn.setAllCaps(false);
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(dp(48));
        btn.setPadding(dp(13), dp(6), dp(13), dp(6));
        ButtonArt.apply(btn, false);
        btn.setOnClickListener(listener);
        LayoutParams margins = new LayoutParams(-1, -2);
        margins.topMargin = dp(8);
        container.addView(btn, margins);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(radius));
        surface.setColor(color);
        return surface;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

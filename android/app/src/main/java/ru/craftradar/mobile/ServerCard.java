package ru.craftradar.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** A compact CraftRadar catalog result using the site's icon and last status check. */
final class ServerCard extends LinearLayout {
    private static final ExecutorService IMAGES = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(32);
    final ProfileServer server;
    private final TextView preparation;
    private final String description;
    private Button launch;

    ServerCard(Context context, JSONObject row, ProfileServer server, OnClickListener action) {
        this(context, row, server, action, null);
    }

    ServerCard(Context context, JSONObject row, ProfileServer server, OnClickListener action, Runnable play) {
        super(context);
        this.server = server;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(12), dp(8), dp(12), dp(8));
        LauncherAppearance.Palette palette = LauncherAppearance.palette(context);
        GradientDrawable surface = rounded(palette.panel(), 12);
        surface.setStroke(dp(1), palette.border());
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x664c8dff), surface, null));
        LayoutParams margins = new LayoutParams(-1, -2);
        margins.topMargin = dp(8);
        setLayoutParams(margins);
        setFocusable(true);
        setOnClickListener(action);

        ImageView icon = new ImageView(context);
        icon.setBackground(rounded(0xff253547, 10));
        icon.setClipToOutline(true);
        icon.setImageResource(R.drawable.cr_scene_servers);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon, new LayoutParams(dp(46), dp(46)));
        String iconUrl = value(row, "icon_url");
        if (!iconUrl.isEmpty()) showIcon(icon, iconUrl);

        LinearLayout group = new LinearLayout(context);
        group.setOrientation(VERTICAL);
        group.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LayoutParams width = new LayoutParams(0, -2, 1);
        width.setMargins(dp(12), 0, dp(6), 0);
        addView(group, width);
        TextView title = line(server.name, 17, palette.text());
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        group.addView(title);
        String version = value(row, "version");
        if (!version.isEmpty()) group.addView(line(version, 14, palette.muted()));
        String status = ProfileServer.catalogStatus(row);
        if (!status.isEmpty()) group.addView(line(status, 14,
                !row.optBoolean("stale", false) && row.optBoolean("online", false)
                        ? (LauncherAppearance.dark(context) ? 0xff77d9a1 : 0xff217044) : palette.muted()));
        preparation = line("", 14, palette.text());
        preparation.setVisibility(GONE);
        group.addView(preparation);
        if (play == null) {
            TextView arrow = line("›", 24, palette.muted());
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(arrow);
        } else {
            launch = new Button(context);
            launch.setText("Играть");
            launch.setContentDescription("Играть · " + server.name);
            launch.setTextSize(15);
            launch.setAllCaps(false);
            launch.setMinHeight(dp(48));
            launch.setMinWidth(dp(72));
            launch.setPadding(dp(13), 0, dp(13), 0);
            ButtonArt.apply(launch, true);
            launch.setOnClickListener(v -> play.run());
            addView(launch, new LayoutParams(-2, -2));
        }
        description = server.name + (version.isEmpty() ? "" : ", " + version)
                + (status.isEmpty() ? "" : ", " + status);
        setContentDescription(description);
    }

    void showPreparation(String stage, String action, boolean enabled) {
        if (launch == null) return;
        preparation.setText(stage);
        preparation.setVisibility(stage == null ? GONE : VISIBLE);
        launch.setEnabled(enabled);
        launch.setText(action);
        launch.setContentDescription(action + " · " + server.name);
        setContentDescription(stage == null ? description : description + ", " + stage);
    }

    private static String value(JSONObject obj, String key) {
        Object value = obj.opt(key);
        return value instanceof String ? ((String)value).trim() : "";
    }

    private TextView line(String text, int sp, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showIcon(ImageView view, String url) {
        Bitmap cached = CACHE.get(url);
        if (cached != null) {
            setIcon(view, cached);
            return;
        }
        IMAGES.execute(() -> {
            try {
                Bitmap image = downloadIcon(url);
                if (image != null) {
                    CACHE.put(url, image);
                    post(() -> setIcon(view, image));
                }
            } catch (IOException ignored) { /* Keep the same server icon as the desktop fallback. */ }
        });
    }

    private static void setIcon(ImageView view, Bitmap bitmap) {
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageBitmap(bitmap);
    }

    private static Bitmap downloadIcon(String source) throws IOException {
        URL url = new URL(source);
        if (!url.getProtocol().equals("https") || !url.getHost().equals("craftradar.ru")
                || !url.getPath().equals("/icon.php") || url.getUserInfo() != null
                || (url.getPort() != -1 && url.getPort() != 443)) return null;
        HttpURLConnection conn = (HttpURLConnection)url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(4000);
        try {
            if (conn.getResponseCode() != 200) return null;
            try (InputStream input = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                while ((n = input.read(chunk)) != -1) {
                    if (out.size() + n > 128 * 1024) return null;
                    out.write(chunk, 0, n);
                }
                byte[] data = out.toByteArray();
                BitmapFactory.Options size = new BitmapFactory.Options();
                size.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, size);
                if (size.outWidth <= 0 || size.outWidth > 512 || size.outHeight <= 0 || size.outHeight > 512)
                    return null;
                size.inJustDecodeBounds = false;
                size.inSampleSize = 1;
                while (Math.max(size.outWidth, size.outHeight) / size.inSampleSize > 128) size.inSampleSize *= 2;
                return BitmapFactory.decodeByteArray(data, 0, data.length, size);
            }
        } finally { conn.disconnect(); }
    }
}

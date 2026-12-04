package ru.craftradar.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public site skins, previewed locally. Account changes are confirmed by the website. */
final class SkinLibrary extends Dialog {
    private static final String SITE = "https://craftradar.ru";
    private static final int PANEL = 0xff172332, PAPER = 0xffedf4fe, MUTED = 0xffacbed2;
    private static final class Skin {
        final long id;
        final String name, hash;
        final boolean slim;

        Skin(JSONObject data) throws Exception {
            id = data.getLong("id");
            name = data.getString("name");
            hash = data.getString("hash");
            slim = "slim".equals(data.getString("model"));
        }
    }

    private final Activity owner;
    private final Runnable leaveWardrobe;
    private final ExecutorService catalog = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newFixedThreadPool(3);
    private final LruCache<Long, LobbySkin.Texture> textures = new LruCache<>(48);
    private final HashSet<Long> loading = new HashSet<>(), failed = new HashSet<>();
    private final ArrayList<Skin> items = new ArrayList<>();
    private final Rows rows = new Rows();
    private Future<?> request;
    private int generation, page = 1, pages;
    private String query = "";
    private long webOwner;
    private boolean closed;
    private Skin selected;
    private LobbyHeader.Avatar mannequin;
    private EditText search;
    private TextView title, status, pageNumber;
    private Button previous, next, wear, retry;
    private ListView list;

    static void open(Activity owner) {
        open(owner, () -> {});
    }

    static void open(Activity owner, Runnable leaveWardrobe) {
        if (!owner.isFinishing() && !owner.isDestroyed()) new SkinLibrary(owner, leaveWardrobe).show();
    }

    private SkinLibrary(Activity owner, Runnable leaveWardrobe) {
        super(owner, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        this.owner = owner;
        this.leaveWardrobe = leaveWardrobe;
        setOnDismissListener(dialog -> {
            closed = true;
            catalog.shutdownNow();
            images.shutdownNow();
        });
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (getWindow() != null) getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                        | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setTitle("Библиотека скинов");
        LinearLayout root = column();
        root.setBackgroundColor(0xb0101923);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LauncherNavigation navigation = LauncherNavigation.forWardrobe(owner, () -> {
            dismiss();
            leaveWardrobe.run();
        });
        if (navigation != null) root.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout bar = new LinearLayout(owner);
        bar.setPadding(dp(8), 0, dp(8), 0);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(label("Библиотека скинов", 19, PAPER), wide());
        bar.addView(button("Загрузить свой PNG", v -> website("/dashboard/skins.php#upload")));
        bar.addView(button("Закрыть", v -> dismiss()));
        root.addView(bar);

        LinearLayout body = new LinearLayout(owner);
        body.setPadding(dp(8), 0, dp(8), 0);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout browse = column();
        body.addView(browse, new LinearLayout.LayoutParams(0, -1, 0.9f));
        LinearLayout filters = new LinearLayout(owner);
        search = new EditText(owner);
        search.setHint("Название скина");
        search.setSingleLine(true);
        search.setTextColor(PAPER);
        search.setHintTextColor(MUTED);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search();
            return true;
        });
        filters.addView(search, wide());
        filters.addView(button("Найти", v -> search()));
        browse.addView(filters);
        list = new ListView(owner);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, index, id) -> select(items.get(index)));
        browse.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout pager = new LinearLayout(owner);
        pager.setGravity(Gravity.CENTER_VERTICAL);
        previous = button("‹", v -> load(page - 1));
        next = button("›", v -> load(page + 1));
        previous.setContentDescription("Предыдущая страница");
        next.setContentDescription("Следующая страница");
        pager.addView(previous);
        pageNumber = label("", 13, MUTED);
        pageNumber.setGravity(Gravity.CENTER);
        pager.addView(pageNumber, wide());
        pager.addView(next);
        browse.addView(pager);

        ScrollView detailsScroll = new ScrollView(owner);
        detailsScroll.setFillViewport(true);
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 1);
        right.setMarginStart(dp(8));
        body.addView(detailsScroll, right);
        LinearLayout detail = column();
        detail.setBackgroundColor(PANEL);
        detail.setPadding(dp(8), dp(2), dp(8), dp(4));
        detailsScroll.addView(detail);
        title = label("Примерка", 18, PAPER);
        detail.addView(title);
        FrameLayout stage = new FrameLayout(owner);
        int height = owner.getResources().getConfiguration().screenHeightDp;
        if (navigation != null) height -= 48;
        detail.addView(stage, new LinearLayout.LayoutParams(-1, dp(Math.max(80, Math.min(196, height - 220))), 1));
        mannequin = new LobbyHeader.Avatar(owner, null);
        mannequin.setContentDescription("Повернуть скин свайпом. Нажмите для жеста");
        CharacterPlayground.enableFittingRotation(mannequin);
        stage.addView(mannequin);
        status = label("", 15, MUTED);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        stage.addView(status);
        CharacterPlayground.addFittingMotions(owner, detail, mannequin);
        retry = button("Повторить загрузку", v -> {
            if (selected == null) load(page);
            else { failed.remove(selected.id); select(selected); }
        });
        detail.addView(retry);
        wear = button("Надеть на сайте", v -> {
            if (selected != null) website("/skin.php?id=" + selected.id);
        });
        detail.addView(wear);
        root.setFocusableInTouchMode(true);
        setContentView(new LauncherBackdrop(owner, null).behind(root));
        load(1);
    }

    private void search() {
        query = search.getText().toString().trim();
        InputMethodManager keyboard = owner.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        load(1);
    }

    private void load(int wanted) {
        int ticket = ++generation;
        if (request != null) request.cancel(true);
        page = wanted;
        items.clear();
        selected = null;
        rows.notifyDataSetChanged();
        title.setText("Примерка");
        previous.setEnabled(false);
        next.setEnabled(false);
        pageNumber.setText("");
        previewStatus("Загрузка скинов…", false);
        String path = "/api/v1/skins?kind=skin&page=" + wanted + "&q=" + Uri.encode(query);
        request = catalog.submit(() -> {
            try {
                byte[] data = LobbySkin.readPublic(path, 256 * 1024);
                JSONObject result = new JSONObject(new String(data, StandardCharsets.UTF_8)).getJSONObject("data");
                JSONArray found = result.getJSONArray("items");
                ArrayList<Skin> pageItems = new ArrayList<>();
                for (int i = 0; i < found.length(); i++) {
                    JSONObject row = found.getJSONObject(i);
                    if (!"skin".equals(row.optString("kind")) || !row.optBoolean("is_public")) continue;
                    Skin item = new Skin(row);
                    if (item.id > 0 && item.hash.matches("[a-f0-9]{64}")) pageItems.add(item);
                }
                int current = result.getInt("page"), totalPages = result.getInt("pages");
                owner.runOnUiThread(() -> {
                    if (closed || ticket != generation) return;
                    page = current;
                    pages = totalPages;
                    previous.setEnabled(page > 1);
                    next.setEnabled(page < pages);
                    pageNumber.setText(pages > 0 ? page + " из " + pages : "");
                    items.addAll(pageItems);
                    if (items.isEmpty()) previewStatus("Скины не найдены", false);
                    else { list.setSelection(0); select(items.get(0)); }
                });
            } catch (Exception unavailable) {
                owner.runOnUiThread(() -> {
                    if (closed || ticket != generation) return;
                    previous.setEnabled(wanted > 1);
                    previewStatus("Не удалось загрузить библиотеку", true);
                });
            }
        });
    }

    private void select(Skin skin) {
        selected = skin;
        title.setText(skin.name);
        displaySelection();
        rows.notifyDataSetChanged();
        fetchTexture(skin);
    }

    private void displaySelection() {
        LobbySkin.Texture texture = textures.get(selected.id);
        if (texture == null) {
            boolean problem = failed.contains(selected.id);
            previewStatus(problem ? "Не удалось загрузить скин" : "Загрузка скина…", problem);
            return;
        }
        mannequin.skin = texture.skin;
        mannequin.slim = texture.slim;
        mannequin.invalidate();
        mannequin.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        retry.setVisibility(View.GONE);
        wear.setEnabled(true);
    }

    private void previewStatus(String message, boolean allowRetry) {
        mannequin.setVisibility(View.INVISIBLE);
        status.setVisibility(View.VISIBLE);
        status.setText(message);
        wear.setEnabled(false);
        retry.setVisibility(allowRetry ? View.VISIBLE : View.GONE);
    }

    private void fetchTexture(Skin item) {
        if (closed || textures.get(item.id) != null || failed.contains(item.id) || !loading.add(item.id)) return;
        images.submit(() -> {
            LobbySkin.Texture result = null;
            try { result = LobbySkin.publicTexture(item.hash, item.slim); }
            catch (Exception unavailable) { /* The selected skin offers a retry. */ }
            LobbySkin.Texture decoded = result;
            owner.runOnUiThread(() -> {
                if (closed) return;
                loading.remove(item.id);
                if (decoded != null) textures.put(item.id, decoded);
                else failed.add(item.id);
                if (selected != null && selected.id == item.id) displaySelection();
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i);
                    if (Long.valueOf(item.id).equals(child.getTag()))
                        thumbnail((ImageView) ((LinearLayout) child).getChildAt(0), decoded);
                }
            });
        });
    }

    private void website(String path) {
        try {
            webOwner = LauncherChatPanel.currentOwner(owner);
            owner.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE + path)));
        } catch (ActivityNotFoundException unavailable) {
            webOwner = 0;
            CrDialogs.builder(owner).setMessage("Не удалось открыть браузер.").setPositiveButton("Закрыть", null).show();
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && webOwner > 0) {
            long account = webOwner;
            webOwner = 0;
            if (account == LauncherChatPanel.currentOwner(owner)) LobbySkin.refreshAfterWebsite(account);
        }
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Skin getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return getItem(position).id; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Skin skin = getItem(position);
            LinearLayout row = (LinearLayout) recycled;
            if (row == null) {
                row = new LinearLayout(owner);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(4), dp(8), dp(4));
                row.setMinimumHeight(dp(48));
                row.addView(new ImageView(owner), new LinearLayout.LayoutParams(dp(32), dp(32)));
                TextView name = label("", 16, PAPER);
                name.setPaddingRelative(dp(8), 0, 0, 0);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name, wide());
            }
            row.setTag(skin.id);
            boolean chosen = selected != null && selected.id == skin.id;
            row.setActivated(chosen);
            row.setContentDescription(chosen ? skin.name + ", выбран для примерки" : skin.name);
            row.setBackgroundColor(chosen ? 0xff29435a : 0xff141e29);
            ((TextView) row.getChildAt(1)).setText(skin.name);
            thumbnail((ImageView) row.getChildAt(0), textures.get(skin.id));
            fetchTexture(skin);
            return row;
        }
    }

    private void thumbnail(ImageView icon, LobbySkin.Texture result) {
        icon.setImageDrawable(result == null ? null : result.headDrawable(owner.getResources()));
    }

    private TextView label(String name, int size, int color) {
        TextView text = new TextView(owner);
        text.setText(name);
        text.setTextColor(color);
        text.setTextSize(size);
        if (size >= 18) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private Button button(String text, View.OnClickListener action) {
        Button button = new Button(owner, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), 0, dp(8), 0);
        ButtonArt.apply(button, false);
        button.setOnClickListener(action);
        return button;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(owner);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private LinearLayout.LayoutParams wide() { return new LinearLayout.LayoutParams(0, -2, 1); }
    private int dp(int value) { return Math.round(value * owner.getResources().getDisplayMetrics().density); }
}

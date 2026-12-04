package ru.craftradar.mobile;

import android.app.Activity;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.EnumMap;
import java.util.function.Consumer;

/** CraftRadar sections share a top bar with the account switcher. */
final class LauncherNavigation extends LinearLayout {
    private static final String NAVIGATION_TAG = "ru.craftradar.mobile/launcher-navigation";
    enum Tab {
        HOME("Главная", R.drawable.cr_nav_home),
        SERVERS("Серверы", R.drawable.cr_nav_servers),
        PROFILE("Профиль", R.drawable.cr_nav_profile),
        CHAT("Чат", R.drawable.cr_nav_chat),
        DOWNLOADS("Загрузки", R.drawable.cr_nav_downloads),
        STORAGE("Мои сборки", R.drawable.cr_nav_storage),
        STORE("Магазин", R.drawable.cr_nav_store),
        APPEARANCE("Оформление", R.drawable.cr_nav_appearance),
        TOOLS("Игровые инструменты", R.drawable.cr_nav_tools);
        final String label;
        final int icon;
        Tab(String label, int icon) { this.label = label; this.icon = icon; }
    }

    private final EnumMap<Tab, ImageButton> items = new EnumMap<>(Tab.class);
    private final LinearLayout tabs;
    private final HorizontalScrollView bar;
    private final ImageButton avatar;
    private final ImageButton wardrobe;
    private final long playerId;
    private final Consumer<Tab> navigate;
    private long artworkRequestedAt;
    private Runnable cancelArtwork;
    private Tab selected;
    private Tab currentDestination;

    LauncherNavigation(Activity context, FrameLayout content, long playerId, Consumer<Tab> open, Runnable account) {
        this(context, content, playerId, open, account, false);
    }

    LauncherNavigation(Activity context, FrameLayout content, long playerId, Consumer<Tab> open, Runnable account,
                       boolean gameTools) {
        super(context);
        setTag(NAVIGATION_TAG);
        this.playerId = playerId;
        navigate = tab -> {
            if (tab == Tab.PROFILE) account.run();
            else open.accept(tab);
        };
        setOrientation(VERTICAL);
        bar = new HorizontalScrollView(context);
        bar.setFillViewport(true);
        bar.setHorizontalScrollBarEnabled(false);
        bar.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        tabs = new LinearLayout(context);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setOrientation(HORIZONTAL);
        bar.addView(tabs, new FrameLayout.LayoutParams(-2, -1));
        avatar = item(playerId > 0 ? "Аккаунт CraftRadar" : "Профиль гостя");
        avatar.setImageResource(R.drawable.craftradar);
        avatar.setOnClickListener(v -> openDestination(Tab.PROFILE));
        tabs.addView(avatar, new LayoutParams(dp(48), -1, 1));
        items.put(Tab.PROFILE, avatar);
        wardrobe = item("Гардероб");
        wardrobe.setImageResource(R.drawable.cr_nav_wardrobe);
        wardrobe.setOnClickListener(v -> CharacterPlayground.openWardrobe(context));
        for (Tab tab : Tab.values()) {
            if (tab == Tab.TOOLS && !gameTools) continue;
            if (tab == Tab.PROFILE) {
                tabs.addView(wardrobe, new LayoutParams(dp(48), -1, 1));
                continue;
            }
            if (tab == Tab.HOME || tab == Tab.DOWNLOADS || tab == Tab.APPEARANCE) divider();
            ImageButton button = item(tab.label);
            button.setImageResource(tab.icon);
            button.setOnClickListener(v -> openDestination(tab));
            tabs.addView(button, new LayoutParams(dp(48), -1, 1));
            items.put(tab, button);
        }
        addView(bar, new LayoutParams(-1, dp(48)));
        if (content != null) addView(content, new LayoutParams(-1, 0, 1));
        refreshPalette();
        refreshArtwork();
    }

    static LauncherNavigation forWardrobe(Activity owner, Runnable leaveForSection) {
        LauncherNavigation header = forWorkshop(owner, leaveForSection, null);
        if (header != null) header.selectWardrobe(true);
        return header;
    }

    static LauncherNavigation forWorkshop(Activity owner, Runnable leaveForSection, Runnable showWardrobe) {
        View attached = owner.getWindow().getDecorView().findViewWithTag(NAVIGATION_TAG);
        if (!(attached instanceof LauncherNavigation main)) return null;
        Consumer<Tab> leaveAndOpen = tab -> {
            leaveForSection.run();
            main.navigate.accept(tab);
        };
        LauncherNavigation header = new LauncherNavigation(owner, null, main.playerId, leaveAndOpen,
                () -> leaveAndOpen.accept(Tab.PROFILE), main.items.containsKey(Tab.TOOLS));
        header.wardrobe.setOnClickListener(v -> {
            if (showWardrobe != null && !header.wardrobe.isSelected()) showWardrobe.run();
            else header.revealSelected();
        });
        return header;
    }

    void selectWardrobe(boolean fitting) {
        if (wardrobe.isSelected() != fitting) highlight(wardrobe, fitting);
        if (fitting) revealSelected();
    }

    private void openDestination(Tab destination) {
        boolean changed = destination != currentDestination;
        navigate.accept(destination);
        if (changed) LobbyTransition.reveal(((Activity) getContext()).getWindow(), destination == Tab.HOME);
    }

    void refreshArtwork() {
        long now = SystemClock.elapsedRealtime();
        if (playerId <= 0 || (cancelArtwork != null && now - artworkRequestedAt < LobbySkin.CACHE_AGE_MS)) return;
        if (cancelArtwork != null) cancelArtwork.run();
        artworkRequestedAt = now;
        cancelArtwork = LobbySkin.bind(avatar, playerId, texture -> {
            if (texture.head == null) {
                avatar.setImageResource(R.drawable.craftradar);
                return;
            }
            avatar.setImageDrawable(texture.headDrawable(getResources()));
        });
    }

    void refreshPalette() {
        LauncherAppearance.Palette colors = LauncherAppearance.palette(getContext());
        setBackgroundColor(colors.canvas());
        bar.setBackgroundColor(colors.panel());
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View row = tabs.getChildAt(i);
            if (!(row instanceof ImageButton)) row.setBackgroundColor(colors.border());
        }
        styleItem(wardrobe);
        items.values().forEach(this::styleItem);
    }

    private void divider() {
        View line = new View(getContext());
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.setBackgroundColor(0xff3b4653);
        LayoutParams size = new LayoutParams(dp(1), dp(22));
        size.setMargins(dp(2), 0, dp(2), 0);
        tabs.addView(line, size);
    }

    void select(Tab tab) {
        select(tab, true);
    }

    void select(Tab tab, boolean atDestination) {
        if (!items.containsKey(tab)) return;
        currentDestination = atDestination ? tab : null;
        if (selected == tab) {
            revealSelected();
            return;
        }
        if (selected != null) highlight(items.get(selected), false);
        highlight(items.get(tab), true);
        selected = tab;
        revealSelected();
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) revealSelected();
    }

    private void revealSelected() {
        View item = wardrobe.isSelected() ? wardrobe : items.get(selected);
        if (item == null || item.getWidth() == 0) return;
        int left = bar.getScrollX();
        int right = left + bar.getWidth();
        if (item.getLeft() < left) bar.scrollTo(item.getLeft(), 0);
        else if (item.getRight() > right) bar.scrollTo(item.getRight() - bar.getWidth(), 0);
    }

    private ImageButton item(String description) {
        ImageButton button = new ImageButton(getContext());
        button.setContentDescription(description);
        button.setTooltipText(description);
        button.setFocusable(true);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return button;
    }

    private void highlight(ImageButton button, boolean active) {
        button.setSelected(active);
        styleItem(button);
        button.animate().cancel();
        if (active && isShown() && button.isLaidOut() && LauncherAppearance.motionEnabled(getContext())) {
            button.setScaleX(.92f);
            button.setScaleY(.92f);
            button.animate().scaleX(1f).scaleY(1f).setDuration(170)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            button.setScaleX(1f);
            button.setScaleY(1f);
        }
    }

    private void styleItem(ImageButton button) {
        boolean active = button.isSelected();
        button.setBackgroundTintList(null);
        button.setBackground(ButtonArt.background(getContext(), active));
        int pad = dp(12);
        button.setPadding(pad, pad, pad, pad);
        if (button != avatar) button.setImageTintList(ButtonArt.foregroundColors(getContext(), active));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

package ru.craftradar.mobile;

import android.app.*;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import android.graphics.Typeface;
import android.view.Gravity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.*;
import ru.craftradar.mobile.profile.ProfileStore;

public final class MainActivity extends Activity {
    private static final int PICK_MOD = 1;
    private static final int EXPORT_PACK = 2;
    private static final String SECTION = "ru.craftradar.mobile.SECTION";
    static final ExecutorService IMPORTS = Executors.newSingleThreadExecutor();
    // The serial worker survives activity recreation. Its presentation state lives on the UI thread.
    private static String workTitle, workDetail, resultProfile, resultText;
    private static int workDone, workTotal;
    private static boolean workExpanded;
    private static boolean resultUnread;
    private ProgressPanel progressPanel;
    private Button compactProgress;
    private ProfileStore store;
    private final LauncherChatPanel.Memory chat = new LauncherChatPanel.Memory();
    private LinearLayout page;
    private String selected, pickerProfile;
    private String previousScreen, exportName;
    private FrameLayout screens;
    private LauncherBackdrop scene;
    private LauncherNavigation navigation;
    private long navigationPlayer;
    private int previousDepth;
    private LauncherNavigation.Tab tab = LauncherNavigation.Tab.HOME;
    private AccountActivity.PendingReturn pendingReturn;
    private boolean restoreSignInSection;
    private JSONObject featured;
    private LinearLayout discovery;
    private boolean loading, discoveryFailed;
    private boolean returningPlayer;
    private boolean radarRewards;
    private static java.lang.ref.WeakReference<MainActivity> visible = new java.lang.ref.WeakReference<>(null);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences remembered = getSharedPreferences("launcher-entry", MODE_PRIVATE);
        returningPlayer = state == null && (remembered.getBoolean("site", false)
                || !remembered.getString("guest", "").isEmpty());
        store = new ProfileStore(new File(getFilesDir(), "profiles"));
        selected = state == null ? null : state.getString("selected");
        pickerProfile = state == null ? null : state.getString("picker");
        exportName = state == null ? null : state.getString("exportName");
        radarRewards = state != null && state.getBoolean("radarRewards");
        if (state != null) tab = LauncherNavigation.Tab.valueOf(state.getString("tab", tab.name()));
        else acceptSection(getIntent());
        restoreSignInSection = state == null && tab == LauncherNavigation.Tab.HOME && getIntent().getData() == null;
        loadDiscovery();
    }

    public static void openSection(Context context, String section) {
        Intent intent = new Intent(context, MainActivity.class).putExtra(SECTION, section)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(intent);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        acceptSection(intent);
    }

    private void acceptSection(Intent intent) {
        String name = intent.getStringExtra(SECTION);
        if (name == null) return;
        for (LauncherNavigation.Tab section : LauncherNavigation.Tab.values()) {
            if (section.name().equals(name)) {
                selected = null;
                workExpanded = false;
                tab = section;
                break;
            }
        }
        intent.removeExtra(SECTION);
    }

    @Override protected void onResume() {
        super.onResume();
        if (pendingReturn == null) pendingReturn = new AccountActivity.PendingReturn(this, this::siteSessionRecovered);
        pendingReturn.start();
        LauncherAppearance.resumeImport(this, error -> {
            if (error == null) refreshAppearance();
            else CrNotice.show(this, error, Toast.LENGTH_LONG);
        });
        render();
    }

    final String signInSection() { return tab.name(); }

    protected void siteSessionRecovered(String section) {
        if (restoreSignInSection && tab == LauncherNavigation.Tab.HOME && selected == null && !viewingWork()) {
            for (LauncherNavigation.Tab destination : LauncherNavigation.Tab.values())
                if (destination.name().equals(section)) tab = destination;
        }
        restoreSignInSection = false;
        render();
    }

    protected final void refreshAppearance() {
        if (isFinishing() || isDestroyed()) return;
        if (tab == LauncherNavigation.Tab.APPEARANCE) AppearancePanel.captureSceneChange(this);
        applyLauncherAppearance();
        render();
    }

    protected void applyLauncherAppearance() {}

    public final String activePreparation() { return workTitle == null ? null : compactStatus(); }

    public final void openPreparation() {
        if (workTitle == null) return;
        if (tab != LauncherNavigation.Tab.SERVERS) tab = LauncherNavigation.Tab.DOWNLOADS;
        workExpanded = true;
        render();
    }

    protected void onPreparationChanged() {}

    final void openRadarRewards() {
        openTab(LauncherNavigation.Tab.STORE, true);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("selected", selected);
        state.putString("picker", pickerProfile);
        state.putString("exportName", exportName);
        state.putBoolean("radarRewards", radarRewards);
        state.putString("tab", tab.name());
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        discovery = null;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);
        SharedPreferences entry = getSharedPreferences("launcher-entry", MODE_PRIVATE);
        String guest = entry.getString("guest", "");
        boolean knownPlayer = entry.getBoolean("site", false) || !guest.isEmpty();
        String screen = viewingWork() ? "progress" : !knownPlayer ? "welcome"
                : selected != null ? "build/" + selected : tab.name();
        int depth = viewingWork() ? 5 : selected != null ? 4 : knownPlayer ? 1 + tab.ordinal() : 0;
        showScreen(scroll, screen, depth, knownPlayer, entry.getBoolean("site", false) ? entry.getLong("identityId", 0) : 0);
        progressPanel = null;
        compactProgress = null;
        if (viewingWork()) {
            progressPanel = new ProgressPanel(this, workTitle);
            page.addView(progressPanel);
            progressPanel.update(workDetail, workDone, workTotal);
            button("В библиотеку", v -> { workExpanded = false; library(); });
            return;
        }
        if (workTitle != null) {
            compactProgress = button(compactStatus(), v -> { workExpanded = true; render(); });
        } else if (resultUnread && resultText != null && !java.util.Objects.equals(selected, resultProfile)) {
            button(resultText + "\nОткрыть сборку", v -> {
                tab = LauncherNavigation.Tab.HOME;
                selected = resultProfile;
                getSharedPreferences("launcher-entry", MODE_PRIVATE).edit().putString("activeProfile", selected).apply();
                render();
            });
        }
        try {
            java.util.List<ProfileStore.Profile> profiles = store.list();
            for (ProfileStore.Profile p : profiles) {
                if (p.id.equals(selected)) {
                    button("‹ Мои сборки", v -> library());
                    page.addView(SectionArt.header(this, "storage", p.name));
                    label("Minecraft " + p.minecraftVersion + " · Fabric", 16);
                    if (p.id.equals(resultProfile) && resultText != null) {
                        label(resultText, 18);
                        resultUnread = false;
                    }
                    FabricInstaller installer = new FabricInstaller(getFilesDir(), p.id);
                    String version = installer.installedVersion();
                    if (version == null) {
                        idlePrimaryButton("Подготовить Fabric", v -> prepareFabric(p));
                    } else label("Версия загрузчика: " + version, 16);
                    ProfileServer server = ProfileServer.load(getFilesDir(), p.id);
                    if (server != null) {
                        label("Сервер сборки: " + server.name + "\n" + server.address, 16);
                        idleButton("Убрать сервер из сборки", v -> {
                            try { ProfileServer.clear(getFilesDir(), p.id); render(); }
                            catch (IOException e) { completed("Не удалось убрать сервер."); }
                        });
                    }
                    label("Моды сборки", 21);
                    File[] mods = new ModLibrary(getFilesDir(), p.id).list();
                    if (mods.length == 0) label("Модов пока нет", 16);
                    for (File mod : mods) label(mod.getName(), 16);
                    idleButton("Добавить мод из JAR", v -> {
                        pickerProfile = p.id;
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_MOD);
                    });
                    if (version != null) idleButton("Экспорт сборки · .mrpack", v -> {
                        pickerProfile = p.id;
                        exportName = p.name;
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/x-modrinth-modpack+zip")
                            .putExtra(Intent.EXTRA_TITLE, p.name.replaceAll("[^\\p{L}\\p{N} _-]", "_") + ".mrpack"), EXPORT_PACK);
                    });
                    return;
                }
            }
            selected = null;
            if (!knownPlayer) {
                renderLobby(entry, guest, false, profiles);
                return;
            }
            if (tab == LauncherNavigation.Tab.APPEARANCE) {
                AppearancePanel.show(this, page, this::refreshAppearance);
                return;
            }
            if (tab == LauncherNavigation.Tab.CHAT) {
                scroll.setFillViewport(true);
                page.setPadding(dp(12), dp(4), dp(12), dp(4));
                page.addView(new LauncherChatPanel(this, chat, LauncherChatPanel.currentOwner(this),
                                this::playInvitedServer),
                        new LinearLayout.LayoutParams(-1, 0, 1));
                return;
            }
            if (tab == LauncherNavigation.Tab.STORE) {
                LauncherShopPanel shop = new LauncherShopPanel(this, () -> LauncherSession.signIn(this), radarRewards);
                LinearLayout links = new LinearLayout(this);
                links.setOrientation(LinearLayout.VERTICAL);
                links.setVisibility(View.GONE);
                shop.websiteLinks = links;
                page.addView(shop);
                page.addView(links);
                LinearLayout storePage = page;
                page = links;
                button("Примерить комплект «Ночная разведка»", v -> LauncherShopPanel.previewCollection(this));
                if (entry.getBoolean("site", false) && entry.getLong("identityId", 0) > 0) {
                    String name = entry.getString("identityName", "");
                    label(name.isEmpty() ? "Покупки привязаны к аккаунту на сайте."
                            : "Аккаунт лаунчера · " + name, 16);
                    if (featured != null && featured.optBoolean("launcher_shop_open")) {
                        primaryButton("Кристаллы и наборы на сайте", v -> openWebsite("https://craftradar.ru/launcher_shop.php"));
                    }
                    Button styleLink = button("Оформление профиля на сайте", v -> openWebsite(
                            "https://craftradar.ru/dashboard/profile.php?tab=style&psf=shop#style"));
                    Button historyLink = button("Баланс и история операций", v -> openWebsite("https://craftradar.ru/dashboard/points.php"));
                    SectionArt.pairActions(links, styleLink, historyLink);
                }
                Button modsLink = button("Моды Fabric для 1.21.11", v -> openWebsite("https://modrinth.com/mods?g=categories%3A%27fabric%27&v=1.21.11"));
                Button libraryLink = button("Мои сборки", v -> openTab(LauncherNavigation.Tab.STORAGE));
                SectionArt.pairActions(links, modsLink, libraryLink);
                page = storePage;
                return;
            }
            if (tab == LauncherNavigation.Tab.DOWNLOADS) {
                page.addView(SectionArt.header(this, "downloads", "Загрузки"));
                if (workTitle == null) label(resultText == null ? "Сейчас ничего не загружается." : resultText, 16);
                else if (compactProgress == null) button(compactStatus(), v -> { workExpanded = true; render(); });
                return;
            }
            if (tab == LauncherNavigation.Tab.SERVERS) {
                page.addView(SectionArt.header(this, "servers", "Каталог серверов"));
                discovery = new LinearLayout(this);
                discovery.setOrientation(LinearLayout.VERTICAL);
                page.addView(discovery);
                showDiscovery();
                return;
            }
            if (tab == LauncherNavigation.Tab.PROFILE) {
                page.addView(SectionArt.header(this, "profile", "Мой профиль"));
                if (!guest.isEmpty() && !entry.getBoolean("site", false)) label("Гость · " + guest, 16);
                if (entry.getBoolean("site", false) && entry.getLong("identityId", 0) > 0) {
                    page.addView(new PlayerProfilePanel(this, entry.getLong("identityId", 0),
                            entry.getString("identityName", "")));
                }
                if (!entry.getBoolean("site", false) && !guest.isEmpty())
                    button("Изменить ник гостя", v -> guestName(entry));
                button("Аккаунт CraftRadar", v -> openAccount());
                button("Оформление", v -> openTab(LauncherNavigation.Tab.APPEARANCE));
                return;
            }
            if (tab == LauncherNavigation.Tab.STORAGE) renderStorage(profiles);
            else renderLobby(entry, guest, true, profiles);
        } catch (IOException e) {
            label("Не удалось открыть библиотеку. " + e.getMessage(), 16);
        }
    }

    // The full engine build supplies local modpack import and its game library here.
    private void engineLibraryActions() {}
    private void enginePlayAction() {}

    private String libraryQuery = "";

    private String profileStatus(ProfileStore.Profile profile) {
        return new FabricInstaller(getFilesDir(), profile.id).hasManifest()
                ? "Профиль Fabric скачан" : "Нужно подготовить";
    }

    private void renderStorage(java.util.List<ProfileStore.Profile> profiles) {
        page.addView(SectionArt.header(this, "storage", "Мои сборки"));
        EditText search = new EditText(this);
        search.setSingleLine();
        search.setHint("Название, версия или загрузчик");
        search.setContentDescription("Поиск по моим сборкам");
        if (profiles.size() > 1) {
            page.setFocusableInTouchMode(true);
            page.addView(search);
            search.setText(libraryQuery);
            search.setSelection(search.length());
        } else {
            libraryQuery = "";
        }
        java.util.List<Button> cards = new java.util.ArrayList<>();
        for (ProfileStore.Profile p : profiles) {
            cards.add(button(p.name + "\nMinecraft " + p.minecraftVersion + " · " + p.loader
                    + " · " + profileStatus(p), v -> openProfile(p)));
        }
        if (profiles.size() > 1) {
            TextView empty = new TextView(this);
            empty.setText("Подходящих сборок нет");
            empty.setBackgroundColor(LauncherAppearance.palette(this).panel());
            empty.setTextColor(LauncherAppearance.palette(this).muted());
            empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            page.addView(empty);
            Runnable filter = () -> {
                String query = libraryQuery.trim().toLowerCase(java.util.Locale.ROOT);
                boolean found = false;
                for (Button card : cards) {
                    boolean matches = card.getText().toString().toLowerCase(java.util.Locale.ROOT).contains(query);
                    card.setVisibility(matches ? View.VISIBLE : View.GONE);
                    found |= matches;
                }
                empty.setVisibility(found ? View.GONE : View.VISIBLE);
            };
            filter.run();
            search.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    libraryQuery = s.toString();
                    filter.run();
                }
                public void afterTextChanged(android.text.Editable s) {}
            });
        }
        idlePrimaryButton("Создать сборку", v -> createProfile());
        engineLibraryActions();
    }

    private void renderLobby(SharedPreferences entry, String guest, boolean known, java.util.List<ProfileStore.Profile> profiles) {
        boolean site = known && entry.getBoolean("site", false);
        String identity = "";
        if (site) {
            String username = entry.getString("identityName", "");
            identity = username.isEmpty() ? "Аккаунт CraftRadar" : "CraftRadar · " + username;
        } else if (known) identity = "Гость · " + guest;
        LobbyHeader scene = new LobbyHeader(this, getDrawable(R.drawable.craftradar), lobbySkin(), identity,
                site ? entry.getLong("identityId", 0) : 0, () -> openTab(LauncherNavigation.Tab.PROFILE));
        if (returningPlayer && known) {
            scene.welcomeBack(site ? entry.getString("identityName", "") : guest);
        }
        LinearLayout outer = page;
        outer.setPadding(dp(6), dp(6), dp(6), dp(6));
        ((ScrollView)outer.getParent()).setFillViewport(true);
        outer.addView(scene, new LinearLayout.LayoutParams(-1, -2, 1));
        page = scene.actions;
        try {
            if (!known) {
                label("Добро пожаловать!", 26);
                primaryButton("Войти через сайт", v -> startActivity(new Intent(this, AccountActivity.class)
                        .putExtra("onboarding", true)));
                button("Продолжить гостем", v -> guestName(entry));
            } else {
                if (profiles.isEmpty()) {
                    label("Мои сборки", 23);
                    label("Minecraft 1.21.11 · Fabric", 16);
                    idlePrimaryButton("Создать сборку", v -> createProfile());
                } else {
                    String last = entry.getString("activeProfile", "");
                    ProfileStore.Profile active = profiles.get(0);
                    for (ProfileStore.Profile p : profiles) if (p.id.equals(last)) active = p;
                    activeCard(active);
                }
                enginePlayAction();
            }
        } finally { page = outer; }
    }

    private android.graphics.Bitmap lobbySkin() {
        return android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.lobby_skin);
    }

    private void showScreen(ScrollView next, String route, int depth, boolean signedInOrGuest, long playerId) {
        if (screens == null || (navigation != null) != signedInOrGuest || navigationPlayer != playerId) {
            screens = new FrameLayout(this);
            scene = new LauncherBackdrop(this, null);
            FrameLayout sceneHost = scene.behind(screens);
            navigationPlayer = playerId;
            navigation = signedInOrGuest ? new LauncherNavigation(this, sceneHost, playerId, this::openTab,
                    () -> openTab(LauncherNavigation.Tab.PROFILE)) : null;
            View root = navigation == null ? sceneHost : navigation;
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                return insets;
            });
            setContentView(root);
            root.requestApplyInsets();
        }
        else scene.refreshScene();
        if (navigation != null) {
            navigation.refreshPalette();
            navigation.select(tab);
        }
        View old = screens.getChildAt(0);
        boolean changed = !route.equals(previousScreen);
        int offset = old == null || changed ? 0 : old.getScrollY();
        if (old != null) {
            old.animate().cancel();
            screens.removeView(old);
        }
        screens.addView(next);
        if (offset != 0) next.post(() -> next.scrollTo(0, offset));
        boolean openingDetail = viewingWork() || (selected != null && !"progress".equals(previousScreen));
        if (old != null && changed && openingDetail && LauncherAppearance.motionEnabled(this)) {
            next.setTranslationX(dp(depth >= previousDepth ? 10 : -10));
            next.animate().translationX(0).setDuration(130)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        previousDepth = depth;
        previousScreen = route;
    }

    private void openAccount() { startActivity(new Intent(this, AccountActivity.class).putExtra("returnSection", signInSection())); }

    private void openWebsite(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (android.content.ActivityNotFoundException e) { completed("Браузер недоступен."); }
    }

    private void openTab(LauncherNavigation.Tab next) {
        openTab(next, false);
    }

    private void openTab(LauncherNavigation.Tab next, boolean rewards) {
        restoreSignInSection = false;
        if (selected == null && tab == next && !viewingWork() && radarRewards == rewards) return;
        radarRewards = rewards;
        if (tab == LauncherNavigation.Tab.HOME) returningPlayer = false;
        workExpanded = false;
        selected = null;
        tab = next;
        render();
    }

    private void guestName(SharedPreferences entry) {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint("Ник гостя");
        String suggested = entry.getString("guest", "");
        name.setText(suggested.isEmpty()
                ? "Player" + java.util.concurrent.ThreadLocalRandom.current().nextInt(1000, 10000) : suggested);
        name.selectAll();
        AlertDialog dialog = CrDialogs.builder(this).setTitle("Как тебя называть?")
                .setView(name).setNegativeButton("Назад", null).setPositiveButton("Готово", null).create();
        showNameDialog(dialog, name);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = name.getText().toString().trim();
            if (!value.matches("[A-Za-z0-9_]{3,16}")) {
                name.setError("Ник от 3 до 16 символов. Подойдут латинские буквы, цифры и знак _.");
                return;
            }
            entry.edit().putString("guest", value).apply();
            dialog.dismiss();
            render();
        });
    }

    private void createProfile() {
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint("Название сборки");
        AlertDialog dialog = CrDialogs.builder(this).setTitle("Новая сборка")
            .setMessage("Minecraft 1.21.11 · Fabric").setView(name)
            .setNegativeButton("Отмена", null).setPositiveButton("Создать", null).create();
        showNameDialog(dialog, name);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                ProfileStore.Profile created = store.create(name.getText().toString());
                dialog.dismiss();
                openProfile(created);
            } catch (IllegalArgumentException | IOException e) {
                name.setError(e.getMessage());
            }
        });
    }

    private void showNameDialog(AlertDialog dialog, EditText name) {
        name.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        name.setOnEditorActionListener((view, action, event) -> {
            if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) return true;
            } else if (action != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            return dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
    }

    private void openProfile(ProfileStore.Profile profile) {
        tab = LauncherNavigation.Tab.HOME;
        selected = profile.id;
        getSharedPreferences("launcher-entry", MODE_PRIVATE).edit().putString("activeProfile", selected).apply();
        render();
    }

    private void activeCard(ProfileStore.Profile profile) {
        try {
            label("Выбранная сборка", 15);
            label(profile.name, 24);
            String version = new FabricInstaller(getFilesDir(), profile.id).installedVersion();
            label("Minecraft " + profile.minecraftVersion + " · Fabric" + (version == null ? "" : " " + version), 16);
            libraryAction(profile, version);
        } catch (IOException e) {
            label(readable(e, "Не удалось прочитать описание Fabric."), 16);
            button("Открыть сборку", v -> openProfile(profile));
        }
    }

    private void libraryAction(ProfileStore.Profile p, String version) {
        if (version == null) {
            idlePrimaryButton("Подготовить Fabric", v -> prepareFabric(p));
            button("Настроить сборку", v -> openProfile(p));
        } else {
            primaryButton("Открыть сборку", v -> openProfile(p));
        }
    }

    private void prepareFabric(ProfileStore.Profile p) {
        selected = p.id;
        getSharedPreferences("launcher-entry", MODE_PRIVATE).edit().putString("activeProfile", selected).apply();
        if (!beginWork("Готовим Fabric", "Ищем версию для Minecraft " + p.minecraftVersion)) return;
        IMPORTS.execute(() -> {
            try {
                String version = new FabricInstaller(getFilesDir(), p.id).install(s -> stage(s, 0, 0));
                finishWork("Fabric " + version + " выбран для этой сборки.");
            } catch (IOException e) {
                finishWork(readable(e, "Не удалось загрузить Fabric. Проверь интернет и попробуй ещё раз."));
            }
        });
    }

    private Button primaryButton(String title, View.OnClickListener action) {
        Button primary = button(title, action, true);
        primary.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return primary;
    }

    private void idlePrimaryButton(String title, View.OnClickListener action) {
        Button button = primaryButton(title, v -> { if (!busy()) action.onClick(v); });
        button.setEnabled(!busy());
    }

    Button idleButton(String title, View.OnClickListener action) {
        Button button = button(title, v -> { if (!busy()) action.onClick(v); });
        button.setEnabled(!busy());
        return button;
    }

    private boolean busy() { return workTitle != null || pickerProfile != null; }

    boolean viewingWork() { return workTitle != null && workExpanded; }

    private static String compactStatus() { return workTitle + "  ›\n" + workDetail; }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (AppearancePanel.onActivityResult(this, request, result, data, this::refreshAppearance)) return;
        if (request != PICK_MOD && request != EXPORT_PACK) return;
        String target = pickerProfile;
        pickerProfile = null;
        if (result != RESULT_OK || target == null || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == EXPORT_PACK) {
            String title = exportName;
            if (!beginWork("Собираем архив", "Открываем файл для сохранения")) return;
            IMPORTS.execute(() -> {
                try {
                    int count;
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException("Файл недоступен.");
                        count = PackExport.write(getFilesDir(), target, title, out, this::copiedMods);
                    }
                    finishWork("Архив сохранён. Модов в сборке: " + count + ".");
                } catch (IOException | SecurityException e) {
                    finishWork(readable(e, "Не удалось сохранить архив. Проверь свободное место и выбери файл ещё раз."));
                }
            });
            return;
        }
        if (!beginWork("Добавляем мод", "Открываем выбранный файл")) return;
        IMPORTS.execute(() -> {
            String message;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("Файл недоступен.");
                message = "В сборку добавлен мод " + new ModLibrary(getFilesDir(), target).install(input,
                        bytes -> stage("Скопировано " + android.text.format.Formatter.formatShortFileSize(this, bytes), 0, 0),
                        () -> stage("Проверяем описание мода Fabric", 0, 0)) + ".";
            } catch (IOException | SecurityException e) {
                message = readable(e, "Не удалось прочитать мод. Выбери доступный JAR-файл и попробуй ещё раз.");
            }
            finishWork(message);
        });
    }

    boolean beginWork(String title, String detail) {
        if (busy()) return false;
        workTitle = title;
        workExpanded = true;
        workDetail = detail;
        workTotal = workDone = 0;
        resultProfile = selected;
        resultText = null;
        onPreparationChanged();
        render();
        return true;
    }

    void copiedMods(int done, int total) {
        String text = total == 0 ? "Сохраняем настройки сборки" : "Упаковано модов: " + done + " из " + total;
        stage(text, done, total);
    }

    void stage(String detail, int done, int total) {
        runOnUiThread(() -> {
            workDetail = detail;
            workDone = done;
            workTotal = total;
            MainActivity current = visible.get();
            if (current != null && current.progressPanel != null) current.progressPanel.update(detail, done, total);
            if (current != null && current.compactProgress != null) current.compactProgress.setText(compactStatus());
            if (current != null) current.onPreparationChanged();
        });
    }

    void finishWork(String message) {
        runOnUiThread(() -> {
            workTitle = null;
            workExpanded = false;
            resultText = message;
            resultUnread = true;
            MainActivity current = visible.get();
            if (current != null) {
                current.onPreparationChanged();
                if (current.page == null || !(current.page.getParent() instanceof ScrollView)) {
                    current.render();
                    return;
                }
                int offset = ((ScrollView) current.page.getParent()).getScrollY();
                current.render();
                if (current.page.getParent() instanceof ScrollView) {
                    ScrollView next = (ScrollView) current.page.getParent();
                    next.post(() -> next.scrollTo(0, offset));
                }
            }
        });
    }

    static MainActivity current() { return visible.get(); }

    static String readable(Exception failure, String fallback) {
        String message = failure.getMessage();
        return message != null && message.matches("(?s).*[А-Яа-яЁё].*") ? message : fallback;
    }

    private void completed(String feedback) {
        runOnUiThread(() -> {
            MainActivity activity = visible.get();
            if (activity != null) activity.render();
            CrNotice.show(activity != null ? activity : this, feedback, Toast.LENGTH_LONG);
        });
    }

    @Override protected void onStart() {
        super.onStart();
        visible = new java.lang.ref.WeakReference<>(this);
    }
    @Override protected void onPause() {
        if (pendingReturn != null) pendingReturn.stop();
        CharacterPlayground.pause(this);
        super.onPause();
    }

    @Override protected void onStop() {
        if (visible.get() == this) visible.clear();
        super.onStop();
    }
    private void label(String title, int size) {
        TextView text = new TextView(this);
        text.setText(title);
        text.setTextSize(size);
        LauncherAppearance.Palette colors = LauncherAppearance.palette(this);
        text.setBackgroundColor((colors.panel() & 0x00ffffff) | 0xe0000000);
        text.setTextColor(size >= 20 ? colors.text() : colors.muted());
        text.setTypeface(Typeface.create(size >= 20 ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        text.setPadding(dp(8), dp(size >= 20 ? 18 : 6), dp(8), dp(7));
        page.addView(text);
    }

    Button button(String title, View.OnClickListener action) {
        return button(title, action, false);
    }

    private Button button(String title, View.OnClickListener action, boolean primary) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setMinHeight(dp(52));
        button.setTextSize(16);
        button.setPadding(dp(18), dp(10), dp(18), dp(10));
        ButtonArt.apply(button, primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        button.setLayoutParams(lp);
        button.setOnClickListener(action);
        page.addView(button);
        return button;
    }

    private void library() { selected = null; tab = LauncherNavigation.Tab.HOME; render(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void loadDiscovery() {
        if (loading) return;
        loading = true;
        discoveryFailed = false;
        showDiscovery();
        new Thread(() -> {
            JSONObject result;
            try { result = Discovery.load(); } catch (Exception e) { result = null; }
            final JSONObject response = result;
            runOnUiThread(() -> {
                loading = false;
                if (isDestroyed() || isFinishing()) return;
                boolean hadShop = featured != null && featured.optBoolean("launcher_shop_open");
                featured = response;
                discoveryFailed = response == null;
                if (tab == LauncherNavigation.Tab.STORE
                        && hadShop != (featured != null && featured.optBoolean("launcher_shop_open"))) render();
                else showDiscovery();
            });
        }, "CraftRadar-catalog").start();
    }

    private void playInvitedServer(JSONObject row) {
        ProfileServer server = ProfileServer.fromCatalog(row);
        if (server == null || busy()) return;
        openSection(this, "SERVERS");
    }

    private void showDiscovery() {
        if (discovery == null) return;
        discovery.removeAllViews();
        LinearLayout original = page;
        page = discovery;
        try {
            if (discoveryFailed) {
                button("Повторить загрузку серверов", v -> loadDiscovery());
                return;
            }
            if (featured == null) {
                if (loading) label("Загружаем серверы…", 16);
                return;
            }
            JSONArray ads = featured.optJSONArray("ads");
            if (ads != null && ads.length() > 0) {
                JSONObject ad = ads.optJSONObject(0);
                if (ad != null) {
                    Uri url = Uri.parse(ad.optString("url"));
                    String title = ad.optString("title").trim();
                    if ("https".equals(url.getScheme()) && url.getHost() != null && !title.isEmpty())
                        button("Реклама  ·  " + title, v -> {
                            try { startActivity(new Intent(Intent.ACTION_VIEW, url)); }
                            catch (android.content.ActivityNotFoundException e) { completed("Браузер недоступен."); }
                        });
                }
            }
            JSONArray servers = featured.optJSONArray("game_list");
            int shown = 0;
            for (int i = 0; servers != null && i < servers.length(); i++) {
                JSONObject row = servers.optJSONObject(i);
                ProfileServer server = ProfileServer.fromCatalog(row);
                if (server == null) continue;
                shown++;
                page.addView(new ServerCard(this, row, server, v -> {
                    AlertDialog.Builder dialog = CrDialogs.builder(this)
                    .setTitle(server.name).setMessage(server.address)
                    .setNeutralButton("Копировать адрес", (d, which) -> {
                        android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Minecraft", server.address));
                    }).setNegativeButton("Закрыть", null);
                    if (!busy()) dialog.setPositiveButton("В мою сборку", (d, which) -> chooseServerProfile(server));
                    dialog.show();
                }));
            }
            if (shown == 0) label("В подборке пока нет серверов для Java Edition.", 16);
        } finally { page = original; }
    }

    private void chooseServerProfile(ProfileServer server) {
        try {
            java.util.List<ProfileStore.Profile> profiles = store.list();
            if (profiles.isEmpty()) {
                CrNotice.show(this, "Сначала создайте свою сборку.", Toast.LENGTH_LONG);
                return;
            }
            String[] names = new String[profiles.size()];
            for (int i = 0; i < names.length; i++) names[i] = profiles.get(i).name;
            CrDialogs.builder(this).setTitle("Сборка для " + server.name)
                    .setItems(names, (dialog, index) -> {
                        ProfileStore.Profile profile = profiles.get(index);
                        try {
                            server.save(getFilesDir(), profile.id);
                            openProfile(profile);
                            completed("Сервер появится в списке «Сетевая игра» при импорте в новую сборку.");
                        } catch (IOException e) { completed("Не удалось сохранить сервер сборки."); }
                    }).setNegativeButton("Отмена", null).show();
        } catch (IOException e) { completed("Не удалось открыть список сборок."); }
    }
    @Override public void onBackPressed() {
        if (viewingWork()) { workExpanded = false; render(); }
        else if (selected != null || tab != LauncherNavigation.Tab.HOME) library();
        else {
            if (workTitle != null) moveTaskToBack(true);
            else super.onBackPressed();
            return;
        }
        LobbyTransition.reveal(getWindow(), true);
    }
}

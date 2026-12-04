package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Store inside the existing launcher sections. Sensitive state is stored in the shop vault. */
final class LauncherShopPanel extends LinearLayout {
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private static final int CATALOG = 0, INVENTORY = 1, HISTORY = 2, REWARDS = 3;
    private final Activity host;
    private final LauncherAppearance.Palette palette;
    private final long owner;
    private final Runnable login;
    private final boolean restoreOnly;
    private final AccountVault vault;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable check = () -> refresh(false);
    private final LinearLayout controls, content, tabs;
    private final TextView balance, status;
    private JSONArray offers = new JSONArray();
    private JSONArray rewards = new JSONArray();
    private JSONObject account, checkout;
    private AlertDialog offerDetails;
    private String verificationCode;
    View websiteLinks;
    private boolean walletOnly, requiresLogin;
    private boolean loading, closingBrowser, changingFocus, catalogLoaded, salesEnabled, rewardsEnabled;
    private int page;
    private boolean expeditionSupported, expeditionEnabled;
    private JSONObject expedition;
    private long deadline;
    private long checkedDeadline = -1;
    private TextView expeditionTimer;
    private final Runnable tick = this::tickExpedition;

    static void previewCollection(Activity host) {
        EnumSet<WorkshopCosmetics.Item> current = WorkshopCosmetics.equipped(host);
        EnumSet<WorkshopCosmetics.Item> preview = WorkshopCosmetics.previewWith(current,
                EnumSet.of(WorkshopCosmetics.Item.SCOUT_HOOD, WorkshopCosmetics.Item.SCOUT_PET,
                        WorkshopCosmetics.Item.SCOUT_BACKDROP));
        ScrollView scroll = new ScrollView(host);
        scroll.addView(CharacterPlayground.fittingRoom(host, current, preview, "С примеркой"));
        CrDialogs.builder(host).setTitle("Ночная разведка")
                .setView(scroll).setPositiveButton("Закрыть примерку", null).show();
    }

    LauncherShopPanel(Activity host, Runnable login) {
        this(host, login, false);
    }

    LauncherShopPanel(Activity host, Runnable login, boolean showRewards) {
        this(host, login, showRewards, false);
    }

    static void restoreWardrobe(Activity host, Runnable onClose) {
        ScrollView scroll = new ScrollView(host);
        scroll.addView(new LauncherShopPanel(host, null, false, true));
        android.app.AlertDialog dialog = CrDialogs.builder(host).setView(scroll)
                .setPositiveButton("В гардероб", null).create();
        dialog.setOnDismissListener(ignored -> onClose.run());
        dialog.show();
    }

    private LauncherShopPanel(Activity host, Runnable login, boolean showRewards, boolean restoreOnly) {
        super(host);
        this.restoreOnly = restoreOnly;
        page = showRewards ? REWARDS : CATALOG;
        this.host = host;
        palette = LauncherAppearance.palette(host);
        if (restoreOnly) setBackgroundColor(palette.canvas());
        this.login = login == null ? () -> LauncherSession.signIn(host) : login;
        owner = LauncherChatPanel.currentOwner(host);
        requiresLogin = owner <= 0;
        vault = AccountVault.shop(host);
        setOrientation(VERTICAL);
        LinearLayout masthead = new LinearLayout(host);
        masthead.setGravity(Gravity.CENTER_VERTICAL);
        masthead.setPadding(dp(8), dp(6), dp(10), dp(6));
        masthead.setBackground(surface(palette.panel(), palette.border()));
        addView(masthead, new LayoutParams(-1, -2));
        int artSize = restoreOnly ? 40 : 52;
        masthead.addView(SectionArt.thumbnail(host, "store", artSize), new LayoutParams(dp(artSize), dp(artSize)));
        TextView title = text(masthead, restoreOnly ? "Вещи аккаунта CraftRadar" : "Магазин CraftRadar", 22, palette.text());
        LayoutParams nameSize = new LayoutParams(0, -2, 1);
        nameSize.setMarginStart(dp(10));
        title.setLayoutParams(nameSize);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        balance = text(masthead, "", 15, palette.text());
        balance.setLayoutParams(new LayoutParams(-2, -2));
        balance.setMaxWidth(dp(184));
        balance.setGravity(Gravity.END);
        balance.setTypeface(Typeface.DEFAULT_BOLD);
        balance.setPadding(dp(10), dp(5), dp(10), dp(5));
        balance.setBackground(surface(palette.control(), palette.border()));
        balance.setVisibility(GONE);
        status = text(this, restoreOnly ? "Загружаем вещи аккаунта…" : "Открываем магазин…", 14, palette.muted());
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        controls = column(this);
        tabs = new LinearLayout(host);
        tabs.setOrientation(HORIZONTAL);
        addView(tabs, new LayoutParams(-1, -2));
        content = column(this);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh(true);
    }

    @Override protected void onDetachedFromWindow() {
        if (offerDetails != null) offerDetails.dismiss();
        ui.removeCallbacks(tick);
        ui.removeCallbacks(check);
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) {
            changingFocus = closingBrowser;
            ui.removeCallbacks(check);
        } else if (changingFocus || (verificationCode != null && !loading)) {
            closingBrowser = false;
            changingFocus = false;
            refresh(false);
        }
    }

    private boolean active() {
        return isAttachedToWindow() && !host.isFinishing() && !host.isDestroyed()
                && LauncherChatPanel.currentOwner(host) == owner;
    }

    private interface Job {
        void run(Result result) throws Exception;
    }

    private static final class Result {
        JSONArray offers, rewards;
        JSONObject account, checkout, quote;
        JSONObject completedOrder, expeditionStatus;
        Boolean walletOnly, requiresLogin;
        Long rubles;
        boolean expeditionSupported;
        String code, browser, note;
        long nextPoll;
        boolean salesEnabled, rewardsEnabled;
    }

    private void run(Job job, Consumer<Result> then) {
        if (!active() || loading) return;
        ui.removeCallbacks(check);
        loading = true;
        setEnabledControls(false);
        NETWORK.execute(() -> {
            Result result = new Result();
            try {
                if (LauncherChatPanel.currentOwner(host) != owner) throw new IOException("Аккаунт изменился.");
                job.run(result);
            } catch (LauncherShopApi.Error e) {
                if (e.rejectedSession != null) {
                    try {
                        LauncherSession.invalidate(host, e.rejectedSession);
                    } catch (Exception storageFailure) {
                        // The server already refused this token; a new sign-in replaces the local copy.
                    }
                }
                if (e.status == 401) result.requiresLogin = true;
                result.note = e.status == 401 ? "Войди в аккаунт CraftRadar ещё раз." : e.getMessage();
            } catch (Exception e) {
                result.note = "Не удалось связаться с магазином. Проверь подключение и повтори.";
            }
            ui.post(() -> {
                loading = false;
                if (!active()) return;
                setEnabledControls(true);
                then.accept(result);
            });
        });
    }

    private void setEnabledControls(boolean enabled) {
        setEnabledRecursively(controls, enabled);
        setEnabledRecursively(content, enabled);
    }

    private static void setEnabledRecursively(android.view.ViewGroup layout, boolean enabled) {
        for (int i = 0; i < layout.getChildCount(); i++) {
            View child = layout.getChildAt(i);
            if (child instanceof android.view.ViewGroup group) setEnabledRecursively(group, enabled);
            if (child instanceof Button) child.setEnabled(enabled);
        }
    }

    private JSONObject readState() throws Exception {
        if (LauncherChatPanel.currentOwner(host) != owner) throw new IOException("Аккаунт изменился.");
        JSONObject state = vault.read();
        if (state.optLong("owner") != owner) {
            vault.clear();
            return new JSONObject().put("owner", owner);
        }
        return state;
    }

    private void saveState(JSONObject state) throws Exception {
        if (LauncherChatPanel.currentOwner(host) != owner) throw new IOException("Аккаунт изменился.");
        vault.save(state);
    }

    // The shared session lives in the account vault. Only shop-specific legacy grants and orders
    // may be persisted by saveState().
    private String token(JSONObject state) throws Exception {
        JSONObject session = LauncherSession.access(host, owner);
        if (session != null) return session.getString("token");
        JSONObject legacy = state.optJSONObject("auth");
        if (legacy == null || legacy.optLong("expires") <= System.currentTimeMillis())
            throw new LauncherShopApi.Error(401, "sign_in_required", "Войди в CraftRadar.");
        return legacy.getString("token");
    }

    private void loadAccount(Result result, JSONObject state) throws Exception {
        JSONObject auth = state.optJSONObject("auth");
        long now = System.currentTimeMillis();
        if (auth != null && auth.getLong("expires") <= now) {
            state.remove("auth");
            saveState(state);
            auth = null;
        }
        JSONObject shared = LauncherSession.access(host, owner);
        result.requiresLogin = shared == null && auth == null;
        if (shared != null && state.has("authorization")) {
            state.remove("authorization");
            saveState(state);
        }
        JSONObject device = state.optJSONObject("authorization");
        if (device != null) {
            if (device.getLong("expires") <= now) {
                state.remove("authorization");
                saveState(state);
                result.note = "Срок старого кода истёк. Войди в CraftRadar.";
            } else if (device.getLong("next") <= now) {
                try {
                    auth = LauncherShopApi.claim(device.getString("device"), owner);
                    state.put("auth", auth);
                    state.remove("authorization");
                    saveState(state);
                } catch (LauncherShopApi.Error e) {
                    if (LauncherShopApi.pendingConsent(e)) {
                        long interval = device.getInt("interval") * 1000L;
                        if (!e.code.equals("authorization_pending")) interval += 5000;
                        device.put("next", now + interval).put("interval", interval / 1000L);
                    } else {
                        state.remove("authorization");
                        result.note = e.getMessage();
                    }
                    saveState(state);
                }
            }
            device = state.optJSONObject("authorization");
            if (device != null) {
                result.code = device.getString("code");
                result.nextPoll = device.getLong("next");
            }
        }
        result.checkout = state.optJSONObject("checkout");
        if (shared != null || auth != null) {
            try {
                String token = (shared != null ? shared : auth).getString("token");
                if (!restoreOnly && result.checkout != null) {
                    try {
                        updateCheckout(result, state, LauncherShopApi.status(token, result.checkout.getString("operation_id")));
                    } catch (LauncherShopApi.Error e) {
                        if (e.status != 404 || !"not_found".equals(e.code)) throw e;
                        state.remove("checkout");
                        saveState(state);
                        result.checkout = null;
                        result.note = "Срок подтверждения истёк. Последние покупки доступны в истории.";
                    }
                }
                result.account = LauncherShopApi.account(token, owner);
            } catch (LauncherShopApi.Error error) {
                if (error.status != 401) throw error;
                if (shared != null) {
                    if (error.rejectedSession != null) LauncherSession.invalidate(host, error.rejectedSession);
                } else {
                    state.remove("auth");
                    saveState(state);
                }
                result.requiresLogin = true;
                result.note = "Войди в аккаунт CraftRadar ещё раз.";
            }
        }
    }

    private void updateCheckout(Result result, JSONObject state, JSONObject server) throws Exception {
        switch (server.getString("state")) {
            case "paid":
                result.completedOrder = server.getJSONObject("order");
                result.note = "Заказ №" + result.completedOrder.getLong("id") + " · " + orderStatus(result.completedOrder);
                break;
            case "expired":
                result.note = "Срок подтверждения истёк. Можно открыть предложение ещё раз.";
                break;
            default:
                result.note = "Заказ ждёт подтверждения.";
                return;
        }
        state.remove("checkout");
        result.checkout = null;
        saveState(state);
    }

    static Long rublesForOwner(JSONObject profile, long expectedOwner) throws IOException {
        JSONObject user = profile.optJSONObject("user");
        if (expectedOwner <= 0 || user == null || user.optLong("id") != expectedOwner)
            throw new IOException("Получен профиль другого аккаунта.");
        JSONObject wallet = profile.optJSONObject("wallet");
        if (wallet == null || wallet.isNull("rubles")) return null;
        Object rubles = wallet.opt("rubles");
        if (!(rubles instanceof Integer || rubles instanceof Long)) throw new IOException("Неверная сумма баланса.");
        return ((Number) rubles).longValue();
    }

    private void readWallet(Result result) throws Exception {
        if (owner <= 0) return;
        JSONObject session = LauncherSession.access(host, owner);
        result.requiresLogin = session == null;
        if (session == null) return;
        String token = session.getString("token");
        try {
            result.rubles = rublesForOwner(LauncherSession.request("me", null, token), owner);
        } catch (DeviceAccount.Failure error) {
            if ("invalid_token".equals(error.code)) {
                LauncherSession.invalidate(host, token);
                result.requiresLogin = true;
                result.note = "Войди в аккаунт CraftRadar ещё раз.";
            } else throw error;
        }
    }

    private void refresh(boolean updateCatalog) {
        if (!active()) return;
        boolean knownRewards = rewardsEnabled;
        boolean wantExpedition = page == REWARDS;
        boolean knownExpedition = expeditionSupported;
        run(result -> {
            boolean readRewards = knownRewards;
            boolean readExpedition = knownExpedition;
            if (!restoreOnly && (updateCatalog || !catalogLoaded || walletOnly)) {
                JSONObject catalog;
                try {
                    catalog = LauncherShopApi.catalog();
                } catch (IOException | org.json.JSONException unavailable) {
                    result.walletOnly = true;
                    result.note = unavailable instanceof LauncherShopApi.Error
                            ? unavailable.getMessage() : "Каталог пока не загрузился. Можно обновить статус.";
                    readWallet(result);
                    return;
                }
                result.walletOnly = false;
                result.offers = catalog.getJSONArray("offers");
                result.salesEnabled = catalog.optBoolean("sales_enabled", false);
                result.rewardsEnabled = catalog.optBoolean("rewards_enabled", false);
                readRewards = result.rewardsEnabled;
                readExpedition = result.expeditionSupported = catalog.optBoolean("expedition_supported");
            }
            if (owner > 0) {
                JSONObject state = readState();
                try {
                    loadAccount(result, state);
                } catch (LauncherShopApi.Error unavailable) {
                    if (restoreOnly || (unavailable.status != 404 && unavailable.status != 503)) throw unavailable;
                    result.walletOnly = true;
                    result.note = unavailable.getMessage();
                    readWallet(result);
                    return;
                }
                if (wantExpedition && readExpedition && result.account != null)
                    result.expeditionStatus = LauncherShopApi.expedition(token(state));
                if (readRewards && result.account != null) {
                    String token = token(state);
                    result.rewards = array(LauncherShopApi.rewards(token), "rewards");
                }
            }
        }, this::show);
    }

    private void show(Result result) {
        if (result.requiresLogin != null) requiresLogin = result.requiresLogin;
        if (result.account != null) requiresLogin = false;
        if (result.walletOnly != null) walletOnly = result.walletOnly;
        if (websiteLinks != null) websiteLinks.setVisibility(walletOnly ? VISIBLE : GONE);
        if (result.offers != null) {
            offers = result.offers;
            catalogLoaded = true;
            salesEnabled = result.salesEnabled;
            rewardsEnabled = result.rewardsEnabled;
            expeditionSupported = result.expeditionSupported;
        }
        if (result.rewards != null) rewards = result.rewards;
        if (result.expeditionStatus != null) {
            JSONObject data = result.expeditionStatus;
            expeditionEnabled = data.optBoolean("enabled");
            expedition = data.optJSONObject("expedition");
            long seconds = expedition == null ? 0 : expedition.optLong("ready_at") - data.optLong("server_time");
            deadline = android.os.SystemClock.elapsedRealtime() + Math.max(0, seconds) * 1000L;
        }
        account = result.account;
        if (account != null) WorkshopCosmetics.confirmInventory(host, account);
        if (account != null && result.completedOrder != null) {
            page = array(result.completedOrder, "items").length() > 0
                    && result.completedOrder.isNull("refund_status") ? INVENTORY : HISTORY;
        }
        checkout = result.checkout;
        verificationCode = result.code;
        String note = result.note;
        if (note == null && verificationCode != null) note = "На сайте осталось прежнее подтверждение входа.";
        status.setText(note);
        status.setVisibility(status.length() == 0 ? GONE : VISIBLE);
        balance.setVisibility((account == null && result.rubles == null) || restoreOnly ? GONE : VISIBLE);
        if (result.rubles != null) balance.setText("Рублёвый баланс · " + result.rubles + " ₽");
        if (account != null) {
            JSONObject wallet = account.optJSONObject("wallet");
            if (wallet != null) balance.setText(wallet.optLong("rubles") + " ₽   ·   Кристаллы " + wallet.optLong("crystals"));
        }
        rebuild();
        if (result.nextPoll > 0 && hasWindowFocus())
            ui.postDelayed(check, Math.max(1000L, result.nextPoll - System.currentTimeMillis()));
    }

    private void rebuild() {
        ui.removeCallbacks(tick);
        expeditionTimer = null;
        controls.removeAllViews();
        tabs.removeAllViews();
        content.removeAllViews();
        if (restoreOnly) {
            if (account == null) {
                if (owner > 0) {
                    if (requiresLogin) button(controls, loginLabel(), this::signIn, true);
                    button(controls, "Проверить ещё раз", () -> refresh(false), false);
                }
            } else {
                int count = WorkshopCosmetics.owned(host).size();
                text(content, count == 0 ? "У этого аккаунта пока нет вещей для гардероба."
                        : "Вещи доступны для примерки: " + count, 16, palette.text());
            }
            return;
        }
        if (account == null && requiresLogin) button(controls, loginLabel(), this::signIn, false);
        if (walletOnly) {
            button(controls, "Обновить статус", () -> refresh(true), false);
            return;
        }
        boolean blocked = purchasesDisabled();
        android.widget.CheckBox blockPurchases = new android.widget.CheckBox(host);
        blockPurchases.setText("Отключить покупки на этом устройстве");
        blockPurchases.setTextColor(palette.text());
        blockPurchases.setMinHeight(dp(48));
        blockPurchases.setBackground(surface(palette.panel(), palette.border()));
        blockPurchases.setChecked(blocked);
        controls.addView(blockPurchases);
        blockPurchases.setOnCheckedChangeListener((box, checked) -> {
            host.getSharedPreferences("shop-device", android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean("blockPurchases", checked).apply();
            rebuild();
        });
        if (blocked) text(controls, "Покупки в приложении выключены. Примерка и обновление предметов доступны.", 15, palette.muted());
        if (!blocked && checkout != null && account != null && salesEnabled) {
            JSONObject pending = checkout;
            if (pending.optLong("price_rub") > 0) {
                button(controls, "Открыть подтверждение", () -> {
                    try {
                        browser(LauncherShopApi.checkoutUrl(pending.getString("operation_id")));
                    } catch (Exception e) {
                        refresh(false);
                    }
                }, true);
            } else button(controls, "Повторить подтверждение", () -> confirm(pending, true), true);
        }
        if (!catalogLoaded || account == null && owner > 0 || checkout != null) {
            button(controls, "Обновить статус", () -> refresh(true), false);
        }
        if (owner > 0) {
            tab("Витрина", CATALOG);
            tab("Предметы", INVENTORY);
            tab("Покупки", HISTORY);
            if (rewardsEnabled || expeditionSupported || page == REWARDS) tab("Награды", REWARDS);
        }
        if (page == CATALOG) {
            if (catalogLoaded && offers.length() == 0) text(content, "Активных предложений пока нет.", 16, palette.muted());
            if (catalogLoaded && !salesEnabled)
                text(content, "Покупки пока недоступны. Можно посмотреть и примерить вещи.", 15, palette.muted());
            android.widget.GridLayout shelf = new OfferShelf();
            content.addView(shelf, new LayoutParams(-1, -2));
            for (int i = 0; i < offers.length(); i++) {
                JSONObject offer = offers.optJSONObject(i);
                if (offer == null || offer.optLong("id") < 1) continue;
                LinearLayout card = new LinearLayout(host);
                card.setOrientation(VERTICAL);
                styleCard(card);
                shelf.addView(card);
                EnumSet<WorkshopCosmetics.Item> looks = WorkshopCosmetics.supported(offer.optJSONArray("items"));
                LinearLayout caption = new LinearLayout(host);
                caption.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(caption, new LayoutParams(-1, -2));
                boolean gems = offer.optLong("crystals") > 0 && array(offer, "items").length() == 0;
                caption.addView(new OfferIcon(gems), new LayoutParams(dp(36), dp(36)));
                TextView name = text(caption, offer.optString("title"), 18, palette.text());
                LayoutParams titleSize = new LayoutParams(0, -2, 1);
                titleSize.setMarginStart(dp(8));
                name.setLayoutParams(titleSize);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                TextView summary = text(card, contents(offer), 14, palette.muted());
                summary.setMaxLines(2);
                summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
                boolean canTry = !looks.isEmpty();
                button(card, (canTry ? "Примерить · " : "Посмотреть · ") + price(offer),
                        () -> details(offer), false);
            }
        } else if (account == null) {
            text(content, requiresLogin ? "Войди в CraftRadar, чтобы открыть этот раздел."
                    : "Данные аккаунта пока не загрузились.", 16, palette.muted());
        } else if (page == INVENTORY) {
            button(content, "Обновить предметы с аккаунта", () -> refresh(false), false);
            JSONArray items = array(account, "inventory");
            if (items.length() == 0) text(content, "Предметов пока нет.", 16, palette.muted());
            EnumSet<WorkshopCosmetics.Item> equipped = WorkshopCosmetics.equipped(host);
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                LinearLayout entry = card(content);
                text(entry, itemText(item), 16, palette.text());
                WorkshopCosmetics.Item look = WorkshopCosmetics.Item.byKey(item.optString("key"));
                if (look != null && item.optLong("quantity") > 0) {
                    if (equipped.contains(look)) text(entry, "Применено в Мастерской", 14, palette.muted());
                    button(entry, "Открыть в гардеробе", () -> ownedLook(look), false);
                }
            }
        } else if (page == REWARDS) {
            showExpedition();
            for (int i = 0; i < rewards.length(); i++) {
                JSONObject reward = rewards.optJSONObject(i);
                if (reward == null) continue;
                LinearLayout item = card(content);
                text(item, reward.optString("title"), 18, palette.text());
                text(item, reward.optString("description"), 15, palette.muted());
                String state = reward.optString("state");
                long amount = reward.optLong("crystals");
                if ("available".equals(state)) {
                    button(item, "Забрать · " + amount + " кристаллов",
                            () -> claimReward(reward.optString("key")), true);
                } else {
                    text(item, "claimed".equals(state) ? "Награда получена" : "Награда · " + amount + " кристаллов",
                            14, palette.muted());
                }
            }
        } else {
            JSONArray orders = array(account, "orders");
            button(content, "Обновить покупки и возвраты", () -> refresh(false), false);
            if (orders.length() == 0) text(content, "Покупок пока нет.", 16, palette.muted());
            for (int i = 0; i < orders.length(); i++) {
                JSONObject order = orders.optJSONObject(i);
                if (order == null) continue;
                LinearLayout card = card(content);
                text(card, "Заказ №" + order.optLong("id") + " · " + order.optString("title"), 18, palette.text());
                text(card, price(order) + "   " + order.optString("created_at"), 14, palette.muted());
                text(card, contents(order), 15, palette.muted());
                text(card, orderStatus(order), 15, palette.text());
            }
        }
    }

    private void showExpedition() {
        LinearLayout item = card(content);
        text(item, "Разведка радара", 18, palette.text());
        if (!expeditionSupported || expedition == null) {
            text(item, "Серверная разведка сейчас недоступна.", 15, palette.muted());
            button(item, "Обновить", () -> refresh(true), false);
            return;
        }
        String state = expedition.optString("state");
        long reward = expedition.optLong("crystals");
        text(item, "Кристаллы за разведку · " + reward, 15, palette.muted());
        switch (state) {
            case "idle":
                long duration = expedition.optLong("duration_seconds");
                String time = (duration >= 60 ? duration / 60 + " мин" : "")
                        + (duration % 60 > 0 ? (duration >= 60 ? " " : "") + duration % 60 + " с" : "");
                if (expeditionEnabled) button(item, "Начать разведку · " + time, () -> changeExpedition(false), true);
                break;
            case "running":
                expeditionTimer = text(item, "", 16, palette.text());
                tickExpedition();
                break;
            case "available":
                button(item, "Забрать награду · " + reward, () -> changeExpedition(true), true);
                break;
            case "claimed":
                text(item, "Награда зачислена", 16, palette.text());
                break;
        }
        if (!expeditionEnabled && "idle".equals(state))
            text(item, "Новые старты временно приостановлены.", 15, palette.muted());
        button(item, "Проверить статус", () -> refresh(false), false);
    }

    private void tickExpedition() {
        if (expeditionTimer == null || !active()) return;
        long seconds = Math.max(0, deadline - android.os.SystemClock.elapsedRealtime() + 999) / 1000;
        if (seconds == 0) {
            expeditionTimer.setText("Время вышло. Проверь статус на сервере.");
            long ready = expedition.optLong("ready_at");
            if (ready != checkedDeadline && !loading) {
                checkedDeadline = ready;
                ui.post(() -> { if (page == REWARDS && active()) refresh(false); });
            }
        } else {
            expeditionTimer.setText(String.format(java.util.Locale.ROOT, "До возвращения · %d:%02d", seconds / 60, seconds % 60));
            ui.postDelayed(tick, 1000);
        }
    }

    private void changeExpedition(boolean claim) {
        if (!active() || expedition == null || (!claim && !expeditionEnabled)) return;
        long duration = expedition.optLong("duration_seconds");
        long crystals = expedition.optLong("crystals");
        run(result -> {
            JSONObject state = readState();
            String token = token(state);
            result.account = LauncherShopApi.account(token, owner);
            try {
                result.expeditionStatus = LauncherShopApi.changeExpedition(token, claim, duration, crystals);
            } catch (LauncherShopApi.Error e) {
                if (!"expedition_changed".equals(e.code)) throw e;
                result.expeditionStatus = LauncherShopApi.expedition(token);
                result.note = "Условия разведки изменились. Посмотри новую длительность и награду перед стартом.";
            }
            loadAccount(result, state);
        }, this::show);
    }

    private void claimReward(String key) {
        if (!rewardsEnabled || key.isEmpty()) return;
        run(result -> {
            JSONObject state = readState();
            String token = token(state);
            JSONObject response = LauncherShopApi.claimReward(token, key);
            loadAccount(result, state);
            result.rewards = array(LauncherShopApi.rewards(token), "rewards");
            result.note = response.optBoolean("awarded") ? "Кристаллы зачислены." : "Награда уже получена.";
        }, this::show);
    }

    private void signIn() {
        if (verificationCode != null) {
            openVerification(verificationCode);
        } else {
            closingBrowser = true;
            login.run();
        }
    }

    private String loginLabel() {
        return verificationCode == null ? "Войти в CraftRadar" : "Продолжить прежнее подтверждение";
    }

    private void openVerification(String code) {
        try {
            browser(LauncherShopApi.verificationUrl(code));
        } catch (IOException e) {
            refresh(false);
        }
    }

    private void details(JSONObject offer) {
        if (!active() || loading) return;
        CrDialogs builder = CrDialogs.builder(host);
        EnumSet<WorkshopCosmetics.Item> cosmetics = WorkshopCosmetics.supported(offer.optJSONArray("items"));
        String priceLine = "Цена " + price(offer);
        Set<String> ownedKeys = new HashSet<>();
        if (account != null) {
            JSONArray inventory = array(account, "inventory");
            for (int i = 0; i < inventory.length(); i++) {
                JSONObject item = inventory.optJSONObject(i);
                if (item != null && item.optLong("quantity") > 0 && !item.optString("key").isEmpty())
                    ownedKeys.add(item.optString("key"));
            }
        }
        String description = contents(offer, ownedKeys) + "\n\n" + priceLine;
        if (cosmetics.isEmpty()) builder.setMessage(description);
        else {
            EnumSet<WorkshopCosmetics.Item> current = WorkshopCosmetics.equipped(host);
            builder.setView(fittingRoom(current, WorkshopCosmetics.previewWith(current, cosmetics),
                    "С примеркой", description));
        }
        builder.setTitle(offerTitle(offer, ownedKeys));
        if (salesEnabled && !purchasesDisabled() && (account != null || requiresLogin)) {
            builder.setNegativeButton("Закрыть", null);
            builder.setPositiveButton(account != null ? "Продолжить" : loginLabel(), (dialog, button) -> {
                if (account == null) signIn();
                else quote(offer.optLong("id"));
            });
        } else builder.setPositiveButton("Закрыть", null);
        AlertDialog dialog = builder.create();
        offerDetails = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (offerDetails == dialog) offerDetails = null;
        });
        dialog.show();
    }

    private static String offerTitle(JSONObject offer, Set<String> ownedKeys) {
        String title = offer.optString("title");
        if (ownedKeys.isEmpty()) return title;
        JSONArray items = array(offer, "items");
        int owned = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null && ownedKeys.contains(item.optString("key"))) owned++;
        }
        if (owned == 0) return title;
        return title + (items.length() == 1 ? "\nПредмет уже есть"
                : "\nУже есть предметы: " + owned + " из " + items.length());
    }

    private void ownedLook(WorkshopCosmetics.Item look) {
        if (!active() || account == null || !WorkshopCosmetics.owned(host).contains(look)) return;
        EnumSet<WorkshopCosmetics.Item> current = WorkshopCosmetics.equipped(host);
        boolean alreadyWorn = current.contains(look);
        EnumSet<WorkshopCosmetics.Item> preview = current.clone();
        WorkshopCosmetics.changeEquipment(preview, look);
        CrDialogs.builder(host).setTitle(look.title).setView(fittingRoom(current, preview,
                        alreadyWorn ? "После снятия" : "С примеркой", "В твоём гардеробе"))
                .setNegativeButton("Закрыть", null)
                .setPositiveButton(alreadyWorn ? "Снять" : "Применить в Мастерской", (dialog, button) -> {
                    if (!active() || !WorkshopCosmetics.toggle(host, look)) return;
                    rebuild();
                }).show();
    }

    private ScrollView fittingRoom(EnumSet<WorkshopCosmetics.Item> current, EnumSet<WorkshopCosmetics.Item> preview,
                                   String previewLabel, String description) {
        ScrollView scroll = new ScrollView(host);
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(VERTICAL);
        layout.setBackgroundColor(palette.canvas());
        layout.setPadding(dp(16), 0, dp(16), dp(6));
        scroll.addView(layout);
        layout.addView(CharacterPlayground.fittingRoom(host, current, preview, previewLabel), new LayoutParams(-1, -2));
        text(layout, "Перетащи, чтобы повернуть · коснись, чтобы оживить", 14, palette.muted());
        text(layout, description, 15, palette.text());
        return scroll;
    }

    private boolean purchasesDisabled() {
        return host.getSharedPreferences("shop-device", android.content.Context.MODE_PRIVATE)
                .getBoolean("blockPurchases", false);
    }

    private void quote(long offer) {
        if (!salesEnabled || purchasesDisabled()) return;
        if (checkout != null) {
            status.setText("Сначала проверь уже начатый заказ.");
            status.setVisibility(VISIBLE);
            return;
        }
        run(result -> {
            JSONObject state = readState();
            if (state.has("checkout")) {
                loadAccount(result, state);
                result.note = "Сначала проверь уже начатый заказ.";
                return;
            }
            String token = token(state);
            result.account = LauncherShopApi.account(token, owner);
            result.quote = LauncherShopApi.quote(token, offer);
        }, result -> {
            show(result);
            if (result.quote == null) return;
            JSONObject order = result.quote.optJSONObject("offer");
            if (order == null) return;
            try {
                order.put("operation_id", result.quote.getString("operation_id"));
                confirm(order, false);
            } catch (Exception e) {
                refresh(false);
            }
        });
    }

    private void confirm(JSONObject order, boolean retry) {
        if (!active() || loading || account == null || purchasesDisabled()) return;
        JSONObject user = account.optJSONObject("user");
        if (user == null || user.optLong("id") != owner) return;
        boolean web = order.optLong("price_rub") > 0;
        String prompt = "Аккаунт " + user.optString("username") + "\n" + contents(order)
                + "\n\nК оплате " + price(order);
        if (web) prompt += "\nСписание с рублёвого баланса подтверждается на сайте.";
        CrDialogs.builder(host).setTitle(order.optString("title")).setMessage(prompt)
                .setNegativeButton("Отмена", null)
                .setPositiveButton(web ? "Подтвердить на сайте" : retry ? "Повторить покупку" : "Купить",
                        (dialog, button) -> submit(order, retry, web)).show();
    }

    private void submit(JSONObject order, boolean retry, boolean web) {
        if (purchasesDisabled()) return;
        run(result -> {
            JSONObject state = readState();
            JSONObject existing = state.optJSONObject("checkout");
            if (retry && (existing == null || !existing.getString("operation_id").equals(order.getString("operation_id")))) {
                loadAccount(result, state);
                return;
            }
            if (!retry && existing != null) {
                loadAccount(result, state);
                result.note = "Сначала проверь уже начатый заказ.";
                return;
            }
            String token = token(state);
            result.account = LauncherShopApi.account(token, owner);
            String operation = order.getString("operation_id");
            state.put("checkout", order);
            saveState(state);
            result.checkout = order;
            if (web) {
                result.browser = LauncherShopApi.checkoutUrl(operation);
            } else {
                try {
                    updateCheckout(result, state, LauncherShopApi.purchase(token, operation));
                } catch (LauncherShopApi.Error e) {
                    if (e.status != 409) throw e;
                    JSONObject outcome = LauncherShopApi.status(token, operation);
                    if (outcome.getString("state").equals("paid")) {
                        updateCheckout(result, state, outcome);
                    } else {
                        state.remove("checkout");
                        saveState(state);
                        result.checkout = null;
                        result.note = e.getMessage();
                    }
                }
                result.account = LauncherShopApi.account(token, owner);
            }
        }, result -> {
            show(result);
            if (result.browser != null) browser(result.browser);
        });
    }

    private void browser(String url) {
        if (!active()) return;
        try {
            closingBrowser = true;
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException e) {
            closingBrowser = false;
            status.setText("На устройстве нет приложения для открытия сайта.");
            status.setVisibility(VISIBLE);
        }
    }

    private static JSONArray array(JSONObject data, String key) {
        JSONArray values = data.optJSONArray(key);
        return values == null ? new JSONArray() : values;
    }

    private static String contents(JSONObject data) {
        return contents(data, java.util.Collections.emptySet());
    }

    private static String contents(JSONObject data, Set<String> ownedKeys) {
        StringBuilder text = new StringBuilder();
        if (data.optLong("crystals") > 0) text.append("Кристаллы × ").append(data.optLong("crystals"));
        JSONArray items = array(data, "items");
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            if (text.length() > 0) text.append('\n');
            text.append(itemText(item));
            if (ownedKeys.contains(item.optString("key"))) text.append(" · Уже есть");
        }
        return text.toString();
    }

    private static String itemText(JSONObject item) {
        return item.optString("name") + " × " + item.optLong("quantity");
    }

    private static String orderStatus(JSONObject order) {
        switch (order.optString("refund_status")) {
            case "refunded":
                return "Возврат выполнен" + (order.isNull("refunded_at") ? "" : " · " + order.optString("refunded_at"));
            case "review":
                return "Возврат рассматривает поддержка";
            default:
                return "Покупка выполнена";
        }
    }

    private static String price(JSONObject offer) {
        long rubles = offer.optLong("price_rub");
        return rubles > 0 ? rubles + " ₽" : offer.optLong("price_crystals") + " кр.";
    }

    private void tab(String name, int tab) {
        Button button = createButton(name, () -> {
            if (loading) return;
            if (page == tab) {
                if (tab == REWARDS) refresh(true);
                return;
            }
            int direction = tab > page ? 1 : -1;
            page = tab;
            rebuild();
            content.animate().cancel();
            if (LauncherAppearance.motionEnabled(host)) {
                content.setTranslationX(direction * dp(10));
                content.setAlpha(0.88f);
                content.animate().translationX(0f).alpha(1f).setDuration(160)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            } else {
                content.setTranslationX(0f);
                content.setAlpha(1f);
            }
            if (tab == REWARDS) refresh(true);
        }, page == tab);
        button.setSelected(tab == page);
        LayoutParams size = new LayoutParams(0, -2, 1);
        size.setMarginEnd(dp(6));
        tabs.addView(button, size);
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = column(parent);
        LayoutParams params = new LayoutParams(-1, -2);
        params.topMargin = dp(8);
        card.setLayoutParams(params);
        styleCard(card);
        return card;
    }

    private void styleCard(LinearLayout card) {
        card.setPadding(dp(12), dp(7), dp(12), dp(9));
        card.setBackground(surface(palette.panel(), palette.border()));
    }

    /** A cut crystal and a latched item chest, drawn on the launcher's pixel grid. */
    private final class OfferIcon extends View {
        private final boolean gems;
        private final android.graphics.Paint ink = new android.graphics.Paint();
        OfferIcon(boolean gems) {
            super(LauncherShopPanel.this.host);
            this.gems = gems;
            setBackground(surface(0xff162331, 0xff344654));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            super.onDraw(c);
            c.save();
            c.scale(getWidth() / 20f, getHeight() / 20f);
            if (gems) {
                rect(c, 9, 2, 12, 4, 0xffc7fff9);
                rect(c, 7, 4, 14, 6, 0xff7ee8fa);
                rect(c, 5, 6, 16, 10, 0xff41bccf);
                rect(c, 6, 10, 15, 12, 0xff2490b6);
                rect(c, 8, 12, 13, 14, 0xff327baf);
                rect(c, 9, 14, 12, 16, 0xff496aab);
                rect(c, 6, 7, 9, 10, 0xffb5fbf7);
                rect(c, 13, 7, 15, 10, 0xff2e86aa);
            } else {
                rect(c, 3, 5, 17, 15, 0xff82502e);
                rect(c, 4, 4, 16, 5, 0xffefb369);
                rect(c, 4, 5, 16, 8, 0xffd6924c);
                rect(c, 3, 8, 17, 10, 0xff473e3b);
                rect(c, 4, 10, 16, 14, 0xffb57844);
                rect(c, 4, 13, 16, 14, 0xff995d39);
                rect(c, 9, 8, 12, 12, 0xff623e30);
                rect(c, 9, 8, 11, 11, 0xffffce72);
                rect(c, 5, 5, 6, 8, 0xffffc986);
            }
            c.restore();
        }

        private void rect(android.graphics.Canvas c, int left, int top, int right, int bottom, int color) {
            ink.setColor(color);
            c.drawRect(left, top, right, bottom, ink);
        }
    }

    /** Keep cards in reading order and measure columns against the actual panel width. */
    private final class OfferShelf extends android.widget.GridLayout {
        private int lastWidth = -1;

        OfferShelf() { super(LauncherShopPanel.this.host); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            if (width != lastWidth && width > 0) {
                lastWidth = width;
                int gap = dp(8);
                float typeScale = Math.max(1f, getResources().getConfiguration().fontScale);
                int cols = width >= dp(480) * typeScale ? 2 : 1;
                // Explicit positions avoid reserving an unseen column on compact screens.
                for (int i = 0; i < getChildCount(); i++) {
                    android.widget.GridLayout.LayoutParams cell = new android.widget.GridLayout.LayoutParams(
                            android.widget.GridLayout.spec(i / cols, android.widget.GridLayout.FILL),
                            android.widget.GridLayout.spec(i % cols, android.widget.GridLayout.FILL));
                    cell.width = (width - (cols - 1) * gap) / cols;
                    cell.height = -2;
                    cell.topMargin = gap;
                    cell.setMarginStart(i % cols == 0 ? 0 : gap);
                    getChildAt(i).setLayoutParams(cell);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private LinearLayout column(LinearLayout parent) {
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(VERTICAL);
        parent.addView(layout, new LayoutParams(-1, -2));
        return layout;
    }

    private TextView text(LinearLayout parent, String value, int size, int color) {
        TextView text = new TextView(host);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (parent == this || parent == controls || parent == content) {
            text.setBackground(surface(palette.panel(), palette.border()));
            text.setPadding(dp(8), dp(4), dp(8), dp(4));
        } else text.setPadding(0, dp(4), 0, dp(4));
        parent.addView(text, new LayoutParams(-1, -2));
        return text;
    }

    private void button(LinearLayout parent, String title, Runnable action, boolean accent) {
        LayoutParams layout = new LayoutParams(-1, -2);
        layout.topMargin = dp(6);
        parent.addView(createButton(title, action, accent), layout);
    }

    private Button createButton(String title, Runnable action, boolean accent) {
        Button button = new Button(host);
        button.setText(title);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinWidth(dp(48));
        button.setPadding(dp(8), dp(3), dp(8), dp(3));
        button.setMinHeight(dp(48));
        button.setGravity(Gravity.CENTER);
        ButtonArt.apply(button, accent);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private GradientDrawable surface(int fill, int edge) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(10));
        drawable.setStroke(dp(1), edge);
        return drawable;
    }

    private int dp(int count) {
        return Math.round(count * getResources().getDisplayMetrics().density);
    }
}

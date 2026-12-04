package ru.craftradar.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Native client of the public, moderated conversation shared by the website and desktop. */
final class LauncherChatPanel extends LinearLayout {
    static final class Memory {
        long owner = -1;
        String draft = "";
        boolean writing;
    }

    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private final Activity host;
    private final LauncherAppearance.Palette palette;
    private final Memory memory;
    private final long owner;
    private final Consumer<JSONObject> playServer;
    private final AccountVault vault;
    private final SharedPreferences invitation;
    private final Button resumeInvite;
    private final TextView status;
    private final ListView list;
    private final LinearLayout controls, compose;
    private final EditText message;
    private final Button send, invite;
    private final CheckBox rules;
    private final Button rulesLink;
    private JSONArray items = new JSONArray();
    private String previous = "", rulesUrl = "", controlState = "";
    private boolean loading, connected, canPost, checkingCatalog;
    private long blockedUntil;
    private int interval = 5000, maxMessageLength = 1000;
    private final android.widget.BaseAdapter adapter;

    LauncherChatPanel(Activity host, Memory memory, long owner, Consumer<JSONObject> playServer) {
        super(host);
        this.host = host;
        palette = LauncherAppearance.palette(host);
        this.memory = memory;
        this.owner = owner;
        this.playServer = playServer;
        if (memory.owner != owner) {
            memory.draft = "";
            memory.writing = false;
            memory.owner = owner;
        }
        vault = AccountVault.chat(host);
        setOrientation(VERTICAL);
        invitation = host.getSharedPreferences("chat-invitation-" + owner, Context.MODE_PRIVATE);
        LinearLayout heading = new LinearLayout(host);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(6), dp(3), dp(6), dp(3));
        heading.setBackground(surface(palette.panel(), palette.border(), 10));
        addView(heading);
        heading.addView(SectionArt.thumbnail(host, "chat", 40), new LayoutParams(dp(40), dp(40)));
        TextView title = text(heading, "Общий чат", 21);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(9), 0, dp(4), 0);
        title.setLayoutParams(new LayoutParams(0, -2, 1));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        resumeInvite = button(heading, "Моё приглашение", () ->
                showInviteServer(invitation.getLong("id", 0), null, 0));
        resumeInvite.setVisibility(invitation.contains("id") ? VISIBLE : GONE);
        status = text(this, "Загружаем сообщения…", 14);
        status.setTextColor(palette.muted());
        status.setBackground(surface(palette.panel(), palette.border(), 9));
        status.setPadding(dp(8), dp(3), dp(8), dp(3));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        list = new ListView(host);
        list.setDivider(null);
        list.setPadding(dp(4), dp(3), dp(4), dp(3));
        list.setClipToPadding(false);
        list.setNestedScrollingEnabled(true);
        list.setContentDescription("Сообщения общего чата");
        addView(list, new LayoutParams(-1, 0, 1));
        adapter =
                new BaseAdapter() {
                    public int getCount() {
                        return items.length();
                    }

                    public JSONObject getItem(int i) {
                        return items.optJSONObject(i);
                    }

                    public long getItemId(int i) {
                        JSONObject m = getItem(i);
                        return m == null ? 0 : m.optLong("id");
                    }

                    public boolean hasStableIds() {
                        return true;
                    }

                    public View getView(int i, View old, android.view.ViewGroup parent) {
                        MessageRow row = old instanceof MessageRow ? (MessageRow) old : new MessageRow();
                        JSONObject m = getItem(i);
                        JSONObject author = m.optJSONObject("author");
                        String name = author == null ? "" : author.optString("username");
                        String at = m.optString("created_at");
                        String time;
                        try {
                            time =
                                    java.time.OffsetDateTime.parse(at)
                                            .atZoneSameInstant(java.time.ZoneId.systemDefault())
                                            .format(
                                                    java.time.format.DateTimeFormatter.ofPattern(
                                                            "HH:mm"));
                        } catch (java.time.DateTimeException e) {
                            time = at.length() >= 16 ? at.substring(11, 16) : "";
                        }
                        row.bind(m, name, time);
                        return row;
                    }
                };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> messageActions(items.optJSONObject(i), id));
        list.setOnItemLongClickListener((p, v, i, id) -> {
            JSONObject item = items.optJSONObject(i);
            if (!canReport(item)) return false;
            report(item, id);
            return true;
        });
        controls = new LinearLayout(host);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        addView(controls);
        rules = new CheckBox(host);
        rules.setText("Принимаю правила чата");
        rules.setTextColor(palette.text());
        rules.setMinHeight(dp(48));
        LinearLayout consent = new LinearLayout(host);
        consent.setGravity(Gravity.CENTER_VERTICAL);
        consent.setBackground(surface(palette.panel(), palette.border(), 9));
        addView(consent);
        consent.addView(rules, new LayoutParams(0, -2, 1));
        rulesLink = button(consent, "Прочитать правила", () -> browser(rulesUrl));
        compose = new LinearLayout(host);
        compose.setGravity(Gravity.CENTER_VERTICAL);
        addView(compose);
        message = new EditText(host);
        message.setSingleLine(true);
        message.setTextColor(palette.text());
        message.setHintTextColor(palette.muted());
        message.setMinHeight(dp(48));
        message.setTextSize(16);
        message.setPadding(dp(12), dp(4), dp(8), dp(4));
        message.setBackground(surface(palette.panel(), palette.border(), 9));
        message.setHint("Сообщение");
        message.setText(memory.draft);
        message.setImeOptions(
                android.view.inputmethod.EditorInfo.IME_ACTION_SEND
                        | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        compose.addView(message, new LayoutParams(0, -2, 1));
        send = button(compose, "Отправить", this::send);
        invite = button(compose, "Позвать", this::chooseInviteServer);
        invite.setContentDescription("Пригласить игроков на сервер");
        rules.setOnCheckedChangeListener((b, on) -> updateSend());
        message.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (memory.owner == owner) memory.draft = s.toString();
                        updateSend();
                    }

                    public void afterTextChanged(Editable s) {}
                });
        message.setOnEditorActionListener(
                (v, a, event) -> {
                    if (a == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                        send();
                        return true;
                    }
                    return false;
                });
        compose.setVisibility(GONE);
        rules.setVisibility(GONE);
        rulesLink.setVisibility(GONE);
    }

    static long currentOwner(Context ctx) {
        android.content.SharedPreferences entry =
                ctx.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        return entry.getBoolean("site", false) ? entry.getLong("identityId", 0) : 0;
    }

    private boolean active() {
        return isAttachedToWindow() && memory.owner == owner && currentOwner(host) == owner;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        schedule(1);
    }

    @Override
    protected void onDetachedFromWindow() {
        ui.removeCallbacks(refresh);
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) schedule(1);
        else ui.removeCallbacks(refresh);
    }

    private void schedule(long ms) {
        ui.removeCallbacks(refresh);
        if (active() && hasWindowFocus()) ui.postDelayed(refresh, Math.max(1, ms));
    }

    private String accessToken() {
        if (owner <= 0 || currentOwner(host) != owner) return null;
        try {
            JSONObject session = LauncherSession.access(host, owner);
            if (session != null) return session.getString("token");
        } catch (Exception unreadableSession) {
            // An Android key restore can leave the old chat credential as the only usable one.
        }
        try {
            return LauncherChatApi.legacyToken(vault.read(), owner, System.currentTimeMillis());
        } catch (Exception unreadableGrant) {
            return null;
        }
    }

    private void invalidateToken(String token) {
        if (token == null || currentOwner(host) != owner) return;
        try {
            if (LauncherSession.validToken(token)) {
                LauncherSession.invalidate(host, token);
            } else {
                JSONObject legacy = vault.read();
                if (legacy.optLong("owner") == owner && token.equals(legacy.optString("token"))) vault.clear();
            }
        } catch (Exception ignored) {
        }
    }

    private void refresh() {
        if (!active() || loading || !hasWindowFocus()) return;
        if (memory.writing) {
            schedule(400);
            return;
        }
        loading = true;
        NETWORK.execute(
                () -> {
                    JSONObject feed = null;
                    String token = null;
                    String note = "";
                    int retry = 0;
                    try {
                        token = accessToken();
                        if (currentOwner(host) != owner) throw new IllegalStateException();
                        feed = LauncherChatApi.feed(token);
                    } catch (LauncherChatApi.Error e) {
                        if (e.status == 401 && "invalid_token".equals(e.code)) {
                            invalidateToken(token);
                            token = null;
                        }
                        if (e.status == 401 || e.status == 403 || "chat_off".equals(e.code)) {
                            feed = new JSONObject();
                            try {
                                feed.put("items", new JSONArray());
                            } catch (org.json.JSONException ignored) {
                            }
                        }
                        if (note.isEmpty()) note = e.getMessage();
                        retry = e.waitSeconds;
                    } catch (Exception e) {
                        note = "Не удалось обновить чат. Проверь подключение.";
                        retry = 8;
                    }
                    final JSONObject result = feed;
                    final boolean authenticated = token != null;
                    final String noteText = note;
                    final int retryAfter = retry;
                    ui.post(
                            () -> {
                                loading = false;
                                if (!active()) return;
                                show(result, authenticated, noteText);
                                schedule(Math.max(interval, 1000L * retryAfter));
                            });
                });
    }

    private void show(JSONObject feed, boolean authenticated, String note) {
        connected = authenticated;
        JSONObject me = feed == null ? null : feed.optJSONObject("me");
        if (feed != null) {
            JSONArray fresh = feed.optJSONArray("items");
            if (fresh != null && !fresh.toString().equals(previous)) {
                boolean end =
                        items.length() == 0 || list.getLastVisiblePosition() >= items.length() - 2;
                items = fresh;
                previous = fresh.toString();
                adapter.notifyDataSetChanged();
                if (end && items.length() > 0) list.setSelection(items.length() - 1);
            }
            JSONObject cfg = feed.optJSONObject("settings");
            if (cfg != null) {
                interval = Math.max(3000, Math.min(60000, cfg.optInt("poll_interval", 5) * 1000));
                int max = Math.max(1, Math.min(4096, cfg.optInt("max_length", 1000)));
                maxMessageLength = max;
                message.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
                String path = cfg.optString("rules_url");
                rulesUrl =
                        path.matches("https://craftradar[.]ru/page[.]php[?]slug=(ugc-rules|rules)")
                                ? path
                                : "https://craftradar.ru/page.php?slug=rules";
            }
        }
        canPost = me != null && me.optBoolean("can_post");
        boolean needsRules = canPost && !me.optBoolean("rules_accepted", true);
        rules.setVisibility(needsRules ? VISIBLE : GONE);
        rulesLink.setVisibility(needsRules ? VISIBLE : GONE);
        compose.setVisibility(connected && canPost ? VISIBLE : GONE);
        if (note.isEmpty() && me != null && !canPost) {
            JSONObject block = me.optJSONObject("post_block"),
                    sanction = me.optJSONObject("sanction");
            note =
                    block != null
                            ? block.optString("message")
                            : sanction == null
                                    ? "Отправка недоступна."
                                    : "Отправка ограничена модератором."
                                            + (sanction.optString("reason").isEmpty()
                                                    ? ""
                                                    : " " + sanction.optString("reason"));
        }
        String controlsKey = connected ? "connected" : "login";
        if (!controlsKey.equals(controlState)) {
            controls.removeAllViews();
            controlState = controlsKey;
            if (!connected) button(controls, owner > 0 ? "Войти повторно" : "Войти через сайт",
                    () -> LauncherSession.signIn(host));
        }
        if (note.isEmpty()) {
            if (items.length() == 0) note = "Пока нет сообщений.";
            else if (!connected) note = "Для отправки нужен вход.";
        }
        if (System.currentTimeMillis() > blockedUntil) status.setText(note);
        status.setVisibility(status.length() > 0 ? VISIBLE : GONE);
        updateSend();
    }

    private void updateSend() {
        if (send == null) return;
        send.setEnabled(canSubmit() && !message.getText().toString().trim().isEmpty());
        if (invite != null)
            invite.setEnabled(canSubmit() && !checkingCatalog && maxMessageLength >= ServerInvite.message(1).length());
    }

    private boolean canSubmit() {
        return connected && canPost && !memory.writing && System.currentTimeMillis() >= blockedUntil
                && (rules.getVisibility() != VISIBLE || rules.isChecked());
    }

    private void send() {
        if (send.isEnabled())
            action(
                    "send",
                    0,
                    message.getText().toString().trim(),
                    rules.getVisibility() == VISIBLE && rules.isChecked());
    }

    private boolean canReport(JSONObject item) {
        return active() && item != null && connected && !memory.writing
                && !item.optBoolean("mine") && !item.optBoolean("my_report");
    }

    private void messageActions(JSONObject item, long id) {
        if (item == null || !active()) return;
        long serverId = ServerInvite.read(item.optString("text"));
        if (serverId == 0) {
            if (canReport(item)) report(item, id);
        } else {
            showInviteServer(serverId, item, id);
        }
    }

    private void report(JSONObject item, long id) {
        CrDialogs.builder(host).setTitle("Пожаловаться на сообщение?")
                .setMessage(item.optString("text"))
                .setPositiveButton("Пожаловаться", (dialog, which) -> action("report", id, "", false))
                .setNegativeButton("Отмена", null).show();
    }

    private void chooseInviteServer() {
        if (!active() || !canSubmit() || checkingCatalog) return;
        checkingCatalog = true;
        updateSend();
        int maxLength = maxMessageLength;
        NETWORK.execute(() -> {
            List<Long> ids = new ArrayList<>();
            List<String> names = new ArrayList<>();
            boolean loaded;
            try {
                JSONArray rows = Discovery.load().optJSONArray("game_list");
                for (int i = 0; rows != null && i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    ProfileServer server = ProfileServer.fromCatalog(row);
                    if (server == null) continue;
                    long id = row.optLong("id");
                    if (ServerInvite.validId(id) && !ids.contains(id)
                            && ServerInvite.message(id).length() <= maxLength) {
                        ids.add(id);
                        names.add(server.name);
                    }
                }
                loaded = true;
            } catch (Exception unavailable) {
                loaded = false;
            }
            boolean catalogAvailable = loaded;
            ui.post(() -> {
                checkingCatalog = false;
                if (!active()) return;
                updateSend();
                if (!catalogAvailable) {
                    inviteRetry(this::chooseInviteServer);
                } else if (ids.isEmpty()) {
                    inviteNotice("В подборке сейчас нет подходящих серверов.");
                } else if (canSubmit()) {
                    CrDialogs.builder(host).setTitle("Куда позвать игроков?")
                            .setItems(names.toArray(new String[0]), (dialog, which) -> confirmInvite(ids.get(which)))
                            .setNegativeButton("Отмена", null).show();
                }
            });
        });
    }

    private void confirmInvite(long serverId) {
        withPublishedServer(serverId, row -> {
            ProfileServer server = ProfileServer.fromCatalog(row);
            if (server == null || !canSubmit()) return;
            CrDialogs.builder(host).setTitle("Отправить приглашение?")
                    .setMessage(server.name + "\nПриглашение увидят участники общего чата.")
                    .setPositiveButton("Отправить в общий чат", (dialog, which) -> {
                        String text = ServerInvite.message(serverId);
                        if (canSubmit() && text.length() <= maxMessageLength)
                            action("invite", serverId, text, rules.getVisibility() == VISIBLE && rules.isChecked());
                    }).setNegativeButton("Отмена", null).show();
        });
    }

    private void showInviteServer(long serverId, JSONObject item, long messageId) {
        if (!ServerInvite.validId(serverId)) return;
        withPublishedServer(serverId, row -> {
            ProfileServer server = ProfileServer.fromCatalog(row);
            if (server == null) return;
            String version = row.optString("version", "").trim();
            String detail = version.isEmpty() ? server.address : server.address + "\n" + version;
            CrDialogs card = CrDialogs.builder(host);
            card.setTitle(server.name).setMessage(detail)
                    .setPositiveButton("Подключиться", (dialog, which) -> {
                        if (!active()) return;
                        invitation.edit().putLong("id", serverId).apply();
                        resumeInvite.setVisibility(VISIBLE);
                        playServer.accept(row);
                    }).setNegativeButton("Назад", null);
            if (canReport(item)) {
                card.setNeutralButton("Пожаловаться", (dialog, which) -> {
                    if (canReport(item)) report(item, messageId);
                });
            } else if (item == null) {
                card.setNeutralButton("Забыть", (dialog, which) -> forgetInvite(serverId));
            }
            card.show();
        });
    }

    private void forgetInvite(long serverId) {
        if (invitation.getLong("id", 0) == serverId) {
            invitation.edit().remove("id").apply();
            resumeInvite.setVisibility(GONE);
        }
    }

    private void withPublishedServer(long id, Consumer<JSONObject> open) {
        if (!active() || checkingCatalog) return;
        checkingCatalog = true;
        updateSend();
        NETWORK.execute(() -> {
            JSONObject result;
            boolean unavailable;
            try {
                result = Discovery.loadServer(id);
                unavailable = false;
            } catch (Exception failure) {
                result = null;
                unavailable = true;
            }
            JSONObject card = result;
            boolean retry = unavailable;
            ui.post(() -> {
                checkingCatalog = false;
                if (!active()) return;
                updateSend();
                if (card != null) open.accept(card);
                else if (retry) inviteRetry(() -> withPublishedServer(id, open));
                else {
                    forgetInvite(id);
                    inviteNotice("Сервер больше недоступен в каталоге CraftRadar.");
                }
            });
        });
    }

    private void inviteNotice(String note) {
        CrDialogs.builder(host).setTitle("Приглашение на сервер")
                .setMessage(note).setPositiveButton("Понятно", null).show();
    }

    private void inviteRetry(Runnable again) {
        CrDialogs.builder(host).setTitle("Приглашение на сервер")
                .setMessage("Не удалось загрузить каталог. Проверь подключение к интернету.")
                .setNegativeButton("Назад", null)
                .setPositiveButton("Повторить", (dialog, which) -> again.run()).show();
    }

    private void action(String kind, long id, String text, boolean consent) {
        if (!active() || owner <= 0 || memory.writing) return;
        memory.writing = true;
        updateSend();
        ui.removeCallbacks(refresh);
        NETWORK.execute(
                () -> {
                    String note = "", token = null;
                    boolean sent = false;
                    int wait = 0;
                    try {
                        if (currentOwner(host) != owner) throw new IllegalStateException();
                        token = accessToken();
                        if (token == null) {
                            note = "Для отправки войди через сайт.";
                        } else {
                            if (kind.equals("report")) {
                                LauncherChatApi.report(id, token);
                                note = "Жалоба отправлена модератору.";
                            } else if (kind.equals("invite") && Discovery.loadServer(id) == null) {
                                note = "Сервер больше недоступен в каталоге CraftRadar.";
                            } else {
                                if (currentOwner(host) != owner) throw new IllegalStateException();
                                JSONObject outcome = LauncherChatApi.send(text, consent, token);
                                sent = kind.equals("send");
                                note = outcome.optString("notice", "");
                                if (note.isEmpty() && kind.equals("invite")) note = "Приглашение отправлено.";
                            }
                        }
                    } catch (LauncherChatApi.Error e) {
                        note = e.getMessage();
                        wait = e.waitSeconds;
                        if (e.status == 401 && "invalid_token".equals(e.code)) invalidateToken(token);
                    } catch (Exception e) {
                        note =
                                kind.equals("send") || kind.equals("invite")
                                        ? "Нет подтверждения отправки. Проверь ленту перед"
                                                + " повтором."
                                        : "Не удалось выполнить действие. Проверь соединение.";
                    }
                    final String result = note;
                    final boolean clear = sent;
                    final int timeout = wait;
                    ui.post(
                            () -> {
                                if (memory.owner != owner) return;
                                memory.writing = false;
                                if (clear && memory.draft.trim().equals(text)) memory.draft = "";
                                if (!active()) return;
                                if (clear && message.getText().toString().trim().equals(text))
                                    message.setText("");
                                if (!result.isEmpty()) {
                                    status.setText(result);
                                    status.setVisibility(VISIBLE);
                                    blockedUntil =
                                            System.currentTimeMillis()
                                                    + Math.max(3, timeout) * 1000L;
                                }
                                updateSend();
                                schedule(1);
                            });
                });
    }

    private void browser(String url) {
        if (!url.matches(
                "https://craftradar[.]ru/page[.]php[?]slug=(ugc-rules|rules)"))
            return;
        try {
            host.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (android.content.ActivityNotFoundException e) {
            status.setVisibility(VISIBLE);
            status.setText("Браузер недоступен. Открой " + url);
        }
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private TextView text(LinearLayout parent, String value, int size) {
        TextView v = new TextView(host);
        v.setTextColor(palette.text());
        v.setTextSize(size);
        v.setText(value);
        parent.addView(v);
        return v;
    }

    private GradientDrawable surface(int fill, int edge, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), edge);
        return shape;
    }

    private final class MessageRow extends LinearLayout {
        final LinearLayout bubble;
        final TextView byline, quote, body, openInvite;
        final GradientDrawable incoming, outgoing;

        MessageRow() {
            super(LauncherChatPanel.this.host);
            setPadding(dp(4), dp(3), dp(4), dp(3));
            setMinimumHeight(dp(48));
            bubble = new LinearLayout(host);
            bubble.setOrientation(VERTICAL);
            bubble.setPadding(dp(11), dp(5), dp(11), dp(6));
            addView(bubble, new LayoutParams(-2, -2));
            incoming = surface(palette.panel(), palette.border(), 9);
            outgoing = surface(palette.control(), LauncherAppearance.accent(host), 9);
            byline = text(bubble, "", 13);
            byline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            byline.setTextColor(palette.muted());
            quote = text(bubble, "", 13);
            quote.setTextColor(palette.muted());
            body = text(bubble, "", 16);
            openInvite = text(bubble, "Открыть карточку сервера", 14);
            openInvite.setTypeface(Typeface.DEFAULT_BOLD);
        }

        void bind(JSONObject item, String name, String time) {
            boolean mine = item.optBoolean("mine");
            setGravity((mine ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
            bubble.setBackground(mine ? outgoing : incoming);
            String author = mine ? (name.isEmpty() ? "Вы" : name + " (вы)") : name;
            byline.setText(time.isEmpty() ? author : author + "  ·  " + time);
            JSONObject reply = item.optJSONObject("reply_to");
            quote.setVisibility(reply == null ? GONE : VISIBLE);
            if (reply != null) quote.setText("В ответ " + reply.optString("author"));
            String value = item.optString("text");
            body.setText(value);
            openInvite.setVisibility(ServerInvite.read(value) > 0 ? VISIBLE : GONE);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int margin = Math.min(dp(48), MeasureSpec.getSize(widthSpec) / 8);
            int textWidth = Math.max(1, Math.min(dp(520), MeasureSpec.getSize(widthSpec) - margin - dp(30)));
            if (body.getMaxWidth() != textWidth) {
                for (TextView line : new TextView[]{byline, quote, body, openInvite}) line.setMaxWidth(textWidth);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private Button button(LinearLayout parent, String name, Runnable action) {
        Button b = new Button(host);
        b.setText(name);
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMinHeight(dp(48));
        b.setMinWidth(dp(48));
        b.setMinimumWidth(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(10), dp(3), dp(10), dp(3));
        b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        boolean primary = parent == compose && "Отправить".equals(name);
        ButtonArt.apply(b, primary);
        b.setOnClickListener(v -> action.run());
        LayoutParams size = new LayoutParams(-2, -2);
        size.setMarginStart(dp(5));
        parent.addView(b, size);
        return b;
    }
}

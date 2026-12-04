package ru.craftradar.mobile;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AccountActivity extends Activity {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable refresh = () -> submit(Action.CHECK);
    private enum Action { CHECK, LOGIN, CANCEL, LOGOUT, RESET }
    private AccountVault vault;
    private LinearLayout panel;
    private boolean foreground;
    private boolean onboarding;
    private boolean autoLogin;
    private android.content.SharedPreferences entry() {
        return getSharedPreferences("launcher-entry", MODE_PRIVATE);
    }
    private int viewGeneration;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        vault = AccountVault.mobile(getApplicationContext());
        onboarding = getIntent().getBooleanExtra("onboarding", false);
        autoLogin = onboarding && (saved == null || saved.getBoolean("autoLogin", true));
        ScrollView scroll = new ScrollView(this);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        panel.setPadding(pad,pad,pad,pad);
        scroll.addView(panel);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        label("Аккаунт CraftRadar", 24);
        label("Проверяем вход…", 16);
        setContentView(new LauncherBackdrop(this, null).behind(scroll));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("autoLogin", autoLogin);
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        refresh.run();
    }

    @Override protected void onPause() {
        foreground = false;
        viewGeneration++;
        timer.removeCallbacks(refresh);
        super.onPause();
    }

    private void submit(Action action) {
        if (!foreground) return;
        int generation = ++viewGeneration;
        timer.removeCallbacks(refresh);
        if (action != Action.CHECK) {
            panel.removeAllViews();
            label("Подождите…", 16);
        }
        WORKER.execute(() -> {
            try {
                if (action == Action.RESET || action == Action.LOGOUT) {
                    if (action == Action.RESET) vault.clear();
                    AccountVault.chat(this).clear();
                    AccountVault.shop(this).clear();
                    AccountVault legacy = new AccountVault(this);
                    try {
                        String old = legacy.read().optString("token");
                        if (old.matches("cr_lt_[0-9a-f]{40}")) DeviceAccount.post("revoke", new JSONObject(), old);
                    } catch (Exception unavailable) {
                        // This credential was issued by the previous standalone launcher.
                    } finally {
                        legacy.clear();
                    }
                    entry().edit().remove("site").remove("identityId").remove("identityName")
                            .remove("identityGameNick").remove("identityPending").commit();
                }
                JSONObject state = vault.read();
                if (action == Action.CHECK && state.optBoolean("activate"))
                    LauncherSession.activate(this, vault, state);
                long now = System.currentTimeMillis();
                String note = "";
                boolean open = false;
                if (state.has("token") && state.optLong("expires") <= now) {
                    LauncherSession.invalidate(this, state.getString("token"));
                    state = new JSONObject();
                }
                if (state.has("device") && state.optLong("expires") <= now) {
                    note = "Срок подтверждения истёк. Войдите ещё раз.";
                    vault.clear();
                    state = new JSONObject();
                }
                if ((action == Action.CANCEL || action == Action.LOGOUT) && state.has("device")) {
                    vault.clear();
                    state = new JSONObject();
                } else if (action == Action.LOGOUT && state.has("token")) {
                    String token = state.getString("token");
                    vault.clear();
                    state = new JSONObject();
                    note = "Вы вышли из аккаунта на этом устройстве.";
                    try {
                        LauncherSession.request("revoke", new JSONObject(), token);
                    } catch (java.io.IOException | org.json.JSONException error) {
                        if (!(error instanceof DeviceAccount.Failure) || !"invalid_token".equals(((DeviceAccount.Failure)error).code))
                            note = "На телефоне выполнен выход. Отзыв доступа на сайте не подтверждён. Устройство можно отключить в кабинете CraftRadar.";
                    }
                } else if (action == Action.CHECK && state.has("token")) {
                    try {
                        JSONObject me = LauncherSession.request("me", null, state.getString("token")).getJSONObject("user");
                        long id = me.getLong("id");
                        String name = me.getString("username");
                        if (id != state.getLong("owner")) throw new java.io.IOException("Профиль изменился.");
                        String nick = LauncherSession.gameNick(me);
                        if (!name.equals(state.optString("name")) || !nick.equals(state.optString("gameNick")))
                            LauncherSession.store(this, state.put("name", name).put("gameNick", nick));
                    } catch (DeviceAccount.Failure error) {
                        if (!"invalid_token".equals(error.code)) throw error;
                        vault.clear();
                        state = new JSONObject();
                        note = "Сайт завершил этот сеанс. Войдите снова.";
                    }
                } else if (action == Action.LOGIN && !state.has("token") && !state.has("device")) {
                    JSONObject response = LauncherSession.request("code", new JSONObject(), null);
                    state = LauncherSession.pending(response, System.currentTimeMillis(), LauncherChatPanel.currentOwner(this));
                    state.put("returnSection", getIntent().getStringExtra("returnSection"));
                    vault.save(state);
                    open = true;
                } else if (action == Action.CHECK && state.has("device")) {
                    LauncherSession.CheckedGrant result = checkGrant(this, vault, state);
                    state = result.state;
                    note = result.note;
                }
                show(generation, state, note, open);
            } catch (Exception failure) {
                try {
                    show(generation, vault.read(), "Не удалось выполнить запрос. Проверьте соединение и повторите.", false);
                } catch (Exception unavailable) {
                    runOnUiThread(() -> {
                        if (!foreground || viewGeneration != generation) return;
                        panel.removeAllViews();
                        label("Не удалось открыть сохранённые данные входа.", 18);
                        button("Сбросить вход на телефоне", v -> CrDialogs.builder(this)
                                .setTitle("Сбросить вход на телефоне?")
                                .setMessage("Данные входа будут удалены с этого телефона. Доступ устройства можно отозвать в кабинете CraftRadar.")
                                .setNegativeButton("Отмена", null).setPositiveButton("Сбросить", (d,w) -> submit(Action.RESET)).show());
                    });
                }
            }
        });
    }

    private static LauncherSession.CheckedGrant checkGrant(android.content.Context context, AccountVault vault,
                                                           JSONObject state) throws Exception {
        LauncherSession.CheckedGrant result = LauncherSession.checkPending(state, System.currentTimeMillis(), vault,
                LauncherSession::request, () -> LauncherChatPanel.currentOwner(context));
        LauncherSession.activate(context, vault, result.state);
        return result;
    }

    /** Poll an interrupted website confirmation only while the launcher is in the foreground. */
    static final class PendingReturn {
        private final android.content.Context context;
        private final Handler timer = new Handler(Looper.getMainLooper());
        private final java.util.function.Consumer<String> recovered;
        private final Runnable tick = this::check;
        private int generation;
        private long revision;

        PendingReturn(Activity host, java.util.function.Consumer<String> recovered) {
            context = host.getApplicationContext();
            this.recovered = recovered;
        }

        void start() {
            stop();
            revision = entry().getLong("mobileGrantRevision", 0);
            check();
        }

        void stop() {
            generation++;
            timer.removeCallbacks(tick);
        }

        private android.content.SharedPreferences entry() {
            return context.getSharedPreferences("launcher-entry", MODE_PRIVATE);
        }

        private void check() {
            int current = generation;
            WORKER.execute(() -> {
                AccountVault vault = AccountVault.mobile(context);
                JSONObject state = new JSONObject();
                try {
                    state = vault.read();
                    state = checkGrant(context, vault, state).state;
                } catch (Exception unavailable) {
                    // A request may have failed after reserving the next poll. Retain the saved code.
                    try { state = vault.read(); } catch (Exception unreadable) { state = new JSONObject(); }
                }
                long next = state.has("device") ? Math.min(state.optLong("next"), state.optLong("expires")) : 0;
                timer.post(() -> {
                    if (generation != current) return;
                    if (entry().getLong("mobileGrantRevision", 0) != revision) {
                        recovered.accept(entry().getString("mobileGrantSection", ""));
                    } else if (next > 0) {
                        timer.postDelayed(tick, Math.max(1000L, next - System.currentTimeMillis()));
                    }
                });
            });
        }
    }

    private void show(int generation, JSONObject state, String note, boolean open) {
        runOnUiThread(() -> {
            if (!foreground || generation != viewGeneration) return;
            panel.removeAllViews();
            label("Аккаунт CraftRadar", 24);
            if (!note.isEmpty()) label(note, 16);
            if (state.has("token") && state.optLong("expires") > System.currentTimeMillis()) {
                entry().edit().putBoolean("site", true).putLong("identityId", state.optLong("owner"))
                        .putString("identityName", state.optString("name"))
                        .putString("identityGameNick", state.optString("gameNick")).remove("identityPending").apply();
                if (onboarding) {
                    finish();
                    return;
                }
                label((note.isEmpty() ? "Вы вошли как " : "На телефоне сохранён аккаунт ") + state.optString("name"), 18);
                if (!note.isEmpty()) button("Проверить вход", v -> submit(Action.CHECK));
                button("Выйти на этом устройстве", v -> submit(Action.LOGOUT));
            } else if (state.has("device")) {
                autoLogin = false;
                String code = state.optString("code");
                label("Подтвердите устройство на craftradar.ru и вернитесь в лаунчер. Код " + code, 16);
                button("Открыть сайт CraftRadar", v -> browser(code));
                button("Отменить вход", v -> submit(Action.CANCEL));
                long now = System.currentTimeMillis();
                timer.postDelayed(refresh, Math.max(1000, Math.min(state.optLong("next"), state.optLong("expires")) - now));
                if (open) browser(code);
            } else {
                boolean returning = LauncherChatPanel.currentOwner(this) > 0;
                if (returning) label(entry().getString("identityName", "Аккаунт CraftRadar"), 18);
                label(returning ? "Один раз подтвердите на сайте общий вход для чата и магазина."
                        : "Войдите на сайте один раз для профиля, общего чата и магазина.", 16);
                if (autoLogin && note.isEmpty()) {
                    autoLogin = false;
                    submit(Action.LOGIN);
                    return;
                }
                button(returning ? "Продолжить через CraftRadar" : "Войти через сайт", v -> submit(Action.LOGIN));
                if (returning) button("Выйти на этом устройстве", v -> submit(Action.LOGOUT));
            }
            button("К сборкам", v -> finish());
        });
    }

    private void browser(String code) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(DeviceAccount.DASHBOARD + code)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException unavailable) {
            label("Откройте craftradar.ru/dashboard/launcher.php в браузере и введите код.", 16);
        }
    }

    private void label(String text, int sp) {
        TextView view = new TextView(this);
        view.setTextSize(sp);
        view.setText(text);
        LauncherAppearance.Palette palette = LauncherAppearance.palette(this);
        view.setBackgroundColor((palette.panel() & 0x00ffffff) | 0xe0000000);
        view.setTextColor(sp >= 20 ? palette.text() : palette.muted());
        view.setTypeface(Typeface.create(sp >= 20 ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setPadding(dp(8), dp(9), dp(8), dp(7));
        panel.addView(view);
    }
    private void button(String text, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinHeight(dp(52));
        ButtonArt.apply(button, false);
        button.setPadding(dp(16), dp(10), dp(16), dp(10));
        button.setOnClickListener(action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        panel.addView(button, lp);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

package ru.craftradar.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

/** One server-approved mobile session, shared by the chat and shop of this player. */
final class LauncherSession {
    private static final String API = "https://craftradar.ru/api/v1.php?route=launcher/mobile/";
    private static final int MAX_TTL = 7 * 24 * 60 * 60;

    static boolean validToken(String token) {
        return token != null && token.matches("crmobile_[0-9a-f]{40}");
    }

    static void signIn(Activity activity) {
        Intent intent = new Intent(activity, AccountActivity.class).putExtra("onboarding", true);
        if (activity instanceof MainActivity)
            intent.putExtra("returnSection", ((MainActivity) activity).signInSection());
        activity.startActivity(intent);
    }

    static synchronized JSONObject access(Context context, long owner) throws Exception {
        if (owner <= 0 || LauncherChatPanel.currentOwner(context) != owner) return null;
        JSONObject state = AccountVault.mobile(context).read();
        return state.optLong("owner") == owner && validToken(state.optString("token"))
                && state.optLong("expires") > System.currentTimeMillis() ? state : null;
    }

    static synchronized void invalidate(Context context, String rejected) throws Exception {
        AccountVault vault = AccountVault.mobile(context);
        if (validToken(rejected) && rejected.equals(vault.read().optString("token"))) vault.clear();
    }

    static JSONObject request(String route, JSONObject body, String bearer) throws IOException, JSONException {
        if (bearer != null && !validToken(bearer)) throw new IOException("Недействительный сеанс.");
        HttpURLConnection conn = (HttpURLConnection) new URL(API + route).openConnection();
        return DeviceAccount.request(conn, body, bearer);
    }

    static JSONObject pending(JSONObject response, long now, long owner) throws IOException, JSONException {
        int ttl = response.getInt("expires_in"), interval = response.getInt("interval");
        if (ttl < 1 || ttl > 900 || interval < 1 || interval > ttl)
            throw new IOException("Недействительный срок кода.");
        return DeviceAccount.pending(response, now).put("expectedOwner", owner);
    }

    static JSONObject session(JSONObject response, long now) throws IOException, JSONException {
        String token = response.getString("access_token");
        int ttl = response.getInt("expires_in");
        if (!validToken(token) || !"Bearer".equals(response.getString("token_type")) || ttl < 1 || ttl > MAX_TTL)
            throw new IOException("Недействительный ответ входа.");
        JSONObject user = response.getJSONObject("user");
        long owner = user.getLong("id");
        String name = user.getString("username");
        if (owner <= 0 || !(user.get("username") instanceof String) || name.trim().isEmpty()
                || name.length() > 128 || name.matches("(?s).*\\p{Cntrl}.*")) throw new IOException("Недействительный профиль.");
        return new JSONObject().put("owner", owner).put("name", name).put("gameNick", gameNick(user))
                .put("token", token).put("expires", now + ttl * 1000L);
    }

    static String gameNick(JSONObject user) {
        String nick = user.optString("game_nick", "");
        return !user.isNull("game_nick") && nick.matches("[A-Za-z0-9_]{3,16}") ? nick : "";
    }

    static synchronized void store(Context context, JSONObject value) throws Exception {
        AccountVault.mobile(context).save(value);
    }

    interface GrantStore {
        void save(JSONObject state) throws Exception;
        void clear() throws Exception;
    }

    interface GrantRequest {
        JSONObject call(String route, JSONObject body, String bearer) throws Exception;
    }

    static final class CheckedGrant {
        final JSONObject state;
        final String note;
        CheckedGrant(JSONObject state, String note) { this.state = state; this.note = note; }
    }

    /** Continue only a saved device code. This path can never start a fresh sign-in. */
    static CheckedGrant checkPending(JSONObject state, long now, GrantStore vault,
                                     GrantRequest request, java.util.function.LongSupplier currentOwner) throws Exception {
        if (!state.has("device")) return new CheckedGrant(state, "");
        if (state.getLong("expires") <= now) {
            vault.clear();
            return new CheckedGrant(new JSONObject(), "Срок подтверждения истёк.");
        }
        if (state.getLong("next") > now) return new CheckedGrant(state, "");
        long interval = state.getLong("interval");
        state.put("next", now + interval * 1000L);
        vault.save(state);
        JSONObject response;
        try {
            response = request.call("claim", new JSONObject().put("device_code", state.getString("device")), null);
        } catch (DeviceAccount.Failure failure) {
            switch (failure.code) {
                case "expired_token":
                case "access_denied":
                    vault.clear();
                    return new CheckedGrant(new JSONObject(),
                            "access_denied".equals(failure.code) ? "Вход отклонён на сайте." : "Срок подтверждения истёк.");
                case "slow_down":
                case "rate_limited":
                    interval = Math.max(interval + 5, failure.retry);
                    state.put("interval", interval).put("next", System.currentTimeMillis() + 1000L * interval);
                    vault.save(state);
                    break;
                case "authorization_pending": break;
                default: throw failure;
            }
            return new CheckedGrant(state, "");
        }
        JSONObject granted = session(response, System.currentTimeMillis());
        long expected = state.optLong("expectedOwner");
        if (expected != currentOwner.getAsLong() || expected > 0 && expected != granted.getLong("owner")) {
            vault.clear();
            request.call("revoke", new JSONObject(), granted.getString("token"));
            return new CheckedGrant(new JSONObject(), "Для входа в другой аккаунт сначала выйдите из текущего профиля.");
        }
        // The encrypted marker survives termination between the vault and identity preference commits.
        granted.put("activate", true).put("expectedOwner", expected).put("returnSection", state.optString("returnSection"));
        vault.save(granted);
        return new CheckedGrant(granted, "");
    }

    static void activate(Context context, AccountVault vault, JSONObject state) throws Exception {
        if (!state.optBoolean("activate")) return;
        long owner = state.getLong("owner"), current = LauncherChatPanel.currentOwner(context);
        if (state.getLong("expires") <= System.currentTimeMillis() ||
                current != state.getLong("expectedOwner") && current != owner) {
            vault.clear();
            throw new IOException("Сеанс входа изменился.");
        }
        android.content.SharedPreferences entry = context.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        if (!entry.edit().putBoolean("site", true).putLong("identityId", owner)
                .putString("identityName", state.getString("name")).putString("identityGameNick", state.optString("gameNick"))
                .putLong("mobileGrantRevision", entry.getLong("mobileGrantRevision", 0) + 1)
                .putString("mobileGrantSection", state.optString("returnSection"))
                .remove("identityPending").commit()) throw new IOException("Не удалось сохранить вход.");
        state.remove("activate");
        state.remove("expectedOwner");
        state.remove("returnSection");
        vault.save(state);
    }

    private LauncherSession() {}
}

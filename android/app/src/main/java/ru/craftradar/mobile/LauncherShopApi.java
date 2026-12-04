package ru.craftradar.mobile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Shop-only calls to CraftRadar. The browser never receives an Android bearer token. */
final class LauncherShopApi {
    private static final String API = "https://craftradar.ru/api/v1.php?route=launcher/shop";
    private static final String VERIFY = "https://craftradar.ru/dashboard/launcher.php?code=";
    private static final String CHECKOUT = "https://craftradar.ru/launcher_shop.php?checkout=";
    private static final int MAX_RESPONSE = 4 * 1024 * 1024;

    static final class Error extends IOException {
        final int status;
        final String code;
        String rejectedSession;

        Error(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    private LauncherShopApi() {}

    static JSONObject catalog() throws IOException, JSONException {
        return call("", null, null);
    }

    static JSONObject account(String token, long owner) throws IOException, JSONException {
        JSONObject account = call("/me", null, token);
        checkOwner(account, owner);
        return account;
    }

    static JSONObject rewards(String token) throws IOException, JSONException {
        return call("/rewards", null, token);
    }

    static JSONObject expedition(String token) throws IOException, JSONException {
        return call("/expedition", null, token);
    }

    static JSONObject changeExpedition(String token, boolean claim, long duration, long crystals) throws IOException, JSONException {
        JSONObject body = new JSONObject();
        if (!claim) body.put("duration_seconds", duration).put("crystals", crystals);
        return call(claim ? "/expedition/claim" : "/expedition/start", body, token);
    }

    static JSONObject claimReward(String token, String key) throws IOException, JSONException {
        return call("/rewards", new JSONObject().put("key", key), token);
    }

    static JSONObject start(long owner) throws IOException, JSONException {
        JSONObject data = call("/code", new JSONObject().put("expected_user_id", owner), null);
        return deviceGrant(data, System.currentTimeMillis());
    }

    static JSONObject deviceGrant(JSONObject data, long now) throws IOException, JSONException {
        String code = data.getString("user_code");
        String device = data.getString("device_code");
        int ttl = data.getInt("expires_in");
        int interval = data.getInt("interval");
        if (!device.matches("[a-zA-Z0-9_-]{43}") || ttl < 1 || ttl > 900
                || interval < 1 || interval > ttl
                || !verificationUrl(code).equals(data.getString("verification_url_complete"))) {
            throw new IOException("Сайт вернул некорректный код магазина.");
        }
        return new JSONObject().put("code", code).put("device", device)
                .put("expires", now + ttl * 1000L).put("next", now + interval * 1000L)
                .put("interval", interval);
    }

    static JSONObject claim(String device, long owner) throws IOException, JSONException {
        JSONObject data = call("/claim", new JSONObject().put("device_code", device), null);
        return session(data, owner, System.currentTimeMillis());
    }

    static JSONObject session(JSONObject data, long owner, long now) throws IOException, JSONException {
        checkOwner(data, owner);
        int ttl = data.getInt("expires_in");
        String token = data.getString("access_token");
        if (!"Bearer".equals(data.getString("token_type")) || ttl <= 0 || ttl > 604800
                || !validToken(token)) {
            throw new IOException("Сайт вернул некорректное разрешение магазина.");
        }
        return new JSONObject().put("token", token).put("expires", now + ttl * 1000L);
    }

    static JSONObject quote(String token, long offerId) throws IOException, JSONException {
        JSONObject quote = call("/quote", new JSONObject().put("offer_id", offerId), token);
        validateQuote(quote, offerId, System.currentTimeMillis() / 1000);
        return quote;
    }

    static void validateQuote(JSONObject quote, long offerId, long nowSeconds) throws IOException, JSONException {
        String operation = operation(quote.getString("operation_id"));
        JSONObject offer = quote.getJSONObject("offer");
        long rubles = offer.getLong("price_rub");
        long crystals = offer.getLong("price_crystals");
        long expires = quote.getLong("expires_at");
        if (offer.getLong("id") != offerId || expires < nowSeconds - 60 || expires > nowSeconds + 900
                || rubles < 0 || crystals < 0 || (rubles == 0) == (crystals == 0)
                || !quote.getString("quote").matches("[a-f0-9]{64}")) {
            throw new IOException("Сайт вернул некорректное подтверждение заказа.");
        }
        if (rubles > 0) {
            if (!checkoutUrl(operation).equals(quote.getString("checkout_url"))) {
                throw new IOException("Адрес подтверждения заказа не совпадает с сайтом CraftRadar.");
            }
        } else if (!quote.isNull("checkout_url")) {
            throw new IOException("Сайт вернул неверный способ подтверждения заказа.");
        }
    }

    static JSONObject purchase(String token, String key) throws IOException, JSONException {
        return statusResponse(call("/purchase", new JSONObject().put("operation_id", operation(key)), token));
    }

    static JSONObject status(String token, String key) throws IOException, JSONException {
        return statusResponse(call("/order/" + operation(key), null, token));
    }

    private static JSONObject statusResponse(JSONObject data) throws IOException, JSONException {
        switch (data.getString("state")) {
            case "pending":
            case "expired":
                if (!data.isNull("order")) break;
                return data;
            case "paid":
                if (data.getJSONObject("order").getLong("id") > 0) return data;
                break;
            default:
                break;
        }
        throw new IOException("Сайт вернул неизвестное состояние заказа.");
    }

    static String checkoutUrl(String key) throws IOException {
        return CHECKOUT + operation(key);
    }

    static String verificationUrl(String code) throws IOException {
        if (!code.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}")) {
            throw new IOException("Недействительный код магазина.");
        }
        return VERIFY + code;
    }

    static boolean pendingConsent(Error error) {
        return error.code.equals("authorization_pending") || error.code.equals("slow_down") || error.status == 429;
    }

    private static void checkOwner(JSONObject data, long owner) throws IOException, JSONException {
        if (owner <= 0 || data.getJSONObject("user").getLong("id") != owner) {
            throw new Error(403, "different_user", "Подтверждён другой аккаунт. Выбери в браузере аккаунт CraftRadar, открытый в приложении.");
        }
    }

    private static boolean validToken(String token) {
        return token.matches("crshop_[a-f0-9]{40}");
    }

    private static String operation(String key) throws IOException {
        if (!key.matches("[a-f0-9]{32}")) {
            throw new IOException("Недействительный номер заказа.");
        }
        return key;
    }

    private static JSONObject call(String suffix, JSONObject body, String token) throws IOException, JSONException {
        HttpURLConnection conn = (HttpURLConnection) new URL(API + suffix).openConnection();
        return request(conn, body, token);
    }

    static JSONObject request(HttpURLConnection conn, JSONObject body, String token) throws IOException, JSONException {
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Accept", "application/json");
            if (token != null) {
                if (!validToken(token) && !LauncherSession.validToken(token))
                    throw new IOException("Недействительное разрешение магазина.");
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = conn.getResponseCode();
            if (status != 200) {
                JSONObject payload = new JSONObject();
                if (status < 300 || status >= 400) {
                    try {
                        payload = read(conn.getErrorStream());
                    } catch (JSONException ignored) {
                        // Proxy and hosting errors may have non-JSON bodies.
                    }
                }
                JSONObject info = payload.optJSONObject("error");
                String code = info == null ? "" : info.optString("code");
                String message = info == null ? "" : info.optString("message");
                // The API router and individual shop endpoints both use not_found.
                if (status == 404 && "not_found".equals(code) && message.startsWith("Нет такого маршрута.")) {
                    throw new Error(status, "route_unavailable", "Этот раздел временно недоступен. Попробуй позже.");
                }
                Error error = new Error(status, code, message.isEmpty() ? "Магазин сейчас недоступен." : message);
                if (status == 401 && "invalid_token".equals(code) && token != null && LauncherSession.validToken(token))
                    error.rejectedSession = token;
                throw error;
            }
            return read(conn.getInputStream()).getJSONObject("data");
        } finally {
            conn.disconnect();
        }
    }

    private static JSONObject read(InputStream stream) throws IOException, JSONException {
        if (stream == null) return new JSONObject();
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > MAX_RESPONSE) throw new IOException("Ответ магазина слишком большой.");
                output.write(buffer, 0, count);
            }
            return new JSONObject(output.toString("UTF-8"));
        }
    }
}

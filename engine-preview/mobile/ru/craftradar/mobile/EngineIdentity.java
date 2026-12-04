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

/** The engine may receive a display identity; it has no CraftRadar account API bearer. */
final class EngineIdentity {
    static final String DASHBOARD = "https://craftradar.ru/dashboard/launcher.php";
    private static final String ENDPOINT = "https://craftradar.ru/api/v1.php?route=launcher/identity/";

    static JSONObject start() throws IOException, JSONException {
        return pending(post("code", new JSONObject().put("include_game_nick", true)), System.currentTimeMillis());
    }

    static JSONObject pending(JSONObject data, long now) throws IOException, JSONException {
        String code = data.getString("user_code");
        String device = data.getString("device_code");
        int ttl = data.getInt("expires_in");
        int interval = data.getInt("interval");
        if (!code.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}") || !device.matches("[a-zA-Z0-9_-]{43}")
                || !DASHBOARD.equals(data.getString("verification_url"))
                || !(DASHBOARD + "?code=" + code).equals(data.getString("verification_url_complete"))
                || ttl < 1 || ttl > 900 || interval < 1 || interval > ttl) throw new IOException("Недействительный код входа.");
        return new JSONObject().put("code", code).put("device", device)
                .put("expires", now + ttl * 1000L).put("delay", interval)
                .put("next", now + interval * 1000L);
    }

    static JSONObject claim(String device) throws IOException, JSONException {
        return identity(post("claim", new JSONObject().put("device_code", device)));
    }

    static JSONObject identity(JSONObject data) throws IOException, JSONException {
        JSONObject user = data.getJSONObject("user");
        long id = user.getLong("id");
        String name = user.getString("username");
        if (data.length() != 1 || user.length() != (user.has("game_nick") ? 3 : 2) || id <= 0 || !(user.get("username") instanceof String)
                || name.trim().isEmpty() || name.length() > 128 || name.matches("(?s).*\\p{Cntrl}.*")) {
            throw new IOException("Недействительный ответ сайта.");
        }
        JSONObject identity = new JSONObject().put("id", id).put("name", name);
        if (user.opt("game_nick") instanceof String && GameNamePolicy.valid(user.getString("game_nick")))
            identity.put("gameNick", user.getString("game_nick"));
        return identity;
    }

    static final class Refusal extends IOException {
        final String reason;
        final int retrySeconds;
        Refusal(String reason, int retrySeconds) {
            super(reason);
            this.reason = reason;
            this.retrySeconds = retrySeconds;
        }
    }

    private static JSONObject post(String action, JSONObject body) throws IOException, JSONException {
        HttpURLConnection conn = (HttpURLConnection) new URL(ENDPOINT + action).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = conn.getResponseCode();
            if (status == 429) throw new Refusal("rate_limited", Math.max(5, conn.getHeaderFieldInt("Retry-After", 30)));
            if (status == 404 || status == 503) throw new Refusal("unavailable", 30);
            if (status != 200 && status != 400) throw new IOException("Сайт временно недоступен.");
            try (InputStream input = status == 200 ? conn.getInputStream() : conn.getErrorStream()) {
                if (input == null) throw new IOException("Сайт вернул пустой ответ.");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (bytes.size() + n > 65536) throw new IOException("Слишком большой ответ сайта.");
                    bytes.write(buffer, 0, n);
                }
                JSONObject payload = new JSONObject(bytes.toString("UTF-8"));
                if (status == 400) throw new Refusal(payload.getJSONObject("error").getString("code"), 0);
                return payload.getJSONObject("data");
            }
        } finally {
            conn.disconnect();
        }
    }
}

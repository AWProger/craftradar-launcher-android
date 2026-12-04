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

final class DeviceAccount {
    static final String DASHBOARD = "https://craftradar.ru/dashboard/launcher.php?code=";

    static JSONObject pending(JSONObject data, long now) throws JSONException, IOException {
        String code = data.getString("user_code");
        String device = data.getString("device_code");
        if (!code.matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}") || !device.matches("[a-zA-Z0-9_-]{43}")
                || !(DASHBOARD + code).equals(data.getString("verification_url_complete"))) {
            throw new IOException("Некорректная ссылка подтверждения.");
        }
        int interval = Math.max(5, Math.min(60, data.getInt("interval")));
        return new JSONObject().put("code", code).put("device", device)
                .put("expires", expires(data, now)).put("interval", interval)
                .put("next", now + interval * 1000L);
    }

    static JSONObject session(JSONObject data, long now) throws JSONException, IOException {
        String token = data.getString("access_token");
        if (!"Bearer".equals(data.getString("token_type")) || !token.matches("cr_lt_[0-9a-f]{40}")) {
            throw new IOException("Некорректный ответ подтверждения.");
        }
        JSONObject user = data.getJSONObject("user");
        long id = user.getLong("id");
        if (id <= 0) throw new IOException("Сайт вернул некорректный ID игрока.");
        return new JSONObject().put("token", token).put("id", id).put("name", user.getString("username"))
                .put("expires", expires(data, now));
    }

    private static long expires(JSONObject data, long now) throws JSONException, IOException {
        int lifetime = data.getInt("expires_in");
        if (lifetime < 1) throw new IOException("Истёк срок действия ответа.");
        return now + lifetime * 1000L;
    }

    static final class Failure extends IOException {
        final String code;
        final long retry;
        Failure(String code, long retry) { super(code); this.code = code; this.retry = retry; }
    }

    static JSONObject post(String endpoint, JSONObject body, String bearer) throws IOException, JSONException {
        HttpURLConnection conn = (HttpURLConnection) new URL("https://craftradar.ru/api/v1/launcher/auth/" + endpoint).openConnection();
        return request(conn, body, bearer);
    }

    static JSONObject me(String bearer) throws IOException, JSONException {
        return request((HttpURLConnection) new URL("https://craftradar.ru/api/v1/launcher/me").openConnection(), null, bearer);
    }

    static JSONObject request(HttpURLConnection conn, JSONObject body, String bearer) throws IOException, JSONException {
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            if (bearer != null) conn.setRequestProperty("Authorization","Bearer " + bearer);
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                try (OutputStream out = conn.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status = conn.getResponseCode();
            try (InputStream input = status == 200 ? conn.getInputStream() : conn.getErrorStream()) {
                if (input == null) throw new IOException("Пустой ответ.");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (bytes.size() + n > 65536) throw new IOException("Слишком большой ответ.");
                    bytes.write(buffer,0,n);
                }
                JSONObject payload = new JSONObject(bytes.toString("UTF-8"));
                if (status != 200) {
                    JSONObject error = payload.optJSONObject("error");
                    throw new Failure(error == null ? "unknown" : error.optString("code"),
                            Math.max(0, conn.getHeaderFieldInt("Retry-After", 0)));
                }
                return payload.getJSONObject("data");
            }
        } finally { conn.disconnect(); }
    }
}

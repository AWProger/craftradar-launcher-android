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

/** Native chat routes accept the mobile session or a previously granted chat token. */
final class LauncherChatApi {
    private static final String API = "https://craftradar.ru/api/v1.php?route=launcher/chat";

    static final class Error extends IOException {
        final int status, waitSeconds;
        final String code;

        Error(int status, String code, String message, int waitSeconds) {
            super(message);
            this.status = status;
            this.code = code;
            this.waitSeconds = waitSeconds;
        }
    }

    static JSONObject feed(String token) throws Exception {
        return call("&limit=50", null, token);
    }

    static JSONObject send(String text, boolean rules, String token) throws Exception {
        return call("", new JSONObject().put("text", text).put("accept_rules", rules), token);
    }

    static void report(long id, String token) throws Exception {
        call("/report", new JSONObject().put("message_id", id).put("reason", "other"), token);
    }

    static String legacyToken(JSONObject state, long owner, long now) {
        if (owner <= 0 || state.optLong("owner") != owner || state.optLong("expires") <= now) return null;
        String token = state.optString("token");
        return token.matches("crchat_[a-f0-9]{40}") ? token : null;
    }

    private static JSONObject call(String suffix, JSONObject body, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API + suffix).openConnection();
        return request(conn, body, token);
    }

    static JSONObject request(HttpURLConnection conn, JSONObject body, String token)
            throws Exception {
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Accept", "application/json");
            if (token != null) {
                if (!LauncherSession.validToken(token) && !token.matches("crchat_[a-f0-9]{40}"))
                    throw new IOException("Недействительное разрешение чата.");
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = conn.getResponseCode();
            try (InputStream input =
                    status == 200 ? conn.getInputStream() : conn.getErrorStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while (input != null && (n = input.read(buffer)) != -1) {
                    if (output.size() + n > 1024 * 1024)
                        throw new IOException("Лента слишком велика.");
                    output.write(buffer, 0, n);
                }
                JSONObject payload = null;
                try {
                    payload = new JSONObject(output.toString("UTF-8"));
                } catch (JSONException ignored) {
                }
                if (status != 200) {
                    JSONObject e = payload == null ? null : payload.optJSONObject("error");
                    throw new Error(
                            status,
                            e == null ? "" : e.optString("code"),
                            e == null
                                    ? "Чат сейчас недоступен."
                                    : e.optString("message", "Чат сейчас недоступен."),
                            Math.max(0, conn.getHeaderFieldInt("Retry-After", 0)));
                }
                if (payload == null) throw new IOException("Сайт вернул некорректную ленту.");
                return payload.getJSONObject("data");
            }
        } finally {
            conn.disconnect();
        }
    }
}

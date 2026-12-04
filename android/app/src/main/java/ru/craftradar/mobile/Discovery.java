package ru.craftradar.mobile;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Discovery {
    static JSONObject load() throws Exception {
        return request("featured", false);
    }

    static JSONObject loadServer(long id) throws Exception {
        if (!ServerInvite.validId(id)) return null;
        JSONObject server = request("servers/" + id, true);
        return server != null && server.optLong("id") == id && ProfileServer.fromCatalog(server) != null
                ? server : null;
    }

    private static JSONObject request(String path, boolean allowMissing) throws Exception {
        URL url = new URL("https://craftradar.ru/api/v1/launcher/" + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(6000);
        conn.setInstanceFollowRedirects(false);
        try {
            int status = conn.getResponseCode();
            if (allowMissing && status == 404) return null;
            if (status != 200) throw new IOException("Каталог временно недоступен.");
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (bytes.size() + n > 1024 * 1024) throw new IOException("Слишком большой ответ каталога.");
                    bytes.write(buf, 0, n);
                }
                return new JSONObject(bytes.toString("UTF-8")).getJSONObject("data");
            }
        } finally {
            conn.disconnect();
        }
    }
}

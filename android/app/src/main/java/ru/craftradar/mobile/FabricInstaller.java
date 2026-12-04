package ru.craftradar.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Downloads the Fabric version manifest. Game assets and libraries are separate stages. */
final class FabricInstaller {
    private static final String GAME = "1.21.11";
    private static final String BASE = "https://meta.fabricmc.net/v2/versions/loader/" + GAME;
    private static final String PREFIX = "fabric-loader-";
    private static final int LIMIT = 1024 * 1024;
    private static final Object COMMIT = new Object();
    private final Path manifest;
    private final Source source;

    interface Source { byte[] read(String url) throws IOException; }

    FabricInstaller(File files, String profileId) {
        this(files, profileId, FabricInstaller::download);
    }

    FabricInstaller(File files, String profileId, Source source) {
        String id = UUID.fromString(profileId).toString();
        if (!id.equals(profileId)) throw new IllegalArgumentException("Invalid profile ID");
        manifest = files.toPath().resolve("instances").resolve(id).resolve("fabric-profile.json");
        this.source = source;
    }

    boolean hasManifest() { return Files.isRegularFile(manifest); }

    String installedVersion() throws IOException {
        try (InputStream input = Files.newInputStream(manifest)) {
            return version(readLimited(input));
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    String install() throws IOException {
        return install(stage -> {});
    }

    String install(java.util.function.Consumer<String> stage) throws IOException {
        String installed = installedVersion();
        if (installed != null) return installed;
        String selected = stableVersion(source.read(BASE + "?limit=32"));
        stage.accept("Загружаем описание Fabric " + selected);
        byte[] bytes = source.read(BASE + "/" + selected + "/profile/json");
        if (!selected.equals(version(bytes))) throw new IOException("Версия профиля Fabric не совпадает с выбранной.");
        stage.accept("Сохраняем настройки Fabric");
        synchronized (COMMIT) {
            installed = installedVersion();
            if (installed != null) return installed;
            Files.createDirectories(manifest.getParent());
            Path pending = Files.createTempFile(manifest.getParent(), "fabric-", ".tmp");
            try {
                try (FileOutputStream stream = new FileOutputStream(pending.toFile())) {
                    stream.write(bytes);
                    stream.getFD().sync();
                }
                Files.move(pending, manifest, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(pending);
            }
        }
        return selected;
    }

    private static String stableVersion(byte[] bytes) throws IOException {
        try {
            JSONArray entries = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            for (int i = 0; i < entries.length(); i++) {
                JSONObject loader = entries.getJSONObject(i).getJSONObject("loader");
                String value = loader.getString("version");
                if (loader.getBoolean("stable") && validVersion(value)) return value;
            }
        } catch (JSONException invalid) {
            throw new IOException("Не удалось прочитать список версий Fabric.", invalid);
        }
        throw new IOException("Стабильная версия Fabric для Minecraft " + GAME + " не найдена.");
    }

    private static boolean validVersion(String value) {
        return value.matches("[0-9]+(?:[.][0-9]+){1,3}");
    }

    private static String version(byte[] bytes) throws IOException {
        try {
            JSONObject data = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            String id = data.getString("id");
            String suffix = "-" + GAME;
            if (GAME.equals(data.getString("inheritsFrom")) && id.startsWith(PREFIX) && id.endsWith(suffix)
                    && id.length() > PREFIX.length() + suffix.length() && !data.getString("mainClass").isEmpty()) {
                String selected = id.substring(PREFIX.length(), id.length() - suffix.length());
                JSONArray libs = data.getJSONArray("libraries");
                for (int i = 0; validVersion(selected) && i < libs.length(); i++) {
                    if (("net.fabricmc:fabric-loader:" + selected).equals(libs.getJSONObject(i).getString("name"))) {
                        return selected;
                    }
                }
            }
        } catch (JSONException invalid) {
            throw new IOException("Повреждён профиль Fabric.", invalid);
        }
        throw new IOException("Профиль Fabric не подходит для Minecraft " + GAME + ".");
    }

    private static byte[] download(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Fabric Meta вернула HTTP " + status);
            try (InputStream stream = connection.getInputStream()) {
                return readLimited(stream);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] readLimited(InputStream stream) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = stream.read(buffer)) != -1) {
            if (result.size() + count > LIMIT) throw new IOException("Превышен размер метаданных Fabric.");
            result.write(buffer, 0, count);
        }
        return result.toByteArray();
    }
}

package ru.craftradar.mobile;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Stores each profile's top-level Fabric mods in its own game directory. */
final class ModLibrary {
    private final File directory;

    ModLibrary(File files, String profileId) {
        directory = new File(new File(new File(files, "instances"), UUID.fromString(profileId).toString()), "mods");
    }

    File[] list() throws IOException {
        if (!directory.exists()) return new File[0];
        File[] mods = directory.listFiles((dir, name) -> name.endsWith(".jar"));
        if (mods == null) throw new IOException("Не удалось прочитать папку модов.");
        java.util.Arrays.sort(mods);
        return mods;
    }

    String install(InputStream source) throws IOException {
        return install(source, bytes -> {}, () -> {});
    }

    String install(InputStream source, java.util.function.LongConsumer progress, Runnable checking) throws IOException {
        Files.createDirectories(directory.toPath());
        Path staged = Files.createTempFile(directory.toPath(), ".import-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(staged)) {
                copyLimited(source, out, 256L * 1024 * 1024, progress);
            }
            String id;
            checking.run();
            try (ZipFile jar = new ZipFile(staged.toFile())) {
                ZipEntry manifest = jar.getEntry("fabric.mod.json");
                if (manifest == null) throw new IOException("В этом JAR нет описания мода Fabric.");
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                try (InputStream in = jar.getInputStream(manifest)) {
                    copyLimited(in, data, 1024 * 1024, bytes -> {});
                }
                JSONObject metadata = new JSONObject(data.toString(StandardCharsets.UTF_8.name()));
                Object declaredId = metadata.opt("id");
                Object version = metadata.opt("version");
                if (!(declaredId instanceof String) || !(version instanceof String))
                    throw new IOException("Fabric-мод должен содержать текстовые ID и версию.");
                id = (String) declaredId;
                if (!id.matches("[a-z][a-z0-9_-]{1,63}") || ((String) version).trim().isEmpty())
                    throw new IOException("В описании мода некорректный ID или версия.");
                Object environment = metadata.has("environment") ? metadata.opt("environment") : "*";
                if ("server".equals(environment))
                    throw new IOException("Этот мод предназначен только для сервера.");
                if (!"*".equals(environment) && !"client".equals(environment))
                    throw new IOException("В описании мода указана неизвестная среда запуска.");
            } catch (JSONException | java.util.zip.ZipException e) {
                throw new IOException("Не удалось прочитать Fabric-мод из выбранного файла.", e);
            }
            Path target = directory.toPath().resolve(id + ".jar");
            if (Files.exists(target)) throw new IOException("Мод " + id + " уже есть в сборке.");
            Files.move(staged, target);
            return id;
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static void copyLimited(InputStream in, OutputStream out, long limit, java.util.function.LongConsumer progress)
            throws IOException {
        byte[] buffer = new byte[16384];
        long total = 0;
        long reported = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > limit) throw new IOException("Файл слишком большой для импорта.");
            out.write(buffer, 0, n);
            if (total - reported >= 1024 * 1024) {
                progress.accept(total);
                reported = total;
            }
        }
        if (total != reported) progress.accept(total);
    }
}

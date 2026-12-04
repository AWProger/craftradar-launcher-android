package ru.craftradar.mobile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads the portable appearance settings from a Keystone .xtheme export. */
final class DesktopThemeImport {
    private static final long MAX_ARCHIVE_BYTES = 96L * 1024 * 1024;
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;

    record Settings(Integer themeMode, Integer darkAccent, Integer lightAccent, Boolean fitWallpaper) {}

    static final class FormatException extends IOException {
        FormatException(String message) { super(message); }
    }

    private DesktopThemeImport() {}

    static Settings read(InputStream source, File cache) throws IOException {
        Path staged = Files.createTempFile(cache.toPath(), "cr-theme-", ".xtheme");
        try {
            try (OutputStream output = Files.newOutputStream(staged)) {
                copy(source, output, MAX_ARCHIVE_BYTES, "Архив темы больше 96 МБ.");
            }
            try (ZipFile zip = new ZipFile(staged.toFile())) {
                ZipEntry manifest = zip.getEntry("theme.json");
                if (manifest == null || manifest.isDirectory())
                    throw new FormatException("В архиве отсутствует theme.json.");
                if (manifest.getSize() > MAX_MANIFEST_BYTES)
                    throw new FormatException("Описание темы больше 64 КБ.");
                ByteArrayOutputStream json = new ByteArrayOutputStream();
                try (InputStream input = zip.getInputStream(manifest)) {
                    copy(input, json, MAX_MANIFEST_BYTES, "Описание темы больше 64 КБ.");
                }
                return parse(new String(json.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static void copy(InputStream input, OutputStream output, long limit, String error) throws IOException {
        byte[] chunk = new byte[16384];
        long copied = 0;
        int count;
        while ((count = input.read(chunk)) != -1) {
            copied += count;
            if (copied > limit) throw new FormatException(error);
            output.write(chunk, 0, count);
        }
    }

    static Settings parse(String json) throws IOException {
        // Bound nesting before entering Android's recursive JSON parser.
        int depth = 0;
        boolean string = false;
        boolean escaped = false;
        for (int i = 0; i < json.length(); i++) {
            char character = json.charAt(i);
            if (string) {
                if (escaped) escaped = false;
                else if (character == '\\') escaped = true;
                else if (character == '"') string = false;
            } else if (character == '"') {
                string = true;
            } else if (character == '{' || character == '[') {
                if (++depth > 32) throw new FormatException("Описание темы содержит слишком много вложенных уровней.");
            } else if (character == '}' || character == ']') {
                if (--depth < 0) throw new FormatException("Некорректное описание темы.");
            } else if (character == '/' || character == '\'') {
                throw new FormatException("Некорректное описание темы.");
            }
        }
        try {
            JSONObject root = new JSONObject(json);
            if (!"keystone".equals(root.optString("ui")) || root.optInt("version", -1) != 1)
                throw new FormatException("Версия темы не поддерживается. Экспортируй её из CraftRadar на ПК.");
            JSONObject settings = root.optJSONObject("settings");
            JSONObject colors = root.optJSONObject("colors");

            Integer mode = null;
            Boolean fit = null;
            if (settings != null) {
                Object dark = settings.opt("dark");
                if ("system".equals(dark)) mode = 0;
                else if (dark instanceof Boolean) mode = Boolean.TRUE.equals(dark) ? 2 : 1;
                String imageFit = settings.optString("backgroundImageFit");
                if ("contain".equals(imageFit)) fit = true;
                else if ("cover".equals(imageFit)) fit = false;
            }

            Integer darkAccent = accent(colors, "dark");
            Integer lightAccent = accent(colors, "light");
            if (mode == null && darkAccent == null && lightAccent == null && fit == null)
                throw new FormatException("В теме нет настроек, которые можно перенести на телефон.");
            return new Settings(mode, darkAccent, lightAccent, fit);
        } catch (JSONException cause) {
            throw new IOException("Не удалось прочитать описание темы.", cause);
        }
    }

    private static Integer accent(JSONObject colors, String mode) {
        if (colors == null) return null;
        Integer accent = opaqueHex(colors.optString(mode + "AccentColor"));
        return accent != null ? accent : opaqueHex(colors.optString(mode + "PrimaryColor"));
    }

    private static Integer opaqueHex(String value) {
        String hex = value.trim();
        if (hex.matches("#[0-9a-fA-F]{3,4}"))
            return 0xff000000 | Character.digit(hex.charAt(1), 16) * 0x110000
                    | Character.digit(hex.charAt(2), 16) * 0x1100
                    | Character.digit(hex.charAt(3), 16) * 0x11;
        if (hex.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))
            return 0xff000000 | Integer.parseInt(hex.substring(1, 7), 16);
        return null;
    }
}

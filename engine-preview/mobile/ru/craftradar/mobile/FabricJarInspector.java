package ru.craftradar.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads only the metadata of the Fabric JAR and of its explicitly declared nested JARs. */
final class FabricJarInspector {
    private static final int MANIFEST_LIMIT = 1024 * 1024;

    private FabricJarInspector() {}

    record Mod(String id, String version, List<String> provides, Map<String, List<String>> dependencies,
               Map<String, List<String>> breaks, boolean serverOnly) {}

    static List<Mod> read(File jar, File scratch) throws IOException {
        return new Reader(scratch).read(jar, 0);
    }

    private static final class Reader {
        private final File scratch;
        private long remaining = 64L * 1024 * 1024;
        private int nestedCount;

        Reader(File scratch) { this.scratch = scratch; }

        List<Mod> read(File jar, int depth) throws IOException {
            try (ZipFile zip = new ZipFile(jar)) {
                ZipEntry description = zip.getEntry("fabric.mod.json");
                if (description == null) return Collections.emptyList();
                ByteArrayOutputStream metadata = new ByteArrayOutputStream();
                try (InputStream stream = zip.getInputStream(description)) {
                    copyLimited(stream, metadata, MANIFEST_LIMIT);
                }
                JSONObject manifest = new JSONObject(metadata.toString(StandardCharsets.UTF_8.name()));
                Object declaredId = manifest.get("id");
                Object declaredVersion = manifest.get("version");
                if (!(declaredId instanceof String id) || !(declaredVersion instanceof String version)
                        || !id.matches("[a-z][a-z0-9_-]{1,63}") || version.trim().isEmpty() || version.length() > 256) {
                    throw new IOException("У мода некорректный ID или версия.");
                }
                boolean serverOnly = serverOnly(manifest);
                List<String> provides = manifest.has("provides") ? strings(manifest.getJSONArray("provides")) : List.of();
                List<Mod> mods = new ArrayList<>();
                mods.add(new Mod(id, version, provides, predicates(manifest, "depends"),
                        predicates(manifest, "breaks"), serverOnly));
                JSONArray jars = manifest.optJSONArray("jars");
                if (serverOnly || jars == null) return mods;
                for (int i = 0; i < jars.length(); i++) {
                    if (depth >= 4 || ++nestedCount > 224) {
                        throw new IOException("Слишком сложный набор вложенных модов для проверки.");
                    }
                    ZipEntry member = zip.getEntry(jars.getJSONObject(i).getString("file"));
                    if (member == null || member.isDirectory()) {
                        throw new IOException("Не найден файл вложенного мода.");
                    }
                    File temporary = File.createTempFile("cr-fabric-nested-", ".jar", scratch);
                    try {
                        try (InputStream in = zip.getInputStream(member);
                             OutputStream out = Files.newOutputStream(temporary.toPath())) {
                            remaining -= copyLimited(in, out, remaining);
                        }
                        mods.addAll(read(temporary, depth + 1));
                    } finally {
                        Files.deleteIfExists(temporary.toPath());
                    }
                }
                return mods;
            } catch (JSONException malformed) {
                throw new IOException("Не удалось прочитать описание Fabric-мода.", malformed);
            }
        }
    }

    private static boolean serverOnly(JSONObject manifest) throws IOException, JSONException {
        if (!manifest.has("environment")) return false;
        Object environment = manifest.get("environment");
        List<String> values = environment instanceof String name ? List.of(name)
                : environment instanceof JSONArray alternatives ? strings(alternatives) : List.of();
        if (values.isEmpty() || values.stream().anyMatch(value -> !List.of("*", "client", "server").contains(value))) {
            throw new IOException("У Fabric-мода неизвестная среда запуска.");
        }
        return !values.contains("*") && !values.contains("client");
    }

    private static Map<String, List<String>> predicates(JSONObject manifest, String field) throws JSONException {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (!manifest.has(field)) return result;
        JSONObject requirements = manifest.getJSONObject(field);
        for (Iterator<String> keys = requirements.keys(); keys.hasNext();) {
            String key = keys.next();
            Object spec = requirements.get(key);
            if (spec instanceof String predicate) result.put(key, List.of(predicate));
            else if (spec instanceof JSONArray alternatives) result.put(key, strings(alternatives));
            else throw new JSONException("Expected Fabric version predicate");
        }
        return result;
    }

    private static List<String> strings(JSONArray values) throws JSONException {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            Object value = values.get(i);
            if (!(value instanceof String text)) throw new JSONException("Expected a string");
            result.add(text);
        }
        return result;
    }

    static void validateRequirements(List<Mod> candidates, Map<String, List<String>> available) throws IOException {
        for (Mod mod : candidates) {
            if (mod.serverOnly()) continue;
            for (Map.Entry<String, List<String>> dependency : mod.dependencies().entrySet()) {
                List<String> versions = available.get(dependency.getKey());
                if (versions == null || versions.isEmpty()) {
                    throw new IOException(mod.id() + " требует " + dependency.getKey() + " — установи зависимость.");
                }
                checkRequirement(mod, dependency.getKey(), dependency.getValue(), versions);
            }
        }
    }

    private static void checkRequirement(Mod mod, String id, List<String> alternatives, List<String> versions)
            throws IOException {
        boolean unknown = alternatives.isEmpty();
        for (String expression : alternatives) {
            for (String version : versions) {
                try {
                    if (FabricRequirement.matches(version, expression)) return;
                } catch (IllegalArgumentException unsupported) {
                    unknown = true;
                }
            }
        }
        String display = String.join(" или ", alternatives);
        if (unknown) throw new IOException("Не удалось проверить условие " + id + " (" + display + ") для " + mod.id() + ".");
        throw new IOException(mod.id() + " требует " + id + " (" + display + "): найдено " + String.join(", ", versions) + ".");
    }

    static void validateBreaks(List<Mod> declarations, Map<String, List<String>> available) throws IOException {
        for (Mod mod : declarations) {
            if (mod.serverOnly()) continue;
            for (var entry : mod.breaks().entrySet()) {
                for (String version : available.getOrDefault(entry.getKey(), List.of())) {
                    for (String predicate : entry.getValue()) {
                        try {
                            if (FabricRequirement.matches(version, predicate))
                                throw new IOException(mod.id() + " несовместим с " + entry.getKey() + " " + version
                                        + ". Выбери совместимую версию одного из модов.");
                        } catch (IllegalArgumentException unknown) {
                            throw new IOException("Не удалось проверить совместимость " + mod.id()
                                    + " с " + entry.getKey() + " (" + predicate + ").");
                        }
                    }
                }
            }
        }
    }

    static void addVersions(Map<String, List<String>> available, List<Mod> mods) {
        for (Mod mod : mods) {
            if (mod.serverOnly()) continue;
            available.computeIfAbsent(mod.id(), key -> new ArrayList<>()).add(mod.version());
            for (String alias : mod.provides()) {
                available.computeIfAbsent(alias, key -> new ArrayList<>()).add(mod.version());
            }
        }
    }

    static long copyLimited(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > limit) throw new IOException("Файл слишком большой для проверки.");
            out.write(buffer, 0, read);
        }
        return total;
    }
}

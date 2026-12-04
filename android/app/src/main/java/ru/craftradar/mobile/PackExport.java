package ru.craftradar.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Portable backup of a profile's pinned loader and its installed local mod JARs. */
final class PackExport {
    interface Progress { void copied(int completed, int total); }

    static int write(File files, String profileId, String profileName, OutputStream destination) throws IOException {
        return write(files, profileId, profileName, destination, (completed, total) -> {});
    }

    static int write(File files, String profileId, String profileName, OutputStream destination, Progress progress)
            throws IOException {
        String loader = new FabricInstaller(files, profileId).installedVersion();
        if (loader == null) throw new IOException("Сначала загрузите профиль Fabric для этой сборки.");

        // Imports publish immutable JARs only after validation. Capture their names once so
        // adding another mod during export does not change this backup halfway through.
        File[] mods = new ModLibrary(files, profileId).list();
        ProfileServer server = ProfileServer.load(files, profileId);
        byte[] index = index(profileName, loader);
        progress.copied(0, mods.length);
        try (ZipOutputStream zip = new ZipOutputStream(new FilterOutputStream(destination) {
            @Override public void close() throws IOException { flush(); }
        })) {
            zip.setLevel(Deflater.NO_COMPRESSION);
            zip.putNextEntry(new ZipEntry("modrinth.index.json"));
            zip.write(index);
            zip.closeEntry();
            if (server != null) {
                zip.putNextEntry(new ZipEntry("overrides/servers.dat"));
                server.writeNbt(zip);
                zip.closeEntry();
            }
            for (int i = 0; i < mods.length; i++) {
                File mod = mods[i];
                Path path = mod.toPath();
                if (!mod.getName().matches("[a-z][a-z0-9_-]{1,63}[.]jar")
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("В папке модов обнаружен неподдерживаемый файл.");
                }
                zip.putNextEntry(new ZipEntry("overrides/mods/" + mod.getName()));
                Files.copy(path, zip);
                zip.closeEntry();
                progress.copied(i + 1, mods.length);
            }
        }
        return mods.length;
    }

    private static byte[] index(String name, String loader) throws IOException {
        try {
            JSONObject dependencies = new JSONObject().put("minecraft", "1.21.11").put("fabric-loader", loader);
            JSONObject manifest = new JSONObject().put("formatVersion", 1).put("game", "minecraft")
                    .put("versionId", UUID.randomUUID().toString()).put("name", name)
                    .put("files", new JSONArray()).put("dependencies", dependencies);
            return manifest.toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException invalid) {
            throw new IOException("Не удалось создать описание сборки.", invalid);
        }
    }
}

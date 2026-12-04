package ru.craftradar.mobile;

import com.tungsten.fcl.game.FCLCacheRepository;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fclcore.mod.ModManager;
import com.tungsten.fclcore.mod.Modpack;
import com.tungsten.fclcore.mod.modrinth.ModrinthManifest;
import com.tungsten.fclcore.task.FileDownloadTask;
import com.tungsten.fclcore.util.io.FileUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Remaining transfer for the pack entries. Engine libraries and assets are resolved separately. */
public final class PackDownloadEstimate {
    public final long bytes;
    public final boolean complete;
    public final Path directory;

    private PackDownloadEstimate(long bytes, boolean complete, Path directory) {
        this.bytes = bytes;
        this.complete = complete;
        this.directory = directory;
    }

    public static PackDownloadEstimate unknown() {
        return new PackDownloadEstimate(0, false, null);
    }

    public static PackDownloadEstimate from(Profile profile, String version, Modpack pack) {
        if (pack == null || !(pack.getManifest() instanceof ModrinthManifest)) return unknown();
        ModrinthManifest manifest = (ModrinthManifest) pack.getManifest();
        Path root = profile.getRepository().getRunDirectory(version).toPath().toAbsolutePath().normalize();
        Path mods = root.resolve("mods");
        ModManager manager = profile.getRepository().getModManager(version);
        long remaining = 0;
        boolean known = true;
        for (ModrinthManifest.File entry : manifest.getFiles()) {
            if (entry.getEnv() != null && "unsupported".equals(entry.getEnv().get("client"))) continue;
            if (entry.getDownloads().isEmpty()) continue;
            Path file = root.resolve(entry.getPath()).normalize();
            if (!file.startsWith(root)) return unknown();
            if (Files.exists(file) || (mods.equals(file.getParent()) && manager.hasSimpleMod(FileUtils.getName(file)))) continue;
            FileDownloadTask.IntegrityCheck check = integrity(entry);
            if (check != null && FCLCacheRepository.REPOSITORY.checkExistentFile(null,
                    check.getAlgorithm(), check.getChecksum()).isPresent()) continue;
            if (entry.getFileSize() > 0) remaining += Math.min(Long.MAX_VALUE - remaining, entry.getFileSize());
            else known = false;
        }
        return new PackDownloadEstimate(remaining, known, root);
    }

    /** Use exactly the same content-addressed cache key for planning and execution. */
    public static FileDownloadTask.IntegrityCheck integrity(ModrinthManifest.File entry) {
        Map<String, String> hashes = entry.getHashes();
        if (hashes == null) return null;
        String hash = hashes.get("sha1");
        if (hash != null && hash.matches("[A-Fa-f0-9]{40}"))
            return new FileDownloadTask.IntegrityCheck("SHA-1", hash.toLowerCase(Locale.ROOT));
        hash = hashes.get("sha512");
        if (hash != null && hash.matches("[A-Fa-f0-9]{128}"))
            return new FileDownloadTask.IntegrityCheck("SHA-512", hash.toLowerCase(Locale.ROOT));
        return null;
    }
}

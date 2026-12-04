package ru.craftradar.mobile;

import com.tungsten.fclcore.download.DefaultDependencyManager;
import com.tungsten.fclcore.game.AssetObject;
import com.tungsten.fclcore.game.DownloadInfo;
import com.tungsten.fclcore.game.GameRepository;
import com.tungsten.fclcore.game.Library;
import com.tungsten.fclcore.game.Version;
import com.tungsten.fclcore.util.CacheRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Counts missing client files before FCL starts its dependency executor. Called on its IO thread. */
public final class GameDownloadEstimate {
    public long bytes;
    public boolean complete = true;
    private final Set<String> counted = new HashSet<>();

    public static GameDownloadEstimate inspect(DefaultDependencyManager manager, Version version) {
        GameDownloadEstimate result = new GameDownloadEstimate();
        GameRepository repo = manager.getGameRepository();
        CacheRepository cache = manager.getCacheRepository();
        if (repo.getVersionJar(version).length() == 0) {
            DownloadInfo client = version.getDownloadInfo();
            result.missing(cache, client.getSha1(), client.getSize());
        }
        for (Library lib : version.getLibraries()) {
            if (!lib.appliesToCurrentEnvironment() || repo.getLibraryFile(version, lib).isFile()) continue;
            if (!lib.hasDownloadURL() && "optifine".equals(lib.getGroupId())) continue;
            if (manager.getCacheRepository().getLibrary(lib).isPresent()) continue;
            DownloadInfo file = lib.getDownload();
            result.missing(cache, file.getSha1(), file.getSize());
        }
        try {
            String id = version.getId();
            String index = version.getAssetIndex().getId();
            for (AssetObject asset : repo.getAssetIndex(id, index).getObjects().values()) {
                Path installed = repo.getAssetObject(id, index, asset);
                if (Files.isRegularFile(installed) && Files.size(installed) == asset.getSize()) continue;
                Path shared = cache.getCommonDirectory().resolve("assets/objects").resolve(asset.getLocation());
                if (!cache.checkExistentFile(shared, CacheRepository.SHA1, asset.getHash()).isPresent())
                    result.missing(cache, asset.getHash(), asset.getSize());
            }
        } catch (IOException | RuntimeException unreadableIndex) {
            result.complete = false;
        }
        return result;
    }

    private void missing(CacheRepository cache, String hash, long size) {
        if (hash != null && !hash.isEmpty() && (!counted.add(hash)
                || cache.checkExistentFile(null, CacheRepository.SHA1, hash).isPresent())) return;
        if (size > 0) bytes += size;
        else complete = false;
    }
}

package ru.craftradar.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import com.tungsten.fclcore.mod.RemoteMod;
import com.tungsten.fclcore.mod.curse.CurseAddon;
import com.tungsten.fclcore.mod.modrinth.ModrinthRemoteModRepository;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Prompt before the archive itself, while its manifest is still unavailable. */
public final class PackArchiveGate {
    private static final WeakHashMap<Activity, Boolean> PENDING = new WeakHashMap<>();
    private static final ExecutorService HEAD = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private PackArchiveGate() {}

    public static void catalog(Context context, RemoteMod.Version version, Runnable start) {
        long bytes = -1;
        if (version.self() instanceof ModrinthRemoteModRepository.ProjectVersion source) {
            for (ModrinthRemoteModRepository.ProjectVersionFile entry : source.files())
                if (entry.url().equals(version.file().url())) {
                    bytes = entry.size();
                    break;
                }
        } else if (version.self() instanceof CurseAddon.LatestFile entry) {
            bytes = entry.fileLength();
        }
        request(context, version.file().url(), bytes, start, () -> {});
    }

    public static void url(Context context, URL source, Runnable start, Runnable cancel) {
        request(context, source.toString(), -1, start, cancel);
    }

    private static void request(Context context, String url, long bytes, Runnable start, Runnable cancel) {
        while (!(context instanceof Activity) && context instanceof ContextWrapper)
            context = ((ContextWrapper) context).getBaseContext();
        if (!(context instanceof Activity host) || host.isDestroyed() || host.isFinishing()
                || PENDING.put(host, true) != null) {
            cancel.run();
            return;
        }
        if (bytes > 0) choose(host, bytes, start, cancel);
        else HEAD.execute(() -> {
            long size = contentLength(url);
            UI.post(() -> choose(host, size, start, cancel));
        });
    }

    private static long contentLength(String url) {
        HttpURLConnection conn = null;
        try {
            URL source = new URL(url);
            if (!"https".equals(source.getProtocol()) && !"http".equals(source.getProtocol())) return -1;
            conn = (HttpURLConnection) source.openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("Accept-Encoding", "identity");
            int status = conn.getResponseCode();
            return status >= 200 && status < 300 ? conn.getContentLengthLong() : -1;
        } catch (Exception unavailable) {
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void choose(Activity host, long bytes, Runnable start, Runnable cancel) {
        String temporary = System.getProperty("java.io.tmpdir");
        java.io.File destination = temporary == null ? null : new java.io.File(temporary);
        Runnable allowed = () -> {
            PENDING.remove(host);
            if (PackDownloadGate.hasSpace(host, destination, bytes)) start.run();
            else cancel.run();
        };
        Runnable dismissed = () -> { PENDING.remove(host); cancel.run(); };
        if (host.isDestroyed() || host.isFinishing()) dismissed.run();
        else if (PackDownloadGate.needsChoice(bytes, bytes >= 0)) {
            if (!PackDownloadGate.hasSpace(host, destination, bytes)) dismissed.run();
            else PackDownloadGate.request(host, "Архив сборки. " + PackDownloadGate.amount(bytes, bytes >= 0), allowed, dismissed);
        }
        else allowed.run();
    }
}

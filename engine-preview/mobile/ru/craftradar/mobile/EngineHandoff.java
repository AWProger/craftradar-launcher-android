package ru.craftradar.mobile;

import android.content.Context;
import android.content.Intent;
import com.tungsten.fcl.activity.SplashActivity;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

final class EngineHandoff {
    private static String readyProfile, readyTransfer;

    static void addButton(MainActivity activity, String profile, String title) {
        if (profile.equals(readyProfile) && readyTransfer != null)
            activity.idleButton("Открыть подготовленную сборку", v -> enter(activity));
        activity.idleButton("Установить сборку", v -> {
            if (!activity.beginWork("Готовим сборку к игре", "Собираем настройки Minecraft и Fabric")) return;
            MainActivity.IMPORTS.execute(() -> {
                try {
                    String transfer = prepare(activity, profile, title, activity::copiedMods);
                    activity.runOnUiThread(() -> {
                        readyTransfer = transfer;
                        readyProfile = profile;
                        MainActivity current = MainActivity.current();
                        boolean openNow = current != null && current.hasWindowFocus() && current.viewingWork();
                        activity.finishWork("Сборка готова к установке.");
                        if (openNow) enter(current);
                    });
                } catch (IOException | SecurityException error) {
                    activity.finishWork(MainActivity.readable(error, "Не удалось подготовить сборку. Проверь свободное место и попробуй ещё раз."));
                }
            });
        });
    }

    private static void enter(MainActivity activity) {
        if (readyTransfer == null) return;
        activity.startActivity(open(activity, readyTransfer));
        readyTransfer = null;
        readyProfile = null;
    }

    static Intent open(Context context, String transfer) {
        Intent launch = new Intent(context, SplashActivity.class);
        if (transfer != null) launch.putExtra("craftradar_transfer_id", transfer);
        return launch;
    }

    static String prepare(Context context, String profile, String title, PackExport.Progress progress) throws IOException {
        Path dir = new File(context.getCacheDir(), "craftradar-transfers").toPath();
        Files.createDirectories(dir);
        File[] old = dir.toFile().listFiles();
        long cutoff = System.currentTimeMillis() - 86400000L;
        if (old != null) for (File file : old) {
            if (file.isFile() && file.lastModified() < cutoff) Files.deleteIfExists(file.toPath());
        }
        String transfer = UUID.randomUUID().toString();
        Path pending = Files.createTempFile(dir, "pending-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(pending)) {
                PackExport.write(context.getFilesDir(), profile, title, out, progress);
            }
            Files.move(pending, dir.resolve(transfer + ".mrpack"), StandardCopyOption.ATOMIC_MOVE);
            Files.write(dir.resolve(transfer + ".profile"), profile.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return transfer;
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}

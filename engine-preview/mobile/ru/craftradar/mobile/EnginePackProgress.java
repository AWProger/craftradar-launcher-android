package ru.craftradar.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import com.tungsten.fcl.ui.UIManager;
import com.tungsten.fcl.R;
import com.tungsten.fclcore.mod.ModpackCompletionException;
import com.tungsten.fclcore.mod.ModpackInstallTask;
import com.tungsten.fclcore.task.FetchTask;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.task.TaskExecutor;
import com.tungsten.fclcore.task.TaskListener;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/** Bridges FCL's install executor into the shared downloads panel. */
public final class EnginePackProgress {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final long REFRESH_MS = 850L;
    private static Session active;

    private EnginePackProgress() {}

    public static boolean available(Context context) {
        MainActivity activity = MainActivity.current();
        if (active == null && activity != null && !activity.isFinishing()
                && !activity.isDestroyed() && activity.canStartPackWork()) return true;
        CrNotice.show(context, "Дождись завершения текущей задачи в разделе «Загрузки».",
                Toast.LENGTH_SHORT);
        return false;
    }

    public static void start(Context context, Task<?> task, boolean update) {
        start(context, task, update, null, PackDownloadEstimate::unknown);
    }

    public static void start(Context context, Task<?> task, boolean update,
                             java.util.concurrent.Callable<PackDownloadEstimate> estimate) {
        start(context, task, update, null, estimate);
    }

    public static void start(Context context, Task<?> task, boolean update, File sourceArchive,
                             java.util.concurrent.Callable<PackDownloadEstimate> estimate) {
        if (task == null || !available(context)) return;
        MainActivity activity = MainActivity.current();
        File transferDirectory = new File(activity.getCacheDir(), "craftradar-transfers");
        String archiveName = !update && sourceArchive != null && transferDirectory.equals(sourceArchive.getParentFile())
                ? sourceArchive.getName() : null;
        Session session = new Session(update, archiveName);
        active = session;
        if (!activity.beginWork(update ? "Обновление сборки" : "Установка сборки", "Считаем оставшийся объём…")) {
            active = null;
            return;
        }
        new Thread(() -> {
            PackDownloadEstimate result;
            try {
                result = estimate.call();
            } catch (Exception unavailable) {
                result = PackDownloadEstimate.unknown();
            }
            PackDownloadEstimate size = result;
            UI.post(() -> {
                if (active != session) return;
                if (activity != MainActivity.current() || activity.isFinishing() || activity.isDestroyed()) {
                    session.complete(false, null, true);
                    return;
                }
                java.io.File destination = size.directory == null ? null : size.directory.toFile();
                Runnable launch = () -> {
                    if (PackDownloadGate.hasSpace(activity, destination, size.bytes)) launch(activity, session, task);
                    else session.complete(false, null, true);
                };
                String detail = size.complete && size.bytes == 0
                        ? "Файлы из списка сборки уже доступны."
                        : PackDownloadGate.amount(size.bytes, size.complete);
                // FCL resolves the game and loader separately, after the install task starts.
                if (!update || PackDownloadGate.needsChoice(size.bytes, size.complete)) {
                    if (!PackDownloadGate.hasSpace(activity, destination, size.bytes)) {
                        session.complete(false, null, true);
                        return;
                    }
                    PackDownloadGate.request(activity, detail + "\nМогут потребоваться дополнительные файлы Minecraft и загрузчика.",
                            launch, () -> session.complete(false, null, true));
                } else launch.run();
            });
        }, "CraftRadar-pack-estimate").start();
    }

    private static void launch(MainActivity activity, Session session, Task<?> task) {
        try {
            UIManager manager = UIManager.getInstance();
            if (session.update) manager.getManageUI().dismissCurrentTempPage();
            else manager.getDownloadUI().dismissCurrentTempPage();
            session.executor = task.executor(session);
            activity.openPreparation();
            session.executor.start();
        } catch (RuntimeException failure) {
            session.complete(false, failure, false);
            return;
        }
        UI.postDelayed(session.refresh, REFRESH_MS);
    }

    static boolean isActive() { return active != null; }
    static boolean isUpdating() { return active != null && active.update; }

    static boolean isInstallingTransfer(String transfer) {
        return active != null && transfer != null && (transfer + ".mrpack").equals(active.archiveName);
    }

    public static boolean allowMinecraftLaunch(Context context) {
        if (!isUpdating()) return true;
        CrNotice.show(context, "Сборка обновляется. Запусти Minecraft после завершения обновления.",
                Toast.LENGTH_LONG);
        return false;
    }

    static boolean canCancel() {
        return active != null && !active.update && active.executor != null && !active.cancelling;
    }

    static void confirmCancellation(MainActivity activity, View button) {
        if (!canCancel()) return;
        Session session = active;
        CrDialogs.builder(activity).setTitle("Остановить установку?")
                .setMessage("Для запуска сборки понадобится завершить установку.")
                .setNegativeButton("Продолжить установку", null)
                .setPositiveButton("Остановить", (dialog, which) -> {
                    if (active != session || !canCancel()) return;
                    session.executor.cancel();
                    session.cancelling = true;
                    button.setEnabled(false);
                    activity.stage("Останавливаем установку…", 0, 0);
                }).show();
    }

    private static boolean tracked(String stage) {
        return "fcl.install.assets".equals(stage) || "fcl.modpack.download".equals(stage);
    }

    private static final class Session extends TaskListener {
        private final boolean update;
        private final String archiveName;
        private final Set<FetchTask<?>> downloading = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<Task<?>> unpacking = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<Task<?>> fabric = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Map<Task<?>, Integer> totals = new IdentityHashMap<>();
        private boolean cancelling;
        private long finishedBytes;
        private long lastBytes;
        private long lastSample = SystemClock.elapsedRealtime();
        private int completed;
        private TaskExecutor executor;
        final Runnable refresh = this::refresh;

        Session(boolean update, String archiveName) {
            this.update = update;
            this.archiveName = archiveName;
        }

        @Override public synchronized void onReady(Task<?> task) {
            if (task instanceof FetchTask<?>) downloading.add((FetchTask<?>) task);
            if (task instanceof com.tungsten.fclcore.download.fabric.FabricInstallTask
                    || task instanceof com.tungsten.fclcore.download.legacyfabric.LegacyFabricInstallTask)
                fabric.add(task);
        }

        @Override public synchronized void onRunning(Task<?> task) {
            if (task instanceof ModpackInstallTask<?>) unpacking.add(task);
        }

        @Override public synchronized void onFinished(Task<?> task) {
            if (downloading.remove(task)) finishedBytes += ((FetchTask<?>) task).getDownloadedBytes();
            unpacking.remove(task);
            fabric.remove(task);
        }

        @Override public synchronized void onPropertiesUpdate(Task<?> task) {
            if (task instanceof Task.CountTask) {
                if (tracked(((Task<?>.CountTask) task).getCountStage())) completed++;
                return;
            }
            if (!tracked(task.getStage())) return;
            Object total = task.getProperties().get("total");
            if (total instanceof Integer) totals.put(task, (Integer) total);
        }

        @Override public void onStop(boolean success, TaskExecutor executor) {
            UI.post(() -> complete(success, executor.getException(), executor.isCancelled()));
        }

        private void refresh() {
            if (active != this || cancelling) return;
            MainActivity activity = MainActivity.current();
            if (activity != null) {
                Snapshot snapshot = readProgress(activity);
                activity.stage(snapshot.detail, snapshot.done, snapshot.total);
            }
            UI.postDelayed(refresh, REFRESH_MS);
        }

        private synchronized Snapshot readProgress(Context context) {
            long now = SystemClock.elapsedRealtime();
            long bytes = finishedBytes;
            for (FetchTask<?> transfer : downloading) bytes += transfer.getDownloadedBytes();
            long speed = Math.max(0, bytes - lastBytes) * 1_000L / Math.max(1, now - lastSample);
            lastBytes = bytes;
            lastSample = now;
            int total = 0;
            for (int count : totals.values()) total += count;
            String remaining = transferRemainder(context, downloading);
            String detail;
            if (total > completed) {
                detail = "Загружаем файлы сборки · " + completed + " из " + total;
            } else if (!fabric.isEmpty()) detail = "Готовим загрузчик Fabric…";
            else if (!downloading.isEmpty() || speed > 0) detail = "Загружаем игру и компоненты";
            else if (!unpacking.isEmpty()) detail = "Распаковываем сборку…";
            else detail = total > 0 ? "Проверяем файлы и завершаем установку…" : "Готовим файлы сборки…";
            detail = withSpeed(detail, speed);
            if (!remaining.isEmpty()) detail += "\n" + remaining;
            return total > completed ? new Snapshot(detail, completed, total) : new Snapshot(detail, 0, 0);
        }

        private void complete(boolean success, Throwable failure, boolean cancelled) {
            if (active != this) return;
            UI.removeCallbacks(refresh);
            active = null;
            String result;
            if (success) {
                result = update ? "Сборка обновлена." : "Сборка установлена.";
            } else if (cancelled || (cancelling && failure == null)) {
                result = "Установка остановлена.";
            } else {
                if (failure != null) Log.w("CraftRadarPack", "Modpack installation failed", failure);
                if (outOfSpace(failure)) {
                    result = "На устройстве закончилось место. Освободи память и повтори установку.";
                } else if (failure instanceof ModpackCompletionException) {
                    result = failure.getCause() instanceof FileNotFoundException
                            ? "Файл сборки больше недоступен. Проверь источник и попробуй снова."
                            : "Некоторые файлы сборки не загружены. Проверь интернет и повтори установку.";
                } else {
                    result = "Не удалось установить сборку. Проверь интернет, архив и свободное место.";
                }
            }
            MainActivity.finishWorkOnUi(result);
            EnginePlay.finishServerInstallation(MainActivity.current(), success);
        }
    }

    private static boolean outOfSpace(Throwable error) {
        for (int i = 0; error != null && i < 32; i++, error = error.getCause()) {
            if (error instanceof android.system.ErrnoException errno
                    && errno.errno == android.system.OsConstants.ENOSPC) return true;
            if (error instanceof java.io.IOException && error.getMessage() != null
                    && (error.getMessage().contains("ENOSPC") || error.getMessage().contains("No space left on device"))) return true;
        }
        return false;
    }

    /** FCL may discover additional files later. Only report outstanding bytes for live transfers. */
    static String transferRemainder(Context context, Iterable<? extends FetchTask<?>> transfers) {
        long remaining = 0;
        boolean incomplete = false;
        for (FetchTask<?> transfer : transfers) {
            long downloaded = transfer.getDownloadedBytes();
            long total = transfer.getTotalBytes();
            if (total < 0) incomplete = true;
            else remaining += Math.max(0, total - downloaded);
        }
        if (remaining <= 0) return "";
        java.util.Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String mb = java.text.NumberFormat.getIntegerInstance(locale).format(1 + (remaining - 1) / 1_000_000L);
        return context.getString(incomplete ? R.string.cr_launch_known_bytes : R.string.cr_launch_file_bytes, mb);
    }

    private static String withSpeed(String detail, long speed) {
        if (speed == 0) return detail;
        if (speed < 1024) return detail + " · " + speed + " Б/с";
        if (speed < 1024L * 1024L) return detail + " · " + (speed / 1024) + " КБ/с";
        long tenths = speed * 10 / (1024L * 1024L);
        return detail + " · " + (tenths / 10) + "," + (tenths % 10) + " МБ/с";
    }

    private record Snapshot(String detail, int done, int total) {}
}

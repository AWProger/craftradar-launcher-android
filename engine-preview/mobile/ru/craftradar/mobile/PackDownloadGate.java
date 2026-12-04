package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Waits for the default internet route to use Wi-Fi before starting one installation. */
public final class PackDownloadGate {
    private static final Pattern MEGABYTES = Pattern.compile("[0-9][0-9\\p{Zs}]* МБ");
    private final Activity host;
    private final ConnectivityManager network;
    private final Runnable start, cancel;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean registered, finished;
    private AlertDialog choice, waiting;

    private PackDownloadGate(Activity host, Runnable start, Runnable cancel) {
        this.host = host;
        this.start = start;
        this.cancel = cancel;
        network = (ConnectivityManager) host.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private boolean unmeteredWifi() {
        NetworkCapabilities caps = network.getNetworkCapabilities(network.getActiveNetwork());
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    public static boolean needsChoice(long bytes, boolean complete) {
        return !complete || bytes >= 50_000_000L;
    }

    public static String amount(long bytes, boolean complete) {
        if (bytes <= 0 && !complete) return "Размер оставшихся файлов пока неизвестен.";
        String value = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("ru", "RU"))
                .format(bytes / 1_000_000L + (bytes % 1_000_000L == 0 ? 0 : 1));
        return complete ? "Осталось скачать около " + value + " МБ."
                : "Известный объём загрузки — около " + value + " МБ. Размер части файлов пока неизвестен.";
    }

    /** Compare a known lower bound with the actual destination volume. */
    public static boolean hasSpace(Activity host, java.io.File destination, long bytes) {
        if (bytes <= 0 || destination == null) return true;
        java.io.File directory = destination.getAbsoluteFile();
        while (directory != null && !directory.isDirectory()) directory = directory.getParentFile();
        if (directory == null) return true;
        final long available;
        try {
            available = new android.os.StatFs(directory.getPath()).getAvailableBytes();
        } catch (IllegalArgumentException | SecurityException unavailable) {
            return true;
        }
        if (available >= bytes) return true;
        long missing = bytes - available;
        String amount = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("ru", "RU"))
                .format(1 + (missing - 1) / 1_000_000L);
        CrDialogs.builder(host).setTitle("Недостаточно места")
                .setMessage("Освободи ещё минимум " + amount + " МБ и повтори установку. Для распаковки могут понадобиться дополнительные мегабайты.")
                .setPositiveButton("Понятно", null).show();
        return false;
    }

    private static CharSequence downloadMessage(String amount, String networkStatus) {
        SpannableStringBuilder message = new SpannableStringBuilder(amount);
        Matcher number = MEGABYTES.matcher(amount);
        if (number.find()) {
            message.setSpan(new StyleSpan(Typeface.BOLD), number.start(), number.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            message.setSpan(new RelativeSizeSpan(1.35f), number.start(), number.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return message.append("\n\n").append(networkStatus);
    }

    public static Runnable request(Activity host, String amount, Runnable start, Runnable cancel) {
        PackDownloadGate gate = new PackDownloadGate(host, start, cancel);
        boolean wifi = gate.unmeteredWifi();
        CrDialogs builder = CrDialogs.builder(host).setTitle("Загрузка сборки");
        builder.setMessage(downloadMessage(amount, wifi ? "Подключён Wi-Fi без ограничения трафика."
                : "Можно дождаться Wi-Fi без ограничения трафика."));
        builder.setPositiveButton("Скачать сейчас", (d, w) -> gate.finish(true));
        if (!wifi) builder.setNegativeButton("Дождаться Wi-Fi", (d, w) -> gate.waitForWifi(amount));
        builder.setNeutralButton("Отмена", (d, w) -> gate.finish(false));
        AlertDialog dialog = gate.choice = builder.create();
        dialog.setOnCancelListener(d -> gate.finish(false));
        dialog.show();
        dialog.getWindow().getDecorView().addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(android.view.View v) {}
            public void onViewDetachedFromWindow(android.view.View v) {
                if (gate.waiting == null) gate.finish(false);
            }
        });
        return () -> gate.finish(false);
    }

    private final ConnectivityManager.NetworkCallback change = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network net, NetworkCapabilities caps) {
            ui.post(PackDownloadGate.this::resumeOnWifi);
        }
    };

    private void resumeOnWifi() {
        if (finished) return;
        if (host.isFinishing() || host.isDestroyed()) finish(false);
        else if (unmeteredWifi()) finish(true);
    }

    private void waitForWifi(String amount) {
        CrDialogs builder = CrDialogs.builder(host).setTitle("Ждём Wi-Fi");
        builder.setMessage(downloadMessage(amount, "Загрузка начнётся автоматически, когда появится Wi-Fi без ограничения трафика."));
        builder.setNegativeButton("Отмена", (d, w) -> finish(false));
        builder.setPositiveButton("Скачать сейчас", (d, w) -> finish(true));
        waiting = builder.create();
        waiting.setOnDismissListener(d -> finish(false));
        waiting.show();
        waiting.getWindow().getDecorView().addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(android.view.View v) {}
            public void onViewDetachedFromWindow(android.view.View v) { finish(false); }
        });
        try {
            network.registerDefaultNetworkCallback(change);
            registered = true;
            resumeOnWifi();
        } catch (RuntimeException unavailable) {
            finish(false);
            CrNotice.show(host, "Не удалось включить ожидание Wi-Fi.", android.widget.Toast.LENGTH_LONG);
        }
    }

    private void finish(boolean download) {
        if (finished) return;
        finished = true;
        if (registered) network.unregisterNetworkCallback(change);
        if (choice != null && choice.isShowing()) choice.dismiss();
        if (waiting != null && waiting.isShowing()) waiting.dismiss();
        if (download && !host.isDestroyed() && !host.isFinishing()) start.run();
        else cancel.run();
    }
}

package ru.craftradar.mobile;

import android.content.res.Resources;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Public artwork for a verified site identity, shared by the lobby and the game shell. */
final class LobbySkin {
    static final long CACHE_AGE_MS = 60_000L;
    private static final String SITE = "https://craftradar.ru";
    private static final ExecutorService READERS = Executors.newFixedThreadPool(2);
    private static final LruCache<Long, Texture> CACHE = new LruCache<>(12);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View.OnAttachStateChangeListener, BoundView> BOUND = new WeakHashMap<>();

    private static final class BoundView extends WeakReference<View> {
        final long owner;
        BoundView(View view, long owner) { super(view); this.owner = owner; }
    }

    static final class Texture {
        final Bitmap skin, head;
        final boolean slim;
        final long fetched = SystemClock.elapsedRealtime();

        Texture(Bitmap skin, Bitmap head, boolean slim) {
            this.skin = skin;
            this.head = head;
            this.slim = slim;
        }

        BitmapDrawable headDrawable(Resources resources) {
            BitmapDrawable drawable = new BitmapDrawable(resources, head);
            drawable.setFilterBitmap(false);
            return drawable;
        }
    }

    static Runnable bind(View target, long id, Consumer<Texture> apply) {
        if (id <= 0) return () -> {};
        View.OnAttachStateChangeListener watch = new View.OnAttachStateChangeListener() {
            Future<?> work;
            int generation;
            @Override public void onViewAttachedToWindow(View view) {
                if (work != null) work.cancel(true);
                int ticket = ++generation;
                Texture saved = CACHE.get(id);
                if (saved != null && SystemClock.elapsedRealtime() - saved.fetched < CACHE_AGE_MS) {
                    apply.accept(saved);
                    return;
                }
                work = READERS.submit(() -> {
                    try {
                        Texture result = fetch(id);
                        MAIN.post(() -> {
                            if (generation == ticket && view.isAttachedToWindow()) {
                                CACHE.put(id, result);
                                apply.accept(result);
                            }
                        });
                    } catch (Exception unavailable) { /* Keep the bundled character and saved site name. */ }
                });
            }
            @Override public void onViewDetachedFromWindow(View view) {
                generation++;
                if (work != null) work.cancel(true);
            }
        };
        target.addOnAttachStateChangeListener(watch);
        BOUND.put(watch, new BoundView(target, id));
        if (target.isAttachedToWindow()) watch.onViewAttachedToWindow(target);
        return () -> {
            BOUND.remove(watch);
            target.removeOnAttachStateChangeListener(watch);
            watch.onViewDetachedFromWindow(target);
        };
    }

    static void refreshAfterWebsite(long owner) {
        if (owner <= 0) return;
        CACHE.remove(owner);
        for (View.OnAttachStateChangeListener binding : new ArrayList<>(BOUND.keySet())) {
            BoundView target = BOUND.get(binding);
            View view = target != null && target.owner == owner ? target.get() : null;
            if (view != null && view.isAttachedToWindow()) binding.onViewAttachedToWindow(view);
        }
    }

    private static Texture fetch(long id) throws Exception {
        byte[] response = readPublic("/api/v1/players/" + id, 128 * 1024);
        JSONObject player = new JSONObject(new String(response, StandardCharsets.UTF_8)).getJSONObject("data");
        if (player.getLong("id") != id) throw new IOException("Unexpected profile");
        Uri preview = Uri.parse(player.optString("skin_preview_url", ""));
        if ("https".equals(preview.getScheme()) && "craftradar.ru".equals(preview.getHost())
                && preview.getUserInfo() == null && (preview.getPort() == -1 || preview.getPort() == 443)
                && "/skin_texture.php".equals(preview.getPath())) {
            String hash = preview.getQueryParameter("h");
            if (hash != null && hash.matches("[A-Fa-f0-9]{64}")) {
                return publicTexture(hash, "slim".equals(preview.getQueryParameter("m")));
            }
        }
        return new Texture(null, null, false);
    }

    static Texture publicTexture(String hash, boolean slim) throws Exception {
        if (!hash.matches("[A-Fa-f0-9]{64}")) throw new IOException("Invalid skin hash");
        byte[] png = readPublic("/skin_texture.php?h=" + hash + "&v=raw", 256 * 1024);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(png);
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        if (!hash.equalsIgnoreCase(hex.toString())) throw new IOException("Unexpected skin texture");
        Bitmap atlas = bitmap(png, 64);
        if (atlas == null || atlas.getWidth() != 64 || (atlas.getHeight() != 64 && atlas.getHeight() != 32))
            throw new IOException("Invalid skin atlas");
        Bitmap head = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(head);
        Rect face = new Rect(0, 0, 8, 8);
        canvas.drawBitmap(atlas, new Rect(8, 8, 16, 16), face, null);
        canvas.drawBitmap(atlas, new Rect(40, 8, 48, 16), face, null);
        return new Texture(atlas, head, slim && atlas.getHeight() == 64);
    }

    private static Bitmap bitmap(byte[] bytes, int maxSize) {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, size);
        if (size.outWidth <= 0 || size.outHeight <= 0 || size.outWidth > maxSize || size.outHeight > maxSize)
            return null;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    }

    static byte[] readPublic(String path, int limit) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Detached");
        if (!path.startsWith("/") || path.startsWith("//")) throw new IOException("Invalid public path");
        HttpURLConnection conn = (HttpURLConnection)new URL(SITE + path).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(6000);
        conn.setInstanceFollowRedirects(false);
        try {
            if (conn.getResponseCode() != 200) throw new IOException("Unavailable");
            try (InputStream in = conn.getInputStream()) {
                byte[] chunk = new byte[4096];
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (bytes.size() + n > limit || Thread.currentThread().isInterrupted()) throw new IOException("Stopped");
                    bytes.write(chunk, 0, n);
                }
                return bytes.toByteArray();
            }
        } finally { conn.disconnect(); }
    }
}

package ru.craftradar.mobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** App-private visual preferences shared by the library and the Minecraft manager. */
public final class LauncherAppearance {
    static final int[] ACCENTS = {0xff75b9ff, 0xff70d9ad, 0xffffc372};
    private static final Palette DARK = new Palette(0xff0b0f14, 0xff10161d, 0xff202a35,
            0xffeff6ff, 0xffabc2d7, 0xff435362);
    private static final Palette LIGHT = new Palette(0xffe6edf5, 0xfff9fbfe, 0xffedf3fa,
            0xff162536, 0xff475e75, 0xffa1b3c5);
    public record Palette(int canvas, int panel, int control, int text, int muted, int border) {}
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IMAGES = Executors.newSingleThreadExecutor();
    private static volatile Bitmap current;
    private static volatile Bitmap cavern;
    private static volatile long photoRevision;
    private static boolean importing;

    private LauncherAppearance() {}

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("launcher-appearance", Context.MODE_PRIVATE);
    }

    static boolean reducedMotion(Context context) {
        return settings(context).getBoolean("reducedMotion", false);
    }

    static void setReducedMotion(Context context, boolean reduced) {
        settings(context).edit().putBoolean("reducedMotion", reduced).apply();
    }

    public static boolean motionEnabled(Context context) {
        return ValueAnimator.areAnimatorsEnabled() && !reducedMotion(context);
    }

    static final String BACKGROUND_MOTION = "backgroundMotion";
    static final String HOME_GESTURES = "homeGestures";

    static boolean motionPreference(Context context, String key) {
        return settings(context).getBoolean(key, true);
    }

    static void setMotionPreference(Context context, String key, boolean enabled) {
        settings(context).edit().putBoolean(key, enabled).apply();
    }

    public static boolean backgroundMotionEnabled(Context context) {
        return motionEnabled(context) && motionPreference(context, BACKGROUND_MOTION);
    }

    public static boolean homeGesturesEnabled(Context context) {
        return motionEnabled(context) && motionPreference(context, HOME_GESTURES);
    }

    static int themeMode(Context context) {
        return context.getSharedPreferences("launcher", Context.MODE_PRIVATE).getInt("themeMode", 2);
    }

    static void setThemeMode(Context context, int mode) {
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().putInt("themeMode", mode).apply();
    }

    public static boolean dark(Context context) {
        int mode = themeMode(context);
        return mode == 2 || (mode == 0 && (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }

    public static Palette palette(Context context) { return palette(dark(context)); }

    static Palette palette(boolean dark) { return dark ? DARK : LIGHT; }

    private static File imageFile(Context context) {
        return new File(context.getFilesDir(), "launcher-background.image");
    }

    private static File previousFile(Context context) {
        return new File(context.getFilesDir(), "launcher-background.jpg");
    }

    private static File savedFile(Context context) {
        File image = imageFile(context);
        return image.isFile() ? image : previousFile(context);
    }

    enum Backdrop {
        LAUNCHER("Фон лаунчера"), SOLID("Однотонный"), AMETHYST("Аметистовая пещера"), PHOTO("Моё фото");
        final String title;
        Backdrop(String title) { this.title = title; }
    }

    static boolean hasPhoto(Context context) { return savedFile(context).isFile(); }

    static Backdrop backdrop(Context context) {
        String saved = settings(context).getString("backdrop", null);
        if (saved != null) {
            for (Backdrop mode : Backdrop.values()) {
                if (mode.name().equals(saved)) return mode == Backdrop.PHOTO && !hasPhoto(context) ? Backdrop.LAUNCHER : mode;
            }
        }
        return hasPhoto(context) ? Backdrop.PHOTO : Backdrop.LAUNCHER;
    }

    static void setBackdrop(Context context, Backdrop mode) {
        settings(context).edit().putString("backdrop", mode.name()).apply();
    }

    public static boolean hasBackground(Context context) { return backdrop(context) != Backdrop.LAUNCHER; }

    record SceneKey(Backdrop source, int color, long revision, boolean fit) {}

    static SceneKey sceneKey(Context context) {
        Backdrop source = backdrop(context);
        return new SceneKey(source, source == Backdrop.SOLID ? solidColor(context) : 0,
                source == Backdrop.PHOTO ? photoRevision : 0, source == Backdrop.PHOTO && fitWallpaper(context));
    }

    static boolean backgroundReady(Drawable drawable) {
        return !(drawable instanceof Wallpaper wallpaper) || wallpaper.ready;
    }

    static int solidColor(Context context) {
        return settings(context).getInt(dark(context) ? "darkCanvas" : "lightCanvas", palette(context).canvas());
    }

    static void setSolidColor(Context context, int color) {
        settings(context).edit().putInt(dark(context) ? "darkCanvas" : "lightCanvas", color).apply();
    }

    public static int accent(Context context) {
        return accent(context, dark(context));
    }

    static int accent(Context context, boolean night) {
        SharedPreferences colors = settings(context);
        return colors.getInt(night ? "darkAccent" : "lightAccent", colors.getInt("accent", ACCENTS[0]));
    }

    static void setAccent(Context context, int color) {
        setAccent(context, dark(context), color);
    }

    static void setAccent(Context context, boolean night, int color) {
        settings(context).edit().putInt(night ? "darkAccent" : "lightAccent", color).apply();
    }

    static void applyDesktopTheme(Context context, DesktopThemeImport.Settings theme) {
        SharedPreferences.Editor changes = settings(context).edit();
        if (theme.darkAccent() != null) changes.putInt("darkAccent", theme.darkAccent());
        if (theme.lightAccent() != null) changes.putInt("lightAccent", theme.lightAccent());
        if (theme.fitWallpaper() != null) changes.putBoolean("fitWallpaper", theme.fitWallpaper());
        changes.apply();
        if (theme.themeMode() != null) setThemeMode(context, theme.themeMode());
    }

    public static int onAccent(Context context) {
        return android.graphics.Color.luminance(accent(context)) > .179f ? 0xff000000 : 0xffffffff;
    }

    public static int dimPercent(Context context) { return settings(context).getInt("dim", 55); }

    static void setDim(Context context, int percent) { settings(context).edit().putInt("dim", percent).apply(); }

    static boolean fitWallpaper(Context context) { return settings(context).getBoolean("fitWallpaper", false); }

    static void setFitWallpaper(Context context, boolean fit) {
        settings(context).edit().putBoolean("fitWallpaper", fit).apply();
    }

    public static Drawable background(Context context) { return background(context, dimPercent(context)); }

    static Drawable background(Context context, int dim) {
        Backdrop mode = backdrop(context);
        if (mode == Backdrop.LAUNCHER) return null;
        if (mode == Backdrop.SOLID) return new ColorDrawable(solidColor(context));
        boolean bundled = mode == Backdrop.AMETHYST;
        Wallpaper result = new Wallpaper(dim, !bundled && fitWallpaper(context), palette(context).canvas(),
                bundled ? cavern : current);
        if (!result.ready) {
            Context app = context.getApplicationContext();
            IMAGES.execute(() -> {
                if (bundled) {
                    if (cavern == null) cavern = BitmapFactory.decodeResource(app.getResources(), R.drawable.cr_amethyst_cavern);
                } else if (current == null) {
                    File file = savedFile(app);
                    if (file.isFile()) current = BitmapFactory.decodeFile(file.getPath());
                }
                Bitmap loaded = bundled ? cavern : current;
                MAIN.post(() -> {
                    result.image = loaded;
                    result.ready = true;
                    result.invalidateSelf();
                });
            });
        }
        return result;
    }

    static void replace(Context context, Uri uri, Consumer<Boolean> complete) {
        writeImage(context, uri, error -> complete.accept(error == null));
    }

    // Called on the main thread. A temporary grant is sufficient for regular providers;
    // DocumentsUI also grants persistent access, so an interrupted copy can resume once.
    static void importDocument(Context context, Uri uri, int flags, Consumer<String> finish) {
        Context app = context.getApplicationContext();
        if (importing) { finish.accept("Предыдущее изображение ещё сохраняется."); return; }
        boolean ours = false;
        if ((flags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try {
                boolean held = app.getContentResolver().getPersistedUriPermissions().stream()
                        .anyMatch(p -> p.getUri().equals(uri) && p.isReadPermission());
                if (!held) app.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ours = !held;
                settings(app).edit().putString("pendingImage", uri.toString()).putBoolean("releaseImage", ours).commit();
            } catch (SecurityException ignored) { /* The provider may grant access only for this selection. */ }
        }
        finishImport(app, uri, ours, finish);
    }

    static void resumeImport(Context context, Consumer<String> finish) {
        String value = settings(context).getString("pendingImage", null);
        if (!importing && value != null)
            finishImport(context.getApplicationContext(), Uri.parse(value), settings(context).getBoolean("releaseImage", false), finish);
    }

    private static void finishImport(Context app, Uri uri, boolean release, Consumer<String> finish) {
        importing = true;
        writeImage(app, uri, error -> {
            settings(app).edit().remove("pendingImage").remove("releaseImage").commit();
            if (release) {
                try { app.getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException ignored) { /* Provider already revoked access. */ }
            }
            importing = false;
            finish.accept(error);
        });
    }

    private static final class ImageFailure extends IOException {
        ImageFailure(String reason) { super(reason); }
    }

    private static void writeImage(Context context, Uri uri, Consumer<String> complete) {
        Context app = context.getApplicationContext();
        IMAGES.execute(() -> {
            File source = null, output = null;
            String error = null;
            try {
                if (uri == null) {
                    Files.deleteIfExists(previousFile(app).toPath());
                    Files.deleteIfExists(imageFile(app).toPath());
                    current = null;
                    if (Backdrop.PHOTO.name().equals(settings(app).getString("backdrop", null)))
                        setBackdrop(app, Backdrop.LAUNCHER);
                } else {
                    if (!"content".equals(uri.getScheme())) throw new IOException("Expected document");
                    source = File.createTempFile("cr-wallpaper-", ".source", app.getCacheDir());
                    try (InputStream input = app.getContentResolver().openInputStream(uri);
                         FileOutputStream copy = new FileOutputStream(source)) {
                        if (input == null) throw new IOException("Document unavailable");
                        byte[] buffer = new byte[32768];
                        long total = 0;
                        int size;
                        while ((size = input.read(buffer)) != -1) {
                            total += size;
                            if (total > 48L * 1024 * 1024) throw new ImageFailure("Изображение больше 48 МБ. Выбери файл поменьше.");
                            copy.write(buffer, 0, size);
                        }
                    }
                    Bitmap next = decode(source);
                    output = File.createTempFile("cr-wallpaper-", ".image", app.getFilesDir());
                    try (FileOutputStream stream = new FileOutputStream(output)) {
                        Bitmap.CompressFormat format = next.hasAlpha() ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
                        if (!next.compress(format, 90, stream)) throw new IOException("Encode failed");
                        stream.getFD().sync();
                    }
                    Files.move(output.toPath(), imageFile(app).toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                    current = next;
                    photoRevision++;
                    setBackdrop(app, Backdrop.PHOTO);
                    previousFile(app).delete();
                }
            } catch (ImageFailure cause) {
                error = cause.getMessage();
            } catch (SecurityException cause) {
                error = "Доступ к изображению отозван. Выбери его ещё раз.";
            } catch (OutOfMemoryError cause) {
                error = "На устройстве не хватает памяти. Выбери изображение меньшего размера.";
            } catch (IOException | RuntimeException cause) {
                error = "Не удалось прочитать или сохранить файл. Проверь, доступен ли он на устройстве.";
            } finally {
                if (source != null) source.delete();
                if (output != null) output.delete();
            }
            final String result = error;
            MAIN.post(() -> complete.accept(result));
        });
    }

    private static Bitmap decode(File source) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(source.getPath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0)
            throw new ImageFailure("Файл не распознан как изображение. Попробуй JPG или PNG.");
        long edge = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (edge > 2048L * options.inSampleSize) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap bitmap = BitmapFactory.decodeFile(source.getPath(), options);
        if (bitmap == null) throw new IOException("Unreadable image");
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            orientation = new ExifInterface(source.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, orientation);
        } catch (IOException ignored) { /* Many valid screen captures have no EXIF metadata. */ }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(270); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(270); break;
            default: return bitmap;
        }
        Bitmap oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (bitmap != oriented) bitmap.recycle();
        return oriented;
    }

    private static final class Wallpaper extends Drawable {
        final int dim;
        final boolean fit;
        Bitmap image;
        boolean ready;
        final int canvasColor;
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final RectF target = new RectF();
        int alpha = 255;
        Wallpaper(int percent, boolean fit, int canvasColor, Bitmap image) {
            dim = percent * 255 / 100;
            this.fit = fit;
            this.canvasColor = canvasColor;
            this.image = image;
            ready = image != null;
        }
        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            Bitmap bitmap = image;
            int save = canvas.save();
            canvas.clipRect(bounds);
            canvas.drawColor(canvasColor);
            if (bitmap != null) {
                float scaleX = (float) bounds.width() / bitmap.getWidth();
                float scaleY = (float) bounds.height() / bitmap.getHeight();
                float scale = fit ? Math.min(scaleX, scaleY) : Math.max(scaleX, scaleY);
                float w = bitmap.getWidth() * scale / 2, h = bitmap.getHeight() * scale / 2;
                float x = bounds.exactCenterX(), y = bounds.exactCenterY();
                target.set(x - w, y - h, x + w, y + h);
                paint.setAlpha(alpha);
                canvas.drawBitmap(bitmap, null, target, paint);
                canvas.drawARGB(dim, 0, 0, 0);
            }
            canvas.restoreToCount(save);
        }
        @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}

package ru.craftradar.mobile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/** Crossfades only the background image, keeping the character and controls on their own layers. */
final class EngineHomeBackground extends Drawable implements Drawable.Callback {
    record Source(LauncherAppearance.SceneKey scene, int canvas, String themeFile, long modified, long size) {}
    private record Entry(Source source, int dim, Drawable image) {}

    private Entry shown, incoming, latest;
    private long started;

    boolean matches(Source source, int dim) {
        return latest != null && latest.dim == dim && latest.source.equals(source);
    }

    Drawable requestedImage() { return latest.image; }

    void request(Source source, int dim, Drawable image) {
        Entry previous = latest;
        latest = new Entry(source, dim, image);
        image.setBounds(getBounds());
        image.setCallback(this);
        if (previous != null && previous != shown && previous != incoming) previous.image.setCallback(null);
        if (shown == null) shown = latest;
        invalidateSelf();
    }

    void snap() {
        if (incoming != null && incoming != latest) incoming.image.setCallback(null);
        incoming = null;
        settle(latest);
    }

    private void settle(Entry entry) {
        if (shown == entry) return;
        if (shown != null && shown != latest) shown.image.setCallback(null);
        shown = entry;
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        if (shown == null) return;
        long now = SystemClock.uptimeMillis();
        if (incoming == null && shown != latest && LauncherAppearance.backgroundReady(latest.image)) {
            if (shown.source.equals(latest.source)) {
                settle(latest); // Slider changes are continuous.
            } else {
                incoming = latest;
                started = now;
            }
        }
        float progress = Math.min(1f, (now - started) / 260f);
        if (incoming != null && progress >= 1f) {
            settle(incoming);
            incoming = null;
        }
        shown.image.draw(canvas);
        if (incoming != null) {
            float eased = progress * progress * (3f - 2f * progress);
            Rect bounds = getBounds();
            int layer = canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom,
                    Math.round(255f * eased));
            incoming.image.draw(canvas);
            canvas.restoreToCount(layer);
            invalidateSelf();
        }
    }

    @Override protected void onBoundsChange(Rect bounds) {
        if (shown != null) shown.image.setBounds(bounds);
        if (incoming != null) incoming.image.setBounds(bounds);
        if (latest != null) latest.image.setBounds(bounds);
    }

    @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
    @Override public void scheduleDrawable(Drawable who, Runnable task, long when) { scheduleSelf(task, when); }
    @Override public void unscheduleDrawable(Drawable who, Runnable task) { unscheduleSelf(task); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    @Override public void setAlpha(int ignored) {}
    @Override public void setColorFilter(ColorFilter ignored) {}
}

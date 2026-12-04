package ru.craftradar.mobile;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;

/** The smithy's painted room, with the live character rendered in front of it. */
final class WorkshopForgeBackdrop {
    private static Bitmap artwork;
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final RectF room = new RectF();
    private float hearthX, hearthY, hearthRadius;
    private int width, height;

    WorkshopForgeBackdrop(Resources resources) {
        if (artwork == null) artwork = BitmapFactory.decodeResource(resources, R.drawable.cr_smithy_workshop);
    }

    void resize(int w, int h) {
        if (artwork == null || w <= 0 || h <= 0) return;
        width = w;
        height = h;
        float scale = Math.max((float) w / artwork.getWidth(), (float) h / artwork.getHeight());
        float sw = artwork.getWidth() * scale, sh = artwork.getHeight() * scale;
        float x = (w - sw) / 2f, y = (h - sh) / 2f;
        room.set(x, y, x + sw, y + sh);
        hearthX = x + sw * .93f;
        hearthY = y + sh * .625f;
        hearthRadius = sw * .105f;
        light.setShader(new RadialGradient(hearthX, hearthY, hearthRadius,
                0xaaffbb60, 0x00ff8530, Shader.TileMode.CLAMP));
        shade.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x7d09111d, 0x0a0a1422, 0x3808111b},
                new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP));
    }

    boolean hearthVisible() {
        return !room.isEmpty() && hearthX - hearthRadius < width && hearthY + hearthRadius > 0
                && hearthY - hearthRadius < height;
    }

    boolean draw(Canvas canvas, boolean animate) {
        if (artwork == null || room.isEmpty()) return false;
        canvas.drawBitmap(artwork, null, room, imagePaint);
        if (hearthVisible()) {
            double phase = animate ? SystemClock.uptimeMillis() % 4500L * (2 * Math.PI / 4500) : 0;
            light.setAlpha(63 + (int) (Math.sin(phase) * 24));
            canvas.drawCircle(hearthX, hearthY, hearthRadius, light);
        }
        canvas.drawRect(0, 0, width, height, shade);
        return true;
    }
}

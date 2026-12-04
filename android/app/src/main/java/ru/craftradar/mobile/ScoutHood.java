package ru.craftradar.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** Pixel art shared by the workshop and the head overlay of the home model. */
public final class ScoutHood {
    private static final String[] FRONT = {
            ".xxxxxx.", "xm++++mx", "mmx..xmm", "xm....mx",
            "xm....mx", "xm....mx", "xx....xx", ".x....x."
    };
    private static final String[] SIDE = {
            ".xxxxxx.", "xmmmmmmx", "mm++++mm", "xmmmmmmx",
            "xmmmmmmx", "xmmmmmmx", "xxmmmmxx", ".xxxxxx."
    };
    private static final String[] TOP = {
            ".xxxxxx.", "xmmmmmmx", "xmmmmmmx", "xmm++mmx",
            "xmm++mmx", "xmmmmmmx", "xmmmmmmx", ".xxxxxx."
    };

    private ScoutHood() {}

    static void drawFront(Canvas canvas, Paint paint, float left, float top, float unit) {
        draw(canvas, paint, FRONT, left, top, unit);
    }

    /** Returns a preview bitmap. The original account atlas stays available for unequipping. */
    public static Bitmap overlay(Bitmap skin) {
        if (skin == null || skin.getWidth() % 64 != 0
                || (skin.getHeight() != skin.getWidth() && skin.getHeight() * 2 != skin.getWidth())) return skin;
        Bitmap preview = skin.copy(Bitmap.Config.ARGB_8888, true);
        if (preview == null) return skin;
        Canvas canvas = new Canvas(preview);
        int unit = skin.getWidth() / 64;
        Paint paint = new Paint();
        drawFront(canvas, paint, 40 * unit, 8 * unit, unit);
        draw(canvas, paint, SIDE, 32 * unit, 8 * unit, unit);
        draw(canvas, paint, SIDE, 48 * unit, 8 * unit, unit);
        draw(canvas, paint, SIDE, 56 * unit, 8 * unit, unit);
        draw(canvas, paint, TOP, 40 * unit, 0, unit);
        return preview;
    }

    private static void draw(Canvas canvas, Paint paint, String[] face, float left, float top, float unit) {
        for (int y = 0; y < face.length; y++) {
            for (int x = 0; x < face[y].length(); x++) {
                switch (face[y].charAt(x)) {
                    case 'x': paint.setColor(0xff24303c); break;
                    case 'm': paint.setColor(0xff8270da); break;
                    case '+': paint.setColor(0xffc0b7ec); break;
                    default: continue;
                }
                canvas.drawRect(left + x * unit, top + y * unit,
                        left + (x + 1) * unit, top + (y + 1) * unit, paint);
            }
        }
    }
}

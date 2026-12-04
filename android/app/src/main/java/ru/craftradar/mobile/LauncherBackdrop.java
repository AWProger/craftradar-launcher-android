package ru.craftradar.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** Stationary launcher scenery. Screen content scrolls on a separate layer. */
public final class LauncherBackdrop extends View {
    private static final long FRAME_MS = 33L;
    private static final float SCAN_CYCLE = 8f;
    private static final float TRAIL_START = 1f, TRAIL_DURATION = 1.5f;

    private final Paint effects = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF orbit = new RectF();
    private final Signal[] signals;
    private RadialGradient glow;
    private SweepGradient beam;
    private int accent;
    private boolean night;
    private boolean radarBackground;
    private boolean cavernBackground;
    private float centerX, centerY, radius;
    private float elapsed;
    private long previousFrame;

    private record Signal(float x, float y, float drift, float rise, float size, int phase) {}

    public LauncherBackdrop(Context context, AttributeSet attrs) {
        super(context, attrs);
        signals = new Signal[34];
        Random seed = new Random(2026);
        for (int i = 0; i < signals.length; i++) {
            signals[i] = new Signal(seed.nextFloat(), seed.nextFloat(), 0.008f + seed.nextFloat() * .007f,
                    .011f + seed.nextFloat() * .014f, 1.1f + seed.nextFloat() * 2.5f, seed.nextInt(24));
        }
    }

    void applyAppearance(int color, boolean dark, boolean defaultBackground) {
        radarBackground = defaultBackground;
        cavernBackground = LauncherAppearance.backdrop(getContext()) == LauncherAppearance.Backdrop.AMETHYST;
        if (accent != color || night != dark) {
            accent = color;
            night = dark;
            updateGeometry();
        }
        invalidate();
    }

    FrameLayout behind(View content) {
        FrameLayout host = new FrameLayout(getContext());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        refreshScene();
        host.addView(this, new FrameLayout.LayoutParams(-1, -1));
        host.addView(content, new FrameLayout.LayoutParams(-1, -1));
        return host;
    }

    void refreshScene() {
        Context context = getContext();
        Drawable wallpaper = LauncherAppearance.background(context);
        if (wallpaper == null) wallpaper = defaultWallpaper(context);
        boolean radar = wallpaper == null;
        if (radar) setBackgroundColor(LauncherAppearance.palette(context).canvas());
        else setBackground(wallpaper);
        applyAppearance(LauncherAppearance.accent(context), LauncherAppearance.dark(context), radar);
    }

    private static Drawable defaultWallpaper(Context context) {
        return null;
    }

    @Override protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        updateGeometry();
    }

    private void updateGeometry() {
        if (getWidth() == 0 || getHeight() == 0) return;
        centerX = getWidth() * .75f;
        centerY = getHeight() * .52f;
        radius = Math.min(getWidth() * .47f, getHeight() * .62f);
        orbit.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius);
        glow = new RadialGradient(centerX, centerY, radius * 1.65f,
                new int[]{tint(accent, night ? 84 : 77), tint(accent, night ? 30 : 28), tint(accent, 0)},
                new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP);
        beam = new SweepGradient(centerX, centerY,
                new int[]{tint(accent, 0), tint(accent, 0), tint(accent, 32), tint(accent, 99), tint(accent, 0)},
                new float[]{0f, .80f, .91f, .994f, 1f});
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (glow == null) return;
        boolean motion = LauncherAppearance.backgroundMotionEnabled(getContext());
        boolean animate = getWindowVisibility() == VISIBLE && isShown() && hasWindowFocus() && motion;
        long now = SystemClock.uptimeMillis();
        if (animate && previousFrame != 0) elapsed += (now - previousFrame) / 1000f;
        previousFrame = animate ? now : 0;
        float time = motion ? elapsed : 0f;

        if (radarBackground) drawRadar(canvas, time, motion);
        if (motion) {
            if (cavernBackground) drawCavernLights(canvas, time);
            else drawLightTrail(canvas, time);
        }
        if (animate) {
            long delay = cavernBackground ? 66L : FRAME_MS;
            if (!radarBackground && !cavernBackground) {
                // A custom picture is completely still between passes of the light.
                float phase = time % SCAN_CYCLE;
                float untilTrail = phase < TRAIL_START ? TRAIL_START - phase
                        : phase >= TRAIL_START + TRAIL_DURATION ? SCAN_CYCLE + TRAIL_START - phase : 0f;
                delay = Math.max(delay, Math.round(untilTrail * 1000f));
            }
            postInvalidateDelayed(delay);
        }
    }

    private void drawCavernLights(Canvas canvas, float time) {
        effects.setShader(null);
        effects.setStyle(Paint.Style.FILL);
        float width = getWidth(), height = getHeight();
        // Crystal dust rises on the left. Short, blue reflections flicker on the water.
        for (int i = 0; i < 12; i++) {
            Signal s = signals[i];
            boolean crystal = i < 7;
            float phase = (s.x() + time * (crystal ? .11f : .19f)) % 1f;
            float pulse = (float) Math.sin(Math.PI * phase);
            float x = crystal ? (.07f + .29f * s.y() + .015f * phase) * width
                    : (.39f + .55f * s.y() + .02f * phase) * width;
            float y = crystal ? (.62f + s.drift() * 9f - .16f * phase) * height
                    : (.65f + .19f * s.x()) * height;
            float size = dp(crystal ? 1.6f : 1f);
            effects.setColor(tint(crystal ? 0xffe6bcff : 0xff96eaff, Math.round(118f * pulse * pulse)));
            canvas.drawRect(x, y, x + (crystal ? size : size * (2f + 6f * pulse)), y + size, effects);
        }
    }

    private void drawLightTrail(Canvas canvas, float time) {
        float progress = (time % SCAN_CYCLE - TRAIL_START) / TRAIL_DURATION;
        if (progress <= 0f || progress >= 1f) return;
        float pixel = dp(3f);
        float head = -pixel * 12 + progress * (getWidth() + pixel * 44);
        float middle = getHeight() * .46f;
        float fade = (float) Math.sin(Math.PI * progress);
        effects.setShader(null);
        effects.setStyle(Paint.Style.FILL);
        for (int row = -2; row <= 2; row++) {
            int distance = Math.abs(row);
            float right = head - pixel * (distance * 4 + (row > 0 ? 2 : 0));
            float y = middle + row * pixel;
            effects.setColor(tint(accent, Math.round((radarBackground ? 78 : 45) * fade)));
            canvas.drawRect(right - pixel * (22 - distance * 6), y, right, y + pixel, effects);
            effects.setColor(tint(Color.WHITE, Math.round((radarBackground ? 92 : 56) * fade)));
            canvas.drawRect(right - pixel * 2, y, right, y + pixel, effects);
        }
    }

    private void drawRadar(Canvas canvas, float time, boolean motion) {
        effects.setStyle(Paint.Style.FILL);
        effects.setColor(Color.WHITE);
        effects.setShader(glow);
        canvas.drawRect(0, 0, getWidth(), getHeight(), effects);
        effects.setShader(null);
        effects.setStyle(Paint.Style.STROKE);
        effects.setStrokeWidth(dp(1f));
        effects.setColor(tint(accent, night ? 44 : 42));
        for (int i = 1; i <= 3; i++) canvas.drawCircle(centerX, centerY, radius * i / 3f, effects);
        effects.setColor(tint(accent, night ? 76 : 63));
        canvas.drawArc(orbit, 205, 54, false, effects);
        canvas.drawArc(orbit, 24, 34, false, effects);

        if (motion) drawScan(canvas, time);
        drawSignals(canvas, time);
    }

    private void drawScan(Canvas canvas, float time) {
        float cycle = time % SCAN_CYCLE;
        float angle = -122f + 360f * cycle / SCAN_CYCLE;
        canvas.save();
        canvas.rotate(angle, centerX, centerY);
        effects.setStyle(Paint.Style.FILL);
        effects.setColor(Color.WHITE);
        effects.setShader(beam);
        canvas.drawCircle(centerX, centerY, radius, effects);
        effects.setShader(null);
        canvas.restore();

        // Short, staggered returns behind the steady sweep mark each completed scan.
        effects.setStyle(Paint.Style.STROKE);
        effects.setStrokeWidth(dp(2f));
        for (int i = 0; i < 2; i++) {
            float progress = (cycle - 1.1f - i * .36f) / 1.5f;
            if (progress <= 0f || progress >= 1f) continue;
            effects.setColor(tint(accent, Math.round(88f * (float) Math.sin(Math.PI * progress))));
            canvas.drawCircle(centerX, centerY, radius * (.22f + .9f * progress), effects);
        }
    }

    private void drawSignals(Canvas canvas, float time) {
        effects.setStyle(Paint.Style.FILL);
        for (int i = 0; i < signals.length; i++) {
            Signal signal = signals[i];
            float x = (signal.x() + time * signal.drift()) % 1f;
            float y = 1f - (signal.y() + time * signal.rise()) % 1f;
            float edge = Math.min(1f, 10f * Math.min(Math.min(x, 1f - x), Math.min(y, 1f - y)));
            float pulse = .72f + .28f * (float) Math.sin(.8f * time + signal.phase());
            int color = i % 9 == 0 && night ? 0xffffc372 : accent;
            effects.setColor(tint(color, Math.round((night ? 170f : 123f) * edge * pulse)));
            float left = x * getWidth(), top = y * getHeight(), size = dp(signal.size());
            canvas.drawRect(left, top, left + size, top + size, effects);
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        previousFrame = 0;
        invalidate();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        previousFrame = 0;
        if (visible) invalidate();
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    private static int tint(int color, int alpha) { return (color & 0x00ffffff) | (alpha << 24); }
}

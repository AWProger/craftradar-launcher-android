package ru.craftradar.mobile;

import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import com.tungsten.fcl.R;

/** Native version of AppStartupSplash.vue for the FCL runtime check. */
public final class StartupRadar extends View {
    private static final int BACK = 0xff0b1014, BLUE = 0xff4c8dff, GREEN = 0xff4ade90;
    private static final String[] COMPONENTS = {"Java 21", "LWJGL", "Cacio 17", "JNA"};
    private static final RadialGradient GRID = new RadialGradient(0, 0, 100, 0xff121b28, BACK, Shader.TileMode.CLAMP);
    private static final SweepGradient BEAM = new SweepGradient(0, 0,
            new int[]{0x004c8dff, 0x004c8dff, 0x104c8dff, 0x6b4c8dff},
            new float[]{0f, 295f/360f, 310f/360f, 1f});
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable brand;
    private static final int SWEEP_MS = 2800, HOLD_MS = 700;
    private static boolean shownThisProcess;
    private final ValueAnimator scan = ValueAnimator.ofFloat(0f, SWEEP_MS + HOLD_MS);
    private final String status, complete;
    private boolean[] checked;
    private float angle, elapsed;
    private boolean started, dismissed, scanEnded;
    private Runnable launch;

    public StartupRadar(Context context, AttributeSet attrs) {
        super(context, attrs);
        brand = context.getDrawable(R.drawable.craftradar);
        status = context.getString(R.string.cr_startup_check);
        complete = context.getString(R.string.cr_startup_complete);
        setContentDescription("CraftRadar. " + status + ". " + context.getString(R.string.cr_startup_skip));
        setBackgroundColor(BACK);
        scan.setDuration(SWEEP_MS + HOLD_MS);
        scan.setInterpolator(new LinearInterpolator());
        scan.addUpdateListener(frame -> {
            elapsed = (float) frame.getAnimatedValue();
            angle = Math.min(1080f, elapsed * 1080f / SWEEP_MS);
            invalidate();
        });
        scan.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) {
                scanEnded = true;
                launchWhenReady();
            }
        });
        setOnClickListener(v -> dismiss());
    }

    public void begin() {
        if (shownThisProcess) return;
        shownThisProcess = true;
        if (!LauncherAppearance.motionEnabled(getContext())) return;
        setVisibility(VISIBLE);
    }

    public void launchAfterMotion(Runnable action) {
        if (getVisibility() != VISIBLE || dismissed || !LauncherAppearance.motionEnabled(getContext())) {
            action.run();
            return;
        }
        launch = action;
        launchWhenReady();
    }

    public boolean shouldRevealHome() {
        return getVisibility() == VISIBLE && !dismissed && LauncherAppearance.motionEnabled(getContext());
    }

    private void launchWhenReady() {
        if (scanEnded && launch != null && !dismissed) {
            Runnable action = launch;
            launch = null;
            action.run();
        }
    }

    private void dismiss() {
        dismissed = true;
        scan.cancel();
        animate().cancel();
        setVisibility(GONE);
        Runnable action = launch;
        launch = null;
        if (action != null) action.run();
    }

    public void checked(boolean java21, boolean lwjgl, boolean cacio17, boolean jna) {
        checked = new boolean[]{java21, lwjgl, cacio17, jna};
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        launch = null;
        scan.cancel();
        animate().cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!started) {
            started = true;
            scan.start();
        }
        float density = getResources().getDisplayMetrics().density;
        float sp = getResources().getDisplayMetrics().scaledDensity;
        float radius = Math.min(Math.min(getHeight() * .282f, getWidth() * .191f), 200 * density);
        float center = getHeight() * .49f;
        canvas.save();
        canvas.translate(getWidth() / 2f, center);
        canvas.scale(radius / 100f, radius / 100f);
        paint.setColor(0xffffffff);
        paint.setShader(GRID);
        canvas.drawCircle(0, 0, 100, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        for (int ring = 1; ring <= 4; ring++) {
            paint.setColor(ring == 4 ? 0x8c4c8dff : 0x444c8dff);
            canvas.drawCircle(0, 0, 25 * ring, paint);
        }
        for (int tick = 0; tick < 60; tick++) {
            if (tick % 5 == 0) {
                paint.setColor(0x244c8dff);
                canvas.drawLine(0, -8, 0, -100, paint);
            }
            paint.setColor(0x594c8dff);
            canvas.drawLine(0, tick % 5 == 0 ? -95 : -97.5f, 0, -100, paint);
            canvas.rotate(6);
        }
        paint.setStyle(Paint.Style.FILL);
        if (angle < 1080f) {
            canvas.save();
            canvas.rotate(angle - 90);
            paint.setColor(0xffffffff);
            paint.setShader(BEAM);
            canvas.drawCircle(0, 0, 100, paint);
            paint.setShader(null);
            paint.setColor(0xffcfe0ff);
            canvas.drawLine(0, 0, 100, 0, paint);
            canvas.restore();
        }
        if (checked != null) for (int i = 0; i < COMPONENTS.length; i++) {
            int crossing = 25 + i * 90;
            if (angle < crossing) continue;
            double radians = Math.toRadians(crossing);
            float distance = i % 2 == 0 ? 76f : 64f;
            float x = distance * (float)Math.sin(radians), y = -distance * (float)Math.cos(radians);
            float pulse = (elapsed - crossing * SWEEP_MS / 1080f) / 900f;
            if (checked[i] && pulse >= 0 && pulse < 1) {
                paint.setColor(GREEN);
                paint.setAlpha(Math.round(180 * (1 - pulse)));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(x, y, 3 + 9 * pulse, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(checked[i] ? 0x384ade90 : 0x385b6675);
            canvas.drawCircle(x, y, 7, paint);
            paint.setColor(checked[i] ? GREEN : 0xff91a0b0);
            canvas.drawCircle(x, y, 3, paint);
            paint.setTextAlign(x > 0 ? Paint.Align.LEFT : Paint.Align.RIGHT);
            paint.setTextSize(Math.min(16, 12 * sp * 100 / radius));
            canvas.drawText(COMPONENTS[i], x + (x > 0 ? 9 : -9), y + 3, paint);
        }
        paint.setColor(BLUE);
        canvas.drawCircle(0, 0, 3.2f, paint);
        paint.setColor(0xffe8eef4);
        canvas.drawCircle(0, 0, 1.4f, paint);
        canvas.restore();
        int inset = Math.round(16 * density), size = Math.round(24 * density);
        brand.setBounds(inset, inset, inset + size, inset + size);
        brand.draw(canvas);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(16 * sp);
        paint.setColor(0xffe8eef4);
        canvas.drawText("CraftRadar", inset + size + 8 * density, inset + size / 2f - (paint.descent() + paint.ascent()) / 2f, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(13 * sp);
        boolean finished = angle >= 1080 && checked != null;
        paint.setColor(finished ? GREEN : 0xff89b3ff);
        canvas.drawText(finished ? complete : status, getWidth() / 2f, center + radius + 26 * sp, paint);
        paint.setTypeface(Typeface.DEFAULT);
    }
}

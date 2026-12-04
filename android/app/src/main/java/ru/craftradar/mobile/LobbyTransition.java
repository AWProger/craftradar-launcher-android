package ru.craftradar.mobile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Briefly reveals the destination through a pixelated radar sweep. */
final class LobbyTransition extends View {
    private final Paint paint = new Paint();
    private final int surface;
    private final int accent;
    private final boolean returning;
    private ValueAnimator animation;
    private float progress;

    static void reveal(Window window, boolean returning) {
        if (window == null || !LauncherAppearance.motionEnabled(window.getContext())) return;
        if (!(window.findViewById(android.R.id.content) instanceof FrameLayout host)) return;
        View top = host.getChildAt(host.getChildCount() - 1);
        if (top instanceof LobbyTransition) host.removeView(top);
        LobbyTransition cover = new LobbyTransition(host.getContext(), returning);
        host.addView(cover, new FrameLayout.LayoutParams(-1, -1));
    }

    private LobbyTransition(Context context, boolean returning) {
        super(context);
        this.returning = returning;
        surface = LauncherAppearance.palette(context).canvas();
        accent = LauncherAppearance.accent(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
        // Consume a second tap on the previous screen's button during the reveal.
        setClickable(true);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0 || animation != null) return;
        animation = ValueAnimator.ofFloat(0f, 1f);
        animation.setDuration(returning ? 245 : 320);
        animation.setInterpolator(new DecelerateInterpolator(1.15f));
        animation.addUpdateListener(frame -> {
            progress = (float) frame.getAnimatedValue();
            invalidate();
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) {
                if (getParent() instanceof FrameLayout host) host.removeView(LobbyTransition.this);
            }
        });
        animation.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        int width = getWidth(), height = getHeight();
        // Draw four spans per row; the window behind this view stays live.
        int cell = Math.max(1, Math.round(Math.min(width, height) / 26f));
        float cx = width * .5f, cy = height * .48f;
        float radius = progress * ((float) Math.hypot(cx, Math.max(cy, height - cy)) + cell * 3);
        for (int y = 0; y < height; y += cell) {
            float dy = y + cell * .5f - cy;
            float square = radius * radius - dy * dy;
            paint.setColor(surface);
            if (square <= 0) {
                canvas.drawRect(0, y, width, y + cell, paint);
                continue;
            }
            float half = (float) Math.sqrt(square);
            int left = cell * Math.round((cx - half) / cell);
            int right = cell * Math.round((cx + half) / cell);
            canvas.drawRect(0, y, left, y + cell, paint);
            canvas.drawRect(right, y, width, y + cell, paint);
            paint.setColor(accent);
            paint.setAlpha(70 + ((y / cell) % 3) * 25);
            canvas.drawRect(left - cell, y, left, y + cell, paint);
            canvas.drawRect(right, y, right + cell, y + cell, paint);
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (animation != null) {
            animation.removeAllListeners();
            animation.removeAllUpdateListeners();
            animation.cancel();
        }
        super.onDetachedFromWindow();
    }
}

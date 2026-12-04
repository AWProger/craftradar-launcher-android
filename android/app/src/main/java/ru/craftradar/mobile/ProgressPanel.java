package ru.craftradar.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Shared preparation screen for the library and embedded game launcher. */
final class ProgressPanel extends LinearLayout {
    private final TextView message;
    private final ProgressBar gauge;

    ProgressPanel(Context context, String title) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(20), dp(12), dp(20), dp(24));
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff17334b, 0xff102034});
        surface.setCornerRadius(dp(22));
        surface.setStroke(dp(1), 0xff345b77);
        setBackground(surface);
        addView(new Radar(context), new LayoutParams(-1, dp(115)));
        TextView heading = line(title, 23, 0xffeff8ff);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        message = line("", 16, 0xffc7dae7);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        gauge = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        gauge.setProgressTintList(ColorStateList.valueOf(0xff75e4c9));
        gauge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(gauge, new LayoutParams(-1, dp(10)));
    }

    void update(String text, int done, int total) {
        if (!text.contentEquals(message.getText())) message.setText(text);
        gauge.setVisibility(total > 0 ? VISIBLE : GONE);
        if (total > 0) {
            gauge.setMax(total);
            gauge.setProgress(done, LauncherAppearance.motionEnabled(getContext()) && isShown());
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView line(String word, int size, int color) {
        TextView text = new TextView(getContext());
        text.setGravity(Gravity.CENTER);
        text.setTextColor(color);
        text.setTextSize(size);
        text.setText(word);
        text.setPadding(0, 0, 0, dp(8));
        addView(text);
        return text;
    }

    private static final class Radar extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        Radar(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float radius = Math.min(getWidth(), getHeight()) * .39f;
            if (radius <= 0) return;
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(radius / 50f, radius / 50f);
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0xff0f273b);
            canvas.drawCircle(0, 0, 50, ink);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(1.3f);
            ink.setColor(0xff38728a);
            for (int r = 16; r <= 50; r += 17) canvas.drawCircle(0, 0, r, ink);
            canvas.drawLine(-50, 0, 50, 0, ink);
            canvas.drawLine(0, -50, 0, 50, ink);
            boolean animate = LauncherAppearance.motionEnabled(getContext()) && isShown() && hasWindowFocus();
            float angle = animate ? (SystemClock.uptimeMillis() % 6000L) * .06f : -36f;
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0x444ad5b7);
            canvas.drawArc(-49, -49, 49, 49, angle - 48, 48, true, ink);
            double radians = Math.toRadians(angle);
            ink.setStrokeWidth(2);
            ink.setColor(0xff82edce);
            canvas.drawLine(0, 0, (float)Math.cos(radians) * 49, (float)Math.sin(radians) * 49, ink);
            canvas.drawRect(20, -23, 27, -16, ink);
            ink.setColor(0xffffc979);
            canvas.drawRect(-29, 13, -23, 19, ink);
            ink.setColor(0xffe6f4ff);
            canvas.drawCircle(0, 0, 3, ink);
            canvas.restore();
            if (animate) postInvalidateDelayed(32);
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate();
        }
    }
}

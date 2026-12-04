package ru.craftradar.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.inspector.WindowInspector;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Brief feedback in the current launcher window, including an open dialog. */
public final class CrNotice {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object TAG = new Object();

    private CrNotice() {}

    public static void show(Context context, int message, int duration) {
        show(context, context.getText(message), duration);
    }

    public static void show(Context context, CharSequence message, int duration) {
        show(context, null, message, duration);
    }

    public static void show(Dialog dialog, CharSequence message, int duration) {
        show(dialog.getContext(), dialog, message, duration);
    }

    private static void show(Context context, Dialog dialog, CharSequence message, int duration) {
        // Let the triggering click finish dismissing or opening its dialog first.
        MAIN.post(() -> {
            FrameLayout host = foregroundWindow(context, dialog);
            if (host == null) {
                Toast.makeText(context.getApplicationContext(), message, duration).show();
                return;
            }
            View previous = host.findViewWithTag(TAG);
            if (previous != null) host.removeView(previous);
            Context theme = host.getContext();
            float density = theme.getResources().getDisplayMetrics().density;
            int margin = Math.round(12 * density);
            Rect visible = new Rect();
            host.getWindowVisibleDisplayFrame(visible);
            int[] origin = new int[2];
            host.getLocationOnScreen(origin);
            LauncherAppearance.Palette palette = LauncherAppearance.palette(theme);
            GradientDrawable surface = new GradientDrawable();
            surface.setColor(palette.panel());
            surface.setStroke(Math.max(1, Math.round(density)), palette.border());
            surface.setCornerRadius(margin);

            TextView label = new TextView(theme);
            label.setTag(TAG);
            label.setTextSize(15);
            label.setTextColor(palette.text());
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setBackground(surface);
            label.setElevation(Math.round(5 * density));
            label.setPadding(margin, Math.round(8 * density), margin, Math.round(8 * density));
            label.setMinHeight(Math.round(42 * density));
            int available = Math.min(host.getWidth(), visible.width()) - 2 * margin;
            label.setMaxWidth(Math.max(1, Math.min(Math.round(420 * density), available)));
            Drawable radar = theme.getDrawable(R.drawable.craftradar);
            if (radar != null) {
                int size = Math.round(24 * density);
                radar.setBounds(0, 0, size, size);
                label.setCompoundDrawablesRelative(radar, null, null, null);
                label.setCompoundDrawablePadding(Math.round(8 * density));
            }
            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            layout.bottomMargin = margin + Math.max(0, origin[1] + host.getHeight() - visible.bottom);
            label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            host.addView(label, layout);
            label.setText(message);
            if (LauncherAppearance.motionEnabled(theme)) {
                label.setAlpha(.75f);
                label.setTranslationY(Math.round(4 * density));
                label.animate().alpha(1).translationY(0).setDuration(140).start();
            }
            int timeout = duration == Toast.LENGTH_LONG ? 5000 : 3500;
            AccessibilityManager access = theme.getSystemService(AccessibilityManager.class);
            if (Build.VERSION.SDK_INT >= 29 && access != null)
                timeout = access.getRecommendedTimeoutMillis(timeout, AccessibilityManager.FLAG_CONTENT_TEXT);
            label.postDelayed(() -> host.removeView(label), timeout);
        });
    }

    private static FrameLayout foregroundWindow(Context context, Dialog dialog) {
        if (dialog != null && dialog.isShowing() && dialog.getWindow() != null
                && dialog.getWindow().getDecorView() instanceof FrameLayout)
            return (FrameLayout) dialog.getWindow().getDecorView();
        Activity activity = null;
        for (Context current = context; current instanceof ContextWrapper; current = ((ContextWrapper) current).getBaseContext()) {
            if (current instanceof Activity) { activity = (Activity) current; break; }
        }
        View decor = activity == null ? null : activity.getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 29) {
            for (View root : WindowInspector.getGlobalWindowViews()) {
                // Dialogs have their own window token. Use the focused window on this display.
                if (root.hasWindowFocus() && root instanceof FrameLayout &&
                        (decor == null || decor.getDisplay() == null ||
                                root.getDisplay().getDisplayId() == decor.getDisplay().getDisplayId()))
                    return (FrameLayout) root;
            }
        }
        // A button can dismiss its dialog one frame before focus returns to the activity.
        if (decor instanceof FrameLayout && !activity.isFinishing() && !activity.isDestroyed()
                && decor.isAttachedToWindow() && decor.isShown() && decor.getWindowVisibility() == View.VISIBLE)
            return (FrameLayout) decor;
        return null;
    }
}

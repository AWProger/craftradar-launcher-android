package ru.craftradar.mobile;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

/** CraftRadar styling on standard cancelable, keyboard-aware Android dialogs. */
public final class CrDialogs extends AlertDialog.Builder {
    private final Context owner;
    private CharSequence heading;

    private CrDialogs(Context context) {
        super(context, android.R.style.Theme_Material_Dialog_Alert);
        owner = context;
    }

    public static CrDialogs builder(Context context) { return new CrDialogs(context); }

    @Override public CrDialogs setTitle(CharSequence title) { heading = title; return this; }
    @Override public CrDialogs setTitle(int title) { return setTitle(owner.getText(title)); }

    @Override public CrDialogs setView(View view) {
        if (view instanceof EditText) {
            EditText input = (EditText) view;
            FrameLayout row = new FrameLayout(getContext());
            row.setPadding(dp(20), dp(4), dp(20), dp(8));
            input.setTextColor(0xffedf3fb);
            input.setHintTextColor(0xff9aabc0);
            input.setPadding(dp(12), dp(4), dp(12), dp(4));
            input.setMinHeight(dp(48));
            input.setBackground(surface(0xff101721, 0xff516277, 10));
            row.addView(input, new FrameLayout.LayoutParams(-1, -2));
            super.setView(row);
        } else super.setView(view);
        return this;
    }

    @Override public AlertDialog create() {
        if (heading != null) {
            TextView title = new TextView(getContext());
            title.setText(heading);
            title.setTextSize(21);
            title.setTextColor(0xfff3f6fa);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setGravity(android.view.Gravity.CENTER_VERTICAL);
            Drawable radar = owner.getDrawable(R.drawable.craftradar);
            if (radar != null) {
                radar.setBounds(0, 0, dp(26), dp(26));
                title.setCompoundDrawablesRelative(radar, null, null, null);
                title.setCompoundDrawablePadding(dp(10));
            }
            title.setPadding(dp(20), dp(14), dp(20), dp(6));
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            setCustomTitle(title);
        }
        AlertDialog dialog = super.create();
        dialog.setOnShowListener(d -> {
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new InsetDrawable(surface(0xff19232f, 0xff405068, 16), dp(4)));
                window.setDimAmount(.60f);
            }
            if (dialog.getListView() != null) {
                dialog.getListView().setDividerHeight(dp(1));
                dialog.getListView().setPadding(dp(4), 0, dp(4), 0);
            }
            TextView message = dialog.findViewById(android.R.id.message);
            if (message != null) {
                message.setTextColor(0xffe2eaf5);
                message.setTextSize(16);
                message.setLineSpacing(dp(2), 1f);
            }
            for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                Button button = dialog.getButton(which);
                if (button == null || button.getVisibility() != View.VISIBLE) continue;
                boolean primary = which == AlertDialog.BUTTON_POSITIVE;
                button.setAllCaps(false);
                button.setMinHeight(dp(48));
                button.setSingleLine(false);
                ButtonArt.apply(button, primary);
                button.setPadding(dp(12), dp(3), dp(12), dp(3));
            }
        });
        return dialog;
    }

    private GradientDrawable surface(int fill, int border, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(radius));
        background.setStroke(dp(1), border);
        return background;
    }

    private int dp(int value) { return Math.round(value * owner.getResources().getDisplayMetrics().density); }
}

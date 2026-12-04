package ru.craftradar.mobile;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Illustrated section titles shared by the standalone launcher and the game manager. */
final class SectionArt {
    private SectionArt() {}

    static ImageView thumbnail(Context context, String section, int sizeDp) {
        int resource = switch (section) {
            case "servers" -> R.drawable.cr_scene_servers;
            case "downloads" -> R.drawable.cr_scene_downloads;
            case "storage" -> R.drawable.cr_scene_storage;
            case "profile" -> R.drawable.cr_scene_profile;
            case "wardrobe" -> R.drawable.cr_scene_wardrobe;
            case "store" -> R.drawable.cr_scene_store;
            case "chat" -> R.drawable.cr_scene_chat;
            case "appearance" -> R.drawable.cr_scene_appearance;
            case "tools" -> R.drawable.cr_scene_tools;
            default -> throw new IllegalArgumentException("Unknown launcher artwork: " + section);
        };
        ImageView art = new ImageView(context);
        art.setImageResource(resource);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(LauncherAppearance.palette(context).panel());
        mask.setCornerRadius(dp(context, 8));
        art.setBackground(mask);
        art.setClipToOutline(true);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int side = dp(context, sizeDp);
        art.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        return art;
    }

    static View header(Context context, String section, String title) {
        LauncherAppearance.Palette palette = LauncherAppearance.palette(context);
        FrameLayout band = new FrameLayout(context);
        GradientDrawable plate = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{palette.control(), palette.panel()});
        plate.setCornerRadius(dp(context, 12));
        plate.setStroke(dp(context, 1), palette.border());
        band.setBackground(plate);
        band.setClipToOutline(true);
        int panorama = switch (section) {
            case "servers" -> R.drawable.cr_scene_banner_servers;
            case "downloads" -> R.drawable.cr_scene_banner_downloads;
            case "storage" -> R.drawable.cr_scene_banner_storage;
            case "profile" -> R.drawable.cr_scene_banner_profile;
            case "tools" -> R.drawable.cr_scene_banner_tools;
            default -> throw new IllegalArgumentException("Unknown section banner: " + section);
        };
        ImageView art = new ImageView(context);
        art.setImageResource(panorama);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        band.addView(art, new FrameLayout.LayoutParams(-1, -1));
        View blend = new View(context);
        blend.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        boolean rtl = context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        blend.setBackground(new GradientDrawable(rtl ? GradientDrawable.Orientation.RIGHT_LEFT
                : GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xdb08101d, 0x8208101d, 0x1008101d}));
        band.addView(blend, new FrameLayout.LayoutParams(-1, -1));
        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextColor(0xfffafcff);
        heading.setTextSize(21);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        heading.setShadowLayer(dp(context, 3), 0, dp(context, 1), 0xff08101d);
        heading.setMinHeight(dp(context, 64));
        heading.setPaddingRelative(dp(context, 16), dp(context, 5), dp(context, 16), dp(context, 5));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        band.addView(heading, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = dp(context, 6);
        band.setLayoutParams(size);
        return band;
    }

    /** Keep adjacent secondary actions side by side only when their actual container fits. */
    static void pairActions(LinearLayout container, Button first, Button second) {
        pairActions(container, first, second, 460);
    }

    static void pairActions(LinearLayout container, Button first, Button second, int minWidthDp) {
        if (first.getParent() != container || second.getParent() != container) return;
        int at = container.indexOfChild(first);
        container.removeView(first);
        container.removeView(second);
        LinearLayout pair = new LinearLayout(container.getContext());
        container.addView(pair, at, new LinearLayout.LayoutParams(-1, -2));
        pair.addView(first);
        pair.addView(second);
        pair.setOrientation(LinearLayout.VERTICAL);
        pair.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right == left || right - left == oldRight - oldLeft) return;
            float scale = Math.max(1f, view.getResources().getConfiguration().fontScale);
            boolean wide = right - left >= dp(view.getContext(), Math.round(minWidthDp * scale));
            int gap = dp(view.getContext(), 6);
            pair.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(wide ? 0 : -1, -2, wide ? 1f : 0f);
            a.topMargin = gap;
            LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(a);
            if (wide) b.setMarginStart(gap);
            first.setLayoutParams(a);
            second.setLayoutParams(b);
        });
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}

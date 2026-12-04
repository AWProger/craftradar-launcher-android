package ru.craftradar.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import java.io.InputStream;
import java.io.IOException;

/** Recolours the hand-painted graphite relief without flattening its edges or covering button labels. */
public final class ButtonArt {
    private static final int ENABLED = android.R.attr.state_enabled;
    private static final int PRESSED = android.R.attr.state_pressed;
    private static final int FOCUSED = android.R.attr.state_focused;
    private static final int SELECTED = android.R.attr.state_selected;
    private static final int ACTIVATED = android.R.attr.state_activated;
    private static final int CHECKED = android.R.attr.state_checked;
    private static final int[][] STATES = {
            {-ENABLED}, {PRESSED, SELECTED}, {PRESSED, ACTIVATED}, {PRESSED, CHECKED},
            {PRESSED}, {FOCUSED, SELECTED}, {FOCUSED, ACTIVATED}, {FOCUSED, CHECKED},
            {FOCUSED}, {SELECTED}, {ACTIVATED}, {CHECKED}, {}
    };

    private ButtonArt() {}

    private record FaceKey(int resource, int color, boolean disabled) {}
    private record Face(Bitmap pixels, Rect padding) {}
    private static final LruCache<FaceKey, Face> FACES = new LruCache<>(32);

    private static Drawable paintedFace(Resources resources, int resource, int color, boolean disabled) {
        FaceKey key = new FaceKey(resource, color, disabled);
        Face face = FACES.get(key);
        if (face == null) {
            TypedValue value = new TypedValue();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inMutable = true;
            options.inScaled = false;
            Rect padding = new Rect();
            Bitmap bitmap;
            try (InputStream input = resources.openRawResource(resource, value)) {
                bitmap = BitmapFactory.decodeResourceStream(resources, value, input, padding, options);
            } catch (IOException error) {
                throw new IllegalStateException("Could not read button artwork", error);
            }
            int width = bitmap.getWidth(), height = bitmap.getHeight();
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            for (int i = 0; i < pixels.length; i++) {
                // The neutral centre of the graphite artwork has a grey value of 99.
                int relief = Math.round((Color.red(pixels[i]) - 99) * (disabled ? .18f : .52f));
                pixels[i] = Color.argb(Color.alpha(pixels[i]), channel(Color.red(color) + relief),
                        channel(Color.green(color) + relief), channel(Color.blue(color) + relief));
            }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
            face = new Face(bitmap, padding);
            FACES.put(key, face);
        }
        return new NinePatchDrawable(resources, face.pixels(), face.pixels().getNinePatchChunk(), face.padding(), null);
    }

    private static int channel(int value) { return Math.max(0, Math.min(255, value)); }

    public static void apply(Button button, boolean primary) {
        applyBackground(button, primary);
        button.setTextColor(foregroundColors(button.getContext(), primary));
    }

    public static void applyBackground(View view, boolean primary) {
        int start = view.getPaddingStart(), top = view.getPaddingTop();
        int end = view.getPaddingEnd(), bottom = view.getPaddingBottom();
        view.setBackgroundTintList(null);
        view.setBackground(background(view.getContext(), primary));
        view.setPaddingRelative(start, top, end, bottom);
    }

    public static int foreground(Context context, boolean primary) {
        return primary ? LauncherAppearance.onAccent(context) : LauncherAppearance.palette(context).text();
    }

    private static boolean contains(int[] state, int flag) {
        for (int value : state) if (value == flag) return true;
        return false;
    }

    private static boolean accentFace(int[] state, boolean primary) {
        return primary || contains(state, SELECTED) || contains(state, ACTIVATED) || contains(state, CHECKED);
    }

    public static ColorStateList foregroundColors(Context context, boolean primary) {
        LauncherAppearance.Palette palette = LauncherAppearance.palette(context);
        int onAccent = foreground(context, true);
        int[] colors = new int[STATES.length];
        for (int i = 0; i < STATES.length; i++) {
            int[] state = STATES[i];
            colors[i] = contains(state, -ENABLED) ? palette.muted()
                    : accentFace(state, primary) ? onAccent : palette.text();
        }
        return new ColorStateList(STATES, colors);
    }

    public static Drawable background(Context context, boolean primary) {
        LauncherAppearance.Palette palette = LauncherAppearance.palette(context);
        int accent = LauncherAppearance.accent(context);
        StateListDrawable selector = new StateListDrawable();
        for (int[] state : STATES) {
            boolean disabled = contains(state, -ENABLED);
            boolean pressed = contains(state, PRESSED);
            boolean featured = accentFace(state, primary) && !disabled;
            int color = disabled ? palette.panel() : featured ? accent : palette.control();
            Drawable face = paintedFace(context.getResources(), pressed ? R.drawable.cr_button_pressed
                    : R.drawable.cr_button_raised, color, disabled);
            if (contains(state, FOCUSED)) {
                GradientDrawable ring = new GradientDrawable();
                float density = context.getResources().getDisplayMetrics().density;
                ring.setColor(Color.TRANSPARENT);
                ring.setCornerRadius(5 * density);
                ring.setStroke(Math.max(2, Math.round(2 * density)),
                        featured ? foreground(context, true) : palette.text());
                face = new LayerDrawable(new Drawable[]{face, ring});
            }
            selector.addState(state, face);
        }
        return selector;
    }
}

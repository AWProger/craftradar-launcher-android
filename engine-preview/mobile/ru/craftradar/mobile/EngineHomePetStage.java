package ru.craftradar.mobile;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

/** Transparent sibling of the native skin viewer. Only the pet itself handles touches. */
public final class EngineHomePetStage extends FrameLayout {
    private final View pet;

    public EngineHomePetStage(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        pet = HomeCompanion.create(context);
        addView(pet, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        int width = getMeasuredWidth(), height = getMeasuredHeight();
        float density = getResources().getDisplayMetrics().density;
        int w = Math.min(width, Math.round(Math.min(96 * density, Math.max(48 * density, height * .32f))));
        int h = Math.min(height, Math.round(Math.min(72 * density, Math.max(48 * density, height * .24f))));
        pet.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left, height = bottom - top;
        int w = pet.getMeasuredWidth(), h = pet.getMeasuredHeight();
        int x = Math.max(0, Math.round((width - w) / 2f - Math.min(width * .29f, height * .29f)));
        int y = Math.max(0, Math.min(height - h, Math.round(height * .86f) - h));
        pet.layout(x, y, x + w, y + h);
    }
}

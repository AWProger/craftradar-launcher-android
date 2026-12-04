"""Keep FCL's selection handles visible over game content and active during a drag."""
from pathlib import Path
import sys


def replace_once(text, before, after):
    if text.count(before) != 1:
        raise ValueError("Unexpected FCL control selection hook: " + before)
    return text.replace(before, after, 1)


views = Path(sys.argv[1]) / "java/com/tungsten/fcl/control/view"
for name in ("ControlButton", "ControlDirection"):
    file = views / (name + ".java")
    text = file.read_text(encoding="utf-8")
    text = replace_once(text, "        this.selected = selected;",
                        "        super.setSelected(selected);\n        this.selected = selected;")
    text = replace_once(text, "int color = ThemeEngine.getInstance().getTheme().getColor();",
                        "int color = 0xff90d7ff;")
    start = text.index("        if (selected &&", text.index("protected void onDraw("))
    end = text.index("        }", start)
    condition = text[start:text.index("{", start) + 1]
    # Direction uses child views for its rocker and buttons. Paint its outline last.
    draw = "" if name == "ControlButton" else """    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
"""
    text = text[:start] + draw + condition + """
            float density = getResources().getDisplayMetrics().density;
            float inset = Math.min(2 * density, Math.min(getWidth(), getHeight()) / 4f);
            float right = getWidth() - inset, bottom = getHeight() - inset;
            // A dark under-stroke and light inner stroke remain legible on snow and in caves.
            selectedPaint.setColor(0xff162435);
            selectedPaint.setStrokeWidth(2 * inset);
            canvas.drawRect(inset, inset, right, bottom, selectedPaint);
            selectedPaint.setColor(handlePaint.getColor());
            selectedPaint.setStrokeWidth(inset);
            canvas.drawRect(inset, inset, right, bottom, selectedPaint);
            float handle = ConvertUtils.dip2px(getContext(), HANDLE_VISUAL_DP);
            canvas.drawRect(0, 0, handle, handle, handlePaint);
            canvas.drawRect(getWidth() - handle, getHeight() - handle, getWidth(), getHeight(), handlePaint);
""" + text[end:]
    text = replace_once(text, "    private static final float SELECT_GAP_DP = 4f;",
                        "    private boolean draggingInEditor;")
    text = replace_once(text, "                    downRawX = event.getRawX();",
                        "                    draggingInEditor = false;\n                    downRawX = event.getRawX();")
    text = replace_once(text, "                case MotionEvent.ACTION_MOVE:\n                    if (resizing)", """                case MotionEvent.ACTION_MOVE:
                    if (!resizing && !draggingInEditor) {
                        int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (Math.abs(event.getRawX() - downRawX) <= slop &&
                                Math.abs(event.getRawY() - downRawY) <= slop) break;
                        draggingInEditor = true;
                        menu.getViewManager().selectView(this);
                        menu.getViewManager().hideEditBar();
                    }
                    if (resizing)""")
    text = replace_once(text, """                    if (System.currentTimeMillis() - downTime <= 100
                            && Math.abs(event.getX() - downX) <= 10
                            && Math.abs(event.getY() - downY) <= 10) {
                        setX(positionX);""",
                        """                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        setX(positionX);
                        setY(positionY);
                        menu.getViewManager().showEditBar(this);
                        break;
                    }
                    if (!draggingInEditor) {
                        setX(positionX);""")
    file.write_text(text, encoding="utf-8")

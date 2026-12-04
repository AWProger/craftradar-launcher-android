package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.tungsten.fcl.R;
import com.tungsten.fcl.setting.Controller;
import com.tungsten.fcl.setting.Controllers;
import com.tungsten.fcl.setting.Profile;
import com.tungsten.fcl.setting.Profiles;

import java.io.IOException;

/** Practice from the launcher and open FCL's real version settings or layout editor. */
public final class EngineTouchGuide {
    private EngineTouchGuide() {}

    public static void show(Activity activity) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        LinearLayout content = column(activity);
        content.setPadding(dp(activity, 16), 0, dp(activity, 16), dp(activity, 10));
        scroll.addView(content);
        AlertDialog guide = CrDialogs.builder(activity).setTitle("Экранные кнопки")
                .setView(scroll).setNegativeButton("Готово", null).create();

        TextView hint = text(activity, "Проверь, как кнопки выглядят поверх игры.", 14);
        content.addView(hint);

        LinearLayout preview = new LinearLayout(activity);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(dp(activity, 8), dp(activity, 5), dp(activity, 8), dp(activity, 5));
        content.addView(preview, new LinearLayout.LayoutParams(-1, -2));
        updateScene(activity, preview, true);

        TextView feedback = text(activity, "Попробуй стик, обзор и кнопки действий.", 14);
        feedback.setMinimumHeight(dp(activity, 32));
        feedback.setGravity(Gravity.CENTER_VERTICAL);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout movement = column(activity);
        preview.addView(movement, new LinearLayout.LayoutParams(dp(activity, 104), -2));
        addPracticeButton(movement, "▲", "Двигаться вперёд", feedback);
        LinearLayout sides = new LinearLayout(activity);
        movement.addView(sides);
        addPracticeButton(sides, "◀", "Двигаться влево", feedback);
        addPracticeButton(sides, "▶", "Двигаться вправо", feedback);
        addPracticeButton(movement, "▼", "Двигаться назад", feedback);

        TextView look = text(activity, "Проведи\nдля обзора", 15);
        look.setGravity(Gravity.CENTER);
        look.setMinHeight(dp(activity, 76));
        look.setBackground(presetButton(activity));
        look.setContentDescription("Обзор. Проведи пальцем или коснись для пробы");
        look.setOnClickListener(v -> feedback.setText("Обзор: проведи пальцем по пустой части экрана игры."));
        look.setOnTouchListener(new View.OnTouchListener() {
            private float startX, startY;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        view.setPressed(true);
                        view.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        return true;
                    case MotionEvent.ACTION_UP:
                        view.setPressed(false);
                        float x = event.getX() - startX;
                        float y = event.getY() - startY;
                        if (Math.max(Math.abs(x), Math.abs(y)) < dp(activity, 12)) {
                            view.performClick();
                        } else {
                            String direction = Math.abs(x) >= Math.abs(y) ? (x > 0 ? "вправо" : "влево")
                                    : (y > 0 ? "вниз" : "вверх");
                            feedback.setText("Поворот камеры " + direction);
                        }
                        view.getParent().requestDisallowInterceptTouchEvent(false);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        view.setPressed(false);
                        view.getParent().requestDisallowInterceptTouchEvent(false);
                        return true;
                    default:
                        return false;
                }
            }
        });
        LinearLayout.LayoutParams arena = new LinearLayout.LayoutParams(0, -2, 1);
        arena.setMargins(dp(activity, 5), 0, dp(activity, 5), 0);
        preview.addView(look, arena);

        LinearLayout actions = column(activity);
        preview.addView(actions, new LinearLayout.LayoutParams(dp(activity, 74), -2));
        addPracticeButton(actions, "Удар", "Атака или разрушение блока", feedback);
        addPracticeButton(actions, "Прыг", "Прыжок", feedback);
        addPracticeButton(actions, "Вещи", "Открытие инвентаря", feedback);
        content.addView(feedback);

        addAction(content, "Показать тёмную сцену", v -> {
            Button lighting = (Button) v;
            boolean showBright = lighting.isSelected();
            updateScene(activity, preview, showBright);
            lighting.setSelected(!showBright);
            lighting.setText(showBright ? "Показать тёмную сцену" : "Показать светлую сцену");
        });
        content.addView(text(activity, "Для игры открой настройки своей сборки. Включи «Отдельные настройки» и выбери «Контроллер» → «CraftRadar · Контрастная».", 14));
        addAction(content, "Настройки выбранной сборки", v -> openVersionSettings(activity, guide));
        content.addView(text(activity, "В редакторе можно создать копию раскладки, передвинуть кнопки, изменить их размер, цвет и прозрачность.", 14));
        addAction(content, "Открыть раскладки", v -> {
            guide.dismiss();
            openTool(activity, "CONTROLS");
        });
        content.addView(text(activity, "Во время игры открой меню → «Настроить кнопки». Тяни выбранную кнопку за середину, чтобы передвинуть, или за угол, чтобы изменить размер. «Сохранить» обновит текущую раскладку. «Отмена» вернёт исходную.", 14));
        content.addView(text(activity, "Чтобы примерить готовое управление поверх игры, открой «Раскладка» → «Выбрать раскладку». Нажми «Применить», чтобы выбрать её для этой сборки, или «Раскладка» → «Вернуться к своей раскладке», чтобы продолжить свои правки. Здесь же можно сохранить копию и обменяться файлом с другом.", 14));
        addAction(content, "Восстановить контрастную раскладку", v -> confirmRestore(activity, guide));
        guide.show();
    }

    private static void openVersionSettings(Activity activity, AlertDialog guide) {
        Profile profile = Profiles.getSelectedProfile();
        String version = profile == null ? null : profile.getSelectedVersion();
        if (version == null || !profile.getRepository().hasVersion(version)) {
            CrNotice.show(guide, "Сначала выбери установленную сборку Minecraft.", Toast.LENGTH_SHORT);
            return;
        }
        guide.dismiss();
        openTool(activity, "INSTALLATIONS");
        activity.findViewById(R.id.manage).post(() -> {
            if (activity.isFinishing() || activity.isDestroyed() || Profiles.getSelectedProfile() != profile
                    || !version.equals(profile.getSelectedVersion())) return;
            com.tungsten.fcl.activity.MainActivity manager = (com.tungsten.fcl.activity.MainActivity) activity;
            manager.getUiManager().getManageUI().showPage(0);
        });
    }

    private static void confirmRestore(Activity activity, AlertDialog guide) {
        CrDialogs.builder(activity).setTitle("Чистая контрастная раскладка")
                .setMessage("CraftRadar добавит новую копию в список раскладок. Выбери её в настройках сборки.")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Добавить копию", (dialog, button) -> {
                    try {
                        Controller copy = Controllers.addCraftRadarContrastCopy();
                        guide.dismiss();
                        openTool(activity, "CONTROLS");
                        CrNotice.show(activity, "Раскладка добавлена · " + copy.getName(), Toast.LENGTH_SHORT);
                    } catch (IOException | RuntimeException error) {
                        CrNotice.show(activity, "Не удалось восстановить раскладку. Попробуй снова.", Toast.LENGTH_LONG);
                    }
                }).show();
    }

    private static void openTool(Activity activity, String section) {
        Intent route = EngineHandoff.open(activity, null).putExtra(EngineNavigation.SECTION, section);
        ((com.tungsten.fcl.activity.MainActivity) activity).openCraftRadarTool(route);
    }

    private static void addPracticeButton(LinearLayout parent, String label, String meaning, TextView feedback) {
        Activity activity = (Activity) parent.getContext();
        Button button = button(activity, label);
        button.setBackground(presetButton(activity));
        button.setPadding(0, 0, 0, 0);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(meaning);
        button.setOnClickListener(v -> feedback.setText(meaning));
        LinearLayout.LayoutParams size = parent.getOrientation() == LinearLayout.VERTICAL
                ? new LinearLayout.LayoutParams(-1, dp(activity, 48))
                : new LinearLayout.LayoutParams(0, dp(activity, 48), 1);
        size.setMargins(dp(activity, 2), 0, dp(activity, 2), dp(activity, 2));
        parent.addView(button, size);
    }

    private static void addAction(LinearLayout parent, String label, View.OnClickListener action) {
        Activity activity = (Activity) parent.getContext();
        Button button = button(activity, label);
        ButtonArt.apply(button, false);
        button.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 4));
        button.setOnClickListener(action);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.setMargins(0, dp(activity, 5), 0, dp(activity, 5));
        parent.addView(button, size);
    }

    private static void updateScene(Activity activity, View view, boolean bright) {
        GradientDrawable scene = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                bright ? new int[]{0xffa4d8ff, 0xff5eb078} : new int[]{0xff182940, 0xff122128});
        scene.setCornerRadius(dp(activity, 12));
        view.setBackground(scene);
    }

    private static Button button(Activity activity, String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setMinHeight(dp(activity, 48));
        return button;
    }

    private static RippleDrawable presetButton(Activity activity) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(activity, 9));
        fill.setColor(0xc8182230);
        fill.setStroke(dp(activity, 2), 0xe0e2eefc);
        int[][] states = {{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}};
        return new RippleDrawable(new ColorStateList(states, new int[]{0x80ffd06b, 0x80ffd06b, Color.TRANSPARENT}), fill, null);
    }

    private static TextView text(Activity activity, String content, int size) {
        TextView view = new TextView(activity);
        view.setText(content);
        view.setTextColor(0xffedf5ff);
        view.setTextSize(size);
        return view;
    }

    private static LinearLayout column(Activity activity) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}

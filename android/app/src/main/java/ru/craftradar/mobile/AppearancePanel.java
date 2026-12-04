package ru.craftradar.mobile;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Appearance editor for settings and files explicitly selected on the device. */
public final class AppearancePanel {
    public static final int REQUEST_IMAGE = 0x4357;
    private static final int REQUEST_DESKTOP_THEME = 0x4358;
    private static final ExecutorService THEME_READER = Executors.newSingleThreadExecutor();

    private AppearancePanel() {}

    private static final String[] SECTIONS = {"Фон", "Цвета", "Движение"};
    private static final java.util.WeakHashMap<Activity, EditorState> EDITORS = new java.util.WeakHashMap<>();
    private static final class EditorState {
        int section;
        final int[] scroll = new int[SECTIONS.length];
        java.lang.ref.WeakReference<FrameLayout> landscape;
        LauncherAppearance.SceneKey sceneKey;
        Bitmap outgoing;
    }

    static void captureSceneChange(Activity owner) {
        EditorState editor = EDITORS.get(owner);
        if (editor == null) return;
        editor.outgoing = null;
        if (!LauncherAppearance.backgroundMotionEnabled(owner) || LauncherAppearance.sceneKey(owner).equals(editor.sceneKey)) return;
        FrameLayout landscape = editor.landscape == null ? null : editor.landscape.get();
        if (landscape == null || !landscape.isShown() || landscape.getWidth() == 0 || landscape.getHeight() == 0) return;
        float scale = Math.min(1f, 900f / Math.max(landscape.getWidth(), landscape.getHeight()));
        Bitmap pixels = Bitmap.createBitmap(Math.max(1, Math.round(landscape.getWidth() * scale)),
                Math.max(1, Math.round(landscape.getHeight() * scale)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(pixels);
        canvas.scale(scale, scale);
        landscape.draw(canvas);
        editor.outgoing = pixels;
    }

    private static void dissolve(FrameLayout landscape, View incoming, Bitmap previous) {
        ImageView cover = new ImageView(landscape.getContext());
        cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cover.setScaleType(ImageView.ScaleType.FIT_XY);
        cover.setImageBitmap(previous);
        landscape.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        cover.postOnAnimation(new Runnable() {
            public void run() {
                if (!cover.isAttachedToWindow()) return;
                if (!LauncherAppearance.backgroundReady(incoming.getBackground())) {
                    cover.postOnAnimation(this);
                    return;
                }
                cover.animate().alpha(0f).setDuration(320)
                        .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                        .withEndAction(() -> landscape.removeView(cover)).start();
            }
        });
    }

    public static void show(Activity activity, LinearLayout host, Runnable onChanged) {
        show(activity, host, onChanged, null);
    }

    public static void show(Activity activity, LinearLayout host, Runnable onChanged,
                            java.util.function.Supplier<View> gameBackdrop) {
        EditorState editor = EDITORS.computeIfAbsent(activity, owner -> new EditorState());
        Configuration config = activity.getResources().getConfiguration();
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE
                && config.screenWidthDp >= 520 * Math.max(1f, config.fontScale);
        ScrollView parent = host.getParent() instanceof ScrollView ? (ScrollView)host.getParent() : null;
        if (parent != null) parent.setFillViewport(true);
        host.setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6));
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        host.addView(row, new LinearLayout.LayoutParams(-1, -2));

        LauncherAppearance.Palette palette = LauncherAppearance.palette(activity);
        LauncherAppearance.Backdrop mode = LauncherAppearance.backdrop(activity);
        LinearLayout sample = column(activity);
        sample.setBackground(surface(activity, palette.panel()));
        sample.setPadding(dp(activity, 8), dp(activity, 3), dp(activity, 8), dp(activity, 5));
        row.addView(sample, wide ? new LinearLayout.LayoutParams(0, -1, .84f) : new LinearLayout.LayoutParams(-1, -2));
        LinearLayout previewHeading = new LinearLayout(activity);
        previewHeading.setGravity(Gravity.CENTER_VERTICAL);
        int artSize = config.screenHeightDp < 360 ? 28 : 34;
        LinearLayout.LayoutParams previewArt = new LinearLayout.LayoutParams(dp(activity, artSize), dp(activity, artSize));
        previewArt.setMarginEnd(dp(activity, 8));
        previewHeading.addView(SectionArt.thumbnail(activity, "appearance", artSize), previewArt);
        previewHeading.addView(heading(activity, "Предпросмотр"), new LinearLayout.LayoutParams(0, -2, 1));
        sample.addView(previewHeading);
        FrameLayout stage = new FrameLayout(activity);
        stage.setClipToOutline(true);
        stage.setBackground(surface(activity, palette.canvas()));
        int sceneHeight = wide ? Math.max(104, Math.min(196, config.screenHeightDp - 160)) : 108;
        sample.addView(stage, new LinearLayout.LayoutParams(-1, dp(activity, sceneHeight)));
        FrameLayout landscape = new FrameLayout(activity);
        stage.addView(landscape, new FrameLayout.LayoutParams(-1, -1));
        View image = new View(activity);
        landscape.addView(image, new FrameLayout.LayoutParams(-1, -1));
        preview(activity, image, LauncherAppearance.dimPercent(activity));
        if (gameBackdrop != null) landscape.addView(gameBackdrop.get(), new FrameLayout.LayoutParams(-1, -1));
        editor.landscape = new java.lang.ref.WeakReference<>(landscape);
        editor.sceneKey = LauncherAppearance.sceneKey(activity);
        if (editor.outgoing != null) {
            dissolve(landscape, image, editor.outgoing);
            editor.outgoing = null;
        }
        int skinId = activity.getResources().getIdentifier("lobby_skin", "drawable", activity.getPackageName());
        android.graphics.Bitmap steve = skinId == 0 ? null : android.graphics.BitmapFactory.decodeResource(activity.getResources(), skinId);
        LobbyHeader.Avatar figure = new LobbyHeader.Avatar(activity, steve);
        figure.setFocusable(false);
        figure.setClickable(false);
        figure.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stage.addView(figure, new FrameLayout.LayoutParams(-1, -1));
        LobbySkin.bind(figure, LauncherChatPanel.currentOwner(activity), texture -> {
            figure.skin = texture.skin == null ? steve : texture.skin;
            figure.slim = texture.slim;
            figure.invalidate();
        });
        TextView accent = text(activity, "CraftRadar", 13);
        int color = LauncherAppearance.accent(activity);
        accent.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        accent.setPadding(dp(activity, 8), dp(activity, 3), dp(activity, 8), dp(activity, 3));
        accent.setTextColor(LauncherAppearance.onAccent(activity));
        accent.setBackground(surface(activity, color));
        FrameLayout.LayoutParams stamp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
        stamp.setMarginStart(dp(activity, 6));
        stamp.bottomMargin = dp(activity, 6);
        stage.addView(accent, stamp);
        TextView selection = text(activity, mode.title + " · " + themeName(LauncherAppearance.themeMode(activity)), 14);
        selection.setTextColor(palette.muted());
        selection.setPadding(0, dp(activity, 4), 0, dp(activity, 4));
        sample.addView(selection);

        LinearLayout editorColumn = column(activity);
        editorColumn.setBackground(surface(activity, palette.panel()));
        editorColumn.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4));
        LinearLayout.LayoutParams editorSize = wide ? new LinearLayout.LayoutParams(0, -1, 1.16f) : new LinearLayout.LayoutParams(-1, -2);
        editorSize.setMarginStart(wide ? dp(activity, 12) : 0);
        editorSize.topMargin = wide ? 0 : dp(activity, 6);
        row.addView(editorColumn, editorSize);
        LinearLayout tabs = new LinearLayout(activity);
        editorColumn.addView(tabs);
        LinearLayout settings = column(activity);
        ScrollView pane = new ScrollView(activity);
        if (wide) {
            pane.setFillViewport(true);
            pane.addView(settings);
            editorColumn.addView(pane, new LinearLayout.LayoutParams(-1, 0, 1));
            int section = editor.section;
            pane.setOnScrollChangeListener((View v, int x, int y, int oldX, int oldY) -> editor.scroll[section] = y);
            int restoreY = editor.scroll[section];
            pane.post(() -> pane.scrollTo(0, restoreY));
            if (parent != null) {
                Runnable sizeToWindow = () -> {
                    int available = parent.getHeight() - row.getTop() - host.getPaddingBottom();
                    int height = Math.max(dp(activity, 145), available);
                    if (parent.getHeight() > 0 && row.getLayoutParams().height != height) {
                        row.getLayoutParams().height = height;
                        row.requestLayout();
                    }
                };
                View.OnLayoutChangeListener resize = (v, l, t, r, b, pl, pt, pr, pb) -> sizeToWindow.run();
                parent.addOnLayoutChangeListener(resize);
                row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    public void onViewAttachedToWindow(View v) {}
                    public void onViewDetachedFromWindow(View v) { parent.removeOnLayoutChangeListener(resize); }
                });
                row.post(sizeToWindow);
            } else row.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(activity, Math.max(200, config.screenHeightDp - 70))));
        } else editorColumn.addView(settings);

        for (int i = 0; i < SECTIONS.length; i++) {
            final int index = i;
            Button tab = button(activity, SECTIONS[i]);
            boolean active = index == editor.section;
            tab.setSelected(active);
            tab.setPadding(dp(activity, 3), 0, dp(activity, 3), 0);
            tab.setMinWidth(0);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
            size.setMarginEnd(i == SECTIONS.length - 1 ? 0 : dp(activity, 4));
            tabs.addView(tab, size);
            tab.setOnClickListener(v -> {
                if (editor.section == index) return;
                editor.section = index;
                host.removeView(row);
                show(activity, host, onChanged, gameBackdrop);
            });
        }
        if (editor.section == 0) backgroundSettings(activity, settings, image, mode, onChanged);
        else if (editor.section == 1) colorSettings(activity, settings, onChanged);
        else motionSettings(activity, settings, onChanged);
    }

    private static TextView heading(Activity owner, String name) {
        TextView title = text(owner, name, 17);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(0, dp(owner, 5), 0, dp(owner, 5));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        return title;
    }

    private static LinearLayout column(Activity owner) {
        LinearLayout column = new LinearLayout(owner);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private static void backgroundSettings(Activity owner, LinearLayout settings, View image,
                                           LauncherAppearance.Backdrop mode, Runnable onChanged) {
        boolean saved = LauncherAppearance.hasPhoto(owner);
        settings.addView(heading(owner, "Источник фона"));
        LinearLayout pair = null;
        int n = 0;
        for (LauncherAppearance.Backdrop choice : LauncherAppearance.Backdrop.values()) {
            if (n++ % 2 == 0) {
                pair = new LinearLayout(owner);
                settings.addView(pair);
            }
            Button option = button(owner, choice.title);
            boolean selected = choice == mode;
            option.setSelected(selected);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
            size.setMarginEnd(dp(owner, 4));
            size.bottomMargin = dp(owner, 4);
            pair.addView(option, size);
            option.setOnClickListener(v -> {
                if (choice == LauncherAppearance.Backdrop.PHOTO && !saved) choosePhoto(owner);
                else if (choice != mode) { LauncherAppearance.setBackdrop(owner, choice); onChanged.run(); }
            });
        }
        if (mode == LauncherAppearance.Backdrop.SOLID) {
            int color = LauncherAppearance.solidColor(owner);
            Button pick = button(owner, "Цвет фона · " + hexColor(color));
            pick.setOnClickListener(v -> chooseColor(owner, "Цвет фона", color, value -> {
                LauncherAppearance.setSolidColor(owner, value);
                onChanged.run();
            }));
            settings.addView(pick);
        }
        if (mode == LauncherAppearance.Backdrop.PHOTO) {
            Button choose = button(owner, "Заменить изображение");
            choose.setOnClickListener(v -> choosePhoto(owner));
            settings.addView(choose);
            RadioGroup sizing = new RadioGroup(owner);
            sizing.setOrientation(RadioGroup.HORIZONTAL);
            addChoice(owner, sizing, "Заполнить", !LauncherAppearance.fitWallpaper(owner), () -> {
                LauncherAppearance.setFitWallpaper(owner, false);
                onChanged.run();
            });
            addChoice(owner, sizing, "Вместить", LauncherAppearance.fitWallpaper(owner), () -> {
                LauncherAppearance.setFitWallpaper(owner, true);
                onChanged.run();
            });
            settings.addView(sizing);
        }
        if (mode == LauncherAppearance.Backdrop.PHOTO || mode == LauncherAppearance.Backdrop.AMETHYST) {
            int current = LauncherAppearance.dimPercent(owner);
            TextView dim = text(owner, "Затемнение · " + current + "%", 16);
            settings.addView(dim);
            SeekBar slider = new SeekBar(owner);
            slider.setContentDescription("Затемнение фона");
            slider.setMax(100);
            slider.setProgress(current);
            slider.setMinimumHeight(dp(owner, 48));
            slider.setProgressTintList(ColorStateList.valueOf(LauncherAppearance.accent(owner)));
            slider.setThumbTintList(ColorStateList.valueOf(LauncherAppearance.accent(owner)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                boolean dragging;
                @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
                @Override public void onProgressChanged(SeekBar bar, int percent, boolean user) {
                    if (!user) return;
                    dim.setText("Затемнение · " + percent + "%");
                    preview(owner, image, percent);
                    if (!dragging) save(percent);
                }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    dragging = false;
                    save(bar.getProgress());
                }
                private void save(int percent) {
                    if (percent == LauncherAppearance.dimPercent(owner)) return;
                    LauncherAppearance.setDim(owner, percent);
                    onChanged.run();
                }
            });
            settings.addView(slider);
        }
        if (mode == LauncherAppearance.Backdrop.PHOTO) {
            Button remove = button(owner, "Убрать фон");
            remove.setOnClickListener(v -> CrDialogs.builder(owner).setTitle("Удалить сохранённое фото?")
                    .setMessage("Для временной смены выберите другой источник фона.")
                    .setNegativeButton("Отмена", null).setPositiveButton("Удалить", (dialog, which) -> {
                        remove.setEnabled(false);
                        LauncherAppearance.replace(owner, null, success -> {
                            if (owner.isDestroyed() || owner.isFinishing()) return;
                            remove.setEnabled(true);
                            if (success) onChanged.run(); else message(owner, "Не удалось убрать фон.");
                        });
                    }).show());
            settings.addView(remove);
        }
    }

    private static void choosePhoto(Activity owner) {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { owner.startActivityForResult(picker, REQUEST_IMAGE); }
        catch (ActivityNotFoundException missing) {
            Intent gallery = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { owner.startActivityForResult(gallery, REQUEST_IMAGE); }
            catch (ActivityNotFoundException e) { message(owner, "На устройстве нет приложения для выбора изображений."); }
        }
    }

    private static void colorSettings(Activity activity, LinearLayout settings, Runnable onChanged) {
        Button theme = button(activity, "Тема лаунчера · " + themeName(LauncherAppearance.themeMode(activity)));
        theme.setOnClickListener(v -> CrDialogs.builder(activity).setTitle("Тема лаунчера")
                .setSingleChoiceItems(THEMES, LauncherAppearance.themeMode(activity), (dialog, mode) -> {
                    dialog.dismiss();
                    if (mode == LauncherAppearance.themeMode(activity)) return;
                    LauncherAppearance.setThemeMode(activity, mode);
                    onChanged.run();
                }).setNegativeButton(android.R.string.cancel, null).show());
        settings.addView(theme);
        settings.addView(heading(activity, "Акцент текущей темы"));
        RadioGroup presets = new RadioGroup(activity);
        Configuration config = activity.getResources().getConfiguration();
        if (config.screenWidthDp >= 650 * config.fontScale) presets.setOrientation(RadioGroup.HORIZONTAL);
        String[] presetNames = {"Синий", "Мятный", "Янтарный"};
        for (int i = 0; i < presetNames.length; i++) {
            int preset = LauncherAppearance.ACCENTS[i];
            RadioButton radio = addChoice(activity, presets, presetNames[i], LauncherAppearance.accent(activity) == preset, () -> {
                LauncherAppearance.setAccent(activity, preset);
                onChanged.run();
            });
            radio.setButtonTintList(ColorStateList.valueOf(preset));
        }
        settings.addView(presets);
        for (boolean night : new boolean[]{true, false}) {
            int active = LauncherAppearance.accent(activity, night);
            String name = night ? "Тёмный акцент" : "Светлый акцент";
            Button color = button(activity, name + " · " + hexColor(active));
            GradientDrawable swatch = surface(activity, active);
            swatch.setStroke(dp(activity, 1), LauncherAppearance.palette(activity).border());
            swatch.setBounds(0, 0, dp(activity, 24), dp(activity, 24));
            color.setCompoundDrawablesRelative(swatch, null, null, null);
            color.setPadding(dp(activity, 10), 0, dp(activity, 10), 0);
            color.setOnClickListener(v -> chooseColor(activity, name, active, value -> {
                LauncherAppearance.setAccent(activity, night, value);
                onChanged.run();
            }));
            settings.addView(color);
        }
        Button importTheme = button(activity, "Импорт темы с ПК (.xtheme)");
        importTheme.setOnClickListener(v -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { activity.startActivityForResult(picker, REQUEST_DESKTOP_THEME); }
            catch (ActivityNotFoundException missing) { message(activity, "На устройстве нет приложения для выбора файла темы."); }
        });
        settings.addView(importTheme);
    }

    private static void motionSettings(Activity activity, LinearLayout settings, Runnable onChanged) {
        Switch motion = motionSwitch(activity, "Меньше анимаций");
        motion.setChecked(LauncherAppearance.reducedMotion(activity));
        settings.addView(motion);
        addMotionPreference(activity, settings, "Анимация фона на главной", LauncherAppearance.BACKGROUND_MOTION, onChanged);
        addMotionPreference(activity, settings, "Случайные жесты персонажа", LauncherAppearance.HOME_GESTURES, onChanged);
        motion.setOnCheckedChangeListener((view, reduced) -> {
            LauncherAppearance.setReducedMotion(activity, reduced);
            onChanged.run();
        });
    }

    private static final String[] THEMES = {"Как в системе", "Светлая", "Тёмная"};

    private static Switch motionSwitch(Activity activity, String title) {
        Switch control = new Switch(activity);
        control.setText(title);
        control.setTextColor(LauncherAppearance.palette(activity).text());
        control.setTextSize(16);
        control.setMinHeight(dp(activity, 48));
        return control;
    }

    private static Switch addMotionPreference(Activity activity, LinearLayout settings, String title, String key, Runnable onChanged) {
        Switch control = motionSwitch(activity, title);
        control.setChecked(LauncherAppearance.motionPreference(activity, key));
        control.setEnabled(LauncherAppearance.motionEnabled(activity));
        control.setOnCheckedChangeListener((button, checked) -> { LauncherAppearance.setMotionPreference(activity, key, checked); onChanged.run(); });
        settings.addView(control);
        return control;
    }

    private static String themeName(int mode) { return mode >= 0 && mode < THEMES.length ? THEMES[mode] : THEMES[2]; }

    private static RadioButton addChoice(Activity activity, RadioGroup group, String name, boolean checked,
                                         Runnable select) {
        RadioButton radio = new RadioButton(activity);
        radio.setId(View.generateViewId());
        radio.setText(name);
        radio.setTextColor(LauncherAppearance.palette(activity).text());
        radio.setTextSize(16);
        radio.setMinHeight(dp(activity, 48));
        group.addView(radio);
        if (checked) group.check(radio.getId());
        radio.setOnClickListener(v -> { if (!checked) select.run(); });
        return radio;
    }

    private static void chooseColor(Activity activity, String title, int initial, java.util.function.IntConsumer apply) {
        float[] hsv = new float[3];
        Color.colorToHSV(initial, hsv);
        ScrollView scroll = new ScrollView(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(activity, 20), 0, dp(activity, 20), 0);
        scroll.addView(form);
        TextView swatch = text(activity, "", 18);
        swatch.setGravity(Gravity.CENTER);
        swatch.setMinHeight(dp(activity, 42));
        form.addView(swatch);
        android.widget.EditText hex = new android.widget.EditText(activity);
        hex.setSingleLine(true);
        hex.setTextColor(0xffeff6ff);
        hex.setHint("#RRGGBB");
        hex.setContentDescription("Код цвета в формате #RRGGBB");
        hex.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        hex.setSelectAllOnFocus(true);
        form.addView(hex);
        Runnable colorChanged = () -> {
            int color = Color.HSVToColor(hsv);
            swatch.setText(hexColor(color));
            swatch.setTextColor(Color.luminance(color) > .179f ? Color.BLACK : Color.WHITE);
            swatch.setBackground(surface(activity, color));
        };
        colorChanged.run();
        hex.setText(hexColor(initial));
        String[] channels = {"Оттенок", "Насыщенность", "Яркость"};
        SeekBar[] sliders = new SeekBar[3];
        for (int i = 0; i < channels.length; i++) {
            int channel = i;
            int maximum = i == 0 ? 359 : 100;
            TextView channelLabel = text(activity, channels[i], 14);
            channelLabel.setTextColor(0xffeff6ff);
            form.addView(channelLabel);
            SeekBar adjustment = new SeekBar(activity);
            sliders[i] = adjustment;
            adjustment.setContentDescription(channels[i]);
            adjustment.setMax(maximum);
            adjustment.setProgress(Math.round(i == 0 ? hsv[i] : hsv[i] * 100));
            adjustment.setMinimumHeight(dp(activity, 48));
            form.addView(adjustment);
            adjustment.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
                @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                    if (!user) return;
                    hsv[channel] = channel == 0 ? value : value / 100f;
                    colorChanged.run();
                    hex.setText(hexColor(Color.HSVToColor(hsv)));
                }
            });
        }
        android.app.AlertDialog dialog = CrDialogs.builder(activity).setTitle(title).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Применить", (window, button) ->
                        apply.accept(Color.parseColor("#" + hex.getText().toString().trim().replace("#", ""))))
                .create();
        form.setFocusableInTouchMode(true);
        hex.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) {}
            public void afterTextChanged(android.text.Editable value) {
                String raw = value.toString().trim();
                boolean valid = raw.matches("#?[0-9A-Fa-f]{6}");
                Button accept = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
                if (accept != null) accept.setEnabled(valid);
                if (!valid) return;
                int parsed = Color.parseColor(raw.startsWith("#") ? raw : "#" + raw);
                // Preserve the hue while a slider is at zero saturation or brightness.
                if (parsed != Color.HSVToColor(hsv)) {
                    Color.colorToHSV(parsed, hsv);
                    for (int i = 0; i < sliders.length; i++)
                        sliders[i].setProgress(Math.round(i == 0 ? hsv[i] : hsv[i] * 100));
                }
                colorChanged.run();
            }
        });
        dialog.show();
    }

    public static boolean onActivityResult(Activity activity, int request, int result, Intent data, Runnable onChanged) {
        if (request != REQUEST_IMAGE && request != REQUEST_DESKTOP_THEME) return false;
        if (result != Activity.RESULT_OK || data == null) return true;
        Uri uri = data.getData();
        if (uri == null && data.getClipData() != null && data.getClipData().getItemCount() > 0)
            uri = data.getClipData().getItemAt(0).getUri();
        if (uri == null) {
            message(activity, "Приложение выбора не передало файл.");
            return true;
        }
        if (request == REQUEST_DESKTOP_THEME) {
            readDesktopTheme(activity, uri, onChanged);
            return true;
        }
        message(activity, "Подготавливаем фон…");
        LauncherAppearance.importDocument(activity, uri, data.getFlags(), error -> {
            if (error == null) onChanged.run();
            else CrNotice.show(activity, error, Toast.LENGTH_LONG);
        });
        return true;
    }

    private static void readDesktopTheme(Activity activity, Uri uri, Runnable onChanged) {
        if (!"content".equals(uri.getScheme())) {
            message(activity, "Выбери файл темы через системное окно.");
            return;
        }
        message(activity, "Читаем тему с ПК…");
        THEME_READER.execute(() -> {
            try (InputStream source = activity.getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException("Файл темы недоступен.");
                DesktopThemeImport.Settings settings = DesktopThemeImport.read(source, activity.getCacheDir());
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) showDesktopTheme(activity, settings, onChanged);
                });
            } catch (IOException | SecurityException error) {
                String reason = error instanceof DesktopThemeImport.FormatException ? error.getMessage()
                        : "Не удалось открыть тему. Проверь файл .xtheme и выбери его снова.";
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed())
                        message(activity, reason);
                });
            }
        });
    }

    private static void showDesktopTheme(Activity activity, DesktopThemeImport.Settings theme, Runnable onChanged) {
        LinearLayout details = new LinearLayout(activity);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(activity, 20), 0, dp(activity, 20), dp(activity, 9));
        if (theme.themeMode() != null)
            themeDetail(activity, details, "Тема · " + themeName(theme.themeMode()));
        addAccentPreview(activity, details, "Тёмный акцент", theme.darkAccent());
        addAccentPreview(activity, details, "Светлый акцент", theme.lightAccent());
        if (theme.fitWallpaper() != null)
            themeDetail(activity, details, "Режим фона · " + (theme.fitWallpaper() ? "Вместить" : "Заполнить"));
        themeDetail(activity, details, "Фотографию для фона можно выбрать отдельно.");

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(details);
        CrDialogs.builder(activity).setTitle("Применить тему с ПК?").setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Применить", (dialog, button) -> {
                    LauncherAppearance.applyDesktopTheme(activity, theme);
                    onChanged.run();
                }).show();
    }

    private static void themeDetail(Activity activity, LinearLayout host, String value) {
        TextView detail = text(activity, value, 15);
        detail.setTextColor(0xffeff6ff);
        detail.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
        host.addView(detail);
    }

    private static void addAccentPreview(Activity activity, LinearLayout host, String title, Integer color) {
        if (color == null) return;
        TextView swatch = text(activity, title + " · " + hexColor(color), 15);
        swatch.setTextColor(Color.luminance(color) > .179f ? Color.BLACK : Color.WHITE);
        swatch.setBackground(surface(activity, color));
        swatch.setGravity(Gravity.CENTER_VERTICAL);
        swatch.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        swatch.setMinHeight(dp(activity, 40));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.bottomMargin = dp(activity, 5);
        host.addView(swatch, size);
    }

    private static String hexColor(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0x00ffffff);
    }

    private static void preview(Activity activity, View view, int dim) {
        Drawable background = LauncherAppearance.background(activity, dim);
        if (background == null) view.setBackgroundColor(LauncherAppearance.palette(activity).canvas());
        else view.setBackground(background);
    }

    private static TextView text(Activity activity, String value, int size) {
        TextView label = new TextView(activity);
        label.setText(value);
        label.setTextColor(LauncherAppearance.palette(activity).text());
        label.setTextSize(size);
        return label;
    }

    private static Button button(Activity activity, String name) {
        Button button = new Button(activity);
        button.setText(name);
        button.setAllCaps(false);
        button.setMinHeight(dp(activity, 48));
        ButtonArt.apply(button, false);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(activity, 5);
        button.setLayoutParams(size);
        return button;
    }

    private static GradientDrawable surface(Activity activity, int color) {
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(color);
        fill.setCornerRadius(dp(activity, 12));
        return fill;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private static void message(Activity activity, String value) {
        CrNotice.show(activity, value, Toast.LENGTH_SHORT);
    }
}

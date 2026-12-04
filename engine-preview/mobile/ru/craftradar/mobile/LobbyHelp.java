package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.PersistableBundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;
import com.tungsten.fcl.R;
import com.tungsten.fcl.setting.Accounts;
import com.tungsten.fclcore.auth.Account;

/** Compose a private draft, review the exact text, then hand it to the site's ticket form. */
public final class LobbyHelp {
    private static final String[] CATEGORIES = {"Вопрос", "Ошибка", "Оплата", "Сервер", "Жалоба", "Другое"};

    private LobbyHelp() {}

    public static void show(Activity host) {
        new Form(host).open();
    }

    private static String ownerKey(Activity host) {
        long siteId = LauncherChatPanel.currentOwner(host);
        if (siteId > 0) return "site-" + siteId;
        Account game = Accounts.getSelectedAccount();
        if (game != null && game.getUUID() != null) return "game-" + game.getUUID();
        String guest = EngineLocalProfile.suggested(host);
        return guest.isEmpty() ? null : "guest-" + guest.toLowerCase(java.util.Locale.ROOT);
    }

    private static String diagnostics(Activity host) {
        String version;
        try {
            version = host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException unavailable) {
            version = null;
        }
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "неизвестна";
        return "Версия CraftRadar: " + (version == null ? "неизвестна" : version)
                + "\nAndroid: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nАрхитектура устройства: " + abi;
    }

    static boolean copyAndOpenTickets(Context host, String message) {
        ClipboardManager clipboard = host.getSystemService(ClipboardManager.class);
        ClipData clip = ClipData.newPlainText(host.getText(R.string.cr_launch_help), message);
        PersistableBundle flags = new PersistableBundle();
        flags.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(flags);
        clipboard.setPrimaryClip(clip);
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://craftradar.ru/dashboard/tickets.php")));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            CrNotice.show(host, R.string.cr_launch_browser, Toast.LENGTH_LONG);
            return false;
        }
        CrNotice.show(host, R.string.cr_launch_paste, Toast.LENGTH_LONG);
        return true;
    }

    private static final class Form {
        private final Activity host;
        private final String owner;
        private final SharedPreferences draft;
        private final ScrollView scroll;
        private final LinearLayout body, fields;
        private final Spinner category;
        private final EditText note;
        private final CheckBox includeDevice;
        private final TextView device, preview;
        private AlertDialog dialog;
        private boolean reviewing;

        Form(Activity host) {
            this.host = host;
            owner = ownerKey(host);
            draft = owner == null ? null : host.getSharedPreferences("help-draft-" + owner, Context.MODE_PRIVATE);
            scroll = new ScrollView(host);
            body = column();
            body.setPadding(dp(20), dp(4), dp(20), dp(8));
            body.setFocusableInTouchMode(true);
            scroll.addView(body);
            fields = column();
            body.addView(fields);

            LinearLayout row = new LinearLayout(host);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text("Категория");
            row.addView(label);
            category = new Spinner(host, Spinner.MODE_DROPDOWN);
            category.setId(View.generateViewId());
            label.setLabelFor(category.getId());
            category.setMinimumHeight(dp(48));
            styleCategories();
            int saved = draft == null ? 0 : draft.getInt("category", 0);
            category.setSelection(saved >= 0 && saved < CATEGORIES.length ? saved : 0);
            row.addView(category, new LinearLayout.LayoutParams(0, -2, 1));
            fields.addView(row);

            note = new EditText(host);
            note.setId(View.generateViewId());
            TextView prompt = text("Что случилось?");
            prompt.setLabelFor(note.getId());
            fields.addView(prompt);
            note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            note.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            note.setMinLines(2);
            note.setMaxLines(4);
            note.setGravity(Gravity.START | Gravity.TOP);
            note.setHint("Например, какая кнопка не сработала");
            note.setTextColor(LauncherAppearance.palette(host).text());
            note.setHintTextColor(LauncherAppearance.palette(host).muted());
            note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});
            if (draft != null) note.setText(draft.getString("note", ""));
            fields.addView(note);

            includeDevice = new CheckBox(host);
            includeDevice.setText("Приложить сведения об устройстве");
            includeDevice.setMinHeight(dp(48));
            includeDevice.setTextColor(LauncherAppearance.palette(host).text());
            includeDevice.setChecked(draft != null && draft.getBoolean("device", false));
            fields.addView(includeDevice);
            device = text(diagnostics(host));
            device.setVisibility(includeDevice.isChecked() ? View.VISIBLE : View.GONE);
            fields.addView(device);
            includeDevice.setOnCheckedChangeListener((button, checked) ->
                    device.setVisibility(checked ? View.VISIBLE : View.GONE));
            preview = text("");
            preview.setTextIsSelectable(true);
            preview.setVisibility(View.GONE);
            body.addView(preview);
        }

        private void styleCategories() {
            LauncherAppearance.Palette colors = LauncherAppearance.palette(host);
            int accent = LauncherAppearance.accent(host);
            int indicator = ColorUtils.calculateContrast(accent, colors.panel()) >= 3
                    && ColorUtils.calculateContrast(accent, colors.control()) >= 3 ? accent : colors.muted();
            GradientDrawable panel = new GradientDrawable();
            panel.setColor(colors.panel());
            panel.setCornerRadius(dp(10));
            panel.setStroke(dp(1), colors.border());
            category.setPopupBackgroundDrawable(panel);
            category.setBackgroundTintList(ColorStateList.valueOf(indicator));
            ArrayAdapter<String> choices = new ArrayAdapter<>(host, android.R.layout.simple_spinner_item, CATEGORIES) {
                @Override public View getView(int position, View recycled, ViewGroup parent) {
                    TextView current = (TextView) super.getView(position, recycled, parent);
                    current.setTextColor(colors.text());
                    current.setTextSize(16);
                    return current;
                }

                @Override public View getDropDownView(int position, View recycled, ViewGroup parent) {
                    CheckedTextView item = (CheckedTextView) super.getDropDownView(position, recycled, parent);
                    boolean selected = position == category.getSelectedItemPosition();
                    item.setChecked(selected);
                    item.setCheckMarkTintList(ColorStateList.valueOf(selected ? indicator : colors.muted()));
                    item.setTextColor(colors.text());
                    item.setMinHeight(dp(48));
                    GradientDrawable fill = new GradientDrawable();
                    fill.setColor(selected ? colors.control() : Color.TRANSPARENT);
                    fill.setCornerRadius(dp(8));
                    if (selected) fill.setStroke(dp(1), indicator);
                    RippleDrawable ripple = new RippleDrawable(
                            ColorStateList.valueOf(Color.argb(45, Color.red(accent), Color.green(accent), Color.blue(accent))),
                            fill, null);
                    item.setBackground(new InsetDrawable(ripple, dp(4), dp(2), dp(4), dp(2)));
                    item.setPaddingRelative(dp(14), dp(3), dp(14), dp(3));
                    return item;
                }
            };
            choices.setDropDownViewResource(android.R.layout.simple_list_item_single_choice);
            category.setAdapter(choices);
        }

        void open() {
            dialog = CrDialogs.builder(host).setTitle("Помощь").setView(scroll)
                    .setPositiveButton("Предпросмотр", null).setNegativeButton("Закрыть", null).create();
            dialog.setOnDismissListener(ignored -> save());
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                if (!LauncherAppearance.motionEnabled(host)) dialog.getWindow().setWindowAnimations(0);
            }
            dialog.show();
            body.requestFocus();
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            negative.setOnClickListener(v -> {
                if (reviewing) setPreview(false);
                else dialog.dismiss();
            });
            positive.setOnClickListener(v -> {
                if (!java.util.Objects.equals(owner, ownerKey(host))) {
                    dialog.dismiss();
                    CrNotice.show(host, "Аккаунт изменился. Открой помощь снова.", Toast.LENGTH_SHORT);
                    return;
                }
                if (reviewing) {
                    if (copyAndOpenTickets(host, report())) dialog.dismiss();
                    return;
                }
                String value = note.getText().toString().trim();
                if (value.codePointCount(0, value.length()) < 10) {
                    note.setError("Опиши, что случилось, хотя бы в 10 символах.");
                    note.requestFocus();
                    return;
                }
                String full = report();
                if (full.codePointCount(0, full.length()) > 5000) {
                    note.setError("Сократи обращение до 5000 символов вместе со сведениями об устройстве.");
                    note.requestFocus();
                    return;
                }
                save();
                setPreview(true);
            });
            dialog.setOnKeyListener((ignored, key, event) -> {
                if (!reviewing || key != android.view.KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == android.view.KeyEvent.ACTION_UP) setPreview(false);
                return true;
            });
        }

        private void setPreview(boolean show) {
            reviewing = show;
            if (show) {
                InputMethodManager keyboard = host.getSystemService(InputMethodManager.class);
                keyboard.hideSoftInputFromWindow(note.getWindowToken(), 0);
                preview.setText("На сайте вставь скопированный текст в новое обращение и нажми «Отправить».\n\n"
                        + report());
            }
            fields.setVisibility(show ? View.GONE : View.VISIBLE);
            preview.setVisibility(show ? View.VISIBLE : View.GONE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(show ? "Скопировать и открыть сайт" : "Предпросмотр");
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(show ? "Изменить" : "Закрыть");
            body.requestFocus();
            scroll.scrollTo(0, 0);
            body.announceForAccessibility(show ? "Предпросмотр обращения" : "Редактирование обращения");
        }

        private String report() {
            return "CraftRadar для Android · " + category.getSelectedItem() + "\n\n" + note.getText().toString().trim()
                    + (includeDevice.isChecked() ? "\n\n" + device.getText() : "");
        }

        private void save() {
            if (draft == null) return;
            String value = note.getText().toString();
            SharedPreferences.Editor editor = draft.edit();
            if (value.trim().isEmpty()) editor.clear();
            else editor.putString("note", value).putInt("category", category.getSelectedItemPosition())
                    .putBoolean("device", includeDevice.isChecked());
            editor.apply();
        }

        private LinearLayout column() {
            LinearLayout layout = new LinearLayout(host);
            layout.setOrientation(LinearLayout.VERTICAL);
            return layout;
        }

        private TextView text(String value) {
            TextView view = new TextView(host);
            view.setText(value);
            view.setTextSize(15);
            view.setTextColor(LauncherAppearance.palette(host).text());
            return view;
        }

        private int dp(int value) {
            return Math.round(value * host.getResources().getDisplayMetrics().density);
        }
    }
}

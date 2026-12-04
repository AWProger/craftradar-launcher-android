package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

final class ExpeditionPrizeSheet {
    private ExpeditionPrizeSheet() {}

    static void show(Activity owner, ClickerEconomy.Expedition route,
                     Consumer<ClickerEconomy.ExpeditionReward> onTry) {
        LauncherAppearance.Palette colors = LauncherAppearance.palette(owner);
        Configuration cfg = owner.getResources().getConfiguration();
        boolean wide = cfg.screenWidthDp >= 580 * cfg.fontScale;
        LinearLayout cards = new LinearLayout(owner);
        cards.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        cards.setPadding(dp(owner, 12), dp(owner, 4), dp(owner, 12), dp(owner, 4));
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(cards);
        AlertDialog dialog = CrDialogs.builder(owner).setTitle("Награды · " + route.title)
                .setView(scroll).setNegativeButton("Готово", null).create();
        for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values()) {
            if (item.expedition != route) continue;
            LinearLayout card = new LinearLayout(owner);
            card.setOrientation(wide ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(owner, 10), dp(owner, 8), dp(owner, 10), dp(owner, 8));
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(dp(owner, 12));
            shape.setColor(colors.panel());
            shape.setStroke(dp(owner, 1), colors.border());
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x447fb3ff), shape, null));
            LinearLayout.LayoutParams slot = wide ? new LinearLayout.LayoutParams(0, -1, 1)
                    : new LinearLayout.LayoutParams(-1, -2);
            slot.setMargins(dp(owner, 3), dp(owner, 3), dp(owner, 3), dp(owner, 3));
            if (wide) slot.height = -2;
            cards.addView(card, slot);
            PrizeArt art = new PrizeArt(owner, item);
            card.addView(art, new LinearLayout.LayoutParams(wide ? -1 : dp(owner, 65), dp(owner, 58)));
            LinearLayout words = new LinearLayout(owner);
            words.setOrientation(LinearLayout.VERTICAL);
            if (!wide) words.setPadding(dp(owner, 12), 0, 0, 0);
            card.addView(words, new LinearLayout.LayoutParams(wide ? -1 : 0, -2, wide ? 0 : 1));
            label(words, item.category, colors.muted(), 13, false);
            label(words, item.title, colors.text(), 16, true);
            Button tryItem = new Button(owner);
            tryItem.setAllCaps(false);
            tryItem.setText("Примерить");
            tryItem.setTextSize(14);
            ButtonArt.apply(tryItem, false);
            tryItem.setMinHeight(dp(owner, 48));
            tryItem.setContentDescription("Примерить: " + item.title);
            words.addView(tryItem, new LinearLayout.LayoutParams(-1, -2));
            tryItem.setOnClickListener(v -> {
                dialog.dismiss();
                onTry.accept(item);
            });
            card.setOnClickListener(v -> tryItem.performClick());
            card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (LauncherAppearance.motionEnabled(owner)) {
                art.setTranslationY(dp(owner, 6));
                art.animate().translationY(0).setDuration(180).start();
            }
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            int available = owner.getWindow().getDecorView().getWidth();
            if (available > 0) dialog.getWindow().setLayout(Math.min(dp(owner, 720), available - dp(owner, 16)), -2);
        }
    }

    private static int dp(Activity owner, int value) {
        return Math.round(value * owner.getResources().getDisplayMetrics().density);
    }

    private static void label(LinearLayout parent, String text, int color, int size, boolean bold) {
        TextView view = new TextView(parent.getContext());
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(view);
    }

    private static final class PrizeArt extends View {
        private final Paint paint = new Paint();
        private final String[] pixels;
        private final int tint;
        PrizeArt(Activity owner, ClickerEconomy.ExpeditionReward item) {
            super(owner);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            tint = item == ClickerEconomy.ExpeditionReward.GEODE_BACKDROP ? 0xffb793ff : 0xffffb44d;
            pixels = switch (item) {
                case VISOR -> new String[]{" .......... ", ".##########.", ".+**+##+**+.", " .++.  .++. ", "  ..    ..  "};
                case PET -> new String[]{"    .+.   ", "  ..##+.. ", " .#######.", " .#*###*#.", " .##+++##.", "  .#####. ", "  ..   .. "};
                case BACKDROP -> new String[]{" ..######.. ", ".+#########.", ".###....#+#.", ".##.    .##.", ".+#.    .##.", ".##.    .+#.", ".##......##.", ".##########."};
                case GEODE_BACKDROP -> new String[]{"      *     ", "     *+#  * ", "  *  *+# *+#", " *+# *+# *+#", " *+##++##+# ", "  +##++###  ", " ..######.. ", ".##########."};
            };
        }
        @Override protected void onDraw(Canvas canvas) {
            int width = pixels[0].length();
            float unit = (float)Math.floor(Math.min(getWidth() / (width + 2f), getHeight() / (pixels.length + 2f)));
            float left = Math.round((getWidth() - width * unit) / 2f);
            float top = Math.round((getHeight() - pixels.length * unit) / 2f);
            for (int y = 0; y < pixels.length; y++) {
                String row = pixels[y];
                for (int x = 0; x < row.length(); x++) {
                    char cell = row.charAt(x);
                    if (cell == ' ') continue;
                    paint.setColor(switch (cell) { case '+' -> tint; case '*' -> 0xffffedc9; case '#' -> 0xff586777; default -> 0xff293642; });
                    canvas.drawRect(left + x * unit, top + y * unit, left + (x + 1) * unit, top + (y + 1) * unit, paint);
                }
            }
        }
    }
}

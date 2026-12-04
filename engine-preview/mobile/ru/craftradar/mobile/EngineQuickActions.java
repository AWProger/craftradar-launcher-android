package ru.craftradar.mobile;

import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.tungsten.fcl.R;

/** Entry points in the existing left half of the 3D character's home page. */
public final class EngineQuickActions extends LinearLayout {
    private final HomeTile preparation;
    private final HomeTile news;
    private LinearLayout characterActions;

    public EngineQuickActions(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        addAction("Мои сборки", "storage", activity -> MainActivity.openSection(activity, "STORAGE"));
        addAction("Продолжить выбор с сайта", "servers", EngineSiteSelection::resumeChoice);
        addAction("Поиграть с персонажем", "profile", CharacterPlayground::openWorkshop);
        addAction(getResources().getString(R.string.cr_controls), "tools",
                EngineTouchGuide::show);
        preparation = addAction("", "downloads", activity -> {
            MainActivity launcher = (MainActivity) activity;
            if (launcher.activePreparation() != null) launcher.openPreparation();
            else EnginePlay.resumeServer(launcher);
        });
        preparation.button.setMaxLines(2);
        preparation.button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        preparation.setVisibility(GONE);
        news = addAction("Экспедиции и гардероб", "wardrobe", this::showNews);
        news.button.setTextSize(12);
        news.setVisibility(GONE);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshPalette();
        refreshPreparation();
    }

    public void bindCharacterActions(LinearLayout bar, Runnable emotions) {
        characterActions = bar;
        bar.removeAllViews();
        addCharacterAction(R.string.cr_home_emotions, R.drawable.cr_nav_emotions, activity -> emotions.run());
        addCharacterAction(R.string.cr_home_help, R.drawable.cr_nav_help, LobbyHelp::show);
        refreshPalette();
    }

    private void addCharacterAction(int label, int icon, java.util.function.Consumer<Activity> open) {
        Button action = action(getResources().getString(label), icon, open);
        action.setGravity(Gravity.CENTER);
        action.setMinWidth(dp(48));
        action.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));
        action.setCompoundDrawablePadding(dp(4));
        LayoutParams params = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        if (characterActions.getChildCount() != 0) params.setMarginStart(dp(8));
        characterActions.addView(action, params);
    }

    private Activity owner() {
        Context context = getContext();
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) return null;
            context = base;
        }
        return context instanceof Activity ? (Activity) context : null;
    }

    public void refreshPreparation() {
        Activity activity = owner();
        String status = null;
        if (activity instanceof MainActivity launcher) {
            status = launcher.activePreparation();
            if (status == null) status = EnginePlay.continueLabel(launcher);
            launcher.refreshServerPreparation();
        }
        preparation.button.setText(status);
        preparation.setVisibility(status == null ? GONE : VISIBLE);
        if (activity != null) {
            boolean dismissed = activity.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE)
                    .getBoolean("workshopNewsSeen", false);
            news.setVisibility(status == null && !dismissed ? VISIBLE : GONE);
        }
    }

    private void showNews(Activity activity) {
        CrDialogs.builder(activity).setTitle("Экспедиции и гардероб")
                .setMessage("В Мастерской можно добыть первую кирку, встретить Уголька и собрать свой образ из наград экспедиций.")
                .setPositiveButton("В Мастерскую", (dialog, button) -> CharacterPlayground.openWorkshop(activity))
                .setNegativeButton("Скрыть карточку", (dialog, button) -> {
                    activity.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE)
                            .edit().putBoolean("workshopNewsSeen", true).apply();
                    refreshPreparation();
                }).show();
    }

    public void refreshPalette() {
        for (int i = 0; i < getChildCount(); i++) {
            HomeTile tile = (HomeTile) getChildAt(i);
            ButtonArt.apply(tile.button, tile == preparation);
        }
        if (characterActions != null) {
            for (int i = 0; i < characterActions.getChildCount(); i++)
                styleCharacterAction((Button) characterActions.getChildAt(i));
        }
    }

    private void styleCharacterAction(Button button) {
        ButtonArt.apply(button, false);
        button.setCompoundDrawableTintList(ButtonArt.foregroundColors(getContext(), false));
        int[] pressed = {android.R.attr.state_pressed};
        int[] normal = {};
        if (LauncherAppearance.motionEnabled(getContext())) {
            StateListAnimator pressDepth = new StateListAnimator();
            pressDepth.addState(pressed, ObjectAnimator.ofFloat(button, TRANSLATION_Y, dp(2)).setDuration(65));
            pressDepth.addState(normal, ObjectAnimator.ofFloat(button, TRANSLATION_Y, 0f).setDuration(105));
            button.setStateListAnimator(pressDepth);
        } else {
            button.setStateListAnimator(null);
            button.setTranslationY(0);
        }
    }

    private HomeTile addAction(String label, String section, java.util.function.Consumer<Activity> open) {
        HomeTile tile = new HomeTile(label, section, open);
        LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(2), dp(2), dp(2), dp(2));
        addView(tile, p);
        return tile;
    }

    private final class HomeTile extends FrameLayout {
        final Button button;

        HomeTile(String label, String section, java.util.function.Consumer<Activity> open) {
            super(EngineQuickActions.this.getContext());
            int art = getResources().getConfiguration().screenWidthDp < 640 ? 32 : 40;
            button = action(label, 0, open);
            button.setStateListAnimator(null);
            button.setElevation(0f);
            button.setBackgroundTintList(null);
            button.setPaddingRelative(dp(art + 14), dp(4), dp(8), dp(4));
            addView(button, new FrameLayout.LayoutParams(-1, -2));
            FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(dp(art), dp(art), Gravity.START | Gravity.CENTER_VERTICAL);
            badge.setMarginStart(dp(5));
            android.widget.ImageView picture = SectionArt.thumbnail(getContext(), section, art);
            picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            picture.setFocusable(false);
            picture.setClickable(false);
            addView(picture, badge);
        }
    }

    private Button action(String label, int icon, java.util.function.Consumer<Activity> open) {
        Button action = new Button(getContext());
        action.setText(label);
        action.setTextSize(13);
        action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        action.setAllCaps(false);
        action.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        action.setPaddingRelative(dp(12), dp(5), dp(8), dp(5));
        if (icon != 0) {
            Drawable mark = getContext().getDrawable(icon).mutate();
            mark.setBounds(0, 0, dp(18), dp(18));
            action.setCompoundDrawablesRelative(mark, null, null, null);
            action.setCompoundDrawablePadding(dp(9));
        }
        action.setMinHeight(dp(48));
        action.setOnClickListener(v -> {
            Activity activity = owner();
            if (activity != null) open.accept(activity);
        });
        return action;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}

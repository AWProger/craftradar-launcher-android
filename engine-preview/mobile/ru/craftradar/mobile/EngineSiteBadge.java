package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.tungsten.fcl.R;

/** Site identity shown beside, and independently of, FCL's selected game account. */
public final class EngineSiteBadge extends LinearLayout {
    private ImageView head;
    private TextView title;
    private long displayedId = -1;
    private String displayedName;
    private long artworkRequestedAt;
    private Runnable cancelArtwork;

    public EngineSiteBadge(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(48));
        setFocusable(true);
        refreshArt();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }

    public void refreshArt() {
        setBackground(ButtonArt.background(getContext(), false));
        setPadding(dp(7), dp(4), dp(7), dp(4));
        if (title != null) title.setTextColor(ButtonArt.foregroundColors(getContext(), false));
    }

    public void refresh() {
        SharedPreferences entry = getContext().getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        long siteId = entry.getBoolean("site", false) ? entry.getLong("identityId", 0) : 0;
        String nick = siteId > 0 ? entry.getString("identityName", "") : entry.getString("guest", "");
        long now = SystemClock.elapsedRealtime();
        boolean sameIdentity = siteId == displayedId && nick.equals(displayedName);
        if (sameIdentity && (siteId <= 0 || now - artworkRequestedAt < LobbySkin.CACHE_AGE_MS)) return;
        artworkRequestedAt = now;
        if (cancelArtwork != null) {
            cancelArtwork.run();
            cancelArtwork = null;
        }
        if (sameIdentity) {
            bindArtwork(head, siteId);
            return;
        }
        displayedId = siteId;
        displayedName = nick;
        removeAllViews();
        head = createHead();
        addView(head, new LayoutParams(dp(22), dp(22)));
        title = new TextView(getContext());
        title.setText(siteId > 0 ? "CraftRadar · " + nick : nick.isEmpty() ? "Войти в CraftRadar" : "Гость · " + nick);
        title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setContentDescription(siteId > 0 ? "Выбрать игровой ник для аккаунта CraftRadar " + nick
                : "Войти в CraftRadar или выбрать игровой профиль" + (nick.isEmpty() ? "" : ". Гость " + nick));
        title.setDuplicateParentStateEnabled(true);
        title.setTextSize(14);
        title.setTextColor(ButtonArt.foregroundColors(getContext(), false));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams label = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        label.setMarginStart(dp(6));
        addView(title, label);
        if (siteId > 0) bindArtwork(head, siteId);
    }

    private ImageView createHead() {
        ImageView image = new ImageView(getContext());
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImageResource(R.drawable.craftradar);
        return image;
    }

    private void bindArtwork(ImageView image, long siteId) {
        cancelArtwork = LobbySkin.bind(image, siteId, texture -> {
            if (head != image || displayedId != siteId) return;
            if (texture.head != null) image.setImageDrawable(texture.headDrawable(getResources()));
            else image.setImageResource(R.drawable.craftradar);
        });
    }

    @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}

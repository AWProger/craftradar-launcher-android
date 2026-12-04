package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

/** A read-only view of the current player's equipped workshop companion. */
public final class HomeCompanion extends CharacterPlayground.ScoutPet
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private final SharedPreferences identity;
    private SharedPreferences progress, cosmetics;
    private long owner = -1;

    public static View create(Context context) {
        return new HomeCompanion(context);
    }

    private HomeCompanion(Context context) {
        super(context);
        identity = context.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        setVisibility(GONE);
        setOnClickListener(v -> react());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        identity.registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        identity.unregisterOnSharedPreferenceChangeListener(this);
        forgetOwner();
        setVisibility(GONE);
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && isAttachedToWindow()) refresh();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (!isAttachedToWindow()) return;
        if (prefs == identity) {
            if (key == null || "site".equals(key) || "identityId".equals(key)) refresh();
        } else if (hasWindowFocus() && (key == null || (prefs == progress && "economy".equals(key))
                || (prefs == cosmetics && ("owned".equals(key) || "equipped".equals(key))))) {
            refresh();
        }
    }

    private void forgetOwner() {
        if (progress != null) progress.unregisterOnSharedPreferenceChangeListener(this);
        if (cosmetics != null) cosmetics.unregisterOnSharedPreferenceChangeListener(this);
        progress = cosmetics = null;
        owner = -1;
    }

    private void refresh() {
        Context context = getContext();
        long current = LauncherChatPanel.currentOwner(context);
        if (owner != current) {
            forgetOwner();
            owner = current;
            progress = ClickerGame.saveFor(context, current);
            progress.registerOnSharedPreferenceChangeListener(this);
            if (current > 0) {
                cosmetics = WorkshopCosmetics.preferences(context, current);
                cosmetics.registerOnSharedPreferenceChangeListener(this);
            }
        }
        boolean firefly = WorkshopCosmetics.equipped(context).contains(WorkshopCosmetics.Item.SCOUT_PET);
        boolean coal = false;
        if (!firefly) {
            String saved = progress.getString("economy", null);
            if (saved != null) {
                try {
                    coal = ClickerEconomy.read(saved).rewardEquipped(ClickerEconomy.ExpeditionReward.PET);
                } catch (IllegalArgumentException invalidSave) {
                    // A broken workshop save must not prevent the launcher from opening.
                }
            }
        }
        setFirefly(firefly);
        setVisibility(firefly || coal ? VISIBLE : GONE);
    }
}

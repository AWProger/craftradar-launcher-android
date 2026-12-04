package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Applies the verified account's public artwork to the launcher preview. */
public final class EngineHomeSkin implements View.OnAttachStateChangeListener {
    private final View view;
    private final BiConsumer<Bitmap, Boolean> show;
    private final Consumer<Boolean> showHood;
    private final SharedPreferences entry;
    private SharedPreferences outfit;
    private final SharedPreferences.OnSharedPreferenceChangeListener identityChanged = (prefs, key) -> {
        if (key == null || "site".equals(key) || "identityId".equals(key)) refresh();
    };
    private long owner = -1;
    private long requestedAt;
    private Runnable cancel;
    private final SharedPreferences.OnSharedPreferenceChangeListener outfitChanged = (prefs, key) -> {
        if (prefs == outfit && (key == null || "equipped".equals(key) || "owned".equals(key))) refreshHood();
    };

    public EngineHomeSkin(View view, BiConsumer<Bitmap, Boolean> show, Consumer<Boolean> showHood) {
        this.view = view;
        this.show = show;
        this.showHood = showHood;
        entry = view.getContext().getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        view.addOnAttachStateChangeListener(this);
        if (view.isAttachedToWindow()) onViewAttachedToWindow(view);
    }

    public void refresh() {
        if (!view.isAttachedToWindow()) return;
        long player = entry.getBoolean("site", false) ? entry.getLong("identityId", 0) : 0;
        long now = SystemClock.elapsedRealtime();
        if (owner == player && (player <= 0 || now - requestedAt < LobbySkin.CACHE_AGE_MS)) return;
        if (cancel != null) cancel.run();
        if (owner != player) {
            releaseOutfit();
            show.accept(null, false);
            owner = player;
            if (owner > 0) {
                outfit = WorkshopCosmetics.preferences(view.getContext(), player);
                outfit.registerOnSharedPreferenceChangeListener(outfitChanged);
                refreshHood();
            }
        }
        requestedAt = now;
        cancel = player > 0 ? LobbySkin.bind(view, player, texture -> {
            if (player == owner && player == LauncherChatPanel.currentOwner(view.getContext()))
                show.accept(texture.skin, texture.slim);
        }) : null;
    }

    private void refreshHood() {
        Context context = view.getContext();
        showHood.accept(owner > 0 && owner == LauncherChatPanel.currentOwner(context)
                && WorkshopCosmetics.equipped(context).contains(WorkshopCosmetics.Item.SCOUT_HOOD));
    }

    private void releaseOutfit() {
        if (outfit != null) outfit.unregisterOnSharedPreferenceChangeListener(outfitChanged);
        outfit = null;
        showHood.accept(false);
    }

    @Override public void onViewAttachedToWindow(View attached) {
        entry.registerOnSharedPreferenceChangeListener(identityChanged);
        refresh();
    }

    @Override public void onViewDetachedFromWindow(View detached) {
        entry.unregisterOnSharedPreferenceChangeListener(identityChanged);
        if (cancel != null) cancel.run();
        cancel = null;
        owner = -1;
        releaseOutfit();
        show.accept(null, false);
    }
}

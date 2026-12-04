package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import java.math.BigInteger;
import java.util.List;
import java.util.Set;

final class ClickerGame {
    private static final String TRANSFER_OWNER = "guestTransferOwner";
    private static final String TRANSFER_COPY = "guestTransfer.";
    private static final String TRANSFER_RECEIVED = "guestTransferReceived";
    private static final String TRANSFER_DECLINED = "guestTransferDeclined";
    private static final String EMPTY_GAME = new ClickerEconomy().encode();
    private final SharedPreferences storage;
    private final ClickerEconomy economy;
    private long clock;
    private long wallHighWater;
    private final int bootCount;
    private boolean paused;
    private long activeMillis, firstPickMillis, firstExpeditionMillis;
    private ClickerEconomy.Away pendingAway;

    static ClickerGame open(Context context) {
        long id = ownerId(context);
        SharedPreferences target = saveFor(context, id);
        if (id > 0) finishGuestTransfer(saveFor(context, 0), target, id);
        int bootCount = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        return new ClickerGame(target, bootCount);
    }

    static ClickerEconomy readForPreview(Context context) {
        return ClickerEconomy.read(saveFor(context, ownerId(context)).getString("economy", null));
    }

    private static long ownerId(Context context) {
        SharedPreferences account = context.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        return account.getBoolean("site", false) ? account.getLong("identityId", 0) : 0;
    }

    static SharedPreferences saveFor(Context context, long id) {
        return context.getSharedPreferences("spark-workshop-v1-" + id, Context.MODE_PRIVATE);
    }

    static long guestTransferOffer(Context context) {
        long id = ownerId(context);
        return id > 0 && guestTransferAvailable(saveFor(context, 0), saveFor(context, id), id) ? id : 0;
    }

    static boolean acceptGuestTransfer(Context context, long expectedOwner) {
        if (expectedOwner <= 0 || ownerId(context) != expectedOwner) return false;
        SharedPreferences guest = saveFor(context, 0);
        SharedPreferences target = saveFor(context, expectedOwner);
        return reserveGuestTransfer(guest, target, expectedOwner)
                && finishGuestTransfer(guest, target, expectedOwner);
    }

    static boolean keepGuestSeparate(Context context, long expectedOwner) {
        if (expectedOwner <= 0 || ownerId(context) != expectedOwner) return false;
        saveFor(context, expectedOwner).edit().putBoolean(TRANSFER_DECLINED, true).apply();
        return true;
    }

    private static boolean emptyGame(String stored) {
        return stored == null || EMPTY_GAME.equals(ClickerEconomy.read(stored).encode());
    }

    static synchronized boolean guestTransferAvailable(SharedPreferences guest, SharedPreferences target, long id) {
        if (id <= 0 || guest.getLong(TRANSFER_OWNER, 0) != 0
                || target.getBoolean(TRANSFER_DECLINED, false) || target.getBoolean(TRANSFER_RECEIVED, false)) return false;
        try {
            return !emptyGame(guest.getString("economy", null)) && emptyGame(target.getString("economy", null));
        } catch (IllegalArgumentException invalidSave) {
            return false;
        }
    }

    static synchronized boolean reserveGuestTransfer(SharedPreferences guest, SharedPreferences target, long id) {
        if (!guestTransferAvailable(guest, target, id)) return false;
        SharedPreferences.Editor reservation = guest.edit().putLong(TRANSFER_OWNER, id);
        copyProgress(guest, "", reservation, TRANSFER_COPY);
        return reservation.commit();
    }

    static synchronized boolean finishGuestTransfer(SharedPreferences guest, SharedPreferences target, long id) {
        if (id <= 0 || guest.getLong(TRANSFER_OWNER, 0) != id) return false;
        if (target.getBoolean(TRANSFER_RECEIVED, false)) return true;
        try {
            if (!emptyGame(target.getString("economy", null))
                    || emptyGame(guest.getString(TRANSFER_COPY + "economy", null))) return false;
        } catch (IllegalArgumentException invalidSave) {
            return false;
        }
        SharedPreferences.Editor incoming = target.edit().putBoolean(TRANSFER_RECEIVED, true);
        copyProgress(guest, TRANSFER_COPY, incoming, "");
        return incoming.commit();
    }

    // Keep the reservation and its snapshot in the same preference transaction.
    // Resume only from that snapshot, even if the player subsequently plays as a guest.
    private static void copyProgress(SharedPreferences source, String from,
                                     SharedPreferences.Editor destination, String to) {
        for (String key : new String[]{"activeMillis", "firstPickMillis", "firstExpeditionMillis"}) {
            if (source.contains(from + key)) destination.putLong(to + key, source.getLong(from + key, -1));
            else destination.remove(to + key);
        }
        Set<String> announced = source.getStringSet(from + "announced", java.util.Collections.emptySet());
        destination.putString(to + "economy", source.getString(from + "economy", null))
                .putLong(to + "savedAt", source.getLong(from + "savedAt", -1))
                .putLong(to + "savedElapsed", source.getLong(from + "savedElapsed", -1))
                .putInt(to + "savedBoot", source.getInt(from + "savedBoot", -1))
                .putStringSet(to + "announced", new java.util.HashSet<>(announced));
    }

    private ClickerGame(SharedPreferences storage, int bootCount) {
        this.storage = storage;
        this.bootCount = bootCount;
        String stored = storage.getString("economy", null);
        economy = ClickerEconomy.read(stored);
        // Old saves have no record of time spent before this version.
        activeMillis = storage.getLong("activeMillis", storage.contains("economy") ? -1 : 0);
        firstPickMillis = storage.getLong("firstPickMillis", -1);
        firstExpeditionMillis = storage.getLong("firstExpeditionMillis", -1);
        long now = System.currentTimeMillis();
        wallHighWater = storage.getLong("savedAt", now);
        clock = SystemClock.elapsedRealtime();
        pendingAway = economy.grantAwayAfterLoad(ClickerEconomy.awayTime(wallHighWater, now,
                storage.getLong("savedElapsed", -1), clock, storage.getInt("savedBoot", -1), bootCount), stored);
        checkpoint(pendingAway.sparks().signum() > 0);
    }

    void tick() {
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - clock;
        clock = now;
        if (paused) {
            paused = false;
            ClickerEconomy.Away away = economy.grantAway(elapsed);
            if (away.sparks().signum() > 0) {
                if (pendingAway == null || pendingAway.sparks().signum() == 0) pendingAway = away;
                else pendingAway = new ClickerEconomy.Away(pendingAway.milliseconds() + away.milliseconds(),
                        pendingAway.sparks().add(away.sparks()));
            }
            checkpoint(away.sparks().signum() > 0);
        } else {
            if (activeMillis >= 0) activeMillis += elapsed;
            economy.advance(elapsed);
        }
    }

    void pause() {
        if (paused) return;
        save();
        paused = true;
    }

    BigInteger tap() {
        tick();
        BigInteger reward = economy.tap();
        save();
        return reward;
    }

    boolean upgradeTap() { return train(false); }
    boolean trainMining() { return train(true); }

    private boolean train(boolean automatic) {
        tick();
        boolean purchased = economy.train(automatic);
        if (purchased) save();
        return purchased;
    }

    void save() {
        tick();
        checkpoint(false);
    }

    private void checkpoint(boolean settledAway) {
        wallHighWater = Math.max(wallHighWater, System.currentTimeMillis());
        SharedPreferences.Editor snapshot = storage.edit().putString("economy", economy.encode())
                .putLong("activeMillis", activeMillis).putLong("firstPickMillis", firstPickMillis)
                .putLong("firstExpeditionMillis", firstExpeditionMillis)
                .putLong("savedAt", wallHighWater).putLong("savedElapsed", clock).putInt("savedBoot", bootCount);
        // The new balance and its consumed checkpoint land in the same preference transaction.
        if (settledAway) snapshot.commit();
        else snapshot.apply();
    }

    BigInteger balance() { return economy.sparks; }
    BigInteger tapPower() { return economy.tapYield(); }
    BigInteger perSecond() { return economy.passiveYield(); }
    BigInteger tapPowerWith(WorkshopGear.Item item) { return economy.projectedYield(item, false); }
    BigInteger perSecondWith(WorkshopGear.Item item) { return economy.projectedYield(item, true); }
    BigInteger nextGain(boolean automatic) { return economy.nextGain(automatic).shiftLeft(economy.multiplierBits(automatic)); }
    BigInteger gearPassiveGain() { return BigInteger.ONE.shiftLeft(economy.multiplierBits(true)); }
    boolean has(ClickerEconomy.Perk perk) { return economy.has(perk); }
    boolean unlocked(ClickerEconomy.Perk perk) { return economy.unlocked(perk); }
    boolean earned(ClickerEconomy.Achievement goal) { return economy.earned(goal); }
    boolean learn(ClickerEconomy.Perk perk) {
        tick();
        if (!economy.buy(perk)) return false;
        save();
        return true;
    }
    List<ClickerEconomy.Achievement> newAchievements() {
        java.util.Set<String> shown = new java.util.HashSet<>(storage.getStringSet("announced", java.util.Collections.emptySet()));
        List<ClickerEconomy.Achievement> result = new java.util.ArrayList<>();
        for (ClickerEconomy.Achievement a : ClickerEconomy.Achievement.values()) {
            if (earned(a) && shown.add(a.name())) result.add(a);
        }
        if (!result.isEmpty()) storage.edit().putStringSet("announced", shown).apply();
        return result;
    }
    BigInteger tapLevel() { return economy.strength; }
    BigInteger miningLevel() { return economy.mining; }
    BigInteger tapCost() { return economy.strengthCost; }
    BigInteger miningCost() { return economy.miningCost; }
    ClickerEconomy.Away takeAway() {
        ClickerEconomy.Away result = pendingAway;
        pendingAway = null;
        return result;
    }
    int expeditionTaps() { return economy.expeditionTaps(); }
    int expeditionMined() { return economy.expeditionMined(); }
    int expeditionOffline() { return economy.expeditionOffline(); }
    int geodeTraining() { return economy.geodeTraining(); }
    int geodeMined() { return economy.geodeMined(); }
    int geodeOffline() { return economy.geodeOffline(); }
    BigInteger deepLevel() { return economy.deepLevel(); }
    int petHits() { return economy.petHits; }
    long petRestMillis() { return economy.petRestMillis; }
    BigInteger deepGoal() { return economy.deepGoal(); }
    BigInteger deepProgress() { return economy.deepProgress(); }
    BigInteger claimDeepRun() {
        tick();
        BigInteger prize = economy.claimDeepRun();
        if (prize.signum() > 0) save();
        return prize;
    }
    boolean expeditionCompleted(ClickerEconomy.Expedition route) { return economy.expeditionCompleted(route); }
    long firstPickMillis() { return firstPickMillis; }
    long firstExpeditionMillis() { return firstExpeditionMillis; }
    boolean expeditionReady(ClickerEconomy.Expedition route) { return economy.expeditionReady(route); }
    boolean claimExpedition(ClickerEconomy.Expedition route) {
        tick();
        if (!economy.claimExpedition(route)) return false;
        if (firstExpeditionMillis < 0) firstExpeditionMillis = activeMillis;
        save();
        return true;
    }
    boolean rewardEquipped(ClickerEconomy.ExpeditionReward item) { return economy.rewardEquipped(item); }
    boolean equipReward(ClickerEconomy.ExpeditionReward item, boolean equipped) {
        if (!economy.equipReward(item, equipped)) return false;
        save();
        return true;
    }
    WorkshopGear.Item nextItem() { return economy.nextItem(); }
    BigInteger nextItemCost() { return nextItem() == null ? null : nextItem().price; }
    List<WorkshopGear.Item> inventory() { return economy.inventory(); }
    List<WorkshopGear.Item> market() { return WorkshopGear.CATALOG; }
    WorkshopGear.Item heldItem() { return economy.hand; }
    WorkshopGear.Item armorItem() { return economy.armor; }
    void removeArmor() { tick(); economy.armor = null; save(); }
    boolean isOwned(WorkshopGear.Item item) { return economy.owns(item); }
    boolean canBuy(WorkshopGear.Item item) { return economy.canBuy(item); }
    BigInteger itemPrice(WorkshopGear.Item item) { return item.price; }

    boolean buyItem(WorkshopGear.Item item) {
        tick();
        if (!economy.buyItem(item)) return false;
        if (item == WorkshopGear.CATALOG.get(1) && firstPickMillis < 0) firstPickMillis = activeMillis;
        save();
        return true;
    }

    boolean equip(WorkshopGear.Item item) {
        tick();
        if (!economy.equip(item)) return false;
        save();
        return true;
    }
}

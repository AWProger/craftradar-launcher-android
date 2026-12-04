package ru.craftradar.mobile;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Earned sparks, permanent skills and the equipment bought with those sparks. */
final class ClickerEconomy {
    private static final String EQUIPMENT_SAVE = "gear2;";
    private static final BigInteger ONE = BigInteger.ONE, ZERO = BigInteger.ZERO;
    BigInteger sparks = ZERO, power = ONE, rate = ZERO;
    BigInteger strength = ZERO, mining = ZERO;
    BigInteger strengthCost = BigInteger.TEN, miningCost = BigInteger.valueOf(25);
    private final Set<WorkshopGear.Item> owned = new HashSet<>();
    private final Set<Perk> perks = EnumSet.noneOf(Perk.class);
    BigInteger taps = ZERO, mined = ZERO;
    private BigInteger offlineMined = ZERO;
    private boolean expeditionReward;
    private boolean geodeReward;
    private BigInteger deepRuns = ZERO, deepStart = ZERO;
    int petHits;
    long petRestMillis;
    static final int PET_HITS = 100;
    static final long PET_REST = 15 * 60_000L;
    private BigInteger geodeMinedStart = ZERO, geodeOfflineStart = ZERO;
    private final Set<ExpeditionReward> equippedRewards = EnumSet.noneOf(ExpeditionReward.class);
    static final int EXPEDITION_TAPS = 25;
    static final int EXPEDITION_MINED = 40;
    static final int EXPEDITION_OFFLINE = 15;
    static final int GEODE_TRAINING = 4;
    static final int GEODE_MINED = 600;
    static final int GEODE_OFFLINE = 150;

    enum Expedition {
        AMBER("Янтарная штольня"), GEODE("Бирюзовый разлом");

        final String title;
        Expedition(String title) { this.title = title; }
    }

    enum ExpeditionReward {
        VISOR(Expedition.AMBER, "Визор разведчика", "Головной убор"),
        PET(Expedition.AMBER, "Уголёк", "Питомец"),
        BACKDROP(Expedition.AMBER, "Янтарная штольня", "Фон мастерской"),
        GEODE_BACKDROP(Expedition.GEODE, "Кристальная пещера", "Фон мастерской");

        final Expedition expedition;
        final String title, category;
        ExpeditionReward(Expedition expedition, String title, String category) {
            this.expedition = expedition;
            this.title = title;
            this.category = category;
        }
    }

    record Away(long milliseconds, BigInteger sparks) {}

    private static final long MAX_AWAY = 8 * 60 * 60 * 1000L;

    static long awayTime(long previousWall, long currentWall, long previousElapsed, long currentElapsed,
                         int previousBoot, int currentBoot) {
        boolean sameBoot = previousBoot >= 0 && previousBoot == currentBoot && previousElapsed >= 0;
        long previous = sameBoot ? previousElapsed : previousWall;
        long current = sameBoot ? currentElapsed : currentWall;
        return previous < 0 || current <= previous ? 0 : Math.min(MAX_AWAY, current - previous);
    }

    Away grantAwayAfterLoad(long milliseconds, String saved) {
        if (saved == null || saved.startsWith(EQUIPMENT_SAVE)) return grantAway(milliseconds);
        // The last session accrued at the old, inventory-wide rate, even with a weaker tool equipped.
        Away settled = grantAway(milliseconds, rate.shiftLeft(multiplierBits(true)));
        if (owns(WorkshopGear.byId(1)) && rate.signum() == 0) rate = ONE;
        return settled;
    }

    Away grantAway(long milliseconds) {
        return grantAway(milliseconds, passiveYield());
    }

    private Away grantAway(long milliseconds, BigInteger production) {
        long eligible = Math.max(0, Math.min(milliseconds, MAX_AWAY));
        if (rewardEquipped(ExpeditionReward.PET)) petRestMillis = Math.min(PET_REST, petRestMillis + eligible);
        BigInteger before = sparks;
        advance(eligible, production);
        BigInteger reward = sparks.subtract(before);
        offlineMined = offlineMined.add(reward);
        return new Away(eligible, reward);
    }

    int expeditionTaps() { return taps.min(BigInteger.valueOf(EXPEDITION_TAPS)).intValue(); }
    int expeditionMined() { return mined.min(BigInteger.valueOf(EXPEDITION_MINED)).intValue(); }
    int expeditionOffline() { return offlineMined.min(BigInteger.valueOf(EXPEDITION_OFFLINE)).intValue(); }
    boolean expeditionCompleted() { return expeditionReward; }
    boolean expeditionReady() {
        return !expeditionReward && earned(Achievement.PICKAXE)
                && expeditionTaps() == EXPEDITION_TAPS && expeditionMined() == EXPEDITION_MINED
                && expeditionOffline() == EXPEDITION_OFFLINE;
    }
    boolean claimExpedition() {
        if (!expeditionReady()) return false;
        expeditionReward = true;
        geodeMinedStart = mined;
        geodeOfflineStart = offlineMined;
        return true;
    }
    boolean expeditionCompleted(Expedition expedition) {
        return expedition == Expedition.GEODE ? geodeReward : expeditionReward;
    }
    int geodeTraining() { return mining.min(BigInteger.valueOf(GEODE_TRAINING)).intValue(); }
    int geodeMined() { return mined.subtract(geodeMinedStart).min(BigInteger.valueOf(GEODE_MINED)).intValue(); }
    int geodeOffline() { return offlineMined.subtract(geodeOfflineStart).min(BigInteger.valueOf(GEODE_OFFLINE)).intValue(); }
    boolean expeditionReady(Expedition expedition) {
        if (expedition == Expedition.AMBER) return expeditionReady();
        return expeditionReward && !geodeReward && geodeTraining() == GEODE_TRAINING
                && geodeMined() == GEODE_MINED && geodeOffline() == GEODE_OFFLINE;
    }
    boolean claimExpedition(Expedition expedition) {
        if (expedition == Expedition.AMBER) return claimExpedition();
        if (!expeditionReady(expedition)) return false;
        geodeReward = true;
        deepStart = mined;
        return true;
    }
    BigInteger deepLevel() { return deepRuns.add(ONE); }
    BigInteger deepGoal() { return deepLevel().multiply(BigInteger.valueOf(1500)); }
    BigInteger deepProgress() { return mined.subtract(deepStart).min(deepGoal()); }
    BigInteger claimDeepRun() {
        if (!geodeReward || deepProgress().compareTo(deepGoal()) < 0) return ZERO;
        BigInteger prize = deepGoal().divide(BigInteger.valueOf(5));
        deepStart = mined;
        deepRuns = deepLevel();
        sparks = sparks.add(prize);
        return prize;
    }
    boolean rewardEquipped(ExpeditionReward item) { return equippedRewards.contains(item); }
    boolean equipReward(ExpeditionReward item, boolean equipped) {
        if (!expeditionCompleted(item.expedition)) return false;
        if (!equipped) return equippedRewards.remove(item);
        if (!equippedRewards.add(item)) return false;
        if (item == ExpeditionReward.BACKDROP) equippedRewards.remove(ExpeditionReward.GEODE_BACKDROP);
        if (item == ExpeditionReward.GEODE_BACKDROP) equippedRewards.remove(ExpeditionReward.BACKDROP);
        return true;
    }
    enum Perk {
        SHARP("Заточка", 1, 24, false),
        VEIN("Чутьё на руду", 3, 90, true),
        GRIP("Крепкий хват", 6, 250, false),
        TUNNEL("Глубокая шахта", 12, 1500, true),
        STRIKE("Точный удар", 18, 3200, false),
        GALLERY("Сеть штолен", 38, 48000, true);
        final String title;
        final int itemId;
        final BigInteger price;
        final boolean passive;
        Perk(String title, int itemId, int price, boolean passive) {
            this.title = title; this.itemId = itemId;
            this.price = BigInteger.valueOf(price); this.passive = passive;
        }
        String effect() { return passive ? "×2 к самостоятельной добыче" : "×2 к искрам за касание"; }
    }
    boolean unlocked(Perk perk) { return owns(WorkshopGear.byId(perk.itemId)); }
    boolean has(Perk perk) { return perks.contains(perk); }
    int multiplierBits(boolean passive) {
        int bits = 0;
        for (Perk perk : perks) if (perk.passive == passive) bits++;
        return bits;
    }
    boolean buy(Perk perk) {
        if (!unlocked(perk) || has(perk) || sparks.compareTo(perk.price) < 0) return false;
        sparks = sparks.subtract(perk.price);
        perks.add(perk);
        return true;
    }
    BigInteger tapYield() { return yieldWith(hand, armor, false); }
    BigInteger passiveYield() { return yieldWith(hand, armor, true); }

    BigInteger projectedYield(WorkshopGear.Item item, boolean passive) {
        return "armor".equals(item.kind) ? yieldWith(hand, item, passive) : yieldWith(item, armor, passive);
    }

    private BigInteger yieldWith(WorkshopGear.Item tool, WorkshopGear.Item chest, boolean passive) {
        // Historical power/rate include the strongest purchased equipment in both slots.
        int adjustment = bonus(tool, passive) + bonus(chest, passive)
                - bonus(bestHand, passive) - bonus(bestArmor, passive);
        return (passive ? rate : power).add(BigInteger.valueOf(adjustment))
                .max(passive ? ZERO : ONE).shiftLeft(multiplierBits(passive));
    }

    private static int bonus(WorkshopGear.Item item, boolean passive) {
        if (item == null) return 0;
        return passive ? item.passiveBonus : item.tapBonus;
    }
    enum Achievement {
        FIRST_TAP("Первая искра", "Коснуться персонажа"),
        PICKAXE("За работу", "Купить деревянную кирку"),
        AUTONOMOUS("Самостоятельный шахтёр", "Добыть первую искру без касания"),
        FIRST_PERK("Дело мастера", "Купить улучшение в инвентаре"),
        HUNDRED("Твёрдая рука", "Коснуться персонажа 100 раз"),
        ARMOR("По размеру", "Получить первую кирасу"),
        THOUSAND("Богатая жила", "Добыть самостоятельно 1 000 искр"),
        DIAMOND("Алмазный век", "Купить алмазную кирку");
        final String title, task;
        Achievement(String title, String task) { this.title = title; this.task = task; }
    }
    boolean earned(Achievement goal) {
        switch (goal) {
            case FIRST_TAP: return taps.signum() > 0;
            case PICKAXE: return owns(WorkshopGear.byId(1));
            case AUTONOMOUS: return mined.signum() > 0;
            case FIRST_PERK: return !perks.isEmpty();
            case HUNDRED: return taps.compareTo(BigInteger.valueOf(100)) >= 0;
            case ARMOR: return owns(WorkshopGear.byId(5));
            case THOUSAND: return mined.compareTo(BigInteger.valueOf(1000)) >= 0;
            case DIAMOND: return owns(WorkshopGear.byId(12));
            default: throw new AssertionError(goal);
        }
    }
    WorkshopGear.Item hand = WorkshopGear.CATALOG.get(0), armor;
    private WorkshopGear.Item bestHand = hand, bestArmor;
    int fraction;

    ClickerEconomy() { owned.add(hand); }

    void advance(long milliseconds) {
        advance(milliseconds, passiveYield());
    }

    private void advance(long milliseconds, BigInteger production) {
        if (milliseconds <= 0 || production.signum() == 0) return;
        BigInteger amount = production.multiply(BigInteger.valueOf(milliseconds)).add(BigInteger.valueOf(fraction));
        BigInteger[] parts = amount.divideAndRemainder(BigInteger.valueOf(1000));
        sparks = sparks.add(parts[0]);
        mined = mined.add(parts[0]);
        fraction = parts[1].intValue();
    }

    BigInteger tap() {
        BigInteger amount = tapYield();
        sparks = sparks.add(amount);
        taps = taps.add(ONE);
        if (rewardEquipped(ExpeditionReward.PET) && petHits < PET_HITS) petHits++;
        return amount;
    }

    BigInteger nextGain(boolean automatic) {
        return (automatic ? rate : power).divide(BigInteger.valueOf(4)).max(ONE);
    }

    boolean owns(WorkshopGear.Item item) { return owned.contains(item); }

    private void remember(WorkshopGear.Item item) {
        owned.add(item);
        if ("armor".equals(item.kind)) {
            if (bestArmor == null || bestArmor.at < item.at) bestArmor = item;
        } else if (bestHand.at < item.at) {
            bestHand = item;
        }
    }

    List<WorkshopGear.Item> inventory() {
        List<WorkshopGear.Item> list = new ArrayList<>();
        for (WorkshopGear.Item item : WorkshopGear.CATALOG) if (owns(item)) list.add(item);
        return list;
    }

    WorkshopGear.Item nextItem() {
        for (WorkshopGear.Item item : WorkshopGear.CATALOG) if (!owns(item)) return item;
        return null;
    }

    boolean canBuy(WorkshopGear.Item item) {
        return item != null && item == nextItem() && sparks.compareTo(item.price) >= 0;
    }

    boolean equip(WorkshopGear.Item item) {
        if (!owns(item)) return false;
        if ("armor".equals(item.kind)) armor = item;
        else hand = item;
        return true;
    }

    boolean buyItem(WorkshopGear.Item item) {
        if (!canBuy(item)) return false;
        sparks = sparks.subtract(item.price);
        WorkshopGear.Item previous = "armor".equals(item.kind) ? bestArmor : bestHand;
        power = power.add(BigInteger.valueOf(Math.max(0, item.tapBonus - bonus(previous, false))));
        rate = rate.add(BigInteger.valueOf(Math.max(0, item.passiveBonus - bonus(previous, true))));
        remember(item);
        equip(item);
        return true;
    }

    boolean train(boolean automatic) {
        if (automatic ? !owns(WorkshopGear.CATALOG.get(1)) : nextItem() != null) return false;
        BigInteger price = automatic ? miningCost : strengthCost;
        if (sparks.compareTo(price) < 0) return false;
        sparks = sparks.subtract(price);
        BigInteger nextPrice = price.add(price.add(BigInteger.valueOf(2)).divide(BigInteger.valueOf(3)));
        if (automatic) {
            mining = mining.add(ONE);
            rate = rate.add(nextGain(true));
            miningCost = nextPrice;
        } else {
            strength = strength.add(ONE);
            power = power.add(nextGain(false));
            rate = rate.add(ONE);
            strengthCost = nextPrice;
        }
        return true;
    }

    String encode() {
        StringBuilder ids = new StringBuilder();
        for (WorkshopGear.Item item : inventory()) {
            if (ids.length() > 0) ids.append(',');
            ids.append(item.at);
        }
        List<String> learned = new ArrayList<>();
        for (Perk perk : perks) learned.add(perk.name());
        List<String> worn = new ArrayList<>();
        for (ExpeditionReward reward : equippedRewards) worn.add(reward.name());
        String save = EQUIPMENT_SAVE + sparks + ":" + power + ":" + rate + ":" + strength + ":" + mining + ":" + strengthCost
                + ":" + miningCost + ":" + fraction + ":" + ids + ":" + hand.at + ":" + (armor == null ? -1 : armor.at)
                + ":" + String.join(",", learned) + ":" + taps + ":" + mined + ":" + offlineMined
                + ":" + (expeditionReward ? "1" : "0") + ":" + String.join(",", worn);
        String base = expeditionReward ? save + ":" + (geodeReward ? "1" : "0") + ":" + geodeMinedStart
                + ":" + geodeOfflineStart + (geodeReward ? ":" + deepRuns + ":" + deepStart : "") : save;
        return petHits == 0 && petRestMillis == 0 ? base : base + "|" + petHits + "|" + petRestMillis;
    }

    static ClickerEconomy read(String saved) {
        ClickerEconomy e = new ClickerEconomy();
        if (saved == null) return e;
        if (saved.startsWith(EQUIPMENT_SAVE)) saved = saved.substring(EQUIPMENT_SAVE.length());
        int companion = saved.indexOf('|');
        if (companion >= 0) {
            String[] bond = saved.substring(companion + 1).split("\\|", -1);
            if (bond.length != 2) throw new IllegalArgumentException("Invalid companion progress");
            e.petHits = Integer.parseInt(bond[0]);
            e.petRestMillis = Long.parseLong(bond[1]);
            if (e.petHits < 0 || e.petHits > PET_HITS || e.petRestMillis < 0 || e.petRestMillis > PET_REST)
                throw new IllegalArgumentException("Invalid companion progress");
            saved = saved.substring(0, companion);
        }
        String[] parts = saved.split(":", -1);
        if (parts.length != 8 && parts.length != 11 && parts.length != 14 && parts.length != 17 && parts.length != 20 && parts.length != 22)
            throw new IllegalArgumentException("Invalid saved game");
        BigInteger[] values = new BigInteger[7];
        for (int i = 0; i < values.length; i++) {
            values[i] = new BigInteger(parts[i]);
            if (values[i].signum() < 0) throw new IllegalArgumentException("Negative saved value");
        }
        e.fraction = Integer.parseInt(parts[7]);
        if (e.fraction < 0 || e.fraction >= 1000 || values[1].signum() == 0
                || values[5].signum() == 0 || values[6].signum() == 0) throw new IllegalArgumentException("Invalid saved game");
        e.sparks = values[0]; e.power = values[1]; e.rate = values[2]; e.strength = values[3];
        e.mining = values[4]; e.strengthCost = values[5]; e.miningCost = values[6];
        if (parts.length == 8) {
            WorkshopGear.Item last = WorkshopGear.legacyLast(e.strength.add(e.mining));
            for (WorkshopGear.Item item : WorkshopGear.CATALOG) {
                if (item.at > last.at) break;
                e.remember(item);
                e.equip(item);
            }
        } else {
            for (String id : parts[8].split(",")) {
                WorkshopGear.Item item = WorkshopGear.byId(Integer.parseInt(id));
                if (item != null) e.remember(item);
            }
            e.equip(WorkshopGear.byId(Integer.parseInt(parts[9])));
            e.equip(WorkshopGear.byId(Integer.parseInt(parts[10])));
        }
        if (parts.length >= 14) {
            if (!parts[11].isEmpty()) for (String code : parts[11].split(",")) e.perks.add(Perk.valueOf(code));
            e.taps = new BigInteger(parts[12]);
            e.mined = new BigInteger(parts[13]);
        }
        if (parts.length >= 17) {
            e.offlineMined = new BigInteger(parts[14]);
            if (e.offlineMined.signum() < 0 || e.offlineMined.compareTo(e.mined) > 0
                    || (!parts[15].equals("0") && !parts[15].equals("1")))
                throw new IllegalArgumentException("Invalid expedition progress");
            e.expeditionReward = parts[15].equals("1");
            if (parts.length >= 20) {
                e.geodeMinedStart = new BigInteger(parts[18]);
                e.geodeOfflineStart = new BigInteger(parts[19]);
                if (!e.expeditionReward || (!parts[17].equals("0") && !parts[17].equals("1"))
                        || e.geodeMinedStart.signum() < 0 || e.geodeMinedStart.compareTo(e.mined) > 0
                        || e.geodeOfflineStart.signum() < 0 || e.geodeOfflineStart.compareTo(e.offlineMined) > 0
                        || e.geodeOfflineStart.compareTo(e.geodeMinedStart) > 0)
                    throw new IllegalArgumentException("Invalid geode expedition progress");
                e.geodeReward = parts[17].equals("1");
                e.deepStart = e.mined;
                if (parts.length == 22) {
                    e.deepRuns = new BigInteger(parts[20]);
                    e.deepStart = new BigInteger(parts[21]);
                    if (!e.geodeReward || e.deepRuns.signum() < 0 || e.deepStart.signum() < 0 || e.deepStart.compareTo(e.mined) > 0)
                        throw new IllegalArgumentException("Invalid deep expedition progress");
                }
            } else if (e.expeditionReward) {
                e.geodeMinedStart = e.mined;
                e.geodeOfflineStart = e.offlineMined;
            }
            if (e.expeditionReward && !parts[16].isEmpty())
                for (String name : parts[16].split(",")) e.equipReward(ExpeditionReward.valueOf(name), true);
        }
        return e;
    }
}

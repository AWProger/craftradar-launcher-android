package ru.craftradar.mobile;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The IDs also identify equipment earned in older versions of the workshop. */
final class WorkshopGear {
    static final class Item {
        final String name, kind;
        final int color, tier, at, tapBonus, passiveBonus;
        final BigInteger price;

        Item(int at, int price, String name, String kind, int color, int tier, int tapBonus, int passiveBonus) {
            this.at = at;
            this.price = BigInteger.valueOf(price);
            this.name = name;
            this.kind = kind;
            this.color = color;
            this.tier = tier;
            this.tapBonus = tapBonus;
            this.passiveBonus = passiveBonus;
        }
    }

    private static final int WOOD = 0xffc28e52, STONE = 0xffaaaaaf, IRON = 0xffdfebef,
            GOLD = 0xffffce4d, DIAMOND = 0xff5ce4df, NETHERITE = 0xffa494a8;
    private static final Item[] ITEMS = {
        new Item(0, 0, "Палка", "stick", WOOD, 0, 0, 0),
        new Item(1, 10, "Деревянная кирка", "pickaxe", WOOD, 1, 1, 1),
        new Item(3, 35, "Каменная кирка", "pickaxe", STONE, 2, 2, 2),
        new Item(5, 85, "Кожаная кираса", "armor", 0xffa66945, 1, 1, 1),
        new Item(6, 160, "Железная кирка", "pickaxe", IRON, 3, 3, 3),
        new Item(9, 300, "Золотая кирка", "pickaxe", GOLD, 4, 4, 4),
        new Item(12, 550, "Алмазная кирка", "pickaxe", DIAMOND, 5, 5, 5),
        new Item(15, 1000, "Незеритовая кирка", "pickaxe", NETHERITE, 6, 6, 6),
        new Item(18, 1800, "Деревянный меч", "sword", WOOD, 1, 8, 7),
        new Item(20, 3000, "Кольчуга", "armor", STONE, 2, 3, 2),
        new Item(22, 5000, "Каменный меч", "sword", STONE, 2, 11, 8),
        new Item(26, 8000, "Железный меч", "sword", IRON, 3, 14, 9),
        new Item(30, 13000, "Золотой меч", "sword", GOLD, 4, 18, 10),
        new Item(34, 21000, "Железный нагрудник", "armor", IRON, 3, 8, 3),
        new Item(38, 34000, "Алмазный меч", "sword", DIAMOND, 5, 24, 11),
        new Item(42, 55000, "Незеритовый меч", "sword", NETHERITE, 6, 32, 12),
        new Item(48, 89000, "Лук", "bow", WOOD, 1, 42, 13),
        new Item(54, 144000, "Алмазный нагрудник", "armor", DIAMOND, 5, 20, 4),
        new Item(60, 233000, "Алмазный топор", "axe", DIAMOND, 5, 57, 14),
        new Item(70, 377000, "Трезубец", "trident", 0xff8ad9c9, 6, 76, 15),
        new Item(80, 610000, "Незеритовый нагрудник", "armor", NETHERITE, 6, 44, 5)
    };

    static final List<Item> CATALOG = Collections.unmodifiableList(Arrays.asList(ITEMS));

    static Item byId(int id) {
        for (Item item : ITEMS) if (item.at == id) return item;
        return null;
    }

    static Item legacyLast(BigInteger levels) {
        Item last = ITEMS[0];
        for (Item item : ITEMS) {
            if (levels.compareTo(BigInteger.valueOf(item.at)) < 0) break;
            last = item;
        }
        return last;
    }
}

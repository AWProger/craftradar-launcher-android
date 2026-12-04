package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** Bundled workshop cosmetics. Server keys stay stable when their artwork is revised. */
final class WorkshopCosmetics {
    enum Slot { HEAD, PET, BACKDROP }

    enum Item {
        SCOUT_HOOD("radar_scout_hood", "Капюшон ночной разведки", Slot.HEAD),
        SCOUT_PET("radar_scout_pet", "Питомец Светляк", Slot.PET),
        SCOUT_BACKDROP("radar_scout_backdrop", "Ночная обсерватория", Slot.BACKDROP);

        final String key, title;
        final Slot slot;

        Item(String key, String title, Slot slot) {
            this.key = key;
            this.title = title;
            this.slot = slot;
        }

        static Item byKey(String key) {
            for (Item item : values()) if (item.key.equals(key)) return item;
            return null;
        }
    }

    private WorkshopCosmetics() {}

    static EnumSet<Item> supported(JSONArray items) {
        EnumSet<Item> result = EnumSet.noneOf(Item.class);
        if (items == null) return result;
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row == null || row.optLong("quantity") <= 0) continue;
            Item item = Item.byKey(row.optString("key"));
            if (item != null) result.add(item);
        }
        return result;
    }

    static boolean acceptsSnapshot(long owner, JSONObject snapshot) {
        if (owner <= 0 || snapshot == null || snapshot.optJSONArray("inventory") == null) return false;
        JSONObject user = snapshot.optJSONObject("user");
        return user != null && user.optLong("id") == owner;
    }

    static void confirmInventory(Context context, JSONObject snapshot) {
        long owner = LauncherChatPanel.currentOwner(context);
        if (!acceptsSnapshot(owner, snapshot)) return;
        SharedPreferences store = preferences(context, owner);
        EnumSet<Item> owned = supported(snapshot.optJSONArray("inventory"));
        EnumSet<Item> equipped = retainOwned(read(store, "equipped"), owned);
        store.edit().putStringSet("owned", keys(owned)).putStringSet("equipped", keys(equipped)).apply();
    }

    static EnumSet<Item> owned(Context context) {
        long owner = LauncherChatPanel.currentOwner(context);
        return owner > 0 ? read(preferences(context, owner), "owned") : EnumSet.noneOf(Item.class);
    }

    static EnumSet<Item> equipped(Context context) {
        long owner = LauncherChatPanel.currentOwner(context);
        if (owner <= 0) return EnumSet.noneOf(Item.class);
        SharedPreferences store = preferences(context, owner);
        return retainOwned(read(store, "equipped"), read(store, "owned"));
    }

    static boolean toggle(Context context, Item item) {
        long owner = LauncherChatPanel.currentOwner(context);
        if (owner <= 0) return false;
        SharedPreferences store = preferences(context, owner);
        EnumSet<Item> owned = read(store, "owned");
        if (!owned.contains(item)) return false;
        EnumSet<Item> equipped = retainOwned(read(store, "equipped"), owned);
        changeEquipment(equipped, item);
        store.edit().putStringSet("equipped", keys(equipped)).apply();
        return true;
    }

    static boolean applyOutfit(Context context, long owner, EnumSet<Item> selected) {
        if (owner != LauncherChatPanel.currentOwner(context)) return false;
        if (owner <= 0) return selected.isEmpty();
        SharedPreferences store = preferences(context, owner);
        if (!read(store, "owned").containsAll(selected)) return false;
        store.edit().putStringSet("equipped", keys(selected)).apply();
        return true;
    }

    static void changeEquipment(EnumSet<Item> equipped, Item item) {
        if (equipped.remove(item)) return;
        equipped.removeIf(other -> other.slot == item.slot);
        equipped.add(item);
    }

    static EnumSet<Item> previewWith(EnumSet<Item> current, EnumSet<Item> offered) {
        EnumSet<Item> preview = current.clone();
        for (Item item : offered) {
            if (!preview.contains(item)) changeEquipment(preview, item);
        }
        return preview;
    }

    static EnumSet<Item> retainOwned(EnumSet<Item> equipped, EnumSet<Item> owned) {
        EnumSet<Item> retained = equipped.clone();
        retained.retainAll(owned);
        return retained;
    }

    static SharedPreferences preferences(Context context, long owner) {
        return context.getSharedPreferences("workshop-cosmetics-v1-" + owner, Context.MODE_PRIVATE);
    }

    private static EnumSet<Item> read(SharedPreferences store, String name) {
        EnumSet<Item> items = EnumSet.noneOf(Item.class);
        for (String key : store.getStringSet(name, java.util.Collections.emptySet())) {
            Item item = Item.byKey(key);
            if (item != null) items.add(item);
        }
        return items;
    }

    private static Set<String> keys(EnumSet<Item> items) {
        Set<String> keys = new HashSet<>();
        for (Item item : items) keys.add(item.key);
        return keys;
    }
}

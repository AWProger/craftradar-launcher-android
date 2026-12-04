package ru.craftradar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;

/** Selected public-facing attributes extracted from the private account response. */
final class PlayerCardStyle {
    final String frame, banner, nick, caption;

    private PlayerCardStyle(String frame, String banner, String nick, String caption) {
        this.frame = frame;
        this.banner = banner;
        this.nick = nick;
        this.caption = caption;
    }

    static PlayerCardStyle fromMe(long accountId, JSONObject me) {
        if (accountId <= 0 || !(me.opt("id") instanceof Number) || me.optLong("id") != accountId) return null;
        JSONObject style = me.optJSONObject("style");
        if (style == null) return null;
        JSONObject catalog = style.optJSONObject("catalog");
        if (catalog == null) return null;
        String[] keys = {"frame", "banner", "badge", "title", "nick", "effect", "chat"};
        String[] groups = {"frames", "banners", "badges", "titles", "nicks", "effects", "chat_icons"};
        String[] labels = {"Рамка", "Фон", "Бейдж", "Титул", "Цвет ника", "Эффект", "Значок"};
        String[] selected = new String[keys.length];
        StringBuilder caption = new StringBuilder();
        for (int i = 0; i < keys.length; i++) {
            String id = style.optString(keys[i]);
            selected[i] = "";
            if (!id.matches("[a-z]{1,32}") || id.equals("none") || id.equals("default")) continue;
            JSONArray entries = catalog.optJSONArray(groups[i]);
            if (entries == null) continue;
            for (int j = 0; j < entries.length(); j++) {
                JSONObject entry = entries.optJSONObject(j);
                if (entry == null || !id.equals(entry.optString("id")) || !entry.optBoolean("unlocked")) continue;
                Object value = entry.opt("name");
                if (!(value instanceof String)) break;
                String name = ((String)value).trim();
                if (name.isEmpty() || name.length() > 80 || name.matches("(?s).*\\p{Cntrl}.*")) break;
                if (caption.length() > 0) caption.append("  ·  ");
                caption.append(labels[i]).append(" — ").append(name);
                selected[i] = id;
                break;
            }
        }
        return caption.length() == 0 ? null : new PlayerCardStyle(selected[0], selected[1], selected[4], caption.toString());
    }
    // Colors follow the website card palette; the banner is darkened beneath text.
    int frameColor() {
        switch (frame) {
            case "stone": return 0xff8a9099;
            case "iron": return 0xffd9dee4;
            case "gold": return 0xfff2c14e;
            case "diamond": return 0xff5ce1e6;
            case "redstone": return 0xffe5352b;
            case "emerald": return 0xff2fcf6b;
            case "amethyst": return 0xffa874f0;
            case "obsidian": return 0xff3a2a5c;
            case "ember": return 0xffff7a1a;
            case "frost": return 0xffbfe9ff;
            case "prism": return 0xffff5ec4;
            case "void": return 0xff120a24;
            case "copper": return 0xffc8743a;
            case "lapis": return 0xff2b5fd9;
            case "quartz": return 0xffefe6dc;
            case "netherite": return 0xff4a3f45;
            case "sculk": return 0xff0f4c5c;
            case "dragon": return 0xffb026ff;
            default: return 0x00000000;
        }
    }

    int bannerColor() {
        switch (banner) {
            case "meadow": return 0xff274b30;
            case "night": return 0xff192544;
            case "nether": return 0xff401f21;
            case "end": return 0xff23213f;
            case "ocean": return 0xff143a51;
            case "desert": return 0xff655c45;
            case "cherry": return 0xff61415a;
            case "aurora": return 0xff1a5c4c;
            case "halloween": return 0xff251c35;
            case "newyear": return 0xff163833;
            case "deepdark": return 0xff121e29;
            case "sunset": return 0xff5b2e46;
            case "jungle": return 0xff1a4530;
            case "mushroom": return 0xff3a384d;
            case "basalt": return 0xff1f262f;
            case "starfall": return 0xff16213f;
            case "citadel": return 0xff1f1e38;
            default: return 0xff17212d;
        }
    }

    int nameColor() {
        switch (nick) {
            case "green": return 0xff7dc08e;
            case "sky": return 0xff7bb4e2;
            case "crimson": return 0xffe2817c;
            case "gold": return 0xffd8b66c;
            case "ender": return 0xffba92e7;
            case "mint": return 0xff71c3b0;
            case "coral": return 0xffec9788;
            case "neon": return 0xff6ad1de;
            case "rainbow": return 0xfff9c777;
            case "glitch": return 0xff76e4f4;
            case "ice": return 0xff9addf6;
            case "lava": return 0xffffb661;
            case "galaxy": return 0xffd888e2;
            default: return 0xffeff6ff;
        }
    }
}

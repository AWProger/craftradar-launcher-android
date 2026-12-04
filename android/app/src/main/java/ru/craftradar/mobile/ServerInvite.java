package ru.craftradar.mobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Portable chat text. An invitation identifies a catalog entry, never a game address. */
final class ServerInvite {
    private static final String PREFIX = "Приглашение на сервер CraftRadar https://craftradar.ru/server.php?id=";
    private static final Pattern INVITATION = Pattern.compile(Pattern.quote(PREFIX) + "([1-9][0-9]{0,9})");
    private static final long MAX_SERVER_ID = 4_294_967_295L;

    private ServerInvite() {}

    static boolean validId(long id) { return id > 0 && id <= MAX_SERVER_ID; }

    static String message(long id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid server ID");
        return PREFIX + id;
    }

    static long read(String text) {
        if (text == null) return 0;
        Matcher match = INVITATION.matcher(text);
        if (!match.matches()) return 0;
        long id = Long.parseLong(match.group(1));
        return validId(id) ? id : 0;
    }
}

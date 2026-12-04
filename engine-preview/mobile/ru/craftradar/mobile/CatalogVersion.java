package ru.craftradar.mobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Classifies the text the server owner supplied. It cannot verify protocol negotiation. */
final class CatalogVersion {
    enum Match { SUPPORTED, INCOMPATIBLE, UNKNOWN }

    private static final String VERSION = "(\\d{1,2})\\.(\\d{1,2})(?:\\.(\\d{1,3}|[xх*]))?";
    private static final Pattern EXACT = Pattern.compile("^" + VERSION + "$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLAIM = Pattern.compile(
            "^(?:(?:minecraft|java|paper|purpur|spigot|fabric|vanilla|velocity)\\s+)?"
                    + VERSION + "(?:\\s*(?:-|–|—|\\.{2,}|…|to)\\s*" + VERSION + "|(\\+))?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static Match compare(String minecraft, String advertised) {
        Matcher actual = EXACT.matcher(minecraft);
        if (!actual.matches()) return Match.UNKNOWN;
        int installation = number(actual, 1, 0);
        boolean found = false;
        for (String part : advertised.trim().split("[,;/|]", -1)) {
            Matcher claim = CLAIM.matcher(part.trim());
            if (!claim.matches()) return Match.UNKNOWN;
            int first = number(claim, 1, 0);
            int last = claim.group(7) != null ? Integer.MAX_VALUE
                    : claim.group(4) == null ? number(claim, 1, 999) : number(claim, 4, 999);
            if (first > last) return Match.UNKNOWN;
            if (installation >= first && installation <= last) found = true;
        }
        return found ? Match.SUPPORTED : Match.INCOMPATIBLE;
    }

    private static int number(Matcher match, int group, int unspecifiedPatch) {
        String patch = match.group(group + 2);
        int revision = patch == null || patch.length() == 1 && !Character.isDigit(patch.charAt(0))
                ? unspecifiedPatch : Integer.parseInt(patch);
        return Integer.parseInt(match.group(group)) * 100000 + Integer.parseInt(match.group(group + 1)) * 1000 + revision;
    }

    private CatalogVersion() {}
}

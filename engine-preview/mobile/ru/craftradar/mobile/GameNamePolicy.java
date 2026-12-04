package ru.craftradar.mobile;

/** Choosing a local offline name never confers a Microsoft identity. */
final class GameNamePolicy {
    static String preferred(String linkedNick, String siteName) {
        return valid(linkedNick) ? linkedNick : valid(siteName) ? siteName : "";
    }

    static boolean valid(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{3,16}");
    }

    enum Action { KEEP, CREATE, OFFER, ASK }

    static Action onEntry(boolean site, boolean empty, boolean selectedOffline, String selectedName,
                          String preferred, boolean previouslyOffered) {
        if (!site || previouslyOffered) return Action.KEEP;
        if (empty) return preferred.isEmpty() ? Action.ASK : Action.CREATE;
        if (selectedOffline && selectedName != null && selectedName.matches("Player[0-9]{4}")
                && !selectedName.equals(preferred)) {
            return preferred.isEmpty() ? Action.ASK : Action.OFFER;
        }
        return Action.KEEP;
    }
}

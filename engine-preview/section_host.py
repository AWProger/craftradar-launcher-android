"""Use the game manager's window and rail to display the shared CraftRadar sections."""
from pathlib import Path
import sys

source = Path(sys.argv[1]) / "java/ru/craftradar/mobile/MainActivity.java"
code = source.read_text(encoding="utf-8")


def replace(old, new):
    global code
    if code.count(old) != 1:
        raise ValueError("Unexpected shared section source: " + old[:80])
    code = code.replace(old, new, 1)


def region(start, end, new):
    first = code.index(start)
    last = code.index(end, first)
    replace(code[first:last], new)


replace("public final class MainActivity extends Activity", """public abstract class MainActivity
        extends com.tungsten.fcllibrary.component.FCLActivity""")
region("    public static void openSection(", "    @Override protected void onResume()", """    public static void openSection(Context context, String section) {
        if (context instanceof MainActivity) ((MainActivity) context).openCraftRadarSection(section);
    }

    public final void bindCraftRadarContent(FrameLayout container) {
        screens = container;
        screens.setClickable(true);
        screens.setVisibility(View.GONE);
        if (tab != LauncherNavigation.Tab.HOME) render();
    }

    public final boolean isCraftRadarSectionOpen() {
        return tab != LauncherNavigation.Tab.HOME;
    }

    public final void openCraftRadarSection(String section) {
        for (LauncherNavigation.Tab next : LauncherNavigation.Tab.values()) {
            if (!next.name().equals(section)) continue;
            if (next == LauncherNavigation.Tab.HOME) {
                closeCraftRadarSection();
                EngineNavigation.home(this);
            } else {
                openTab(next);
            }
            return;
        }
    }

    public final void closeCraftRadarSection() {
        selected = null;
        workExpanded = false;
        tab = LauncherNavigation.Tab.HOME;
        previousScreen = null;
        discovery = null;
        progressPanel = null;
        compactProgress = null;
        if (screens == null) return;
        screens.removeAllViews();
        screens.setVisibility(View.GONE);
        EngineNavigation.sectionVisible(this, false);
    }

    public final boolean backCraftRadarSection() {
        if (!isCraftRadarSectionOpen()) return false;
        if (viewingWork()) {
            workExpanded = false;
            render();
        } else if (selected != null) {
            library();
        } else {
            closeCraftRadarSection();
            EngineNavigation.home(this);
        }
        LobbyTransition.reveal(getWindow(), true);
        return true;
    }

""")
replace("        else acceptSection(getIntent());", "")
region('        SharedPreferences remembered = getSharedPreferences("launcher-entry", MODE_PRIVATE);',
       "        store = new ProfileStore(", "")
replace("    private boolean returningPlayer;\n", "")
replace('    private static final String SECTION = "ru.craftradar.mobile.SECTION";\n', "")
replace("    private void render() {", """    private void render() {
        if (screens == null || !isCraftRadarSectionOpen()) return;""")
replace("AppearancePanel.show(this, page, this::refreshAppearance);",
        "AppearancePanel.show(this, page, this::refreshAppearance, () -> EngineNavigation.appearancePreview(this));")
replace('String screen = viewingWork() ? "progress" : !knownPlayer ? "welcome"', 'String screen = viewingWork() ? "progress"')
replace("int depth = viewingWork() ? 5 : selected != null ? 4 : knownPlayer ? 1 + tab.ordinal() : 0;",
        "int depth = viewingWork() ? 5 : selected != null ? 4 : 1 + tab.ordinal();")
replace('        boolean knownPlayer = entry.getBoolean("site", false) || !guest.isEmpty();\n', "")
replace("                tab = LauncherNavigation.Tab.HOME;\n                selected = resultProfile;",
        "                tab = LauncherNavigation.Tab.STORAGE;\n                selected = resultProfile;")
replace('showScreen(scroll, screen, depth, knownPlayer, entry.getBoolean("site", false) ? entry.getLong("identityId", 0) : 0);',
        "showScreen(scroll, screen, depth);")
region("    private void renderLobby(", "        View old = screens.getChildAt(0);", """    private void showScreen(ScrollView next, String route, int depth) {
        screens.setVisibility(View.VISIBLE);
        EngineNavigation.sectionVisible(this, true);
        EngineNavigation.selectSection(this, tab.name());
""")
replace("    private LauncherBackdrop scene;\n    private LauncherNavigation navigation;\n    private long navigationPlayer;\n", "")
replace("        if (tab == LauncherNavigation.Tab.HOME) returningPlayer = false;\n", "")
# Hardware and gesture Back go through the native manager's existing dispatcher.
region("    @Override public void onBackPressed()", "\n}", "")
source.write_text(code, encoding="utf-8")

package ru.craftradar.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.tungsten.fcl.R;
import com.tungsten.fcllibrary.component.theme.ThemeEngine;
import java.io.File;
import java.lang.ref.WeakReference;

/** The native Minecraft home owns the task. CraftRadar sections open above it. */
public final class EngineNavigation {
    public static final String SECTION = "craftradar_engine_section";
    private static WeakReference<Activity> manager = new WeakReference<>(null);

    /** Shared FCL widgets also appear over Minecraft. Only the launcher activity uses menu art. */
    public static boolean isLauncherContext(Context context) {
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof Activity) return context instanceof com.tungsten.fcl.activity.MainActivity;
            Context base = wrapper.getBaseContext();
            if (base == context) break;
            context = base;
        }
        return false;
    }

    public static void attach(Activity activity, FrameLayout host) {
        manager = new WeakReference<>(activity);
        android.content.SharedPreferences prefs = activity.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
        long player = prefs.getBoolean("site", false) ? prefs.getLong("identityId", 0) : 0;
        if (Long.valueOf(player).equals(host.getTag()) && host.getChildAt(0) instanceof LauncherNavigation) {
            ((LauncherNavigation) host.getChildAt(0)).refreshArtwork();
            return;
        }
        LauncherNavigation nav = new LauncherNavigation(activity, null, player, tab -> {
            if (tab == LauncherNavigation.Tab.HOME) home(activity);
            else ((MainActivity) activity).openCraftRadarSection(tab.name());
        }, () -> ((MainActivity) activity).openCraftRadarSection("PROFILE"), true);
        host.removeAllViews();
        host.addView(nav, new FrameLayout.LayoutParams(-1, -2));
        host.setTag(player);
        androidx.viewpager2.widget.ViewPager2 pager = activity.findViewById(R.id.ui_layout);
        if (((MainActivity) activity).isCraftRadarSectionOpen()) {
            Object restored = host.getTag(R.id.cr_sections_content);
            if (restored instanceof String) selectSection(activity, (String) restored);
        } else pageSelected(activity, pager.getCurrentItem());
    }

    public static void pageSelected(Activity activity, int page) {
        refreshHomePet(activity);
        if (((MainActivity) activity).isCraftRadarSectionOpen()) return;
        selectSection(activity, page == 0 ? "HOME" : "TOOLS");
    }

    public static void selectSection(Activity activity, String key) {
        FrameLayout host = activity.findViewById(R.id.cr_engine_navigation);
        if (host == null) return;
        LauncherNavigation.Tab tab = LauncherNavigation.Tab.valueOf(key);
        host.setTag(R.id.cr_sections_content, key);
        if (host.getChildAt(0) instanceof LauncherNavigation navigation) {
            // Native Minecraft pages also highlight Tools, whose tab opens a separate launcher section.
            boolean atDestination = tab != LauncherNavigation.Tab.TOOLS || ((MainActivity) activity).isCraftRadarSectionOpen();
            navigation.select(tab, atDestination);
        }
    }

    public static void sectionVisible(Activity activity, boolean visible) {
        FrameLayout panel = activity.findViewById(R.id.cr_sections_content);
        if (panel == null) return;
        refreshHomePet(activity);
        ViewGroup root = (ViewGroup) panel.getParent();
        for (int i = 0; i < root.getChildCount(); i++) {
            View sibling = root.getChildAt(i);
            if (sibling == panel || sibling.getId() == R.id.cr_engine_navigation) continue;
            int id = sibling.getId();
            if (id != R.id.ui_layout && id != R.id.right_menu && id != R.id.title) continue;
            Object previous = sibling.getTag(R.id.cr_sections_content);
            if (visible && previous == null) {
                sibling.setTag(R.id.cr_sections_content, new int[]{
                        sibling.getVisibility(), sibling.getImportantForAccessibility()});
                if (sibling.getVisibility() == View.VISIBLE) sibling.setVisibility(View.INVISIBLE);
                sibling.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            } else if (!visible && previous instanceof int[] saved) {
                sibling.setVisibility(saved[0]);
                sibling.setImportantForAccessibility(saved[1]);
                sibling.setTag(R.id.cr_sections_content, null);
            }
        }
        com.mio.skin.SkinViewer character = activity.findViewById(R.id.skin_viewer);
        if (character != null) character.scheduleAmbientEmote();
        if (!visible) {
            androidx.viewpager2.widget.ViewPager2 pager = activity.findViewById(R.id.ui_layout);
            selectSection(activity, pager.getCurrentItem() == 0 ? "HOME" : "TOOLS");
        }
    }

    public static void home(Activity activity) {
        Intent route = EngineHandoff.open(activity, null).putExtra(SECTION, "HOME");
        if (activity instanceof com.tungsten.fcl.activity.MainActivity) {
            ((com.tungsten.fcl.activity.MainActivity) activity).openCraftRadarTool(route);
        } else if (!dispatch(activity, route)) {
            activity.startActivity(route);
            activity.finish();
        }
    }

    static boolean dispatch(Activity origin, Intent route) {
        if (origin instanceof com.tungsten.fcl.activity.MainActivity) {
            com.tungsten.fcl.activity.MainActivity local = (com.tungsten.fcl.activity.MainActivity) origin;
            if (route.hasExtra(SECTION)) local.openCraftRadarTool(route);
            else if (EnginePlay.isRequest(route)) local.receiveCraftRadarPlay(route);
            else return false;
            return true;
        }
        Activity target = manager.get();
        if (target == null || target.isFinishing() || target.isDestroyed()
                || target.getTaskId() != origin.getTaskId()) return false;
        origin.startActivity(new Intent(origin, target.getClass()).putExtras(route)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        return true;
    }

    static boolean openPack(MainActivity activity, String transfer) {
        Intent route = new Intent();
        if (transfer == null) {
            route.putExtra("craftradar_choose_pack", true);
        } else {
            if (!transfer.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) return false;
            File archive = new File(new File(activity.getCacheDir(), "craftradar-transfers"), transfer + ".mrpack");
            if (!archive.isFile()) {
                CrNotice.show(activity, "Архив сборки удалён. Подготовь установку ещё раз.",
                        android.widget.Toast.LENGTH_LONG);
                return false;
            }
            route.putExtra("modpack_cache_path", archive.getAbsolutePath());
        }
        ((com.tungsten.fcl.activity.MainActivity) activity).receiveCraftRadarPack(route);
        return true;
    }

    private enum Destination {
        SETTINGS(R.id.setting, R.drawable.cr_nav_tools), PROFILES(R.id.account, R.drawable.cr_nav_profile),
        CONTROLS(R.id.controller, R.drawable.cr_nav_tools), INSTALLATIONS(R.id.manage, R.drawable.cr_nav_storage),
        VERSIONS(R.id.version_card, R.drawable.cr_nav_storage), DOWNLOADS(R.id.download, R.drawable.cr_nav_downloads),
        TASKS(R.id.download, R.drawable.cr_nav_downloads), MULTIPLAYER(R.id.multiplayer, R.drawable.cr_nav_servers),
        QUICK(R.id.version_card, R.drawable.cr_nav_home), LOG(R.id.home, R.drawable.cr_nav_chat),
        CONSOLE(R.id.back, R.drawable.cr_nav_tools), APPEARANCE(0, R.drawable.cr_nav_appearance),
        GRAPHICS(0, R.drawable.cr_nav_appearance);
        final int control;
        final int glyph;
        Destination(int control, int glyph) { this.control = control; this.glyph = glyph; }
    }

    public static void showTools(Activity activity) {
        ((MainActivity) activity).openCraftRadarSection("TOOLS");
    }

    public static void populateTools(Activity activity, LinearLayout host) {
        String[] names = activity.getResources().getStringArray(R.array.cr_engine_tools);
        Destination[] destinations = Destination.values();
        float density = activity.getResources().getDisplayMetrics().density;
        boolean wide = activity.getResources().getConfiguration().screenWidthDp >=
                540 * Math.max(1f, activity.getResources().getConfiguration().fontScale);
        LinearLayout row = null;
        for (int i = 0; i < destinations.length; i++) {
            Destination destination = destinations[i];
            if (!wide || i % 2 == 0) {
                row = new LinearLayout(activity);
                host.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            Button button = new Button(activity);
            button.setText(names[i]);
            button.setAllCaps(false);
            button.setTextSize(15);
            ButtonArt.apply(button, false);
            button.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            int inset = Math.round(density * 12);
            button.setPaddingRelative(inset, Math.round(4 * density), inset, Math.round(4 * density));
            Drawable glyph = activity.getDrawable(destination.glyph).mutate();
            int glyphSize = Math.round(density * 20);
            glyph.setBounds(0, 0, glyphSize, glyphSize);
            glyph.setTintList(ButtonArt.foregroundColors(activity, false));
            button.setCompoundDrawablesRelative(glyph, null, null, null);
            button.setCompoundDrawablePadding(inset);
            button.setMinHeight(Math.round(48 * density));
            button.setOnClickListener(v -> open(activity, destination));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
            size.setMargins(Math.round(3 * density), Math.round(3 * density),
                    Math.round(3 * density), Math.round(3 * density));
            row.addView(button, size);
        }
    }

    static void openDownloads(Activity activity) { open(activity, Destination.TASKS); }
    static void openProfiles(Activity activity) { open(activity, Destination.PROFILES); }

    private static void open(Activity activity, Destination destination) {
        if (destination == Destination.GRAPHICS) {
            com.tungsten.fcl.setting.Profile profile = com.tungsten.fcl.setting.Profiles.getSelectedProfile();
            if (profile == null) return;
            CrDialogs.builder(activity).setTitle(R.string.cr_graphics_title)
                    .setMessage(activity.getString(R.string.cr_graphics_scope, profile.getGlobalVersionSetting().getRenderer()))
                    .setPositiveButton(R.string.cr_graphics_choose, (dialog, button) ->
                            new com.mio.ui.dialog.RendererSelectDialog(activity, true, renderer -> {}).show())
                    .setNegativeButton(android.R.string.cancel, null).show();
            return;
        }
        if (destination == Destination.CONTROLS) {
            EngineTouchGuide.show(activity);
            return;
        }
        if (destination == Destination.APPEARANCE) {
            ((MainActivity) activity).openCraftRadarSection("APPEARANCE");
            return;
        }
        Intent route = EngineHandoff.open(activity, null).putExtra(SECTION, destination.name());
        if (activity instanceof com.tungsten.fcl.activity.MainActivity) {
            ((com.tungsten.fcl.activity.MainActivity) activity).openCraftRadarTool(route);
        } else if (!dispatch(activity, route)) {
            activity.startActivity(route);
        }
    }

    public static void chooseBackground(Activity activity, boolean dark, Runnable forTheme) {
        String[] scopes = {activity.getString(R.string.cr_shared_background),
                activity.getString(dark ? R.string.cr_dark_background : R.string.cr_light_background)};
        CrDialogs.builder(activity).setTitle(R.string.cr_background_title)
                .setItems(scopes, (dialog, index) -> {
                    if (index == 0) open(activity, Destination.APPEARANCE);
                    else forTheme.run();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    public static void select(Activity activity, Intent route) {
        String key = route.getStringExtra(SECTION);
        Destination dest = Destination.SETTINGS;
        for (Destination next : Destination.values()) if (next.name().equals(key)) dest = next;
        View control = activity.findViewById(dest.control);
        if (dest == Destination.LOG || dest == Destination.CONSOLE) {
            activity.findViewById(R.id.setting).performClick();
            control.performLongClick();
        } else if (dest != Destination.QUICK) {
            control.performClick();
        }
    }

    @SuppressWarnings("deprecation")
    public static void applyShell(Activity activity) {
        LauncherAppearance.Palette colors = LauncherAppearance.palette(activity);
        boolean night = LauncherAppearance.dark(activity);
        activity.getWindow().setStatusBarColor(colors.canvas());
        activity.getWindow().setNavigationBarColor(colors.canvas());
        View decor = activity.getWindow().getDecorView();
        int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(night ? flags & ~lightBars : flags | lightBars);
        View backgroundView = activity.findViewById(R.id.background);
        EngineHomeBackground layers = backgroundView.getBackground() instanceof EngineHomeBackground existing
                ? existing : new EngineHomeBackground();
        LauncherAppearance.SceneKey scene = LauncherAppearance.sceneKey(activity);
        boolean standard = scene.source() == LauncherAppearance.Backdrop.LAUNCHER;
        File selected = standard ? themeFile(activity) : null;
        boolean defaultBackground = standard && selected == null
                && !((com.tungsten.fcl.activity.MainActivity) activity).shouldPlayVideo();
        int dim = LauncherAppearance.dimPercent(activity);
        int canvasColor = scene.source() == LauncherAppearance.Backdrop.SOLID ? scene.color() : colors.canvas();
        EngineHomeBackground.Source source = new EngineHomeBackground.Source(scene, canvasColor,
                selected == null ? null : selected.getName(), selected == null ? 0 : selected.lastModified(),
                selected == null ? 0 : selected.length());
        if (!layers.matches(source, dim)) {
            Drawable background = LauncherAppearance.background(activity);
            if (selected != null) {
                background = themeWallpaper(activity, selected);
            } else if (background == null) {
                background = new ColorDrawable(colors.canvas());
            }
            layers.request(source, dim, background);
        }
        if (!LauncherAppearance.backgroundMotionEnabled(activity)) layers.snap();
        if (backgroundView.getBackground() != layers) backgroundView.setBackground(layers);
        LauncherBackdrop backdrop = activity.findViewById(R.id.cr_home_backdrop);
        backdrop.applyAppearance(LauncherAppearance.accent(activity), night, defaultBackground);
        refreshHomePet(activity);
        activity.findViewById(R.id.right_menu).setBackgroundColor(colors.panel());
        FrameLayout rail = activity.findViewById(R.id.cr_engine_navigation);
        rail.setBackgroundColor(colors.panel());
        if (rail.getChildAt(0) instanceof LauncherNavigation)
            ((LauncherNavigation) rail.getChildAt(0)).refreshPalette();
    }

    private static File themeFile(Context context) {
        boolean night = LauncherAppearance.dark(context);
        File custom = new File(context.getFilesDir(), "background");
        File preferred = new File(custom, night ? "dk.png" : "lt.png");
        File alternate = new File(custom, night ? "lt.png" : "dk.png");
        return preferred.isFile() ? preferred : alternate.isFile() ? alternate : null;
    }

    static Drawable themeWallpaper(Context context) {
        File selected = themeFile(context);
        return selected == null ? null : themeWallpaper(context, selected);
    }

    private static Drawable themeWallpaper(Context context, File selected) {
        com.tungsten.fcllibrary.component.theme.ThemeData theme = ThemeEngine.getInstance().getTheme();
        Drawable source = selected.getName().equals("dk.png") ? theme.getBackgroundDk() : theme.getBackgroundLt();
        Drawable.ConstantState state = source.getConstantState();
        Drawable image = state == null ? source : state.newDrawable(context.getResources()).mutate();
        int alpha = Math.round(255 * LauncherAppearance.dimPercent(context) / 100f);
        return new LayerDrawable(new Drawable[]{image, new ColorDrawable(alpha << 24)});
    }

    static View appearancePreview(Activity activity) {
        LauncherBackdrop sample = new LauncherBackdrop(activity, null);
        boolean standard = LauncherAppearance.backdrop(activity) == LauncherAppearance.Backdrop.LAUNCHER;
        Drawable current = activity.findViewById(R.id.background).getBackground();
        if (current instanceof EngineHomeBackground layers) current = layers.requestedImage();
        if (standard && current != null && current.getConstantState() != null)
            sample.setBackground(current.getConstantState().newDrawable(activity.getResources()).mutate());
        boolean radar = standard && current instanceof ColorDrawable
                && !((com.tungsten.fcl.activity.MainActivity) activity).shouldPlayVideo();
        sample.applyAppearance(LauncherAppearance.accent(activity), LauncherAppearance.dark(activity), radar);
        return sample;
    }

    private static void refreshHomePet(Activity activity) {
        View sections = activity.findViewById(R.id.cr_sections_content);
        androidx.viewpager2.widget.ViewPager2 pager = activity.findViewById(R.id.ui_layout);
        boolean home = pager.getCurrentItem() == 0 && sections.getVisibility() != View.VISIBLE;
        View petStage = activity.findViewById(R.id.cr_home_pet_stage);
        if (petStage != null) petStage.setVisibility(home ? View.VISIBLE : View.INVISIBLE);
    }

    private EngineNavigation() {}
}

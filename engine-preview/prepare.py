"""Apply once to a disposable checkout of the pinned FCL mobile engine."""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

REVISION = "6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2"
root = Path(sys.argv[1]).resolve()
revision = subprocess.check_output(["git", "-c", f"safe.directory={root.as_posix()}", "-C", str(root),
                                    "rev-parse", "HEAD"], text=True).strip()
if revision != REVISION:
    sys.exit(f"Expected the FCL 1.3.5.0 commit, found {revision}")
src = root / "FCL/src/main"
subprocess.run([sys.executable, str(Path(__file__).with_name("localize_controller.py")), str(src)], check=True)
subprocess.run([sys.executable, str(Path(__file__).with_name("touch_visibility.py")), str(src)], check=True)
java = src / "java"
upstream = java / "com/tungsten/fcl/activity"


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError("Expected exactly one upstream match: " + old[:80])
    return text.replace(old, new, 1)


# Keep the FCL Application, runtime extraction, renderer startup and modpack
# installer. Only the launcher entry and the internal archive handoff change.
engine_main = upstream / "MainActivity.kt"
main = engine_main.read_text(encoding="utf-8")
if 'getStringExtra("modpack_cache_path")' not in main or "LocalModpackPage(" not in main:
    sys.exit("Upstream modpack entry missing")
main = replace_once(main, '                UpdateChecker.getInstance().checkAuto(this@MainActivity).start()\n', '')
main = replace_once(main, 'import com.mio.promo.QuarkPromo\n', '')
main = replace_once(main, '        QuarkPromo.interceptLaunch(this) {', '        run {')
main = replace_once(main, '                uiLayout.postDelayed((animationSpeed + 7) * 100L) {',
                    '                if (!modpackHandled) uiLayout.postDelayed((animationSpeed + 7) * 100L) {')
main = replace_once(main, '        val path = intent.getStringExtra("modpack_cache_path") ?: return', '''
        if (intent.getBooleanExtra("craftradar_choose_pack", false)) {
            modpackHandled = true
            binding.download.isSelected = true
            val target = if (::profile.isInitialized) profile else Profiles.getSelectedProfile()
            val page = com.tungsten.fcl.ui.download.modpack.ModpackSelectionPage(this, FCLPage.PAGE_ID_TEMP, target, null)
            uiManager.downloadUI.showTempPage(page)
            return
        }
        val path = intent.getStringExtra("modpack_cache_path") ?: return''')
engine_main.write_text(main, encoding="utf-8")
subprocess.run([sys.executable, str(Path(__file__).with_name("engine_account_card.py")), str(src)], check=True)
subprocess.run([sys.executable, str(Path(__file__).with_name("game_profile_chooser.py")), str(src)], check=True)

home = java / "com/tungsten/fcl/ui/main/MainUI.java"
home_code = replace_once(home.read_text(encoding="utf-8"), "        checkAnnouncement();",
                         "        announcementContainer.setVisibility(View.GONE);")
home_code = replace_once(home_code, "        skinViewer.setRenderer(renderer, 5f);",
                         "        skinViewer.setRenderer(renderer, 5f);\n        skinViewer.setAmbientEmotes(true);")
home.write_text(home_code, encoding="utf-8")
subprocess.run([sys.executable, str(Path(__file__).with_name("engine_profile_skin.py")), str(src)], check=True)

# The native animation picker owns renderer.animation. Keep brief home reactions
# separate so opening the picker or saving the layer setting preserves that choice.
skin_renderer = java / "com/mio/skin/SkinRenderer.kt"
code = skin_renderer.read_text(encoding="utf-8")
code = replace_once(code, "package com.mio.skin\n", "package com.mio.skin\n\nimport ru.craftradar.mobile.SkinAnimationTransition\n")
code = replace_once(code, "    private val model = PlayerModel()", """    private val model = PlayerModel()
    @Volatile var ambientAnimation: PlayerAnimation? = null
    private val animationTransition = SkinAnimationTransition(model)""")
code = replace_once(code, "    var animation: PlayerAnimation", "    @Volatile var animation: PlayerAnimation")
code = replace_once(code, "        this.animation = animation\n        model.resetJoints()",
                    "        this.animation = animation\n        ambientAnimation = null")
code = replace_once(code, "        animation.update(model, deltaSeconds)", """        val displayed = ambientAnimation ?: animation
        animationTransition.update(displayed, deltaSeconds)""")
code = replace_once(code, " + animation.cameraPullback", " + animationTransition.cameraPullback")
skin_renderer.write_text(code, encoding="utf-8")

skin_viewer = java / "com/mio/skin/SkinViewer.kt"
code = skin_viewer.read_text(encoding="utf-8")
code = replace_once(code, "    private var density = 1f", """    private var density = 1f
    var ambientEmotes = false
    private var lastEmote = ""
    private var reaction: ru.craftradar.mobile.HomeReaction? = null
    private val emotes = listOf("wave", "crouch", "hands_up_jumping", "spin_jump", "hit")
    private val nextEmote = Runnable { showAmbientEmote() }
    private val finishEmote = Runnable {
        reaction?.dismiss(true)
        reaction = null
        scheduleAmbientEmote()
    }

    private fun stopAmbientEmote() {
        removeCallbacks(nextEmote)
        removeCallbacks(finishEmote)
        reaction?.dismiss(false)
        reaction = null
        renderer?.ambientAnimation = null
    }

    private fun homeCharacterVisible(): Boolean {
        val root = rootView
        val section = root.findViewById<android.view.View>(com.tungsten.fcl.R.id.cr_sections_content)
        val pager = root.findViewById<androidx.viewpager2.widget.ViewPager2>(com.tungsten.fcl.R.id.ui_layout)
        return resumeRequested && hasWindowFocus() && isShown &&
            section?.visibility != android.view.View.VISIBLE && (pager == null || pager.currentItem == 0)
    }

    fun scheduleAmbientEmote() {
        if (!ambientEmotes) return
        stopAmbientEmote()
        if (homeCharacterVisible() && ru.craftradar.mobile.LauncherAppearance.homeGesturesEnabled(context)) {
            postDelayed(nextEmote, kotlin.random.Random.nextLong(8_000L, 16_001L))
        }
    }

    private fun showAmbientEmote() {
        val target = renderer ?: return
        if (!homeCharacterVisible() || !ru.craftradar.mobile.LauncherAppearance.homeGesturesEnabled(context)) return
        val selected = SkinAnimations.idOf(target.animation)
        lastEmote = emotes.filter { it != selected && it != lastEmote }.random()
        target.ambientAnimation = SkinAnimations.byId(lastEmote)
        reaction = ru.craftradar.mobile.HomeReaction.show(this, lastEmote)
        postDelayed(finishEmote, 2_200L)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        scheduleAmbientEmote()
    }""")
code = replace_once(code, "        resumeRequested = true", "        resumeRequested = true\n        scheduleAmbientEmote()")
code = replace_once(code, "        resumeRequested = false",
                    "        resumeRequested = false\n        if (ambientEmotes) stopAmbientEmote()")
code = replace_once(code, "        try {\n            if (event.pointerCount == 1)", """        if (ambientEmotes) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> stopAmbientEmote()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scheduleAmbientEmote()
            }
        }
        try {
            if (event.pointerCount == 1)""")
skin_viewer.write_text(code, encoding="utf-8")

# FCL's APK feed and changelog describe FCL releases, which have different
# signatures and a different package name. Keep the settings controls useful.
updater = java / "com/tungsten/fcl/upgrade/UpdateChecker.java"
t = updater.read_text(encoding="utf-8")
start = t.index("    public Task<?> checkManually(Context context)")
end = t.index("    public static int getCurrentVersionCode", start)
t = t[:start] + '''    private Task<?> previewInfo(Context context) {
        return Task.runAsync(() -> Schedulers.androidUIThread().execute(() -> {
            String message = context.getString(R.string.craftradar_preview_info);
            ru.craftradar.mobile.CrNotice.show(context, message, Toast.LENGTH_LONG);
        }));
    }

    public Task<?> checkManually(Context context) { return previewInfo(context); }
    public Task<?> showCurrentChangelog(Context context) { return previewInfo(context); }
    public Task<?> checkAuto(Context context) { return Task.runAsync(() -> {}); }
    public Task<?> check(Context context, boolean showBeta, boolean showAlert) {
        return showAlert ? previewInfo(context) : Task.runAsync(() -> {});
    }

''' + t[end:]
updater.write_text(t, encoding="utf-8")
application = java / "com/tungsten/fcl/FCLApp.java"
application.write_text(replace_once(application.read_text(encoding="utf-8"), "        super.attachBaseContext(base);",
    '''        android.content.SharedPreferences preferences = base.getSharedPreferences("launcher", Context.MODE_PRIVATE);
        if (!preferences.contains("lang")) preferences.edit().putInt("lang", 3).apply();
        super.attachBaseContext(com.tungsten.fcllibrary.util.LocaleUtils.setLanguage(base));'''), encoding="utf-8")
game_launcher = java / "com/tungsten/fcl/game/FCLGameLauncher.java"
game_launcher.write_text(replace_once(game_launcher.read_text(encoding="utf-8"),
    'gameOption.set("lang", LocaleUtils.isChinese(context) ? "zh_cn" : "en_us");',
    'gameOption.set("lang", "ru_ru");'), encoding="utf-8")
dialog = java / "com/tungsten/fcl/ui/account/CreateAccountDialog.kt"
d = dialog.read_text(encoding="utf-8")
offline_field = '    private val binding = ViewCreateAccountOfflineBinding.inflate(LayoutInflater.from(context))'
d = replace_once(d, offline_field, offline_field + '''

    init {
        val suggestedName = ru.craftradar.mobile.EngineLocalProfile.suggested(context)
        if (suggestedName.isNotEmpty() && binding.username.text.isNullOrEmpty()) {
            binding.username.setText(suggestedName)
        }
    }''')
d = replace_once(d, "    private fun login() {", '''    private fun login() {
        if (factory is MicrosoftAccountFactory && context.getString(R.string.oauth_api_key).isBlank()) {
            ru.craftradar.mobile.CrDialogs.builder(context)
                .setMessage(R.string.craftradar_microsoft_unconfigured)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }''')
dialog.write_text(d, encoding="utf-8")
for folder, message, auth_message in (
        ("values", "CraftRadar test updates come from the CraftRadar team.",
         "Microsoft sign-in is unavailable in this build. Install a CraftRadar build with Microsoft sign-in enabled."),
        ("values-ru", "Тестовые обновления предоставляет команда CraftRadar.",
         "В этой сборке вход Microsoft пока не настроен. Для входа потребуется версия CraftRadar с подключённым Microsoft.")):
    res = src / "res" / folder / "craftradar_preview.xml"
    res.parent.mkdir(parents=True, exist_ok=True)
    res.write_text(f'<resources><string name="craftradar_preview_info">{message}</string>'
                   f'<string name="craftradar_microsoft_unconfigured">{auth_message}</string></resources>\n', encoding="utf-8")
splash = upstream / "SplashActivity.kt"
s = splash.read_text(encoding="utf-8")
s = replace_once(s, "        val action = intent.action", '''        if (intent.getBooleanExtra("craftradar_choose_pack", false)) {
            return newIntent.putExtra("craftradar_choose_pack", true)
        }
        val transfer = intent.getStringExtra("craftradar_transfer_id")
        if (transfer != null && transfer.matches(Regex("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))) {
            val archive = File(File(cacheDir, "craftradar-transfers"), "$transfer.mrpack")
            if (archive.isFile) newIntent.putExtra("modpack_cache_path", archive.absolutePath)
            return newIntent
        }
        val action = intent.action''')
splash.write_text(s, encoding="utf-8")

manifest = src / "AndroidManifest.xml"
android = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", android)
ET.register_namespace("tools", "http://schemas.android.com/tools")
a = "{" + android + "}"
tree = ET.parse(manifest)
app = tree.getroot().find("application")
app.set(a + "allowBackup", "false")
app.set(a + "label", "CraftRadar")
app.set(a + "icon", "@drawable/craftradar")
app.set(a + "roundIcon", "@drawable/craftradar")
splash_tag = next(el for el in app.findall("activity") if el.get(a + "name") == ".activity.SplashActivity")
launcher_filter = next(el for el in splash_tag.findall("intent-filter")
                       if any(c.get(a + "name") == "android.intent.category.LAUNCHER" for c in el.findall("category")))
splash_tag.remove(launcher_filter)
splash_tag.set(a + "exported", "false")
ET.SubElement(app, "activity", {a + "name": "ru.craftradar.mobile.GameEntryActivity",
                                a + "exported": "false", a + "theme": "@style/CraftRadarEntryTheme"})
entry = ET.SubElement(app, "activity-alias", {a + "name": "ru.craftradar.mobile.MainActivity",
                      a + "targetActivity": "ru.craftradar.mobile.GameEntryActivity", a + "exported": "true"})
entry.append(launcher_filter)
server_filter = ET.SubElement(entry, "intent-filter")
ET.SubElement(server_filter, "action", {a + "name": "android.intent.action.VIEW"})
for category in ("DEFAULT", "BROWSABLE"):
    ET.SubElement(server_filter, "category", {a + "name": "android.intent.category." + category})
ET.SubElement(server_filter, "data", {a + "scheme": "craftradar", a + "host": "server", a + "pathPrefix": "/"})
for account_activity in ("EngineIdentityActivity", "AccountActivity"):
    ET.SubElement(app, "activity", {a + "name": "ru.craftradar.mobile." + account_activity,
                                    a + "exported": "false", a + "theme": "@android:style/Theme.Material.NoActionBar"})
for activity in app.findall("activity"):
    name = activity.get(a + "name")
    if name == ".activity.JVMActivity":
        if activity.get(a + "screenOrientation") != "sensorLandscape":
            sys.exit("Unexpected native game orientation")
    else:
        activity.set(a + "screenOrientation", "@integer/launcher_orientation")
# The proof only accepts archives produced by its own library.
app.remove(next(el for el in app.findall("activity-alias") if el.get(a + "name") == ".ImportActivity"))
tree.write(manifest, encoding="utf-8", xml_declaration=True)

g = root / "FCL/build.gradle.kts"
t = g.read_text(encoding="utf-8")
t = t[:t.index("    signingConfigs {")] + t[t.index("    defaultConfig {"):]
t = replace_once(t, 'applicationId = "com.tungsten.fcl"', 'applicationId = "ru.craftradar.launcher"')
t = t.replace('signingConfig = signingConfigs.getByName("FCLKey")', 'signingConfig = null', 1)
t = replace_once(t, 'signingConfig = signingConfigs.getByName("FCLKey")', 'signingConfig = signingConfigs.getByName("debug")')
t = replace_once(t, 'signingConfig = signingConfigs.getByName("FCLDebugKey")', 'signingConfig = signingConfigs.getByName("debug")')
t = replace_once(t, 'com.tungsten.fcl.debug.provider', 'ru.craftradar.launcher.debug.provider')
t = replace_once(t, 'android {\n    namespace', '''val craftRadarReleaseName = "0.1.0-beta.1"
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    variant.outputs.forEach { output ->
        output.versionName.set(craftRadarReleaseName)
        output.versionCode.set(1)
    }
}

android {
    namespace''')
t = replace_once(t, '            signingConfig = null', '''            signingConfig = null
            isDebuggable = false
            externalNativeBuild.cmake.arguments.add("-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")''')
t = replace_once(t, 'resValue("string", "app_version", defaultConfig.versionName.toString())',
                 'resValue("string", "app_version", if (name == "release") craftRadarReleaseName else defaultConfig.versionName.toString())')
t = replace_once(t, 'val oauthApiKey = System.getenv("OAUTH_API_KEY") ?: localProperty?.getProperty("oauth.api.key")',
                 '''val oauthApiKey = System.getenv("CRAFTRADAR_MICROSOFT_CLIENT_ID").orEmpty().trim()
    require(oauthApiKey.isEmpty() || oauthApiKey.matches(Regex("[A-Fa-f0-9]{8}(?:-[A-Fa-f0-9]{4}){3}-[A-Fa-f0-9]{12}"))) {
        "CRAFTRADAR_MICROSOFT_CLIENT_ID must be a public application ID (UUID)"
    }''')
t = "\n".join(line for line in t.split("\n") if 'System.getenv("FCL_KEYSTORE_PASSWORD")' not in line)
g.write_text(t, encoding="utf-8")

release_src = root / "FCL/src/release"
net_config = release_src / "res/xml/network_security_config.xml"
net_config.parent.mkdir(parents=True, exist_ok=True)
net_config.write_text('''<network-security-config>
    <base-config cleartextTrafficPermitted="false"/>
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="false">localhost</domain>
        <domain includeSubdomains="false">127.0.0.1</domain>
    </domain-config>
</network-security-config>
''', encoding="utf-8")
(release_src / "AndroidManifest.xml").write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <application android:usesCleartextTraffic="false" tools:replace="android:usesCleartextTraffic"/>
</manifest>
''', encoding="utf-8")

paths = java / "com/tungsten/fclauncher/utils/FCLPath.java"
if paths.read_text(encoding="utf-8").count('"/FCL/') != 4:
    sys.exit("Upstream shared storage paths changed")
paths.write_text(paths.read_text(encoding="utf-8").replace('"/FCL/', '"/CraftRadarLauncher/'), encoding="utf-8")
for relative, old, new in (
        ("com/tungsten/fcl/game/ModpackHelper.java", '"/FCL"', '"/CraftRadarLauncher"'),
        ("com/tungsten/fcl/game/ManuallyCreatedModpackInstallTask.java", '"/FCL"', '"/CraftRadarLauncher"'),
        ("com/tungsten/fcl/ui/manage/ModUpdatesPage.java", '"/FCL"', '"/CraftRadarLauncher"'),
        ("com/tungsten/fclcore/download/ProcessService.kt", '"/FCL/log"', '"/CraftRadarLauncher/log"'),
        ("com/tungsten/fcllibrary/browser/FileBrowserActivity.java", 'currentPath.resolve("FCL")', 'currentPath.resolve("CraftRadarLauncher")')):
    path = java / relative
    path.write_text(replace_once(path.read_text(encoding="utf-8"), old, new), encoding="utf-8")
provider = src / "res/values/strings.xml"
provider.write_text(replace_once(provider.read_text(encoding="utf-8"),
                                 '>com.tungsten.fcl.provider<', '>ru.craftradar.launcher.provider<'), encoding="utf-8")
overlay = Path(__file__).resolve().parent
def strings(file):
    return {entry.attrib["name"]: "".join(entry.itertext()) for entry in ET.parse(file).getroot().findall("string")}


base_text = strings(src / "res/values/strings.xml")
russian_ids = set(strings(src / "res/values-ru/strings.xml"))
def arguments(text):
    args = []
    implicit = 0
    for position, kind in re.findall(r"%(?:(\d+)\$)?[-#+ 0,(<]*\d*(?:\.\d+)?([a-zA-Z%])", text):
        if kind in ("%", "n"):
            continue
        if not position:
            implicit += 1
        args.append((int(position) if position else implicit, kind))
    return sorted(args)


for translations in sorted(overlay.glob("ru_*.xml")):
    for key, value in strings(translations).items():
        if key in russian_ids or key not in base_text:
            sys.exit(f"Duplicate or unknown translation: {key}")
        if arguments(value) != arguments(base_text[key]):
            sys.exit(f"Format arguments differ: {key}")
        russian_ids.add(key)
    shutil.copyfile(translations, src / "res/values-ru" / translations.name)
source = overlay.parent / "android/app/src/main/java/ru/craftradar/mobile"
destination = java / "ru/craftradar/mobile"
shutil.copytree(overlay / "mobile/ru/craftradar/mobile", destination)
brand = src / "res/drawable-nodpi/craftradar.png"
brand.parent.mkdir(parents=True, exist_ok=True)
shutil.copyfile(overlay.parent / "android/app/src/main/res/drawable-nodpi/craftradar.png", brand)
shutil.copyfile(overlay.parent / "android/app/src/main/res/drawable-nodpi/lobby_skin.png",
                brand.with_name("lobby_skin.png"))
shutil.copyfile(overlay.parent / "android/app/src/main/res/drawable-nodpi/cr_amethyst_cavern.webp",
                brand.with_name("cr_amethyst_cavern.webp"))
shutil.copyfile(overlay.parent / "android/app/src/main/res/drawable-nodpi/cr_smithy_workshop.webp",
                brand.with_name("cr_smithy_workshop.webp"))
for illustration in (overlay.parent / "android/app/src/main/res/drawable-nodpi").glob("cr_scene_*.jpg"):
    shutil.copyfile(illustration, brand.with_name(illustration.name))
button_faces = src / "res/drawable-xhdpi"
button_faces.mkdir(exist_ok=True)
for face in ("cr_button_raised.9.png", "cr_button_pressed.9.png"):
    shutil.copyfile(overlay.parent / "android/app/src/main/res/drawable-xhdpi" / face, button_faces / face)
skin_credit = src / "assets/credits/steve.txt"
skin_credit.parent.mkdir(parents=True, exist_ok=True)
shutil.copyfile(overlay.parent / "android/app/src/main/assets/credits/steve.txt", skin_credit)
shutil.copytree(overlay.parent / "android/app/src/main/assets/workshop-pets", src / "assets/workshop-pets")
drawables = src / "res/drawable"
drawables.mkdir(exist_ok=True)
for icon in (overlay.parent / "android/app/src/main/res/drawable").glob("cr_nav_*.xml"):
    shutil.copyfile(icon, drawables / icon.name)
orientation = overlay.parent / "android/app/src/main/res/values/orientation.xml"
if ET.parse(orientation).findtext("integer[@name='launcher_orientation']") != "6":
    sys.exit("CraftRadar uses sensorLandscape for the launcher")
shutil.copyfile(orientation, src / "res/values/craftradar_orientation.xml")
for group in ("values", "values-v31"):
    entry_theme = src / "res" / group / "cr_entry.xml"
    entry_theme.parent.mkdir(exist_ok=True)
    shutil.copyfile(overlay.parent / "android/app/src/main/res" / group / entry_theme.name, entry_theme)
for relative in ("AccountVault.java", "LauncherSession.java", "DeviceAccount.java", "AccountActivity.java",
                 "LauncherChatApi.java", "LauncherChatPanel.java", "ServerInvite.java", "LauncherShopApi.java",
                 "WorkshopPetModel.java", "WorkshopForgeBackdrop.java", "HomeCompanion.java", "SectionArt.java", "ButtonArt.java",
                 "LauncherShopPanel.java", "AppearancePanel.java", "CrDialogs.java", "CrNotice.java", "LobbyTransition.java", "CharacterPlayground.java", "ExpeditionPrizeSheet.java", "ClickerEconomy.java", "ClickerGame.java", "WorkshopGear.java", "WorkshopCosmetics.java",
                 "LauncherAppearance.java", "LauncherBackdrop.java", "DesktopThemeImport.java", "Discovery.java", "FabricInstaller.java", "ModLibrary.java", "PackExport.java", "ProfileServer.java",
                 "LauncherNavigation.java", "LobbyHeader.java", "SkinRig.java", "LobbySkin.java", "SkinLibrary.java", "ScoutHood.java", "PlayerCardStyle.java", "PlayerProfilePanel.java", "ProgressPanel.java", "ServerCard.java",
                 "profile/ProfileStore.java"):
    target = destination / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source / relative, target)
for resource_user in ("LauncherNavigation.java", "LauncherAppearance.java", "PlayerProfilePanel.java", "ServerCard.java", "CrNotice.java", "CrDialogs.java", "WorkshopForgeBackdrop.java", "SectionArt.java", "ButtonArt.java"):
    component = destination / resource_user
    component.write_text(replace_once(component.read_text(encoding="utf-8"), 'package ru.craftradar.mobile;',
                                      'package ru.craftradar.mobile;\n\nimport com.tungsten.fcl.R;'), encoding="utf-8")
backdrop = destination / "LauncherBackdrop.java"
backdrop.write_text(replace_once(backdrop.read_text(encoding="utf-8"),
        "private static Drawable defaultWallpaper(Context context) {\n        return null;",
        "private static Drawable defaultWallpaper(Context context) {\n        return EngineNavigation.themeWallpaper(context);"),
        encoding="utf-8")
# Use the same library UI and profile selection as the plain mobile app, with
# engine-only actions. The proof does not carry the separate site's account vault.
ui = (source / "MainActivity.java").read_text(encoding="utf-8")
ui = replace_once(ui, """            if (!knownPlayer) {
                renderLobby(entry, guest, false, profiles);""", """            if (tab == LauncherNavigation.Tab.TOOLS) {
                page.addView(SectionArt.header(this, "tools", "Игровые инструменты"));
                EngineNavigation.populateTools(this, page);""")
ui = replace_once(ui, "else renderLobby(entry, guest, true, profiles);", "else closeCraftRadarSection();")
ui = replace_once(ui, "private void library() { selected = null; tab = LauncherNavigation.Tab.HOME;",
                  "private void library() { selected = null; tab = LauncherNavigation.Tab.STORAGE;")
ui = replace_once(ui, "private void openProfile(ProfileStore.Profile profile) {\n        tab = LauncherNavigation.Tab.HOME;",
                  "private void openProfile(ProfileStore.Profile profile) {\n        tab = LauncherNavigation.Tab.STORAGE;")
ui = replace_once(ui, 'if (!entry.getBoolean("site", false) && !guest.isEmpty())\n                    button("Изменить ник гостя"',
                  'if (!entry.getBoolean("site", false))\n                    button(guest.isEmpty() ? "Выбрать ник гостя" : "Изменить ник гостя"')
ui = replace_once(ui, "getDrawable(R.drawable.craftradar)", "getDrawable(com.tungsten.fcl.R.drawable.craftradar)")
ui = replace_once(ui, "R.drawable.lobby_skin", "com.tungsten.fcl.R.drawable.lobby_skin")
ui = replace_once(ui, 'private void engineLibraryActions() {}', '''private void engineLibraryActions() {
        idleButton("Импортировать сборку", v -> startActivity(EngineHandoff.open(this, null).putExtra("craftradar_choose_pack", true)));
    }''')
ui = replace_once(ui, 'private void enginePlayAction() {}', '''private void enginePlayAction() {
        idleButton("В игровую среду", v -> EngineNavigation.resumeManager(this));
    }''')
if ui.count('new Intent(this, AccountActivity.class)') != 2:
    sys.exit("Expected the onboarding and account actions")
ui = ui.replace('new Intent(this, AccountActivity.class)', 'new Intent(this, EngineIdentityActivity.class)')
ui = replace_once(ui, 'primaryButton("Открыть сборку", v -> openProfile(p));',
                  'primaryButton("Подготовить установку", v -> openProfile(p));')
marker = '                    label("Моды сборки", 21);'
ui = replace_once(ui, marker, '                    if (version != null) EngineHandoff.addButton(this, p.id, p.name);\n' + marker)
ui = replace_once(ui, '''        if (server == null || busy()) return;
        openSection(this, "SERVERS");''', '''        if (server == null || busy()) return;
        EnginePlay.openServer(this, server.name, server.address, row.optString("version", ""));''')
(destination / "MainActivity.java").write_text(ui, encoding="utf-8")
subprocess.run([sys.executable, str(overlay / "direct_play.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "unified_navigation.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "section_host.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "installer_mods.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "mod_toggle.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "launcher_portability.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "pack_progress.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "startup_motion.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "game_launch_progress.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "in_game_touch_editor.py"), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "touch_selection.py"), str(src)], check=True)
for layout_exchange in ("layout_exchange_export.py", "layout_exchange_import.py"):
    subprocess.run([sys.executable, str(overlay / layout_exchange), str(src)], check=True)
subprocess.run([sys.executable, str(overlay / "touch_style_picker.py"), str(src)], check=True)
print("CraftRadar activities and local modpack import prepared on FCL", REVISION)

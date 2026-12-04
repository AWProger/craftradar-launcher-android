"""Expose the launcher identity next to the engine's existing game profile chooser."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

src = Path(sys.argv[1])
android = "http://schemas.android.com/apk/res/android"
app = "http://schemas.android.com/apk/res-auto"
for prefix, uri in (("android", android), ("app", app), ("tools", "http://schemas.android.com/tools")):
    ET.register_namespace(prefix, uri)
a = "{" + android + "}"
c = "{" + app + "}"
layout = src / "res/layout/activity_main.xml"
tree = ET.parse(layout)
views = {e.get(a + "id"): e for e in tree.iter() if e.get(a + "id")}
views["@+id/left_menu"].set(a + "visibility", "gone")
tree.getroot().insert(1, ET.Element("ru.craftradar.mobile.LauncherBackdrop", {
    a + "id": "@+id/cr_home_backdrop", a + "layout_width": "0dp", a + "layout_height": "0dp",
    a + "importantForAccessibility": "no",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintEnd_toEndOf": "parent",
    c + "layout_constraintTop_toBottomOf": "@id/cr_engine_navigation", c + "layout_constraintBottom_toBottomOf": "parent",
}))
tree.getroot().append(ET.Element("FrameLayout", {
    a + "id": "@+id/cr_sections_content", a + "layout_width": "0dp", a + "layout_height": "0dp",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintEnd_toEndOf": "parent",
    c + "layout_constraintTop_toBottomOf": "@id/cr_engine_navigation", c + "layout_constraintBottom_toBottomOf": "parent",
    a + "elevation": "101dp", a + "visibility": "gone", a + "clickable": "true",
}))
tree.getroot().append(ET.Element("FrameLayout", {
    a + "id": "@+id/cr_engine_navigation", a + "layout_width": "0dp", a + "layout_height": "wrap_content",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintTop_toTopOf": "parent",
    c + "layout_constraintEnd_toEndOf": "parent", a + "background": "#10161D",
}))
pager = views["@+id/ui_layout"]
pager.attrib.pop(c + "layout_constraintStart_toEndOf", None)
pager.set(c + "layout_constraintStart_toStartOf", "parent")
for pane in (pager, views["@+id/right_menu"]):
    pane.set(a + "layout_height", "0dp")
    pane.set(c + "layout_constraintTop_toBottomOf", "@id/cr_engine_navigation")
    pane.set(c + "layout_constraintBottom_toBottomOf", "parent")
views["@+id/ui_layout"].set(a + "background", "@android:color/transparent")
views["@+id/right_menu"].set(a + "background", "#10161D")
views["@+id/right_menu"].set(c + "layout_constraintWidth_percent", "0.27")
views["@+id/icon"].set(a + "layout_width", "24dp")
views["@+id/icon"].set(a + "layout_height", "24dp")
tree.getroot().set(a + "background", "#0B0F14")
for key in ("account_name", "account_hint", "version_name", "version_hint", "text_start"):
    view = views["@+id/" + key]
    view.set(c + "use_theme_color", "false")
    view.set(a + "textColor", "#B7BDC4" if key.endswith("hint") else "#F1F4F7")
for key in ("go_setting", "icon_start"):
    views["@+id/" + key].set(c + "use_theme_color", "false")
gear = views["@+id/go_setting"]
gear.set(a + "tint", "#B7BDC4")
gear.set(a + "contentDescription", "@string/cr_build_settings")
gear.set(a + "layout_width", "48dp")
gear.set(a + "layout_height", "48dp")
gear.set(c + "no_padding", "false")
views["@+id/start"].set(a + "minHeight", "48dp")
for key in ("account_name", "account_hint", "version_name", "version_hint", "text_start", "icon_start"):
    views["@+id/" + key].set(a + "duplicateParentState", "true")
views["@+id/text_start"].set(a + "textColor", "#10161D")
views["@+id/icon_start"].set(a + "backgroundTint", "#10161D")
version = views["@+id/version_name"]
version.set(a + "singleLine", "false")
version.set(a + "maxLines", "2")
version.set(a + "ellipsize", "end")
card = views["@+id/account"]
card.set(a + "layout_width", "0dp")
card.set(a + "layout_marginHorizontal", "6dp")
card.insert(0, ET.Element("ru.craftradar.mobile.EngineSiteBadge", {
    a + "id": "@+id/craftradar_site_badge",
    a + "layout_width": "0dp", a + "layout_height": "wrap_content",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintEnd_toEndOf": "parent",
    c + "layout_constraintTop_toTopOf": "parent",
}))
card.remove(views["@+id/avatar"])
name = views["@+id/account_name"]
name.set(c + "layout_constraintTop_toBottomOf", "@id/craftradar_site_badge")
name.set(a + "layout_marginTop", "8dp")
name.set(a + "text", "@string/cr_choose_game_profile")
name.set(a + "layout_width", "0dp")
name.set(a + "gravity", "center")
name.set(a + "singleLine", "false")
name.set(a + "maxLines", "2")
name.set(a + "ellipsize", "end")
name.set(a + "textSize", "14sp")
views["@+id/account_hint"].set(a + "text", "@string/cr_minecraft_profile_hint")
views["@+id/home"].set(a + "src", "@drawable/cr_nav_home")
views["@+id/download"].set(a + "src", "@drawable/cr_nav_downloads")
tree.write(layout, encoding="utf-8", xml_declaration=True)

home_layout = src / "res/layout/ui_main.xml"
home = ET.parse(home_layout)
ET.SubElement(home.getroot(), "LinearLayout", {
    a + "id": "@+id/cr_character_actions", a + "layout_width": "0dp",
    a + "layout_height": "wrap_content", a + "orientation": "horizontal",
    a + "gravity": "center", c + "layout_constraintWidth_max": "520dp",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintEnd_toEndOf": "parent",
    c + "layout_constraintBottom_toBottomOf": "parent",
})
viewer = next(node for node in home.iter() if node.get(a + "id") == "@+id/skin_viewer")
del viewer.attrib[c + "layout_constraintHeight_percent"]
del viewer.attrib[c + "layout_constraintBottom_toBottomOf"]
viewer.set(c + "layout_constraintBottom_toTopOf", "@id/cr_character_actions")
ET.SubElement(home.getroot(), "ru.craftradar.mobile.EngineHomePetStage", {
    a + "id": "@+id/cr_home_pet_stage", a + "layout_width": "0dp", a + "layout_height": "0dp",
    c + "layout_constraintStart_toStartOf": "@id/skin_viewer",
    c + "layout_constraintEnd_toEndOf": "@id/skin_viewer",
    c + "layout_constraintTop_toTopOf": "@id/skin_viewer",
    c + "layout_constraintBottom_toBottomOf": "@id/skin_viewer",
})
scroll = ET.SubElement(home.getroot(), "ScrollView", {
    a + "layout_width": "0dp", a + "layout_height": "0dp", a + "fillViewport": "true",
    a + "layout_marginEnd": "8dp", a + "layout_marginBottom": "4dp", a + "overScrollMode": "ifContentScrolls",
    c + "layout_constraintWidth_max": "248dp",
    c + "layout_constraintStart_toStartOf": "parent", c + "layout_constraintEnd_toStartOf": "@id/skin_viewer",
    c + "layout_constraintTop_toTopOf": "parent", c + "layout_constraintBottom_toTopOf": "@id/cr_character_actions",
})
ET.SubElement(scroll, "ru.craftradar.mobile.EngineQuickActions", {
    a + "id": "@+id/cr_engine_quick_actions", a + "layout_width": "match_parent", a + "layout_height": "wrap_content",
})
home.write(home_layout, encoding="utf-8", xml_declaration=True)

main_ui = src / "java/com/tungsten/fcl/ui/main/MainUI.java"
code = main_ui.read_text(encoding="utf-8")
for old, new in (
    ("import com.mio.skin.AnimationDialog;", "import ru.craftradar.mobile.HomeEmotePicker;"),
    ("new AnimationDialog(context,", "new HomeEmotePicker(context,"),
    ("        skinViewer.setOnTwoFingerTap(() -> {", "        Runnable emotions = () -> {"),
    ("        });\n        checkAnnouncement();", """        };
        skinViewer.setOnTwoFingerTap(emotions::run);
        ru.craftradar.mobile.EngineQuickActions quickActions = findViewById(R.id.cr_engine_quick_actions);
        quickActions.bindCharacterActions(findViewById(R.id.cr_character_actions), emotions);
        checkAnnouncement();"""),
):
    if code.count(old) != 1:
        sys.exit("Unexpected FCL home emotion picker: " + old)
    code = code.replace(old, new, 1)
main_ui.write_text(code, encoding="utf-8")

for folder, title, choose, hint in (
        ("values", "CraftRadar · Minecraft", "Choose game profile", "For Minecraft"),
        ("values-ru", "CraftRadar · Minecraft", "Выбрать игровой профиль", "Для запуска Minecraft")):
    out = ET.Element("resources")
    for key, value in (("cr_engine_title", title), ("cr_choose_game_profile", choose), ("cr_minecraft_profile_hint", hint)):
        ET.SubElement(out, "string", name=key).text = value
    ru = folder == "values-ru"
    for key, russian, english in (("cr_home_wardrobe", "Гардероб", "Wardrobe"),
                                  ("cr_home_emotions", "Эмоции", "Emotes"),
                                  ("cr_home_help", "Помощь", "Help")):
        ET.SubElement(out, "string", name=key).text = russian if ru else english
    ET.SubElement(out, "string", name="cr_selected_game_profile").text = "Игровой профиль · %1$s" if ru else "Game profile · %1$s"
    ET.SubElement(out, "string", name="cr_build_settings").text = "Настройки сборки" if ru else "Installation settings"
    ET.SubElement(out, "string", name="cr_tools_title").text = "Игровые инструменты" if ru else "Game tools"
    ET.SubElement(out, "string", name="cr_controls").text = "Экранные кнопки" if ru else "Touch controls"
    ET.SubElement(out, "string", name="cr_appearance").text = "Оформление" if ru else "Appearance"
    items = ET.SubElement(out, "string-array", name="cr_engine_tools")
    for value in (("Главная Minecraft", "Управление сборками", "Загрузки Minecraft", "Управление в игре",
                   "Сетевая игра", "Настройки Minecraft", "Игровые профили", "Версии игры", "Назад",
                   "Поделиться журналом игры", "Консоль", "Оформление") if ru else
                  ("Minecraft home", "Manage installations", "Minecraft downloads", "Game controls",
                   "Multiplayer", "Minecraft settings", "Game accounts", "Game versions", "Back",
                   "Share game log", "Console", "Appearance")):
        ET.SubElement(items, "item").text = value
    ET.ElementTree(out).write(src / "res" / folder / "craftradar_game_account.xml", encoding="utf-8")

activity = src / "java/com/tungsten/fcl/activity/MainActivity.kt"
code = activity.read_text(encoding="utf-8")
code = code.replace("import com.tungsten.fcl.game.TexturesLoader\n", "")
code = code.replace("                        avatar.imageProperty().unbind()\n", "")
start = code.index("                        accountName.text = getString(R.string.account_state_no_account)")
end = code.index("                        accountName.stringProperty()", start)
code = code[:start] + '''                        accountName.text = getString(R.string.cr_choose_game_profile)
                        accountHint.text = getString(R.string.cr_minecraft_profile_hint)
                    } else {
''' + code[end:]
start = code.index("                        avatar.imageProperty().bind(")
end = code.index("\n                    }", start)
code = code[:start] + code[end + 1:]
start = code.index("    fun refreshAvatar(account: Account) {")
end = code.index("    private fun loadVersion(", start)
code = code[:start] + code[end:]
code = code.replace(".bind(BindingMapping.of(account) { obj: Account -> obj.character })",
                    ".bind(BindingMapping.of(account) { obj: Account -> getString(R.string.cr_selected_game_profile, obj.character) })")
account_item = src / "java/com/tungsten/fcl/ui/account/AccountListItem.kt"
item_code = account_item.read_text(encoding="utf-8")
item_code = item_code.replace("        MainActivity.getInstance().refreshAvatar(account)\n", "")
if "MainActivity.getInstance()" not in item_code:
    item_code = item_code.replace("import com.tungsten.fcl.activity.MainActivity\n", "")
account_item.write_text(item_code, encoding="utf-8")
for old, new in (
        ("        super.onCreate(savedInstanceState)", "        val appearancePrefs = getSharedPreferences(\"launcher\", MODE_PRIVATE)\n        if (!appearancePrefs.contains(\"themeMode\")) appearancePrefs.edit().putInt(\"themeMode\", 2).apply()\n        super.onCreate(savedInstanceState)"),
        ("                setupAccountDisplay()", "                ru.craftradar.mobile.EngineNavigation.attach(this@MainActivity, crEngineNavigation)\n                setupAccountDisplay()"),
        ("    override fun onPause() {", """    private var launcherResumed = false

    override fun onPause() {
        launcherResumed = false"""),
        ("    override fun onResume() {", """    override fun onResume() {
        launcherResumed = true"""),
        ("        return File(FCLPath.LIVE_BACKGROUND_PATH).exists()", """        return !ru.craftradar.mobile.LauncherAppearance.hasBackground(this)
                && ru.craftradar.mobile.LauncherAppearance.backgroundMotionEnabled(this)
                && File(FCLPath.LIVE_BACKGROUND_PATH).exists()"""),
        ("                setLiveBackgroundVolume()\n                binding.videoView.start()",
         "                setLiveBackgroundVolume()\n                if (launcherResumed && shouldPlayVideo()) binding.videoView.start()"),
        ("            binding.videoView.setOnCompletionListener {",
         "            binding.videoView.setOnCompletionListener {\n                if (!launcherResumed || !shouldPlayVideo()) return@setOnCompletionListener"),
        ("""        if (shouldPlayVideo() && !binding.videoView.isPlaying) {
            binding.videoView.seekTo(videoPosition)
            binding.videoView.start()
        }""", "        applyLauncherAppearance()"),
        ("        _uiManager?.onResume()", "        binding.craftradarSiteBadge.refresh()\n        ru.craftradar.mobile.EngineNavigation.attach(this, binding.crEngineNavigation)\n        _uiManager?.onResume()"),
        ("    private fun updateColor() {", """    override fun siteSessionRecovered(section: String) {
        super.siteSessionRecovered(section)
        if (::binding.isInitialized) binding.craftradarSiteBadge.refresh()
    }

    override fun onPreparationChanged() {
        findViewById<ru.craftradar.mobile.EngineQuickActions>(R.id.cr_engine_quick_actions)?.refreshPreparation()
    }

    override fun applyLauncherAppearance() {
        if (!::binding.isInitialized || isDestroyed || isFinishing) return
        applySavedNightMode()
        loadBackground()
        updateColor()
        if (!shouldPlayVideo()) {
            if (binding.videoView.visibility == View.VISIBLE) setupLiveBackground()
        } else if (launcherResumed) {
            if (binding.videoView.visibility != View.VISIBLE) {
                setupLiveBackground()
            } else if (!binding.videoView.isPlaying) {
                binding.videoView.seekTo(videoPosition)
                binding.videoView.start()
            }
        }
    }

    private fun updateColor() {"""),
        ("            start.background = createBackground()", """            val art = ru.craftradar.mobile.ButtonArt.foregroundColors(this@MainActivity, false)
            start.background = ru.craftradar.mobile.ButtonArt.background(this@MainActivity, true)
            account.background = ru.craftradar.mobile.ButtonArt.background(this@MainActivity, false)
            versionCard.background = ru.craftradar.mobile.ButtonArt.background(this@MainActivity, false)
            accountName.setTextColor(art)
            accountHint.setTextColor(art)
            versionName.setTextColor(art)
            versionHint.setTextColor(art)
            goSetting.imageTintList = art
            craftradarSiteBadge.refreshArt()
            findViewById<ru.craftradar.mobile.EngineQuickActions>(R.id.cr_engine_quick_actions)?.refreshPalette()
            val foreground = ru.craftradar.mobile.ButtonArt.foregroundColors(this@MainActivity, true)
            textStart.setTextColor(foreground)
            iconStart.backgroundTintList = foreground"""),
        ("        ImageUtil.loadInto(\n            binding.background,\n            ThemeEngine.getInstance().getTheme().getBackground(this)\n        )",
         "        ru.craftradar.mobile.EngineNavigation.applyShell(this)"),
        ("                goSetting.setOnClickListener(this@MainActivity)",
         "                goSetting.scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE\n"
         "                goSetting.setOnClickListener(this@MainActivity)"),
        ("        super.onConfigurationChanged(newConfig)", "        super.onConfigurationChanged(newConfig)\n        refreshAppearance()"),
        ('getString(R.string.app_name) + " " + getString(R.string.app_version)', 'getString(R.string.cr_engine_title)')):
    if code.count(old) != 1:
        sys.exit("Unexpected FCL account UI: " + old)
    code = code.replace(old, new)
# The upstream start-button gradient has no remaining callers.
start = code.index("    private fun createBackground(): GradientDrawable {")
end = code.index("    private fun playAnim()", start)
if code.count("createBackground()") != 1:
    raise ValueError("Unexpected FCL start-button background caller")
activity.write_text(code[:start] + code[end:], encoding="utf-8")

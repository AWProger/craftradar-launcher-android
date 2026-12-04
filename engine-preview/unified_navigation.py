"""Keep the native Minecraft home as the task root and route CraftRadar tools to it."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Unexpected engine navigation source: " + old[:90])
    return text.replace(old, new, 1)


src = Path(sys.argv[1])
activities = src / "java/com/tungsten/fcl/activity"
launcher = src / "java/ru/craftradar/mobile/MainActivity.java"
nav = "ru.craftradar.mobile.EngineNavigation"
ui = launcher.read_text(encoding="utf-8")
ui = once(ui, 'startActivity(EngineHandoff.open(this, null).putExtra("craftradar_choose_pack", true))',
          'EngineNavigation.openPack(this, null)')
ui = once(ui, 'page.addView(SectionArt.header(this, "downloads", "Загрузки"));', 'page.addView(SectionArt.header(this, "downloads", "Загрузки"));\n'
          '                idleButton("Загрузки Minecraft", v -> EngineNavigation.openDownloads(this));')
ui = once(ui, 'button("Аккаунт CraftRadar", v -> openAccount());',
          'button("Аккаунт CraftRadar", v -> openAccount());\n'
          '                idleButton("Игровые профили Minecraft", v -> EngineNavigation.openProfiles(this));')
launcher.write_text(ui, encoding="utf-8")

handoff = launcher.with_name("EngineHandoff.java")
handoff.write_text(once(handoff.read_text(encoding="utf-8"), "activity.startActivity(open(activity, readyTransfer));",
                        "if (!EngineNavigation.openPack(activity, readyTransfer)) return;"), encoding="utf-8")

splash = activities / "SplashActivity.kt"
code = splash.read_text(encoding="utf-8")
key = "        val intent = intent\n"
start = code.index("    private fun handleModpack(newIntent: Intent): Intent")
code = code[:start] + once(code[start:], key, key + f"""        intent.getStringExtra({nav}.SECTION)?.let {{
            newIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return newIntent.putExtra({nav}.SECTION, it)
        }}
""")
splash.write_text(code, encoding="utf-8")

manager = activities / "MainActivity.kt"
code = manager.read_text(encoding="utf-8")
code = once(code, "class MainActivity : FCLActivity()", "class MainActivity : ru.craftradar.mobile.MainActivity()")
anchor = "    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {"
code = once(code, anchor, anchor + "\n        if (isCraftRadarSectionOpen()) return super.dispatchTouchEvent(ev)")
start = code.index("                uiManager.registerDefaultBackEvent {")
end = code.index("                uiManager.init()", start)
code = code[:start] + """                uiManager.registerDefaultBackEvent {
                    if (uiLayout.currentItem == 0) moveTaskToBack(true) else craftRadarHome()
                }
""" + code[end:]
anchor = "                uiManager.pageSelectedListener = { position ->"
code = once(code, anchor, anchor + f"\n                    {nav}.pageSelected(this@MainActivity, position)")

# A regular start retains the native home selection. Only an explicit tool intent
# changes the page. Modpack, direct play and notification initialization stay native.
anchor = "                if (!modpackHandled) {\n                    handleModpack(intent)"
code = once(code, anchor, f"""                if (intent.hasExtra({nav}.SECTION)) openCraftRadarTool(intent)
""" + anchor)

# The original tour points at the hidden native navigation rail, replaced by CraftRadar.
start = code.index("                val animationSpeed = ThemeEngine.getInstance().getTheme().animationSpeed")
end = code.index("            }\n        }\n        permissionResultLauncher =", start)
if "GuideUtil.show(" not in code[start:end]:
    raise ValueError("Expected upstream home tour")
code = code[:start] + code[end:]

anchor = "    override fun onNewIntent(intent: Intent) {\n        super.onNewIntent(intent)"
code = once(code, anchor, f"""    private fun craftRadarHome() {{
        closeCraftRadarSection()
        if (downloadPanelOpen) closeDownloadPanel()
        binding.home.performClick()
        if (!binding.rightMenu.isVisible) showRightMenu()
    }}

    fun openCraftRadarTool(route: Intent) {{
        closeCraftRadarSection()
        if (_uiManager == null) {{
            setIntent(route)
            return
        }}
        val section = route.getStringExtra({nav}.SECTION)
        if (intent === route) setIntent(Intent(route).apply {{ removeExtra({nav}.SECTION) }})
        if (section == null || section == "HOME") {{
            craftRadarHome()
            return
        }}
        if (downloadPanelOpen && section != "TASKS") closeDownloadPanel()
        if (section == "QUICK") {{
            craftRadarHome()
            binding.versionCard.post {{ binding.versionCard.performLongClick() }}
            return
        }}
        {nav}.select(this, route)
        if (section == "TASKS") openDownloadPanel()
    }}

    fun receiveCraftRadarPack(route: Intent) {{
        closeCraftRadarSection()
        if (craftAccountsReady) handleModpack(route)
        else {{
            modpackHandled = false
            setIntent(route)
        }}
    }}

    private var deferredCraftRadarPlay: Intent? = null

    fun receiveCraftRadarPlay(route: Intent) {{
        if (!ru.craftradar.mobile.EnginePlay.isServerRequest(route)) closeCraftRadarSection()
        if (craftAccountsReady) playFromCraftRadar(route)
        else deferredCraftRadarPlay = route
    }}

""" + anchor + f"""
        closeCraftRadarSection()
        if (intent.hasExtra({nav}.SECTION)) {{
            setIntent(intent)
            if (_uiManager != null) openCraftRadarTool(intent)
            return
        }}""")
anchor = "                if (savedInstanceState == null && ru.craftradar.mobile.EnginePlay.isRequest(intent)) playFromCraftRadar(intent)"
code = once(code, anchor, """                val pendingPlay = deferredCraftRadarPlay
                deferredCraftRadarPlay = null
                if (pendingPlay != null) playFromCraftRadar(pendingPlay)
                else if (savedInstanceState == null && ru.craftradar.mobile.EnginePlay.isRequest(intent)) playFromCraftRadar(intent)""")
code = once(code, "            _uiManager?.onBackPressed()", "            craftRadarBack()")
anchor = "    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {"
code = once(code, anchor, f"""    private fun craftRadarBack() {{
        if (backCraftRadarSection()) return
        if (downloadPanelOpen) closeDownloadPanel()
        else if (_uiManager?.currentUI != null) uiManager.onBackPressed()
        else moveTaskToBack(true)
    }}

""" + anchor)
code = once(code, "        setContentView(binding.root)", """        setContentView(binding.root)
        bindCraftRadarContent(binding.crSectionsContent)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = craftRadarBack()
        })""")
manager.write_text(code, encoding="utf-8")

# The old theme-specific picker writes separate lt.png / dk.png files. Make its
# scope explicit and also offer the same editor used by the lobby and the game shell.
theme = src / "java/com/tungsten/fcl/ui/setting/LauncherSettingPage.java"
code = theme.read_text(encoding="utf-8")
anchor = "    private void selectImage(boolean isDk) {"
code = once(code, anchor, anchor + f"""
        {nav}.chooseBackground(getActivity(), isDk, () -> selectThemeImage(isDk));
    }}

    private void selectThemeImage(boolean isDk) {{""")
theme.write_text(code, encoding="utf-8")

# FCL reuses its widgets in the in-game editor. Only its launcher and the
# dialogs owned by that activity receive the CraftRadar menu surfaces.
widgets = src / "java/com/tungsten/fcllibrary/component/view"
art = "ru.craftradar.mobile.ButtonArt"
launcher_context = f"{nav}.isLauncherContext(getContext())"
button = widgets / "FCLButton.java"
code = button.read_text(encoding="utf-8")
for method in ("private void refreshTheme()", "public void setRipple()"):
    anchor = method + " {"
    code = once(code, anchor, anchor + f"""
        if ({launcher_context}) {{
            {art}.apply(this, false);
            setCompoundDrawableTintList({art}.foregroundColors(getContext(), false));
            return;
        }}""")
anchor = "public boolean onTouchEvent(MotionEvent event) {"
code = once(code, anchor, anchor + f"""
        if ({launcher_context}) return super.onTouchEvent(event);""")
# Shape describes the FCL control configuration. The menu background is stateful.
anchor = "public int getShape() {"
code = once(code, anchor, anchor + f"""
        if ({launcher_context}) return drawableNormal.getShape();""")
button.write_text(code, encoding="utf-8")

image_button = widgets / "FCLImageButton.java"
code = image_button.read_text(encoding="utf-8")
anchor = "public void refreshStyle() {"
code = once(code, anchor, anchor + f"""
        if ({launcher_context}) {{
            setBackgroundTintList(null);
            setBackground({art}.background(getContext(), false));
            if (autoTint || useThemeColor) setImageTintList({art}.foregroundColors(getContext(), false));
            return;
        }}""")
image_button.write_text(code, encoding="utf-8")

# Matches EngineNavigation.Destination exactly; preserve utilities previously reachable
# only from long presses, plus the advanced version/renderer actions in the native rail.
for folder, names in {
    "values": ("Minecraft settings", "Game accounts", "Touch controls", "Manage installations", "Game versions",
               "Download content", "Active downloads", "Multiplayer", "Version actions", "Share game log", "Console", "Appearance", "Graphics for this profile"),
    "values-ru": ("Настройки Minecraft", "Игровые профили", "Экранные кнопки", "Управление сборками", "Версии игры",
                  "Скачать контент", "Текущие загрузки", "Сетевая игра", "Действия с версией", "Поделиться журналом игры", "Консоль", "Оформление", "Графика профиля"),
}.items():
    path = src / "res" / folder / "craftradar_game_account.xml"
    tree = ET.parse(path)
    options = tree.find("string-array[@name='cr_engine_tools']")
    options[:] = []
    for name in names:
        ET.SubElement(options, "item").text = name
    labels = (("Фон лаунчера", "Весь CraftRadar", "Только тёмная тема Minecraft", "Только светлая тема Minecraft")
              if folder == "values-ru" else
              ("Launcher background", "All of CraftRadar", "Minecraft dark theme only", "Minecraft light theme only"))
    for key, label in zip(("cr_background_title", "cr_shared_background", "cr_dark_background", "cr_light_background"), labels):
        ET.SubElement(tree.getroot(), "string", name=key).text = label
    graphics = (("Графика профиля", "Сейчас выбран %1$s. Изменение вступит в силу со следующего запуска игры для сборок с общими настройками профиля. У сборки с отдельными настройками свой рендерер.", "Выбрать рендерер")
                if folder == "values-ru" else
                ("Profile graphics", "Current renderer: %1$s. Changes take effect at the next launch for installations using this profile’s shared settings. Installations with individual settings keep their own renderer.", "Choose renderer"))
    for key, label in zip(("cr_graphics_title", "cr_graphics_scope", "cr_graphics_choose"), graphics):
        ET.SubElement(tree.getroot(), "string", name=key).text = label
    tree.write(path, encoding="utf-8", xml_declaration=True)

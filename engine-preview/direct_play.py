"""Connect the CraftRadar lobby to FCL's real installation and validated launch paths."""
from pathlib import Path
import re
import sys


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError("Pinned FCL direct play hook changed: " + old[:100])
    return text.replace(old, new, 1)


def apply(src):
    java = src / "java"
    frontend = java / "ru/craftradar/mobile/MainActivity.java"
    ui = frontend.read_text(encoding="utf-8")
    ui = once(ui, 'idleButton("В игровую среду", v -> EngineNavigation.resumeManager(this));',
              '''idleButton("Настройки игры", v -> EngineNavigation.showTools(this));''')
    ui = once(ui, '                    label("Мои сборки", 23);', '''                    String installed = EnginePlay.bound(this, EnginePlay.INSTALLED);
                    if (installed != null) {
                        label("Выбранная сборка", 15);
                        label(installed, 24);
                        idlePrimaryButton("Играть", v -> EnginePlay.open(this, EnginePlay.INSTALLED, "", false));
                    } else {
                        label("Мои сборки", 23);
                    }
                    idleButton("Выбрать установленную сборку", v -> EnginePlay.open(this, EnginePlay.INSTALLED, "", true));''')
    ui = once(ui, '                    label("Minecraft 1.21.11 · Fabric", 16);',
              '                    if (installed == null) label("Minecraft 1.21.11 · Fabric", 16);')
    ui = once(ui, '        if (version == null) {\n            idlePrimaryButton("Подготовить Fabric"',
              '''        String installed = EnginePlay.bound(this, p.id);
        if (installed != null) {
            if (!p.name.equals(installed)) label("Установка · " + installed, 15);
            idlePrimaryButton("Играть", v -> EnginePlay.open(this, p.id, p.name, false));
            button("Настроить сборку", v -> openProfile(p));
            return;
        }
        if (version == null) {
            idlePrimaryButton("Подготовить Fabric"''')
    ui = once(ui, '                    if (version != null) EngineHandoff.addButton(this, p.id, p.name);',
              '''                    if (EnginePlay.bound(this, p.id) != null)
                        idlePrimaryButton("Играть", v -> EnginePlay.open(this, p.id, p.name, false));
                    idleButton("Выбрать установленную сборку для этого профиля", v -> EnginePlay.open(this, p.id, p.name, true));
                    if (version != null) EngineHandoff.addButton(this, p.id, p.name);''')
    ui = once(ui, '                    dialog.show();\n                }));\n            }\n            if (shown == 0)',
              '''                    dialog.show();
                }, () -> EnginePlay.openServer(this, server.name, server.address, row.optString("version", ""))));
            }
            refreshServerPreparation();
            if (shown == 0)''')
    anchor = '    private void chooseServerProfile(ProfileServer server) {'
    ui = once(ui, anchor, '''    private String returnToServer;

    private void returnToServerCard() {
        returnToServer = EnginePlay.targetAddress(this);
        workExpanded = false;
        tab = LauncherNavigation.Tab.SERVERS;
        selected = null;
        render();
    }

    public final void refreshServerPreparation() {
        if (discovery == null) return;
        for (int i = 0; i < discovery.getChildCount(); i++) {
            if (discovery.getChildAt(i) instanceof ServerCard card) {
                EnginePlay.updateCard(this, card);
                if (card.server.address.equalsIgnoreCase(returnToServer)) {
                    returnToServer = null;
                    card.post(() -> card.requestRectangleOnScreen(
                            new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), true));
                }
            }
        }
    }

''' + anchor)
    anchor = '            progressPanel.update(workDetail, workDone, workTotal);'
    ui = once(ui, anchor, anchor + '''
            String sourceServer = EnginePlay.installingServer(this);
            if (sourceServer != null) button("К серверу «" + sourceServer + "»", v -> returnToServerCard());''')
    frontend.write_text(ui, encoding="utf-8")

    installer = java / "com/tungsten/fcl/ui/download/modpack/ModpackInstaller.java"
    code = installer.read_text(encoding="utf-8")
    hook = "return ModpackHelper.getInstallTask(profile, selected, name, modpack)\n                        .thenRunAsync(Schedulers.androidUIThread(), () -> profile.setSelectedVersion(name));"
    code = once(code, hook, """return ModpackHelper.getInstallTask(profile, selected, name, modpack)
                        .thenRunAsync(Schedulers.androidUIThread(), () -> {
                            profile.setSelectedVersion(name);
                            ru.craftradar.mobile.EnginePlay.installed(context, selected, profile, name);
                        });""")
    installer.write_text(code, encoding="utf-8")

    splash = java / "com/tungsten/fcl/activity/SplashActivity.kt"
    s = splash.read_text(encoding="utf-8")
    hook = "    private fun handleModpack(newIntent: Intent): Intent {"
    splash.write_text(once(s, hook, hook + """
        if (ru.craftradar.mobile.EnginePlay.isRequest(intent))
            return ru.craftradar.mobile.EnginePlay.forward(intent, newIntent)
"""), encoding="utf-8")
    helper = java / "com/tungsten/fcl/game/LauncherHelper.kt"
    code = helper.read_text(encoding="utf-8")
    code = once(code, '    private val setting: VersionSetting = profile.getVersionSetting(selectedVersion)',
                '''    var craftRadarServer: String? = null
    private val setting: VersionSetting = profile.getVersionSetting(selectedVersion)''')
    code = once(code, '                cursorOffset\n            )\n        val launcher',
                '                cursorOffset,\n                craftRadarServer\n            )\n        val launcher')
    helper.write_text(code, encoding="utf-8")

    repository = java / "com/tungsten/fcl/game/FCLGameRepository.java"
    code = repository.read_text(encoding="utf-8")
    method = '    public LaunchOptions getLaunchOptions(String version, JavaVersion javaVersion, File gameDir, double scaleFactor, double cursorOffset)'
    code = once(code, method + " {", method + """ {
        return getLaunchOptions(version, javaVersion, gameDir, scaleFactor, cursorOffset, null);
    }

    public LaunchOptions getLaunchOptions(String version, JavaVersion javaVersion, File gameDir, double scaleFactor, double cursorOffset, String server) {""")
    code = once(code, '.setServerIp(vs.getServerIp())', '.setServerIp(server == null ? vs.getServerIp() : server)')
    repository.write_text(code, encoding="utf-8")

    manager = java / "com/tungsten/fcl/activity/MainActivity.kt"
    s = manager.read_text(encoding="utf-8")
    s = once(s, "                if (!modpackHandled) {\n                    handleModpack(intent)",
             """                if (ru.craftradar.mobile.EnginePlay.isRequest(intent)) modpackHandled = true
                if (!modpackHandled) {
                    handleModpack(intent)""")
    s = once(s, "                setupVersionDisplay()", """                setupVersionDisplay()
                if (savedInstanceState == null && ru.craftradar.mobile.EnginePlay.isRequest(intent)) playFromCraftRadar(intent)""")
    s = once(s, "        super.onNewIntent(intent)", """        super.onNewIntent(intent)
        setIntent(intent)
        if (ru.craftradar.mobile.EnginePlay.isRequest(intent) && craftAccountsReady) {
            playFromCraftRadar(intent)
            return
        }""")
    s = once(s, "    private fun syncSiteGameName() {", """    private fun playFromCraftRadar(request: Intent) {
        ru.craftradar.mobile.EnginePlay.handle(this, request, { ready ->
            val accounts = Accounts.getAccounts().toList()
            if (accounts.isEmpty()) showFirstGameProfileChooser(ready)
            else ru.craftradar.mobile.CrDialogs.builder(this)
                .setTitle("С каким профилем играть?")
                .setItems(accounts.map { it.character + " · " + Accounts.getLocalizedLoginTypeName(this, Accounts.getAccountFactory(it)) }.toTypedArray()) { _, index ->
                    Accounts.setSelectedAccount(accounts[index])
                    ready.run()
                }.setNegativeButton(android.R.string.cancel, null).show()
        }) { versionId, server -> launchVersion(versionId, server) }
    }

    private fun syncSiteGameName() {
        if (ru.craftradar.mobile.EnginePlay.isRequest(intent)) return""")
    s = once(s, "    private fun showFirstGameProfileChooser() {",
             "    private fun showFirstGameProfileChooser(ready: Runnable? = null) {")
    for factory in ("OFFLINE", "MICROSOFT"):
        creation = f"com.tungsten.fcl.ui.account.CreateAccountDialog(this, Accounts.FACTORY_{factory})"
        s = once(s, creation + ".show()", creation + """.apply {
                if (ready != null) setOnDismissListener {
                    if (Accounts.getSelectedAccount() != null) ready.run()
                }
            }.show()""")
    for hook in ("                setupVersionDisplay()", "        if (craftAccountsReady) syncSiteGameName()"):
        s = once(s, hook, hook + "\n        if (craftAccountsReady) ru.craftradar.mobile.EngineSiteSelection.checkPending(this@MainActivity)")
    manager.write_text(server_launch_options(s), encoding="utf-8")


def server_launch_options(code):
    """Keep the one-time address attached to the request through renderer checks."""
    code = once(code, '    private fun launchVersion(versionId: String?) {',
                '    private fun launchVersion(versionId: String?, server: String? = null) {')
    code = once(code, '            checkVulkanThenLaunch(selectedProfile, versionId)',
                '            checkVulkanThenLaunch(selectedProfile, versionId, server)')
    code = once(code, '    private fun checkVulkanThenLaunch(profile: Profile, versionId: String?) {',
                '    private fun checkVulkanThenLaunch(profile: Profile, versionId: String?, server: String?) {')
    launch_start = code.index('    private fun checkVulkanThenLaunch(')
    launch_end = code.index('    private fun setupAccountDisplay()', launch_start)
    validations = code[launch_start:launch_end]
    for method in ('warnVulkanUnsupported', 'promptVulkanCheck', 'runVulkanCheckAndDecide',
                   'decideVulkanLaunch', 'doLaunchVersion'):
        start = re.search(rf'    private (?:suspend )?fun {method}\(', validations).start()
        end = validations.index(') {', start)
        signature = validations[start:end]
        if not signature.rstrip().endswith('versionId: String?'):
            raise RuntimeError(f"Unexpected Vulkan launch signature: {method}")
        extra = ',\n        server: String?\n    ' if signature.endswith('\n    ') else ', server: String?'
        validations = once(validations, signature, signature.rstrip() + extra)
        validations, count = re.subn(rf"(\b{method}\([^\n]*?\bversionId)\)", r"\1, server)", validations)
        if count == 0:
            raise RuntimeError(f"No Vulkan launch call found: {method}")
    validations = once(validations, '        Versions.launch(this, profile, versionId)', '''        if (server == null) Versions.launch(this, profile, versionId)
        else Versions.launch(this, profile, versionId) { launch -> launch.craftRadarServer = server }''')
    return code[:launch_start] + validations + code[launch_end:]

if __name__ == "__main__":
    apply(Path(sys.argv[1]))

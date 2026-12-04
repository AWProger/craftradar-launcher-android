"""Use the pinned FCL mod manager and dependency resolver from a linked installation."""
from pathlib import Path
import sys


def once(source, original, replacement):
    if source.count(original) != 1:
        raise ValueError(f"Unexpected pinned mod installer hook: {original[:100]}")
    return source.replace(original, replacement, 1)


src = Path(sys.argv[1]) / "java"
mobile = src / "ru/craftradar/mobile"
app = src / "com/tungsten/fcl"

panel = mobile / "MainActivity.java"
code = panel.read_text(encoding="utf-8")
anchor = "    private String profileStatus(ProfileStore.Profile profile) {"
code = once(code, anchor, anchor + '''
        if (EnginePlay.INSTANCE.findBoundInstallation(this, profile.id) != null)
            return "Установка привязана";
''')
anchor = '                    label("Моды сборки", 21);'
code = once(code, anchor, '''                    if (EnginePlay.bound(this, p.id) != null) {
                        idleButton("Моды установленной сборки", v -> EngineMods.open(this, p.id));
                        idleButton("Каталог совместимых модов", v -> EngineMods.openCatalog(this, p.id, p.name));
                        idleButton("Избранные моды", v -> EngineMods.openFavorites(this, p.id));
                        idleButton("Проверить установленные моды", v -> EngineMods.inspectBound(this, p.id));
                        idleButton("Проверить обновления модов", v -> EngineMods.updates(this, p.id));
                        idleButton("Последний запуск", v -> EngineMods.lastLaunch(this, p.id));
                    }
                    label("Моды для подготовки сборки", 21);''')
panel.write_text(code, encoding="utf-8")

play = mobile / "EnginePlay.kt"
code = play.read_text(encoding="utf-8")
anchor = "    @JvmStatic fun bound(context: Context, key: String) = prefs(context).getString(\"version.$key\", null)"
code = once(code, anchor, anchor + '''

    fun findBoundInstallation(context: Context, key: String): Pair<Profile, String>? {
        val directory = prefs(context).getString("dir.$key", null) ?: return null
        val version = bound(context, key) ?: return null
        val profile = Profiles.profiles.firstOrNull { it.gameDir.absolutePath == directory } ?: return null
        return if (profile.repository.hasVersion(version)) profile to version else null
    }
''')
play.write_text(code, encoding="utf-8")

manager = app / "activity/MainActivity.kt"
code = manager.read_text(encoding="utf-8")
anchor = "    override fun onSelect(view: FCLMenuView) {"
code = once(code, anchor, '''    fun openCraftRadarModCatalog(minecraft: String) {
        closeCraftRadarSection()
        binding.download.performClick()
        uiManager.downloadUI.showDownloadPage(com.tungsten.fcl.ui.download.DownloadUI.PAGE_ID_DOWNLOAD_MOD)
        uiManager.downloadUI.filterCraftRadarFabric(minecraft)
    }

    fun openCraftRadarModFavorites() {
        closeCraftRadarSection()
        binding.download.performClick()
        uiManager.downloadUI.showCraftRadarFavoriteMods()
    }

    fun openCraftRadarModPage() {
        closeCraftRadarSection()
        binding.manage.performClick()
        uiManager.manageUI.showPage(3)
    }

    fun openCraftRadarModUpdates(profile: com.tungsten.fcl.setting.Profile, version: String) {
        openCraftRadarModPage()
        val manage = uiManager.manageUI
        manage.setVersion(version, profile)
        val page = manage.getPage(3) as com.tungsten.fcl.ui.manage.ModListPage
        page.loadVersion(profile, version)
        page.checkUpdates(false)
    }

''' + anchor)
manager.write_text(code, encoding="utf-8")

list_page = app / "ui/manage/ModListPage.java"
code = list_page.read_text(encoding="utf-8")
code = once(code, "import com.tungsten.fcl.setting.Profile;",
            "import com.tungsten.fcl.setting.Profile;\nimport com.tungsten.fcl.setting.Profiles;")
code = once(code, '''    public void add() {
        ArrayList<String> suffix = new ArrayList<>();''', '''    public void add() {
        ModManager target = modManager;
        Profile installation = profile;
        String version = versionId;
        if (target == null || installation == null || version == null) return;
        boolean fabric = ru.craftradar.mobile.EngineMods.isFabric(installation, version);
        String javaVersion = fabric ? ru.craftradar.mobile.EngineMods.selectedJava(installation, version) : null;
        Path modsDirectory = target.getModsDirectory();
        ArrayList<String> suffix = new ArrayList<>();''')
code = once(code, '''        suffix.add(".jar");
        suffix.add(".zip");
        suffix.add(".litemod");''', '''        suffix.add(".jar");
        if (!fabric) {
            suffix.add(".zip");
            suffix.add(".litemod");
        }''')
code = once(code, '''                        if (file.isContent()) {
                            modManager.addMod(getActivity(), file.getUri(), name);
                        } else {
                            modManager.addMod(file.getFile().toPath());
                        }''', '''                        if (fabric) {
                            ru.craftradar.mobile.EngineMods.installLocalFabric(getActivity(), file, installation, version, target, modsDirectory, javaVersion);
                        } else if (file.isContent()) {
                            target.addMod(getActivity(), file.getUri(), name);
                        } else {
                            target.addMod(file.getFile().toPath());
                        }''')
code = once(code, '                        failed.add(file.fileName(getActivity()));', '''                        String reason = fabric && e instanceof IOException ? e.getMessage() : null;
                        failed.add(file.fileName(getActivity()) + (reason == null ? "" : " — " + reason));''')
code = once(code, '''    public void download() {
        MainActivity.getInstance().refreshMenuView(null);
        MainActivity.getInstance().binding.download.setSelected(true);
        UIManager.getInstance().getDownloadUI().showDownloadPage(DownloadUI.PAGE_ID_DOWNLOAD_MOD);
    }''', '''    public void download() {
        Profile targetProfile = profile;
        String targetVersion = versionId;
        if (targetProfile == null || targetVersion == null || !targetProfile.getRepository().hasVersion(targetVersion)) return;
        Profiles.setSelectedProfile(targetProfile);
        targetProfile.setSelectedVersion(targetVersion);
        if (Profiles.getSelectedProfile() != targetProfile || !targetVersion.equals(targetProfile.getSelectedVersion())) return;
        MainActivity.getInstance().binding.download.performClick();
        DownloadUI downloads = UIManager.getInstance().getDownloadUI();
        downloads.showDownloadPage(DownloadUI.PAGE_ID_DOWNLOAD_MOD);
        if (ru.craftradar.mobile.EngineMods.isFabric(targetProfile, targetVersion)) {
            targetProfile.getRepository().getGameVersion(targetVersion).ifPresent(downloads::filterCraftRadarFabric);
        }
    }''')
list_page.write_text(code, encoding="utf-8")

resolver = src / "com/tungsten/fclcore/mod/ModDependenciesResolver.java"
code = resolver.read_text(encoding="utf-8")
anchor = '''    public static Result resolve(RemoteMod.Version root, @Nullable Path modsDirectory,
                                 @Nullable RemoteModRepository repository) {'''
code = once(code, anchor, anchor + '''
        return resolve(root, modsDirectory, repository, null);
    }

    public static Result resolve(RemoteMod.Version root, @Nullable Path modsDirectory,
                                 @Nullable RemoteModRepository repository, @Nullable String fabricGame) {''')
anchor = "                        root.gameVersions(), root.loaders());"
code = once(code, anchor, '''                        fabricGame == null ? root.gameVersions() : java.util.Collections.singletonList(fabricGame),
                        fabricGame == null ? root.loaders() : java.util.Collections.singletonList(ModLoaderType.FABRIC));''')
code = once(code, "                if (best == null) {",
            "                if (best == null || (fabricGame != null && (best.loaders() == null || !best.loaders().contains(ModLoaderType.FABRIC)))) {")
anchor = '                LOG.log(Level.WARNING, "Too many mod dependencies (> " + MAX_DEPENDENCIES + "), truncating");'
code = once(code, anchor, anchor + '''
                if (fabricGame != null && queue.stream().anyMatch(dep -> dep.getType() == RemoteMod.DependencyType.REQUIRED
                        && dep.getId() != null && !visited.contains(dep.getId()))) failedTitles.add("превышен предел проверки зависимостей");''')
code = once(code, "boolean rootInstalled, int installedSkipped) {",
            "boolean rootInstalled, int installedSkipped, List<String> installedTitles) {")
code = once(code, "        int installedSkipped = 0;", "        List<String> installedTitles = new ArrayList<>();")
code = once(code, "private Set<String> projectIds;", "private java.util.Map<String, RemoteMod.Version> projectVersions;")
start = code.index("        boolean containsProject(")
end = code.index("        private Set<String> collectProjectIds()", start)
code = code[:start] + '''        boolean containsProject(@Nullable String id) {
            return projectVersion(id) != null;
        }

        RemoteMod.Version projectVersion(@Nullable String id) {
            if (id == null) return null;
            if (projectVersions == null) projectVersions = collectProjectVersions();
            return projectVersions.get(id);
        }

''' + code[end:]
code = once(code, "private Set<String> collectProjectIds()", "private java.util.Map<String, RemoteMod.Version> collectProjectVersions()")
code = once(code, "Set<String> ids = new HashSet<>();", "java.util.Map<String, RemoteMod.Version> ids = new java.util.HashMap<>();")
code = once(code, "ids.add(version.modid());", "ids.put(version.modid(), version);")
anchor = "new Result(resolved, failedTitles, rootInstalled, installedSkipped)"
if code.count(anchor) != 2:
    raise ValueError("Unexpected dependency resolution outcomes")
code = code.replace(anchor, "new Result(resolved, failedTitles, rootInstalled, installedTitles.size(), installedTitles)")
code = once(code, "if (installed != null && installed.containsProject(id)) {\n                installedSkipped++;",
            '''RemoteMod.Version present = installed == null ? null : installed.projectVersion(id);
            if (present != null) {
                if (fabricGame != null && present.dependencies() != null) queue.addAll(present.dependencies());
                installedTitles.add(present.name() == null ? id : present.name());''')
code = once(code, "if (installed.containsFilename(getFilename(best))) {\n                    installedSkipped++;",
            '''if (installed != null && installed.containsFilename(getFilename(best))) {
                    if (fabricGame != null && best.dependencies() != null) queue.addAll(best.dependencies());
                    installedTitles.add(mod.getTitle());''')
resolver.write_text(code, encoding="utf-8")

downloads = app / "ui/download/DownloadUI.java"
code = downloads.read_text(encoding="utf-8")
anchor = "    public void showDownloadPage(int pageId) {"
code = once(code, anchor, '''    public void showCraftRadarFavoriteMods() {
        showDownloadPage(PAGE_ID_DOWNLOAD_FAVORITE);
        favoritePage.filterCraftRadarMods();
    }

    public void filterCraftRadarFabric(String minecraft) {
        downloadPage.filterCraftRadarFabric(minecraft);
    }

''' + anchor)
downloads.write_text(code, encoding="utf-8")

favorites = app / "ui/download/favorite/FavoritePage.kt"
code = favorites.read_text(encoding="utf-8")
anchor = "    private fun setupFilter(binding: PageDownloadFavoriteBinding) {"
favorites.write_text(once(code, anchor, '''    fun filterCraftRadarMods() {
        adapter.exitMultiSelect()
        filterGroup = null
        filterType = RemoteModRepository.Type.MOD
        applyFilter()
    }

''' + anchor), encoding="utf-8")

catalog = app / "ui/download/common/DownloadPage.java"
code = catalog.read_text(encoding="utf-8")
layout = src.parent / "res/layout/page_download.xml"
xml = layout.read_text(encoding="utf-8")
anchor = "            <com.tungsten.fcllibrary.component.view.FCLTextView\n"
position = xml.index(anchor)
xml = xml[:position] + '''            <com.tungsten.fcllibrary.component.view.FCLTextView
                android:id="@+id/cr_mod_target"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginBottom="8dp"
                android:textStyle="bold"
                android:visibility="gone"
                app:auto_text_tint="true" />

''' + xml[position:]
layout.write_text(xml, encoding="utf-8")
anchor = "        boolean mod = pageId == PAGE_ID_DOWNLOAD_MOD;"
code = once(code, anchor, anchor + '''
        Profile selected = Profiles.getSelectedProfile();
        String installation = selected == null ? null : selected.getSelectedVersion();
        boolean hasTarget = mod && installation != null && selected.getRepository().hasVersion(installation);
        binding.crModTarget.setVisibility(hasTarget ? View.VISIBLE : View.GONE);
        if (hasTarget) binding.crModTarget.setText("Сборка: " + EngineMods.targetLabel(selected, installation));''')
anchor = "    public void search() {"
code = once(code, anchor, '''    public void filterCraftRadarFabric(String minecraft) {
        if (pageId != PAGE_ID_DOWNLOAD_MOD || minecraft.isEmpty()) return;
        if (!versionList.contains(minecraft)) {
            versionList.add(1, minecraft);
            gameVersionSpinner.setItems(versionList);
        }
        gameVersionSpinner.setSelection(versionList.indexOf(minecraft));
        gameVersion.set(minecraft);
        binding.modloader.setSelection(3);
        applyModLoader(3);
        pageOffset.set(0);
        search();
    }

''' + anchor)
code = once(code, "        int searchPageId = pageId;", "        int searchPageId = pageId;\n        ModLoaderType requestedLoader = selectedModLoader;")
code = once(code, "if (pageId == PAGE_ID_DOWNLOAD_MOD && selectedModLoader != null)", "if (searchPageId == PAGE_ID_DOWNLOAD_MOD && requestedLoader != null)")
code = once(code, "return mod.getData().loadVersions(repositoryFor(mod)).flatMap(v -> v.loaders().stream()).collect(Collectors.toCollection(ArrayList::new)).contains(selectedModLoader);", """return mod.getData().loadVersions(repositoryFor(mod)).anyMatch(v ->
                                        v.loaders().contains(requestedLoader) && (userGameVersion == null || userGameVersion.isEmpty() || v.gameVersions().contains(userGameVersion)));""")
code = once(code, """                            } catch (Throwable ignore) {
                            }
                            return true;""", """                            } catch (Exception unavailable) {
                                return false;
                            }""")
code = once(code, "import kotlin.Unit;", "import kotlin.Unit;\nimport ru.craftradar.mobile.EngineMods;")
anchor = "        String version = profile.getSelectedVersion();\n"
code = once(code, anchor, anchor + '''        if ("mods".equals(subdirectoryName) && EngineMods.isFabric(profile, version)) {
            downloadWithDependencies(context, profile, version, file, subdirectoryName);
            return;
        }
''')
anchor = '''        if (version == null) version = profile.getSelectedVersion();
        Path runDirectory = profile.getRepository().hasVersion(version) ? profile.getRepository().getRunDirectory(version).toPath() : profile.getRepository().getBaseDirectory().toPath();'''
checked = '''        if (version == null) version = profile.getSelectedVersion();
        if (version == null || !profile.getRepository().hasVersion(version)) {
            showCraftRadarModProblem(context, "Выбери установленную сборку для модов.");
            return;
        }
        boolean checkFabric = "mods".equals(subdirectoryName) && EngineMods.isFabric(profile, version);
        final String installationId = version;
        Path runDirectory = profile.getRepository().getRunDirectory(version).toPath();'''
first = code.index(anchor)
code = code[:first] + code[first:].replace(anchor, checked + '''
        if (checkFabric) {
            String problem = EngineMods.catalogProblem(profile, version, file);
            if (problem != null) {
                showCraftRadarModProblem(context, problem);
                return;
            }
        }''', 1)
code = once(code, '''                    if (exception != null || result == null)
                        return;
                    if (!result.rootInstalled()) {''', '''                    if (exception != null || result == null) {
                        if (checkFabric) showCraftRadarModProblem(context, "Не удалось проверить зависимости. Попробуй снова.");
                        return;
                    }
                    if (checkFabric && (!profile.getRepository().hasVersion(installationId) || !result.failedTitles().isEmpty())) {
                        String message = result.failedTitles().isEmpty() ? "Сборка больше не установлена."
                                : "Нет совместимых обязательных зависимостей: " + String.join(", ", result.failedTitles());
                        showCraftRadarModProblem(context, message);
                        return;
                    }
                    if (!result.rootInstalled()) {''')
code = once(code, anchor, checked)
anchor = '''ModDependenciesResolver.resolve(file, modsDirectory,
                file.self().getType().getRemoteModRepository())'''
code = once(code, anchor, '''ModDependenciesResolver.resolve(file, modsDirectory,
                file.self().getType().getRemoteModRepository(),
                checkFabric ? profile.getRepository().getGameVersion(installationId).orElse(null) : null)''')
anchor = "                    if (!result.rootInstalled()) {\n                        submitModDownload(context, file.file().filename(), file, modsDirectory, modManager);"
code = once(code, anchor, '''                    if (checkFabric) {
                        android.app.Activity activity = getActivity();
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        EngineMods.confirmDownload(activity, profile, installationId, file, modsDirectory, result, () -> {
                            if (!result.rootInstalled())
                                submitModDownload(context, file.file().filename(), file, modsDirectory, modManager);
                            for (ModDependenciesResolver.ResolvedDependency dep : result.dependencies())
                                submitModDownload(context, dep.version().file().filename(), dep.version(), modsDirectory, modManager);
                        }, optional -> {
                            RemoteModInfoPage detail = new RemoteModInfoPage(context, FCLPage.PAGE_ID_TEMP, this,
                                    optional, selected -> downloadWithDependencies(context, profile, installationId, selected, subdirectoryName));
                            UIManager.getInstance().getDownloadUI().showTempPage(detail);
                        });
                        return;
                    }
''' + anchor)
code = once(code, '''                        ModDependenciesResolver.Result result = ModDependenciesResolver.resolve(file, modsDirectory, file.self().getType().getRemoteModRepository());
                        if (!result.rootInstalled()''', '''                        if (checkFabric && EngineMods.catalogProblem(profile, installationId, file) != null) {
                            failedTitles.add(file.name());
                            updateProgress(index + 1, files.size());
                            continue;
                        }
                        ModDependenciesResolver.Result result = ModDependenciesResolver.resolve(file, modsDirectory,
                                file.self().getType().getRemoteModRepository(),
                                checkFabric ? profile.getRepository().getGameVersion(installationId).orElse(null) : null);
                        if (checkFabric && !result.failedTitles().isEmpty()) {
                            failedTitles.addAll(result.failedTitles());
                            updateProgress(index + 1, files.size());
                            continue;
                        }
                        if (!result.rootInstalled()''')
code = once(code, '''            for (RemoteMod.Version file : plan.toSubmit()) {''', '''            if (!profile.getRepository().hasVersion(installationId)) {
                showCraftRadarModProblem(context, "Сборка больше не установлена.");
                if (callback != null) callback.onQueued(0, 0, files.size());
                return;
            }
            for (RemoteMod.Version file : plan.toSubmit()) {''')
anchor = "    private void refreshInstalledState() {"
code = once(code, anchor, '''    private static void showCraftRadarModProblem(Context context, String message) {
        ru.craftradar.mobile.CrDialogs.builder(context).setTitle("Установка мода").setMessage(message)
                .setPositiveButton(android.R.string.ok, null).show();
    }

''' + anchor)
catalog.write_text(code, encoding="utf-8")

helper = app / "game/LauncherHelper.kt"
code = helper.read_text(encoding="utf-8")
anchor = "    fun launch() {"
code = once(code, anchor, "    private var craftAttempt: String? = null\n\n" + anchor)
anchor = "        launchingStepsPane.show()"
code = once(code, anchor, '''        craftAttempt = ru.craftradar.mobile.InstallLaunchHistory.begin(context, profile.gameDir.absolutePath, selectedVersion)
''' + anchor)
anchor = "                } catch (_: CancellationException) {"
code = once(code, anchor, anchor + '''
                    ru.craftradar.mobile.InstallLaunchHistory.record(context, craftAttempt, "cancelled", null)''')
anchor = "                        showLaunchErrorMessage(e)"
code = once(code, anchor, '''                        ru.craftradar.mobile.InstallLaunchHistory.record(context, craftAttempt, "failed", null)
''' + anchor)
anchor = "            val intent = Intent(context, JVMActivity::class.java)"
code = once(code, anchor, anchor + '''
            intent.putExtra(ru.craftradar.mobile.InstallLaunchHistory.EXTRA, craftAttempt)''')
anchor = "            context.startActivity(intent)"
code = once(code, anchor, anchor + '''
            ru.craftradar.mobile.InstallLaunchHistory.record(context, craftAttempt, "opened", null)''')
anchor = '        enterStage("launch.state.logging_in")'
code = once(code, anchor, '''        val modWarning = ru.craftradar.mobile.EngineMods.launchWarning(context, profile, selectedVersion, javaVersion.getVersion())
        if (modWarning != null && awaitChoice(modWarning) != Choice.NEGATIVE)
            throw CancellationException()

''' + anchor)
helper.write_text(code, encoding="utf-8")

game_menu = app / "control/GameMenu.java"
anchor = "    @Override\n    public void onExit(int exitCode) {"
code = once(game_menu.read_text(encoding="utf-8"), anchor, '''    public void recordGameExit(int exitCode) {
        ru.craftradar.mobile.InstallLaunchHistory.record(activity,
                activity.getIntent().getStringExtra(ru.craftradar.mobile.InstallLaunchHistory.EXTRA), "ended", exitCode);
    }

''' + anchor + '''
        recordGameExit(exitCode);''')
game_menu.write_text(code, encoding="utf-8")

# A clean native exit goes straight to ART System.exit(0) in pinned FCL.
# Persist the actual code before that call and keep FCL's normal shutdown sequence.
bridge = src / "com/tungsten/fclauncher/bridge/FCLBridge.java"
anchor = "    public void onExit(int code) {"
code = once(bridge.read_text(encoding="utf-8"), anchor, '''    @androidx.annotation.Keep
    public void onNativeExit(int code) {
        if (code != 0) {
            onExit(code);
        } else if (callback instanceof com.tungsten.fcl.control.GameMenu game) {
            game.recordGameExit(code);
        }
    }

''' + anchor)
bridge.write_text(code, encoding="utf-8")

loader = src.parent / "jni/fcl/fcl_loader.c"
code = once(loader.read_text(encoding="utf-8"), '''    if (code != 0) {
        // Exit code 0 is pretty established as "eh it's fine"
        // so only open the GUI if the code is != 0
        (*env)->CallVoidMethod(env, exitTrap_bridge, exitTrap_method, code);
    }''', '''    (*env)->CallVoidMethod(env, exitTrap_bridge, exitTrap_method, code);''')
code = once(code, 'exitTrap_exitClass, "onExit", "(I)V"', 'exitTrap_exitClass, "onNativeExit", "(I)V"')
loader.write_text(code, encoding="utf-8")

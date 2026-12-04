package ru.craftradar.mobile

import android.app.Activity
import com.mio.JavaManager
import com.tungsten.fcl.activity.MainActivity as Manager
import com.tungsten.fcl.setting.Profile
import com.tungsten.fcl.setting.Profiles
import com.tungsten.fclcore.download.LibraryAnalyzer
import com.tungsten.fclcore.mod.ModLoaderType
import com.tungsten.fclcore.mod.ModManager
import com.tungsten.fclcore.mod.ModDependenciesResolver
import com.tungsten.fclcore.mod.RemoteMod
import com.tungsten.fcllibrary.browser.SelectedFile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Reuses the native mod manager for the exact FCL installation bound to a CraftRadar profile. */
object EngineMods {
    private data class NamedTarget(val directory: String, val version: String, val label: String)
    private var namedTarget: NamedTarget? = null

    @JvmStatic fun targetLabel(profile: Profile, version: String): String {
        val name = namedTarget?.takeIf { it.directory == profile.gameDir.absolutePath && it.version == version }?.label ?: version
        val game = profile.repository.getGameVersion(version).orElse(null)
        return listOfNotNull(name, if (isFabric(profile, version)) "Fabric" else null, game).joinToString(" · ")
    }

    private data class Inspection(val summary: String, val problem: String? = null)

    /** Inspect the final mod directory after pack restoration. Fabric remains the final resolver. */
    @JvmStatic
    fun launchWarning(context: android.content.Context, profile: Profile, version: String, javaMajor: Int): String? =
        inspect(context, profile, version, javaMajor.toString()).problem

    private fun inspect(context: android.content.Context, profile: Profile, version: String, javaMajor: String?): Inspection {
        val repo = profile.repository
        val game = repo.getGameVersion(version).orElse(null)
        if (game != "1.21.11" || !isFabric(profile, version)) return Inspection("Проверка рассчитана на Minecraft 1.21.11 с Fabric.")
        val runDir = repo.getRunDirectory(version)
        if (File(runDir, "config/fabric_loader_dependencies.json").isFile) return Inspection("У сборки свои правила зависимостей. Их проверяет Fabric при запуске.")
        val loader = LibraryAnalyzer.analyze(repo.getResolvedPreservingPatchesVersion(version), game)
            .getVersion(LibraryAnalyzer.LibraryType.FABRIC).orElse(null) ?: return Inspection("Не удалось определить версию Fabric Loader.")
        val directory = repo.getModManager(version).modsDirectory.toFile()
        val files = if (directory.exists()) directory.listFiles() ?: return Inspection("Не удалось прочитать папку модов.") else emptyArray()
        val mods = mutableListOf<FabricJarInspector.Mod>()
        var scanned = 0
        for (file in files) {
            if (Thread.currentThread().isInterrupted) throw java.util.concurrent.CancellationException()
            if (!file.isFile || file.isHidden || !file.name.endsWith(".jar")) continue
            try {
                val metadata = FabricJarInspector.read(file, context.cacheDir)
                if (metadata.isEmpty()) return Inspection("В ${file.name} нет описания Fabric. Проверка неполна.")
                mods.addAll(metadata)
                scanned++
            } catch (_: IOException) {
                return Inspection("Не удалось прочитать ${file.name}. Проверка неполна.")
            }
        }
        if (scanned == 0) return Inspection("В сборке пока нет включённых модов. Добавь мод из каталога или установи файл .jar.")
        val versions = linkedMapOf("minecraft" to mutableListOf(game), "fabricloader" to mutableListOf(loader))
        if (javaMajor != null) versions["java"] = mutableListOf(javaMajor)
        FabricJarInspector.addVersions(versions, mods)
        // Fabric selects between multiple bundled candidates during resolution.
        if (mods.filterNot { it.serverOnly() }.groupBy { it.id() }.any { it.value.size > 1 })
            return Inspection("Есть несколько версий одного мода. Окончательный выбор сделает Fabric.")
        return try {
            FabricJarInspector.validateRequirements(mods, versions)
            FabricJarInspector.validateBreaks(mods, versions)
            Inspection("Проверено файлов: $scanned. В описаниях модов не найдено отсутствующих обязательных зависимостей или конфликтов." +
                if (javaMajor == null) " Версию Java проверить не удалось." else "")
        } catch (problem: IOException) {
            val detail = problem.message ?: "Не удалось проверить зависимости."
            Inspection("Проверено файлов: $scanned.\n\n$detail", problem.message)
        }
    }

    @JvmStatic
    fun open(activity: Activity, key: String) = openBound(activity, key) { manager, _, _ ->
        manager.openCraftRadarModPage()
    }

    @JvmStatic
    fun openFavorites(activity: Activity, key: String) = openBound(activity, key) { manager, _, _ ->
        manager.openCraftRadarModFavorites()
    }

    @JvmStatic
    fun openCatalog(activity: Activity, key: String, name: String) = openBound(activity, key) { manager, profile, version ->
        val minecraft = profile.repository.getGameVersion(version).orElse(null)
        if (minecraft == null) message(manager, "Не удалось определить версию Minecraft.")
        else {
            namedTarget = NamedTarget(profile.gameDir.absolutePath, version, name)
            manager.openCraftRadarModCatalog(minecraft)
        }
    }

    @JvmStatic fun confirmDownload(activity: Activity, profile: Profile, version: String, file: RemoteMod.Version,
                                   destination: Path, result: ModDependenciesResolver.Result, enqueue: Runnable,
                                   openOptional: java.util.function.Consumer<RemoteMod>) {
        val directory = destination.toAbsolutePath().normalize()
        fun targetAvailable() = profile.repository.hasVersion(version) && Profiles.getSelectedProfile() === profile &&
                profile.selectedVersion == version && profile.repository.getModsDirectory(version).toAbsolutePath().normalize() == directory
        if (!targetAvailable()) {
            message(activity, "Выбранная сборка изменилась. Открой каталог заново.")
            return
        }
        val optional = file.dependencies().orEmpty().filter {
            it.type == RemoteMod.DependencyType.OPTIONAL && !it.id.isNullOrBlank()
        }.distinctBy { it.id }
        val content = buildString {
            append("Сборка: ").append(targetLabel(profile, version))
            val shared = profile.repository.versions.map { it.id }.filter { it != version &&
                    profile.repository.getModsDirectory(it).toAbsolutePath().normalize() == directory }
            if (shared.isNotEmpty()) append("\nОбщая папка модов также используется в: ").append(shared.joinToString())
            append("\n\nМод: ").append(file.name())
            if (result.rootInstalled()) append(" · уже установлен")
            if (result.dependencies().isNotEmpty()) {
                append("\n\nОбязательные для загрузки:")
                for (dep in result.dependencies()) append("\n• ").append(dep.mod().title).append(" · ").append(dep.version().version())
            }
            if (result.installedTitles().isNotEmpty()) append("\n\nУже в сборке: ").append(result.installedTitles().joinToString())
            if (optional.isNotEmpty()) append("\n\nНеобязательных дополнений: ").append(optional.size)
                .append(". Их можно посмотреть отдельно.")
        }
        val needsFiles = !result.rootInstalled() || result.dependencies().isNotEmpty()
        val prompt = CrDialogs.builder(activity).setTitle("Установка мода").setMessage(content)
        if (needsFiles) prompt.setPositiveButton("Установить") { _, _ ->
            if (targetAvailable()) enqueue.run() else message(activity, "Выбранная сборка изменилась. Открой каталог заново.")
        }.setNegativeButton(android.R.string.cancel, null)
        else prompt.setPositiveButton(android.R.string.ok, null)
        if (optional.isNotEmpty()) prompt.setNeutralButton("Дополнения", null)
        val dialog = prompt.show()
        if (optional.isNotEmpty()) dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val loading = CrDialogs.builder(activity).setTitle("Необязательные дополнения").setMessage("Получаем названия из каталога…")
                .setNegativeButton(android.R.string.cancel, null).show()
            val task = java.util.concurrent.CompletableFuture.supplyAsync {
                optional.map { dependency ->
                    val mod = try { dependency.load() } catch (_: IOException) { null }
                    (mod?.title ?: dependency.id) to mod
                }
            }
            loading.setOnDismissListener { task.cancel(true) }
            task.whenComplete { entries, _ -> activity.runOnUiThread {
                if (!loading.isShowing || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                loading.dismiss()
                if (entries == null) { message(activity, "Не удалось получить дополнения."); return@runOnUiThread }
                CrDialogs.builder(activity).setTitle("Необязательные дополнения")
                    .setItems(entries.map { it.first }.toTypedArray()) { _, index ->
                        val mod = entries[index].second
                        if (mod == null) message(activity, "Не удалось открыть карточку дополнения.")
                        else if (!targetAvailable()) message(activity, "Выбранная сборка изменилась. Открой каталог заново.")
                        else { dialog.dismiss(); openOptional.accept(mod) }
                    }.setNegativeButton("Назад", null).show()
            } }
        }
    }

    @JvmStatic fun inspectBound(activity: Activity, key: String) = openBound(activity, key) { manager, profile, version ->
        val javaVersion = selectedJava(profile, version)
        val task = java.util.concurrent.CompletableFuture.supplyAsync { inspect(manager, profile, version, javaVersion).summary }
        val waiting = CrDialogs.builder(manager).setTitle("Проверка модов").setMessage("Читаем файлы установленных модов…")
            .setNegativeButton(android.R.string.cancel, null).show()
        waiting.setOnDismissListener { task.cancel(true) }
        task.whenComplete { text, _ -> manager.runOnUiThread {
            if (!manager.isFinishing && !manager.isDestroyed && waiting.isShowing) {
                waiting.dismiss()
                message(manager, text ?: "Не удалось завершить проверку. Открой сборку снова.")
            }
        } }
    }

    @JvmStatic fun updates(activity: Activity, key: String) = openBound(activity, key) { manager, profile, version ->
        manager.openCraftRadarModUpdates(profile, version)
    }

    @JvmStatic fun lastLaunch(activity: Activity, key: String) = openBound(activity, key) { manager, profile, version ->
        CrDialogs.builder(manager).setTitle("Последний запуск")
            .setMessage(InstallLaunchHistory.describe(manager, profile.gameDir.absolutePath, version))
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun openBound(activity: Activity, key: String, openPage: (Manager, Profile, String) -> Unit) {
        val manager = activity as? Manager ?: return
        val target = EnginePlay.findBoundInstallation(manager, key)
        if (target == null || !isFabric(target.first, target.second)) {
            message(manager, "Привязанная установка Fabric недоступна. Выбери установленную сборку заново.")
            return
        }
        val (profile, version) = target
        Profiles.setSelectedProfile(profile)
        profile.selectedVersion = version
        if (Profiles.getSelectedProfile() !== profile || profile.selectedVersion != version) {
            message(manager, "Не удалось открыть выбранную сборку.")
            return
        }
        openPage(manager, profile, version)
    }

    @JvmStatic
    fun isFabric(profile: Profile, version: String?): Boolean {
        if (version == null || !profile.repository.hasVersion(version)) return false
        return runCatching {
            val repository = profile.repository
            LibraryAnalyzer.analyze(repository.getResolvedPreservingPatchesVersion(version),
                    repository.getGameVersion(version).orElse(null)).has(LibraryAnalyzer.LibraryType.FABRIC)
        }.getOrDefault(false)
    }

    @JvmStatic
    fun catalogProblem(profile: Profile, version: String, mod: RemoteMod.Version): String? =
        FabricCatalogGate.problem(
            profile.repository.getGameVersion(version).orElse(null),
            mod.gameVersions(),
            ModLoaderType.FABRIC in mod.loaders()
        )

    /** JavaManager tracks launcher runtimes on the main thread, so capture this before opening the picker. */
    @JvmStatic
    fun selectedJava(profile: Profile, version: String): String? = runCatching {
        val selected = profile.getVersionSetting(version).java
        val java = if (selected == "Auto") {
            JavaManager.getSuitableJavaVersion(profile.repository.getResolvedPreservingPatchesVersion(version))
        } else {
            JavaManager.getJavaFromVersionName(selected)
        }
        java.getVersion().takeIf { it > 0 }?.toString()
    }.getOrNull()

    @JvmStatic
    @Throws(IOException::class)
    fun installLocalFabric(activity: Activity, file: SelectedFile, profile: Profile, version: String,
                           manager: ModManager, directory: Path, javaVersion: String?) {
        if (!file.fileName(activity).endsWith(".jar", ignoreCase = true)) {
            throw IOException("Для Fabric выбери файл .jar.")
        }
        val repository = profile.repository
        val game = repository.getGameVersion(version).orElse(null)
            ?: throw IOException("Не удалось определить версию Minecraft для сборки.")
        val loader = LibraryAnalyzer.analyze(repository.getResolvedPreservingPatchesVersion(version), game)
            .getVersion(LibraryAnalyzer.LibraryType.FABRIC).orElse(null)
            ?: throw IOException("Не удалось определить версию Fabric Loader.")
        val scratch = activity.cacheDir
        val staged = File.createTempFile("cr-fabric-check-", ".jar", scratch)
        try {
            val stream = file.openInputStream(activity) ?: throw IOException("Файл недоступен.")
            stream.use { input ->
                staged.outputStream().use { FabricJarInspector.copyLimited(input, it, 256L * 1024 * 1024) }
            }
            val mods = FabricJarInspector.read(staged, scratch)
            val root = mods.firstOrNull() ?: throw IOException("В JAR нет описания Fabric-мода.")
            if (root.serverOnly()) throw IOException("Мод предназначен только для сервера.")

            synchronized(manager) {
                if (!repository.hasVersion(version) || manager.modsDirectory != directory) {
                    throw IOException("Сборка или каталог модов изменились. Открой сборку ещё раз.")
                }
                val available = linkedMapOf<String, MutableList<String>>()
                val installedMods = mutableListOf<FabricJarInspector.Mod>()
                available["minecraft"] = mutableListOf(game)
                available["fabricloader"] = mutableListOf(loader)
                if (javaVersion != null) available["java"] = mutableListOf(javaVersion)
                for (installed in manager.mods) {
                    if (installed.id == root.id() && !installed.isOld) {
                        throw IOException("Мод " + root.id() + " уже есть в сборке.")
                    }
                    if (!installed.isActive || installed.isOld || installed.modLoaderType != ModLoaderType.FABRIC) continue
                    available.computeIfAbsent(installed.id) { mutableListOf() }.add(installed.version)
                    val bundled = try {
                        FabricJarInspector.read(installed.file.toFile(), scratch)
                    } catch (_: IOException) {
                        emptyList()
                    }
                    FabricJarInspector.addVersions(available, bundled)
                    installedMods.addAll(bundled)
                }
                FabricJarInspector.addVersions(available, mods)
                FabricJarInspector.validateRequirements(mods, available)
                FabricJarInspector.validateBreaks(mods, available)
                val incoming = linkedMapOf<String, MutableList<String>>()
                FabricJarInspector.addVersions(incoming, mods)
                FabricJarInspector.validateBreaks(installedMods, incoming)
                if (!repository.hasVersion(version) || manager.modsDirectory != directory) {
                    throw IOException("Сборка или каталог модов изменились. Открой сборку ещё раз.")
                }
                Files.createDirectories(directory)
                val pending = Files.createTempFile(directory, ".cr-fabric-", ".part")
                val destination = directory.resolve(root.id() + ".jar")
                try {
                    Files.copy(staged.toPath(), pending, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    Files.move(pending, destination)
                } finally {
                    Files.deleteIfExists(pending)
                }
                try {
                    manager.registerModFile(destination)
                } catch (failure: IOException) {
                    Files.deleteIfExists(destination)
                    throw failure
                }
            }
        } finally {
            Files.deleteIfExists(staged.toPath())
        }
    }

    private fun message(activity: Activity, text: String) {
        CrDialogs.builder(activity).setTitle("Моды сборки").setMessage(text)
            .setPositiveButton(android.R.string.ok, null).show()
    }
}

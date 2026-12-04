package ru.craftradar.mobile

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import com.tungsten.fcl.activity.MainActivity as Manager
import com.tungsten.fclcore.download.LibraryAnalyzer
import com.tungsten.fcl.setting.Accounts
import com.tungsten.fcl.setting.Controllers
import com.tungsten.fcl.setting.Profile
import com.tungsten.fcl.setting.Profiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URI
import java.util.WeakHashMap

/** A template UUID and an installed FCL version ID are different identifiers. */
object EnginePlay {
    private const val PROFILE = "craftradar_play_profile"
    private const val TITLE = "craftradar_play_title"
    private const val CHOOSE = "craftradar_play_choose"
    private const val SERVER = "craftradar_play_server"
    private const val SERVER_VERSION = "craftradar_play_server_version"
    private const val CATALOG_MINECRAFT = "1.21.11"
    const val INSTALLED = "installed"
    private val uuid = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    // Both card actions and native version launches dispatch on the activity thread.
    private data class InstalledServer(val title: String, val address: String, val version: String)
    private var justInstalled: InstalledServer? = null
    private data class Stage(val address: String, val text: String)
    private val stages = WeakHashMap<Manager, Stage>()
    private val latest = WeakHashMap<Manager, Intent>()
    private fun prefs(context: Context) = context.getSharedPreferences("craft-installed-profiles", Context.MODE_PRIVATE)

    @JvmStatic fun bound(context: Context, key: String) = prefs(context).getString("version.$key", null)
    private fun pending(context: Context): InstalledServer? {
        val saved = prefs(context)
        val address = saved.getString("pending.address", null) ?: return null
        return InstalledServer(saved.getString("pending.title", null) ?: address, address,
            saved.getString("pending.version", "").orEmpty())
    }

    @JvmStatic fun continueLabel(context: Context): String? {
        val target = pending(context) ?: return null
        return if (prefs(context).getBoolean("pending.ready", false)) "Войти на «${target.title}»"
               else "Продолжить подготовку · ${target.title}"
    }

    @JvmStatic fun resumeServer(activity: MainActivity) {
        val target = pending(activity) ?: return
        openServer(activity, target.title, target.address, target.version)
    }

    @JvmStatic fun installingServer(context: Context): String? {
        val saved = prefs(context)
        val transfer = saved.getString("pending.transfer", null) ?: return null
        if (!EnginePackProgress.isInstallingTransfer(transfer)) return null
        return saved.getString("pending.title", null)
    }

    @JvmStatic fun targetAddress(context: Context): String? = prefs(context).getString("pending.address", null)

    @JvmStatic fun serverTitle(context: Context, address: String?): String? {
        if (address == null) return null
        val saved = prefs(context)
        return if (saved.getString("launch.address", null).equals(address, ignoreCase = true))
            saved.getString("launch.title", null) else null
    }

    @JvmStatic fun updateCard(activity: MainActivity, row: android.view.View) {
        val card = row as? ServerCard ?: return
        val address = card.server.address
        val transient = (activity as? Manager)?.let { stages[it] }
        val matching = pending(activity)?.address.equals(address, ignoreCase = true)
        val task = activity.activePreparation()
        val related = matching && task != null && installingServer(activity) != null
        when {
            related -> card.showPreparation("Fabric $CATALOG_MINECRAFT · $task", "Подробнее", true)
            transient != null && transient.address.equals(address, ignoreCase = true) ->
                card.showPreparation(transient.text, "Подготовка", false)
            matching && prefs(activity).getBoolean("pending.ready", false) ->
                card.showPreparation("Fabric $CATALOG_MINECRAFT · Сборка готова", "Войти", task == null)
            matching -> card.showPreparation("Fabric $CATALOG_MINECRAFT · Подготовка сохранена", "Продолжить", task == null)
            else -> card.showPreparation(null, "Играть", task == null && transient == null)
        }
    }

    private fun refresh(activity: MainActivity) {
        val actions = activity.findViewById<EngineQuickActions>(com.tungsten.fcl.R.id.cr_engine_quick_actions)
        if (actions == null) activity.refreshServerPreparation() else actions.refreshPreparation()
    }

    private fun stage(activity: Manager, address: String?, text: String?) {
        if (address == null) return
        if (text == null) stages.remove(activity) else stages[activity] = Stage(address, text)
        refresh(activity)
    }
    @JvmStatic fun isRequest(intent: Intent): Boolean = intent.getStringExtra(PROFILE)?.let { it == INSTALLED || uuid.matches(it) } == true
    @JvmStatic fun isServerRequest(intent: Intent): Boolean = isRequest(intent) && intent.hasExtra(SERVER)
    @JvmStatic fun open(activity: Activity, key: String, title: String, choose: Boolean) {
        val route = EngineHandoff.open(activity, null).putExtra(PROFILE, key).putExtra(TITLE, title).putExtra(CHOOSE, choose)
        if (!EngineNavigation.dispatch(activity, route)) activity.startActivity(route)
    }

    @JvmStatic
    fun openServer(activity: Activity, name: String, address: String, advertisedVersion: String) {
        if (activity is Manager) {
            if (activity.activePreparation() != null) {
                activity.openPreparation()
                return
            }
            if (stages.containsKey(activity)) return
        }
        val route = EngineHandoff.open(activity, null).putExtra(PROFILE, INSTALLED)
            .putExtra(TITLE, name).putExtra(SERVER, address)
            .putExtra(SERVER_VERSION, advertisedVersion.take(200))
        if (!EngineNavigation.dispatch(activity, route)) activity.startActivity(route)
    }

    @JvmStatic fun forward(from: Intent, to: Intent): Intent = to
        .putExtra(PROFILE, from.getStringExtra(PROFILE)).putExtra(TITLE, from.getStringExtra(TITLE))
        .putExtra(CHOOSE, from.getBooleanExtra(CHOOSE, false))
        .apply {
            if (from.hasExtra(SERVER)) {
                putExtra(SERVER, from.getStringExtra(SERVER))
                putExtra(SERVER_VERSION, from.getStringExtra(SERVER_VERSION))
            }
        }

    /** Called only by the successful installation continuation for the exact internal transfer. */
    @JvmStatic fun installed(context: Context, archive: File, profile: Profile, version: String) {
        val directory = File(context.cacheDir, "craftradar-transfers")
        if (archive.parentFile != directory || archive.extension != "mrpack" || !uuid.matches(archive.nameWithoutExtension)) return
        val marker = File(directory, archive.nameWithoutExtension + ".profile")
        val key = try { if (marker.length() == 36L) marker.readText(Charsets.US_ASCII) else return } catch (_: java.io.IOException) { return }
        if (!uuid.matches(key)) return
        bind(context, key, profile, version)
        val transfer = archive.nameWithoutExtension
        val server = prefs(context).getString("transferServer.$transfer", null) ?: return
        bind(context, server, profile, version)
        justInstalled = InstalledServer(prefs(context).getString("transferName.$transfer", null) ?: server.removePrefix("server."),
            server.removePrefix("server."), prefs(context).getString("transferVersion.$transfer", "").orEmpty())
        if (prefs(context).getString("pending.transfer", null) == transfer)
            prefs(context).edit().putBoolean("pending.ready", true).apply()
        prefs(context).edit().remove("transferServer.$transfer").remove("transferName.$transfer").remove("transferVersion.$transfer").apply()
    }

    @JvmStatic fun finishServerInstallation(activity: MainActivity?, success: Boolean) {
        val target = justInstalled
        justInstalled = null
        if (activity != null && !activity.isDestroyed) refresh(activity)
        if (!success || target == null || activity == null || activity.isFinishing || activity.isDestroyed || !activity.hasWindowFocus()) return
        CrDialogs.builder(activity).setTitle("Сборка готова")
            .setMessage("Войти на «" + target.title + "»?")
            .setPositiveButton("Войти на сервер") { _, _ -> openServer(activity, target.title, target.address, target.version) }
            .setNegativeButton("Позже", null).show()
    }

    private fun bind(context: Context, key: String, profile: Profile, version: String) {
        prefs(context).edit().putString("dir.$key", profile.gameDir.absolutePath).putString("version.$key", version).apply()
    }

    private fun validServerAddress(address: String): Boolean {
        if (address.length !in 1..260) return false
        val parsed = runCatching { URI.create("minecraft://$address") }.getOrNull() ?: return false
        return parsed.host != null && parsed.rawUserInfo == null && parsed.rawPath.isNullOrEmpty()
                && parsed.rawQuery == null && parsed.rawFragment == null
                && (parsed.port == -1 || parsed.port in 1..65535)
                && address == parsed.host + (if (parsed.port == -1) "" else ":${parsed.port}")
    }

    fun handle(activity: Manager, route: Intent, chooseAccount: (Runnable) -> Unit, start: (String, String?) -> Unit) {
        val key = route.getStringExtra(PROFILE) ?: return
        val title = route.getStringExtra(TITLE).orEmpty()
        val choose = route.getBooleanExtra(CHOOSE, false)
        val serverRequest = isServerRequest(route)
        val address = route.getStringExtra(SERVER)
        val preference = if (address == null) key else "server.${address.lowercase(java.util.Locale.ROOT)}"
        val profiles = Profiles.profiles.toList()
        val directory = prefs(activity).getString("dir.$preference", null)
        val version = bound(activity, preference)
        val boundProfile = profiles.firstOrNull { it.gameDir.absolutePath == directory }
        stages.remove(activity)
        latest[activity] = route
        fun current() = latest[activity] === route && !activity.isFinishing && !activity.isDestroyed
        var delivered = false
        fun error(text: String) {
            if (current()) CrDialogs.builder(activity)
                .setTitle("Запуск Minecraft").setMessage(text)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("К сборкам") { _, _ -> MainActivity.openSection(activity, "STORAGE") }.show()
        }
        if (serverRequest && (address == null || !validServerAddress(address))) {
            error("У сервера нет подходящего адреса Java Edition.")
            return
        }
        val advertised = route.getStringExtra(SERVER_VERSION).orEmpty()
        val serverMatch = if (serverRequest) CatalogVersion.compare(CATALOG_MINECRAFT, advertised) else null
        if (serverMatch == CatalogVersion.Match.INCOMPATIBLE) {
            error("Для «$title» указана версия $advertised. Прямой вход доступен из установки Fabric $CATALOG_MINECRAFT.")
            return
        }
        stage(activity, address, "Проверяем сборки · Fabric $CATALOG_MINECRAFT")
        fun play(p: Profile, id: String) {
            if (!current()) return
            val ready = Runnable {
                if (delivered || !current()) return@Runnable
                delivered = true
                stage(activity, address, "Готовим управление · $id")
                activity.lifecycleScope.launch {
                    val controllersReady = withTimeoutOrNull(12000) {
                            while (!Controllers.isInitialized()) delay(100)
                            true
                        } == true
                    if (!current()) return@launch
                    stage(activity, address, null)
                    if (!controllersReady) {
                        error("Управление ещё загружается. Попробуй запустить сборку ещё раз.")
                    } else if (Accounts.getSelectedAccount() == null || !p.repository.hasVersion(id) || p !in Profiles.profiles) {
                        error("Сборка или игровой профиль изменились. Выбери их ещё раз.")
                    } else {
                        Profiles.setSelectedProfile(p)
                        p.selectedVersion = id
                        if (Profiles.getSelectedProfile() === p && p.selectedVersion == id) {
                            if (serverRequest) {
                                bind(activity, preference, p, id)
                                prefs(activity).edit().putString("launch.address", address)
                                    .putString("launch.title", title.takeIf { it.isNotBlank() }).apply()
                                if (pending(activity)?.address.equals(address, ignoreCase = true)) {
                                    prefs(activity).edit().remove("pending.address").remove("pending.title")
                                        .remove("pending.version").remove("pending.transfer").remove("pending.ready").apply()
                                    refresh(activity)
                                }
                            }
                            start(id, address)
                        }
                        else error("Не удалось выбрать сборку «$id».")
                    }
                }
            }
            EngineLocalProfile.ensureForPlay(activity, { chooseAccount(ready) }, ready)
        }

        activity.lifecycleScope.launch {
            try {
                val candidates = if (!serverRequest && !choose && boundProfile != null) listOf(boundProfile) else profiles
                val options = withContext(Dispatchers.IO) {
                    candidates.flatMap { p ->
                        if (!p.repository.isLoaded) p.repository.refreshVersions()
                        p.repository.versions.map { p to it.id }
                    }.distinctBy { it.first.gameDir.absolutePath to it.second }
                        .filter { (p, id) ->
                            if (!serverRequest) true
                            else runCatching {
                                val game = p.repository.getGameVersion(id).orElse(null)
                                game == CATALOG_MINECRAFT &&
                                        LibraryAnalyzer.analyze(p.repository.getResolvedVersion(id), game).has("fabric")
                            }.getOrDefault(false)
                        }
                        .sortedWith(compareBy({ it.first !== boundProfile || it.second != version }, { it.first.name }, { it.second }))
                }
                if (!current()) return@launch
                stage(activity, address, null)
                if (serverRequest) {
                    if (options.isEmpty()) {
                        CrDialogs.builder(activity).setTitle("Сборка для «$title»")
                            .setMessage("Подготовить базовую сборку Fabric $CATALOG_MINECRAFT? Если на сервере нужны дополнительные моды, их можно импортировать отдельно.")
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton("Подготовить сборку") { _, _ ->
                                if (!current()) return@setPositiveButton
                                val previous = pending(activity)
                                val saved = prefs(activity)
                                val cached = if (previous?.address.equals(address, ignoreCase = true))
                                    saved.getString("pending.transfer", null) else null
                                saved.edit().putString("pending.address", address).putString("pending.title", title)
                                    .putString("pending.version", advertised).putString("pending.transfer", cached)
                                    .putBoolean("pending.ready", false).apply()
                                stage(activity, address, "Готовим сборку · Fabric $CATALOG_MINECRAFT")
                                val progress = CrDialogs.builder(activity).setTitle("Подготовка Fabric")
                                    .setMessage("Готовим сборку для «$title»…").setCancelable(true).show()
                                val preparation = activity.lifecycleScope.launch {
                                    try {
                                        val transfer = withContext(Dispatchers.IO) {
                                            val folder = File(activity.cacheDir, "craftradar-transfers")
                                            if (cached != null && uuid.matches(cached) && File(folder, "$cached.mrpack").isFile
                                                && File(folder, "$cached.profile").isFile) return@withContext cached
                                            val store = ru.craftradar.mobile.profile.ProfileStore(File(activity.filesDir, "profiles"))
                                            val key = synchronized(EnginePlay) {
                                                val previous = prefs(activity).getString("template.$preference", null)
                                                store.list().firstOrNull { it.id == previous }?.id
                                                    ?: store.create("Fabric $CATALOG_MINECRAFT").id.also {
                                                        prefs(activity).edit().putString("template.$preference", it).apply()
                                                    }
                                            }
                                            FabricInstaller(activity.filesDir, key).install()
                                            EngineHandoff.prepare(activity, key, "Fabric $CATALOG_MINECRAFT") { _, _ -> }
                                        }
                                        if (current()) {
                                            prefs(activity).edit().putString("transferServer.$transfer", preference)
                                                .putString("transferName.$transfer", title).putString("transferVersion.$transfer", advertised)
                                                .putString("pending.transfer", transfer).apply()
                                            activity.receiveCraftRadarPack(Intent().putExtra("modpack_cache_path",
                                                File(activity.cacheDir, "craftradar-transfers/$transfer.mrpack").absolutePath))
                                        }
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (failure: Exception) {
                                        android.util.Log.w("CraftRadarPack", "Server pack preparation failed", failure)
                                        if (current()) CrDialogs.builder(activity).setTitle("Сборка для «$title»")
                                            .setMessage("Не удалось подготовить Fabric. Проверь интернет и свободное место.")
                                            .setNegativeButton(android.R.string.cancel, null)
                                            .setPositiveButton("Повторить") { _, _ ->
                                                if (current()) handle(activity, Intent(route), chooseAccount, start)
                                            }.show()
                                    } finally {
                                        if (current()) stage(activity, address, null)
                                        if (!activity.isDestroyed && progress.isShowing) progress.dismiss()
                                    }
                                }
                                progress.setOnCancelListener { preparation.cancel() }
                            }.show()
                        return@launch
                    }
                    val question = if (serverMatch == CatalogVersion.Match.UNKNOWN)
                        "Версия сервера не подтверждена каталогом. Подключиться к «$title»?" else "Подключиться к «$title»?"
                    val remembered = options.firstOrNull { it.first === boundProfile && it.second == version }
                    val preferred = remembered ?: options.singleOrNull()
                    if (preferred != null) {
                        val (p, id) = preferred
                        if (serverMatch == CatalogVersion.Match.SUPPORTED) play(p, id)
                        else CrDialogs.builder(activity).setTitle(question).setMessage("$id · ${p.name}")
                            .setPositiveButton("Подключиться") { _, _ -> play(p, id) }
                            .setNegativeButton(android.R.string.cancel, null).show()
                    } else {
                        CrDialogs.builder(activity).setTitle(question)
                            .setItems(options.map { (p, id) ->
                                "$id · ${p.name}" + if (p === boundProfile && id == version) " · последняя" else ""
                            }.toTypedArray()) { _, index ->
                                val (p, id) = options[index]
                                play(p, id)
                            }.setNegativeButton(android.R.string.cancel, null).show()
                    }
                    return@launch
                }
                if (!choose && version != null) {
                    if (boundProfile != null && options.any { it.first === boundProfile && it.second == version }) play(boundProfile, version)
                    else error("Ранее выбранная установка «$version» больше не найдена. Выбери установленную сборку заново.")
                    return@launch
                }
                if (options.isEmpty()) {
                    error("На устройстве пока нет установленных сборок. В разделе «Мои сборки» создай сборку, подготовь Fabric и установи её. Также можно импортировать готовый файл.")
                    return@launch
                }
                val dialogTitle = if (key == INSTALLED) "Какую сборку запустить?" else "Установка для «$title»"
                CrDialogs.builder(activity).setTitle(dialogTitle)
                    .setItems(options.map { (p, id) -> "$id · ${p.name}" }.toTypedArray()) { _, index ->
                        val (p, id) = options[index]
                        bind(activity, key, p, id)
                        play(p, id)
                    }.setNegativeButton(android.R.string.cancel, null).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) stage(activity, address, null)
                error("Не удалось прочитать установленные сборки. Проверь доступ к игровой папке.")
            }
        }
    }
}

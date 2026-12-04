package ru.craftradar.mobile

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.whenResumed
import com.tungsten.fcl.activity.MainActivity as Manager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap

/** Browser links carry only a catalogue ID. Resolve the address again before every attempt. */
object EngineSiteSelection {
    private val link = Regex("craftradar://server/([1-9][0-9]{0,9})")
    private const val RETURN_URL = "https://craftradar.ru/launcher_android_continue.php"
    private const val WEEK = 7L * 24 * 60 * 60 * 1000
    private val requests = WeakHashMap<Manager, Pair<String, Job>>()
    private fun store(c: Context) = c.getSharedPreferences("site-server-selection", Context.MODE_PRIVATE)

    @JvmStatic fun remember(context: Context, raw: String?): Boolean {
        val id = raw?.let { link.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull() } ?: return false
        if (!ServerInvite.validId(id)) return false
        store(context).edit().putLong("id", id).putLong("expires", System.currentTimeMillis() + WEEK)
            .putString("request", java.util.UUID.randomUUID().toString()).putBoolean("automatic", true).apply()
        return true
    }

    private fun saved(context: Context): Long {
        val prefs = store(context)
        if (System.currentTimeMillis() < prefs.getLong("expires", 0)) return prefs.getLong("id", 0)
        prefs.edit().clear().apply()
        return 0
    }

    @JvmStatic fun checkPending(activity: Manager) {
        if (store(activity).getBoolean("automatic", false) && saved(activity) != 0L) resolve(activity)
    }

    private fun browser(activity: Activity) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RETURN_URL)))
        } catch (_: ActivityNotFoundException) {
            CrNotice.show(activity, "Открой страницу выбранного сервера в браузере.", Toast.LENGTH_LONG)
        }
    }

    @JvmStatic fun resumeChoice(activity: Activity) {
        if (activity !is Manager || saved(activity) == 0L) browser(activity) else resolve(activity)
    }

    private fun resolve(activity: Manager) {
        val prefs = store(activity)
        val id = saved(activity)
        val key = prefs.getString("request", null) ?: return
        val previous = requests[activity]
        if (previous?.first == key && previous.second.isActive) return
        previous?.second?.cancel()
        requests[activity] = key to activity.lifecycleScope.launch {
            var failed = false
            val server = try {
                withContext(Dispatchers.IO) { Discovery.loadServer(id) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true; null }
            activity.lifecycle.whenResumed {
                if (prefs.getString("request", null) != key || activity.isFinishing) return@whenResumed
                prefs.edit().putBoolean("automatic", false).apply()
                val target = ProfileServer.fromCatalog(server)
                if (target != null && server != null) {
                    EnginePlay.openServer(activity, target.name, target.address, server.optString("version", ""))
                } else {
                    if (!failed) prefs.edit().clear().apply()
                    CrDialogs.builder(activity).setTitle("Сервер с сайта")
                        .setMessage(if (failed) "Не удалось загрузить карточку. Выбор сохранён." else "Сервер больше недоступен для Minecraft Java.")
                        .setPositiveButton(if (failed) "Повторить" else "Открыть сайт") { _, _ ->
                            if (failed) resolve(activity) else browser(activity)
                        }.setNegativeButton(android.R.string.cancel, null).show()
                }
            }
        }
    }
}

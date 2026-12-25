package app.ultimate.files

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import app.ultimate.BuildConfig
import app.ultimate.insights.KnownFixes
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** One published version, as GitHub lists it. */
data class Published(val version: String, val url: String, val bytes: Long, val sha256: String)

/** Which file of a release is this app's, and only if it is newer. Pure. */
object ReleaseRules {
    fun read(json: String, mine: String): Published? = runCatching {
        val o = JSONObject(json); if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = o.getString("tag_name").removePrefix("v")
        if (!Regex("""\d+(\.\d+){1,3}""").matches(version) || KnownFixes.compare(version, mine) <= 0) return null
        val list = o.getJSONArray("assets"); val a = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.getString("name") == "Ultimate-Plus-$version.apk" } ?: return null
        val sha = a.optString("digest").removePrefix("sha256:").lowercase().takeIf { Regex("[0-9a-f]{64}").matches(it) } ?: return null
        val url = a.getString("browser_download_url").takeIf(::mayLoad) ?: return null
        Published(version, url, a.getLong("size").takeIf { it in 1_000_000L..600_000_000L } ?: return null, sha)
    }.getOrNull()

    /** Only GitHub itself, and only encrypted. */
    fun mayLoad(url: String): Boolean = runCatching { java.net.URL(url).let { it.protocol == "https" && it.userInfo == null && (it.host == "github.com" || it.host == "api.github.com" || it.host.endsWith(".githubusercontent.com")) } }.getOrDefault(false)
}

/** Whether he looks for new versions by himself. Off until you say yes, and only in Ultimate+: plain Ultimate has no internet at all. */
object UpdateLook {
    private const val WORK = "update-look"
    val able get() = BuildConfig.FLAVOR == "ultimateplus"
    private fun prefs(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun asked(c: Context) = prefs(c).contains("look")
    fun on(c: Context) = able && prefs(c).getBoolean("look", false)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("look", on).apply(); if (on) { arm(c); now(c) } else runCatching { WorkManager.getInstance(c).apply { cancelUniqueWork(WORK); cancelUniqueWork("$WORK-now") } } }

    @Suppress("UNCHECKED_CAST")
    private fun worker() = runCatching { Class.forName("app.ultimate.files.UpdateFetchWorker") as Class<out ListenableWorker> }.getOrNull()
    /** Wi-Fi only, and not on a low battery: a version is over 100 MB. */
    private fun rules() = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()
    fun arm(c: Context) { if (on(c)) worker()?.let { w -> runCatching { WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequest.Builder(w, 6, TimeUnit.HOURS).setConstraints(rules()).build()) } } }
    private fun now(c: Context) { worker()?.let { w -> runCatching { WorkManager.getInstance(c).enqueueUniqueWork("$WORK-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequest.Builder(w).setConstraints(rules()).build()) } } }
}

package app.ultimate.watch

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Sends the watch app that Ultimate+ carries to the watch over the watch link, where the watch installs it with one
 * tap. Needs the watch app from 1.2.0 on (the first version that can receive updates); older ones update once over
 * wireless debugging.
 */
object WatchUpdater {
    /** The version of the watch app inside this Ultimate+ (code, name), or null when this build doesn't carry it. */
    fun bundled(c: Context): Pair<Long, String>? = runCatching {
        val f = extract(c)
        val info = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: return null
        @Suppress("DEPRECATION") val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        code to (info.versionName ?: "?")
    }.getOrNull()

    private fun extract(c: Context): File {
        val f = File(c.cacheDir, "watch-update-${app.ultimate.BuildConfig.VERSION_CODE}.apk")
        val size = runCatching { c.assets.openFd(WatchInstaller.BUNDLED).use { it.length } }.getOrDefault(-1L)
        if (!f.exists() || f.length() != size) c.assets.open(WatchInstaller.BUNDLED).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    /** Asks the watch which version it has; it answers with "hello:" (see WatchLink.watchVersion). */
    fun ask(c: Context) = WatchLink.sendToWatch(c, "version?")

    /** Sends it in the background, so it goes on when you leave the page or the phone locks. */
    fun start(c: Context) {
        c.getSystemService(android.app.NotificationManager::class.java).cancel(NOTE)
        WatchLink.updateStatus.value = "sending"
        androidx.work.WorkManager.getInstance(c).enqueueUniqueWork("watch-update", androidx.work.ExistingWorkPolicy.KEEP, androidx.work.OneTimeWorkRequestBuilder<WatchUpdateWorker>().build())
    }

    private fun prefs(c: Context) = c.getSharedPreferences("watch_link", Context.MODE_PRIVATE)
    fun auto(c: Context) = prefs(c).getBoolean("auto_update", false)
    fun setAuto(c: Context, on: Boolean) = prefs(c).edit().putBoolean("auto_update", on).apply()

    /** The watch said which version it has. If ours is newer, tells the watch, and you: once for each version, or sends it at once if you asked for that. */
    fun met(c: Context, code: Long) {
        val ours = bundled(c) ?: return
        if (code >= ours.first) {
            if (WatchLink.updateStatus.value != null) WatchLink.updateStatus.value = "installed"
            c.getSystemService(android.app.NotificationManager::class.java).cancel(NOTE); return
        }
        if (code < 3) return
        WatchLink.sendToWatch(c, "update:offer:${ours.first}:${ours.second}")
        if (auto(c)) {
            // Not again within six hours when it didn't work out: the watch may be low or busy.
            val now = System.currentTimeMillis(); if (now - prefs(c).getLong("tried", 0) < 6 * 3_600_000L) return
            prefs(c).edit().putLong("tried", now).apply(); start(c); return
        }
        if (prefs(c).getLong("told", 0) >= ours.first) return
        prefs(c).edit().putLong("told", ours.first).apply(); note(c, ours.second)
    }

    private fun note(c: Context, name: String) {
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("watch_update", "Watch updates", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val flags = android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        val open = android.app.PendingIntent.getActivity(c, 151, android.content.Intent(c, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, "watch").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        val go = android.app.PendingIntent.getBroadcast(c, 152, android.content.Intent(c, WatchUpdateGo::class.java), flags)
        runCatching { nm.notify(NOTE, androidx.core.app.NotificationCompat.Builder(c, "watch_update").setSmallIcon(app.ultimate.R.drawable.ic_stat).setAutoCancel(true)
            .setContentTitle("New version for your watch").setContentText("Ultimate+ $name is ready. One tap sends it.").setContentIntent(open).addAction(0, "Update my watch", go).build()) }
    }
    private const val NOTE = 150

    /** Streams the bundled watch app to the first connected watch; returns null when sent, or why it couldn't. */
    suspend fun send(c: Context): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = extract(c)
            val node = Tasks.await(Wearable.getNodeClient(c).connectedNodes, 10, TimeUnit.SECONDS).firstOrNull() ?: return@withContext "No watch is connected."
            // So the watch can say how far it is.
            WatchLink.sendToWatch(c, "update:size:${file.length()}")
            val channels = Wearable.getChannelClient(c)
            val channel = Tasks.await(channels.openChannel(node.id, UPDATE_PATH), 20, TimeUnit.SECONDS)
            Tasks.await(channels.sendFile(channel, Uri.fromFile(file)), 3, TimeUnit.MINUTES)
            null
        }.getOrElse { "Couldn't send it: ${it.message ?: it.javaClass.simpleName}" }
    }

    /** Must match the watch's WatchUpdateService.UPDATE_PATH. */
    const val UPDATE_PATH = "/ultimate/update"
}

class WatchUpdateWorker(c: Context, p: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { WatchUpdater.send(applicationContext)?.let { WatchLink.updateStatus.value = "failed:$it" }; return Result.success() }
}

/** "Update my watch" on the notification, on the phone or mirrored on the watch itself. */
class WatchUpdateGo : android.content.BroadcastReceiver() { override fun onReceive(c: Context, i: android.content.Intent) = WatchUpdater.start(c.applicationContext) }

/** Where an update is, from what the phone and the watch say about it. Pure. */
data class WatchStep(val title: String, val about: String, val part: Float?, val kind: Kind) {
    enum class Kind { Busy, You, Done, Failed }
    companion object {
        fun of(st: String?): WatchStep? = when {
            st == null -> null
            st == "sending" || st == "receiving" -> WatchStep("Sending it to your watch", "Keep the watch close. You can use your phone meanwhile.", null, Kind.Busy)
            st.startsWith("got:") -> (st.removePrefix("got:").toIntOrNull() ?: 0).coerceIn(0, 100).let { WatchStep("$it% there", "Keep the watch close. You can use your phone meanwhile.", it / 100f, Kind.Busy) }
            st == "installing" -> WatchStep("Installing", "The watch does the rest. Ultimate+ closes there for a moment.", 1f, Kind.Busy)
            st == "confirm" -> WatchStep("Look at your watch", "Tap Install there. Nothing to see? Open Ultimate+ on the watch.", 1f, Kind.You)
            st == "needs-permission" -> WatchStep("Look at your watch", "Let Ultimate+ install apps, once. Then go back and it carries on by itself. Nothing to see? Open Ultimate+ on the watch.", 1f, Kind.You)
            st == "installed" -> WatchStep("Your watch is up to date", "", 1f, Kind.Done)
            st.startsWith("unsupported:") -> WatchStep("This watch won't take it this way", st.removePrefix("unsupported:").replaceFirstChar { it.uppercase() } + ".", null, Kind.Failed)
            st.startsWith("failed:") -> WatchStep("It didn't get there", st.removePrefix("failed:").replaceFirstChar { it.uppercase() }, null, Kind.Failed)
            else -> null
        }
    }
}

package app.ultimate.alfie

import android.app.DownloadManager
import android.content.Context
import android.net.Uri

/** Android's own downloader fetches the brain when you ask for it: it shows a notification, waits for Wi-Fi unless you say otherwise, and carries on after a break. */
internal object BrainGet {
    const val CAN = true
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("brain", Context.MODE_PRIVATE)
    private fun boss(c: Context) = c.getSystemService(DownloadManager::class.java)
    sealed interface At { data object None : At; data class Going(val part: Float, val waits: Boolean) : At; data object Here : At; data class Broke(val why: String) : At }

    fun start(c: Context, anyNetwork: Boolean) {
        stop(c); BrainFile.forget(c)
        val r = DownloadManager.Request(Uri.parse(BrainFile.URL)).setTitle("${app.ultimate.orb.Called.now}'s brain").setDescription("So you can talk about anything, right on your phone")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setAllowedOverMetered(anyNetwork).setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(c, "brain", BrainFile.NAME).addRequestHeader("User-Agent", "Ultimate")
        prefs(c).edit().putLong("getting", boss(c).enqueue(r)).apply()
    }
    fun at(c: Context): At {
        val id = prefs(c).getLong("getting", -1L); if (id < 0) return At.None
        boss(c).query(DownloadManager.Query().setFilterById(id))?.use { q ->
            if (!q.moveToFirst()) return At.None
            fun n(k: String) = q.getLong(q.getColumnIndexOrThrow(k))
            return when (n(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> At.Here
                DownloadManager.STATUS_FAILED -> At.Broke(if (n(DownloadManager.COLUMN_REASON).toInt() == DownloadManager.ERROR_INSUFFICIENT_SPACE) "There isn't enough space on the phone." else "The download stopped. Try again.")
                else -> At.Going((n(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).toFloat() / BrainFile.BYTES).coerceIn(0f, 1f), n(DownloadManager.COLUMN_STATUS).toInt() == DownloadManager.STATUS_PAUSED)
            }
        }
        return At.None
    }
    /** Android forgets the download, not the file. */
    fun done(c: Context) { prefs(c).edit().remove("getting").apply() }
    fun stop(c: Context) { val id = prefs(c).getLong("getting", -1L); if (id >= 0) runCatching { boss(c).remove(id) }; done(c) }
}

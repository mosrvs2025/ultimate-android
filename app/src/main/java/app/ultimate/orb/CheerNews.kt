package app.ultimate.orb

import android.content.Context
import app.ultimate.UltimateApp
import app.ultimate.inbox.Cheered
import app.ultimate.inbox.Cheers
import java.time.Instant
import java.time.ZoneId

/** What people did with your posts since it last told you. From the notification history on this phone; nothing is looked up. */
object CheerNews {
    private const val DAY = 86_400_000L
    private fun prefs(c: Context) = c.getSharedPreferences("buddy", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("cheers", true)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("cheers", on).putLong("cheerAt", System.currentTimeMillis()).apply() }
    fun told(c: Context, at: Long) { prefs(c).edit().putLong("cheerAt", at).apply() }
    fun all(c: Context, from: Long): List<Cheered> = (c.applicationContext as? UltimateApp)?.notificationLog?.since(from).orEmpty().mapNotNull(Cheers::of)

    fun fresh(c: Context, now: Long, zone: ZoneId): String? {
        if (!on(c) || c.applicationContext !is UltimateApp) return null
        val last = maxOf(prefs(c).getLong("cheerAt", 0L), now - DAY)
        val month = all(c, now - 31 * DAY); val fresh = month.filter { it.at > last }
        // It waits a few minutes, so five likes in a row are told as five.
        if (fresh.isEmpty() || now - fresh.maxOf { it.at } < 3 * 60_000L && now - fresh.minOf { it.at } < 20 * 60_000L) return null
        return Cheers.news(fresh, Cheers.best(month, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone))
    }
}

package app.ultimate.identities

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.UltimateApp
import app.ultimate.orb.Fresh
import java.time.ZoneId
import java.util.Date

/** You are at a place you usually leave at about [at], and nearly always for [to]. */
data class Leaving(val stay: Stay, val at: Long, val to: String?)

/**
 * A tap about ten minutes before you usually leave. It only knows what [Stays] saw: nothing about traffic, and nothing about today being different.
 * An alarm of Android's does the waiting, so nothing runs in between, and Android passes the notification on to a watch.
 */
object LeaveSoon {
    private const val MIN = 60_000L
    const val EARLY = 10 * MIN
    /** Later than this it would only be nagging. */
    private const val LATE = 5 * MIN
    /** How long ago the place may have been seen last. A phone lying still is looked at rarely. */
    private const val SEEN = 90 * MIN

    /** Only with something still to come, for a stay that goes on. */
    fun next(all: List<Stay>, now: Long, z: ZoneId): Leaving? {
        val s = all.lastOrNull()?.takeIf { it.open } ?: return null
        val t = Stays.leaves(all, s, z) ?: return null
        return if (t + LATE < now) null else Leaving(s, t, Stays.next(all, s, z))
    }
    /** When to tap. Null when that moment has passed: an old alarm is worse than none. */
    fun tapAt(l: Leaving, now: Long): Long? = (l.at - EARLY).let { if (it >= now) it else if (l.at > now + MIN) now else null }
    fun still(all: List<Stay>, from: Long, now: Long) = all.lastOrNull()?.let { it.open && it.from == from && now - it.to < SEEN } == true

    fun words(l: Leaving, clock: (Long) -> String, name: (String) -> String?): Pair<String, String> =
        "About time to go" to "You usually leave around ${clock(l.at)}" + (l.to?.let(name)?.let { ", then $it" } ?: "") + "."
    /** For the watch, in the last two hours. */
    fun line(l: Leaving, now: Long, clock: (Long) -> String): String? = if (l.at - now in -LATE..120 * MIN) "You usually leave at ${clock(l.at)}" else null

    // ── On the phone ──
    private fun prefs(c: Context) = c.getSharedPreferences("stays", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("leave", false)
    fun set(c: Context, on: Boolean, all: List<Stay>) { prefs(c).edit().putBoolean("leave", on).apply(); plan(c, all) }

    private fun intent(c: Context, from: Long) = PendingIntent.getBroadcast(c, 74, Intent(c, LeaveReceiver::class.java).putExtra("from", from), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** Sets the one alarm, or takes it away. Called whenever something about the day changed. */
    fun plan(c: Context, all: List<Stay>, now: Long = System.currentTimeMillis()) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val l = if (on(c)) next(all, now, ZoneId.systemDefault()) else null
        val t = l?.takeIf { prefs(c).getLong("tapped", 0) != it.stay.from }?.let { tapAt(it, now) }
        if (t == null) am.cancel(intent(c, 0)) else runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, intent(c, l.stay.from)) }
    }
    fun clock(c: Context): (Long) -> String { val f = android.text.format.DateFormat.getTimeFormat(c); return { f.format(Date(it)) } }

    /** What the watch may show. */
    fun forWatch(app: UltimateApp, now: Long = System.currentTimeMillis()): String? = if (!on(app)) null else app.identitiesManager.state.value.stays?.let { next(it, now, ZoneId.systemDefault()) }?.let { line(it, now, clock(app)) }

    internal fun ring(app: UltimateApp, from: Long, all: List<Stay>, now: Long = System.currentTimeMillis()) {
        if (!on(app) || prefs(app).getLong("tapped", 0) == from || !still(all, from, now)) return
        val l = next(all, now, ZoneId.systemDefault()) ?: return; prefs(app).edit().putLong("tapped", from).apply(); Fresh.did(app, "leave")
        val places = app.identitiesManager.state.value.places
        val (title, text) = words(l, clock(app)) { id -> places.firstOrNull { it.id == id && !PlaceWords.unnamed(it) }?.label }
        val nm = app.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel(CHANNEL, "Time to leave", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(app, 75, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "identities"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Where you are and go stays off the lock screen when you hide private things there.
        val n = Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setTimeoutAfter(45 * MIN).build()
        runCatching { nm.notify("leave", 74, n) }
    }
    private const val CHANNEL = "leave"
}

class LeaveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? UltimateApp ?: return
        LeaveSoon.ring(app, intent.getLongExtra("from", 0), StaysStore(app).let { if (it.on) it.load() else emptyList() })
    }
}

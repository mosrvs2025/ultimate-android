package app.ultimate.orb

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.ultimate.keeps.KeepTalk
import app.ultimate.keeps.Keepsake
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** What saying goodnight rests on, all read on the phone. A null is something it can't know. */
data class NightFacts(
    val now: Long, val zone: ZoneId, val h24: Boolean = true,
    /** Kept since you got up today. */ val kept: List<Keepsake> = emptyList(),
    /** The first thing after you wake. */ val first: Happening? = null, val calendar: Boolean = false,
    val alarmAt: Long? = null, val battery: Int? = null, val charging: Boolean = false,
)

/** The words and the sums for going to bed. Pure. */
object NightTalk {
    /** Saying goodnight at one in the morning is still about the day before. */
    fun dayStart(now: Long, zone: ZoneId): Long = Instant.ofEpochMilli(now).atZone(zone).minusHours(5).toLocalDate().atTime(5, 0).atZone(zone).toInstant().toEpochMilli()
    /** The morning you wake up to: today's when it is past midnight. */
    fun morning(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone).minusHours(5).toLocalDate().plusDays(1)

    fun best(f: NightFacts): Keepsake? { val since = dayStart(f.now, f.zone); return f.kept.filter { it.at in since..f.now }.let { all -> all.filter { it.note.isNotBlank() }.maxByOrNull { it.at } ?: all.maxByOrNull { it.at } } }
    fun bestLine(k: Keepsake) = if (k.note.isNotBlank()) "\u201c${KeepTalk.short(k.note, 120)}\u201d" else if (k.place.isNotBlank()) "The moment you kept at ${k.place}" else "The moment you kept"

    fun first(f: NightFacts): String = f.first?.let { "${KeepTalk.short(it.title, 60)} at ${it.time}" } ?: if (f.calendar) "Nothing on your calendar. Sleep in if you can." else "I can't see your calendar, so I don't know."

    /** An alarm that is for this morning, not one days away. */
    fun alarm(f: NightFacts): Long? = f.alarmAt?.takeIf { it > f.now && it < morning(f.now, f.zone).atTime(14, 0).atZone(f.zone).toInstant().toEpochMilli() }
    fun time(at: Long, f: NightFacts) = app.ultimate.schedule.ScheduleMath.time(at, f.zone, f.h24)

    /** Times worth offering: an hour and a half, an hour and half an hour before the first thing; with nothing on, the usual ones. */
    fun offers(f: NightFacts): List<LocalTime> {
        val m = morning(f.now, f.zone); val first = f.first?.takeIf { Instant.ofEpochMilli(it.at).atZone(f.zone).toLocalDate() == m && it.at - f.now > 2 * 3_600_000L }
        val times = first?.let { e -> listOf(90L, 60L, 30L).map { Instant.ofEpochMilli(e.at).atZone(f.zone).minusMinutes(it).toLocalTime().let { t -> t.withMinute(t.minute / 5 * 5).withSecond(0).withNano(0) } } } ?: listOf(LocalTime.of(6, 30), LocalTime.of(7, 0), LocalTime.of(8, 0))
        return times.filter { m.atTime(it).atZone(f.zone).toInstant().toEpochMilli() > f.now + 30 * 60_000L }.ifEmpty { listOf(LocalTime.of(9, 0)) }.distinct()
    }
    fun late(f: NightFacts): Boolean { val a = alarm(f); val e = f.first; return a != null && e != null && a > e.at }

    /** Enough to say, and only when it is worth getting up for. */
    fun battery(f: NightFacts): String? = f.battery?.takeIf { it < 40 && !f.charging }?.let { if (it < 15) "I'm at $it%. Plug me in, or your alarm might not ring." else "I'm at $it%. A charger would be nice." }

    /** When the phone makes noise again: with the alarm, else at eight. Never more than fourteen hours. */
    fun until(f: NightFacts): Long { val eight = morning(f.now, f.zone).atTime(8, 0).atZone(f.zone).toInstant().toEpochMilli()
        return (alarm(f) ?: eight).coerceIn(f.now + 60_000L, f.now + 14 * 3_600_000L) }
    fun sleep(ms: Long): String { val m = (ms / 60_000).coerceAtLeast(0); return if (m < 60) "$m min" else if (m % 60 < 8) "${m / 60} h" else "${m / 60} h ${m % 60} min" }
    fun bye(f: NightFacts) = alarm(f)?.let { "Goodnight. I'll see you at ${time(it, f)}." } ?: "Goodnight. Sleep well."
}

/**
 * Quiet for the night. It only ever undoes what it did itself, and it always has a time to end: with an alarm of its own, and again whenever
 * the app starts, so a phone is never left silent.
 */
object NightQuiet {
    private fun prefs(c: Context) = c.getSharedPreferences("night", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun allowed(c: Context) = nm(c).isNotificationPolicyAccessGranted
    fun wanted(c: Context) = prefs(c).getBoolean("wanted", true)
    fun want(c: Context, on: Boolean) { prefs(c).edit().putBoolean("wanted", on).apply() }
    fun until(c: Context) = prefs(c).getLong("until", 0)
    private fun wake(c: Context) = PendingIntent.getBroadcast(c, 71, Intent(c, NightReceiver::class.java).setAction(MORNING), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** True when the phone is quiet for the night. Quiet you set yourself is left alone, and stays on after. */
    fun begin(c: Context, until: Long): Boolean {
        val nm = nm(c); if (!nm.isNotificationPolicyAccessGranted) return false
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL && until(c) == 0L) return true
        // Your own rules, when they let alarms through; otherwise only alarms.
        val rings = android.os.Build.VERSION.SDK_INT < 28 || nm.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
        prefs(c).edit().putLong("until", until).commit(); plan(c, until)
        return runCatching { nm.setInterruptionFilter(if (rings) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALARMS) }.onFailure { end(c) }.isSuccess
    }
    private fun plan(c: Context, at: Long) { runCatching { c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wake(c)) } }
    fun end(c: Context) {
        if (until(c) == 0L) return
        prefs(c).edit().remove("until").commit(); runCatching { c.getSystemService(AlarmManager::class.java).cancel(wake(c)) }
        runCatching { if (allowed(c)) nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
    }
    /** After a restart, or when the app starts: over means over. */
    fun check(c: Context, now: Long = System.currentTimeMillis()) { val u = until(c); if (u == 0L) return; if (now >= u || u - now > 14 * 3_600_000L) end(c) else plan(c, u) }
    const val MORNING = "app.ultimate.night.MORNING"
}

class NightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { if (intent.action == NightQuiet.MORNING) NightQuiet.end(context) else NightQuiet.check(context) }
}

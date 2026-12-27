package app.ultimate.alfie

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.provider.CalendarContract
import app.ultimate.schedule.ScheduleReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Listens to messages as they come in and keeps the plans in them until you say yes or no. Only with a brain on the phone, and only on the phone. The messages
 * themselves aren't kept here. Several are read together, because waking the model is what costs battery.
 */
internal object PlanCatch {
    private val CHAT = Regex("messag|mms|whatsapp|discord|telegram|signal|orca|instagram|snapchat|slack|teams|\\bgm\\b|mail|outlook", RegexOption.IGNORE_CASE)
    private class Said(val text: String, val who: String, val key: String, val on: LocalDate)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private val queue = ArrayDeque<Said>(); private val found = ArrayDeque<Plan>(); private var job: Job? = null
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("notes", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("plans", true)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("plans", on).apply(); if (!on) synchronized(queue) { queue.clear(); found.clear() } }

    fun heard(c: Context, pkg: String, who: String, text: String, at: Long) {
        if (System.currentTimeMillis() - at > 600_000 || !CHAT.containsMatchIn(pkg) || !PlanTalk.maybe(text) || !on(c) || LocalChat.engine?.ready(c) != true) return
        val key = "plan:" + (who + text).hashCode()
        synchronized(queue) { if (queue.any { it.key == key }) return; if (queue.size >= 6) queue.removeFirst(); queue.addLast(Said(text, who, key, java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate())) }
        val app = c.applicationContext; if (job?.isActive != true) job = scope.launch { delay(45_000); for (i in 0 until 8) { if (rested(app)) { read(app); return@launch }; delay(300_000) }; synchronized(queue) { queue.clear() } }
    }
    /** Not when memory or battery is short: a plan can wait, what you are doing can't. */
    private fun rested(c: Context): Boolean {
        val m = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; val b = c.getSystemService(BatteryManager::class.java)
        return !m.lowMemory && m.availMem > 2_600_000_000L && (b.isCharging || b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) >= 30) && c.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode != true
    }
    private suspend fun read(c: Context) {
        while (true) {
            val s = synchronized(queue) { queue.removeFirstOrNull() } ?: return
            try { LocalChat.engine?.plan(c, s.text)?.let { PlanTalk.read(it, s.text, s.on, s.who, s.key) }?.takeUnless { known(c, it) }?.let { p -> synchronized(queue) { if (found.none { it.day == p.day && it.what == p.what }) { found.addLast(p); if (found.size > 4) found.removeFirst() } } } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    /** Already on the calendar: something with a word in common that day. */
    private fun known(c: Context, p: Plan): Boolean {
        if (!ScheduleReader.allowed(c)) return false
        val from = p.day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(); val words = Regex("\\p{L}{4,}").findAll(p.what.lowercase()).map { it.value }.toSet()
        return runCatching { ScheduleReader.between(c, from, from + 86_400_000L).orEmpty().any { e -> words.any { e.title.contains(it, true) } } }.getOrDefault(false)
    }
    /** The next plan to ask about, still ahead. */
    fun next(): Plan? = synchronized(queue) { found.removeAll { it.day.isBefore(LocalDate.now()) }; found.firstOrNull() }
    fun by(key: String): Plan? = synchronized(queue) { found.firstOrNull { it.key == key } }
    fun drop(key: String) { synchronized(queue) { found.removeAll { it.key == key } } }

    /** Your calendar app opens with it filled in, for you to check and save. */
    fun entry(p: Plan): Intent {
        val z = ZoneId.systemDefault(); val from = p.day.atTime(p.time ?: LocalTime.MIDNIGHT).atZone(z).toInstant().toEpochMilli()
        return Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, p.what).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, from + 3_600_000L).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, p.time == null).putExtra(CalendarContract.Events.EVENT_LOCATION, p.place)
            .putExtra(CalendarContract.Events.DESCRIPTION, listOf(if (p.who.isBlank()) "" else "From ${p.who}", if (p.bring.isBlank()) "" else "Bring: ${p.bring}").filter { it.isNotEmpty() }.joinToString("\n")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

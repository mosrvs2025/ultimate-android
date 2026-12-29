package app.ultimate.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.SystemClock
import app.ultimate.air.Drain
import app.ultimate.air.Sip

/** Notes the battery about every half hour, and never wakes the watch for it: the alarm waits until something else does. Stays on the watch; one line goes to your phone for the report. */
class DrainLog : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val l = note(c) ?: return; val p = Wrist.prefs(c); val now = System.currentTimeMillis()
        if (now - p.getLong("drain_told", 0) !in 0 until 6 * Drain.HOUR) Drain.tell(l)?.let { t -> PhoneLink(c).send("drain:$t") { ok -> if (ok) p.edit().putLong("drain_told", now).apply() } } }

    companion object {
        private fun file(c: Context) = java.io.File(c.noBackupFilesDir, "drain.txt")
        @Synchronized fun all(c: Context): List<Sip> = runCatching { file(c).readLines().mapNotNull(Drain::read) }.getOrDefault(emptyList())
        /** Writes down how full it is now, and what runs. Null when the watch can't say. */
        @Synchronized fun note(c: Context): List<Sip>? { val b = c.getSystemService(BatteryManager::class.java) ?: return null
            val left = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 1..100 } ?: return null
            val l = Drain.add(all(c), Sip(System.currentTimeMillis(), left, b.isCharging, Runs.entries.filter { it.on(c) }.mapTo(LinkedHashSet()) { it.label }))
            runCatching { file(c).writeText(l.joinToString("\n", transform = Drain::line)) }; return l }
        fun start(c: Context) { runCatching { c.getSystemService(AlarmManager::class.java)?.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HALF_HOUR, AlarmManager.INTERVAL_HALF_HOUR,
            PendingIntent.getBroadcast(c, 17, Intent(c, DrainLog::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) } }
    }
}

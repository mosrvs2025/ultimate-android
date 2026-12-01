package app.ultimate.timeline

import app.ultimate.battery.BatterySampler
import app.ultimate.battery.BatteryRepository
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import org.json.JSONArray

/**
 * One time on the charger: when, for how long, and the battery level going in and coming out. [inferred] means at least one
 * end was not seen as it happened but worked out later from a battery reading, so that time is only as exact as the readings.
 */
data class Charge(val start: Long, val end: Long, val from: Int, val to: Int, val inferred: Boolean = false)

/**
 * Remembers when the phone is plugged in and unplugged, with the battery level at each, so Timeline can show charging
 * habits. Nothing else: no location, no network. Keeps the last 400 sessions, on the phone only.
 *
 * What is real (2.47.0 audit): since Android 8, ACTION_POWER_CONNECTED / DISCONNECTED are not delivered to receivers declared
 * in the manifest, so they cannot wake a closed Ultimate. [ChargeReceiver] is therefore registered at runtime (see
 * [ChargeReceiver.register]) and hears plug/unplug only while Ultimate's process is alive. Everything else is filled in by
 * [reconcile] from the opportunistic battery readings (home screen, Tune, Timeline, Rules), and marked [Charge.inferred].
 */
object ChargeLog {
    /** A reading this soon after an exact plug/unplug may still carry the old state, so it never undoes that event. */
    const val SETTLE_MS = 60_000L

    private fun prefs(c: Context) = c.getSharedPreferences("charging", Context.MODE_PRIVATE)
    private fun level(c: Context) = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.let { val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1); if (l < 0 || s <= 0) -1 else l * 100 / s } ?: -1

    fun plugged(c: Context, at: Long = System.currentTimeMillis(), from: Int = level(c), inferred: Boolean = false) {
        prefs(c).edit().putLong("since", at).putInt("from", from).putBoolean("since_inferred", inferred).putLong("last_event", at).apply()
    }

    fun unplugged(c: Context, at: Long = System.currentTimeMillis(), to: Int = level(c), inferred: Boolean = false) {
        val p = prefs(c); val since = p.getLong("since", 0L); if (since == 0L || at <= since) return
        val list = sessions(c) + Charge(since, at, p.getInt("from", -1), to, inferred || p.getBoolean("since_inferred", false))
        p.edit().putString("log", JSONArray(list.takeLast(400).map { JSONArray().put(it.start).put(it.end).put(it.from).put(it.to).put(if (it.inferred) 1 else 0) }).toString())
            .remove("since").remove("since_inferred").putLong("last_event", at).apply()
    }

    /**
     * Brings the log in line with a battery reading taken at [at]: charging with no open session opens one, not charging with
     * an open session closes it. Both are marked inferred. A reading within [SETTLE_MS] of the last plug/unplug is ignored.
     */
    fun reconcile(c: Context, charging: Boolean, levelPct: Int, at: Long) {
        val p = prefs(c)
        if (at - p.getLong("last_event", 0L) in 0 until SETTLE_MS) return
        val open = p.getLong("since", 0L) > 0L
        if (charging && !open) plugged(c, at, levelPct, inferred = true)
        else if (!charging && open) unplugged(c, at, levelPct, inferred = true)
    }

    fun sessions(c: Context): List<Charge> = runCatching {
        val a = JSONArray(prefs(c).getString("log", "[]"))
        (0 until a.length()).map { i -> a.getJSONArray(i).let { Charge(it.getLong(0), it.getLong(1), it.getInt(2), it.getInt(3), it.optInt(4, 0) == 1) } }
    }.getOrDefault(emptyList())

    /** The session going on right now, if the phone is on the charger. */
    fun current(c: Context, now: Long = System.currentTimeMillis()): Charge? = prefs(c).getLong("since", 0L).takeIf { it > 0 }
        ?.let { Charge(it, now, prefs(c).getInt("from", -1), level(c), prefs(c).getBoolean("since_inferred", false)) }
}

/**
 * Hears plugging in and out while Ultimate's process is alive (registered at runtime by [register]; a manifest declaration
 * would never be called on Android 8+). Writes the time and level, and takes one battery reading for the shared log.
 */
class ChargeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> true
            Intent.ACTION_POWER_DISCONNECTED -> false
            else -> return
        }
        if (connected) ChargeLog.plugged(context) else ChargeLog.unplugged(context)
        // The sticky battery broadcast can lag the plug event, so the sample takes its charging state from the event itself.
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            runCatching {
                BatterySampler.read(app, source = "charger")?.copy(charging = connected)
                    ?.let { BatteryRepository.get(app).record(it) }
            }
            pending.finish()
        }.start()
    }

    companion object {
        @Volatile private var registered = false

        /** Registers one receiver for the life of the process. Safe to call more than once. */
        fun register(context: Context) {
            if (registered) return
            val filter = IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) }
            runCatching {
                val app = context.applicationContext
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(ChargeReceiver(), filter, Context.RECEIVER_NOT_EXPORTED)
                else app.registerReceiver(ChargeReceiver(), filter)
                registered = true
            }
        }
    }
}

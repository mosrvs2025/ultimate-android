package app.ultimate.timeline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import app.ultimate.tune.BatterySampler
import app.ultimate.tune.ChargeSession
import app.ultimate.tune.SampleSource
import org.json.JSONArray
import java.util.WeakHashMap

/** One time on the charger: when, for how long, and the battery level going in and coming out. */
data class Charge(val start: Long, val end: Long, val from: Int, val to: Int)

/**
 * Remembers when the phone is plugged in and unplugged, with the battery level at each, so Timeline and Tune can show
 * charging history and habits. Nothing else: no location, no network. Keeps the last 400 sessions, on the phone only.
 *
 * Reliability note (Android 8+ / API 26+): implicit `ACTION_POWER_CONNECTED` and `ACTION_POWER_DISCONNECTED` broadcasts
 * cannot wake a dead process via a manifest receiver. Sessions are recorded reliably whenever Ultimate's process is
 * already alive (launcher, app/Tune, Rules FGS, notification listener, etc.) via [ChargeReceiver.register].
 */
object ChargeLog {
    private fun prefs(c: Context) = c.getSharedPreferences("charging", Context.MODE_PRIVATE)
    private fun level(c: Context) = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1

    fun plugged(c: Context, at: Long = System.currentTimeMillis()) {
        val p = prefs(c)
        val existingSince = p.getLong("since", 0L)
        // Collapse duplicate plug-in deliveries within 5 seconds so an ongoing session's start time is preserved.
        if (existingSince > 0L && at >= existingSince && at - existingSince < 5_000L) return
        p.edit().putLong("since", at).putInt("from", level(c)).apply()
    }

    fun unplugged(c: Context, at: Long = System.currentTimeMillis()) {
        val p = prefs(c); val since = p.getLong("since", 0L); if (since == 0L || at <= since) return
        val list = sessions(c) + Charge(since, at, p.getInt("from", -1), level(c))
        p.edit().putString("log", JSONArray(list.takeLast(400).map { JSONArray().put(it.start).put(it.end).put(it.from).put(it.to) }).toString()).remove("since").apply()
    }

    fun sessions(c: Context): List<Charge> = runCatching {
        val a = JSONArray(prefs(c).getString("log", "[]")); (0 until a.length()).map { i -> a.getJSONArray(i).let { Charge(it.getLong(0), it.getLong(1), it.getInt(2), it.getInt(3)) } }
    }.getOrDefault(emptyList())

    /** The session going on right now, if the phone is on the charger. */
    fun current(c: Context, now: Long = System.currentTimeMillis()): Charge? = prefs(c).getLong("since", 0L).takeIf { it > 0 }?.let { Charge(it, now, prefs(c).getInt("from", -1), level(c)) }

    /**
     * Clears a stale open session if sticky `ACTION_BATTERY_CHANGED` explicitly confirms the phone is unplugged
     * (meaning disconnect happened while the process was killed). Never fabricates an unknown unplug time.
     */
    fun reconcileWithSticky(c: Context) {
        val p = prefs(c)
        if (p.getLong("since", 0L) <= 0L) return
        val sticky = runCatching { c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() ?: return
        val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        if (plugged == 0) {
            p.edit().remove("since").remove("from").apply()
        }
    }

    /** Returns finished sessions plus any active charging session as pure [ChargeSession]s for Tune. */
    fun tuneSessions(c: Context, now: Long = System.currentTimeMillis()): List<ChargeSession> {
        val finished = sessions(c).map { s ->
            ChargeSession(
                startMs = s.start,
                endMs = s.end,
                fromPercent = s.from.takeIf { it in 0..100 },
                toPercent = s.to.takeIf { it in 0..100 },
                ongoing = false,
            )
        }
        val active = current(c, now)?.let { s ->
            ChargeSession(
                startMs = s.start,
                endMs = s.end,
                fromPercent = s.from.takeIf { it in 0..100 },
                toPercent = s.to.takeIf { it in 0..100 },
                ongoing = true,
            )
        }
        return if (active != null) finished + active else finished
    }
}

/**
 * Dynamically registered receiver for `ACTION_POWER_CONNECTED` and `ACTION_POWER_DISCONNECTED`.
 *
 * Audit note: Android 8+ restricts manifest-declared implicit broadcasts including power connect/disconnect,
 * so a manifest receiver will not wake a dead process on Android 10–15. Registering dynamically while Ultimate's
 * process is already alive (launcher, Tune/MainActivity, Rules FGS, notification listener, etc.) reliably records
 * every observed charging transition immediately without adding a new foreground service or wakelock.
 */
class ChargeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> {
                ChargeLog.plugged(context)
                runCatching {
                    BatterySampler.sampleOpportunistic(
                        context = context,
                        source = SampleSource.ChargeCallback,
                        transitionCharging = true,
                    )
                }
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                ChargeLog.unplugged(context)
                runCatching {
                    BatterySampler.sampleOpportunistic(
                        context = context,
                        source = SampleSource.ChargeCallback,
                        transitionCharging = false,
                    )
                }
            }
        }
    }

    companion object {
        private val lock = Any()
        private val registered = WeakHashMap<Context, ChargeReceiver>()

        /**
         * Idempotently registers a dynamic [ChargeReceiver] on the application context while the process is alive.
         * Returns true if newly registered, false if already registered for this application context.
         */
        fun register(context: Context): Boolean = synchronized(lock) {
            val appCtx = context.applicationContext ?: context
            if (registered.containsKey(appCtx)) return false
            val receiver = ChargeReceiver()
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            return runCatching {
                ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                registered[appCtx] = receiver
                true
            }.getOrDefault(false)
        }

        fun unregister(context: Context) {
            synchronized(lock) {
                val appCtx = context.applicationContext ?: context
                val receiver = registered.remove(appCtx) ?: return
                runCatching { appCtx.unregisterReceiver(receiver) }
            }
        }

        fun isRegistered(context: Context): Boolean = synchronized(lock) {
            val appCtx = context.applicationContext ?: context
            registered.containsKey(appCtx)
        }
    }
}

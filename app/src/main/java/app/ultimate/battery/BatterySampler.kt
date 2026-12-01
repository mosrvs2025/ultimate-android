package app.ultimate.battery

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import app.ultimate.timeline.ChargeLog
import app.ultimate.tune.BatterySample
import java.util.concurrent.Executors

/**
 * Takes one opportunistic battery reading and offers it to the shared [BatteryRepository]. It never wakes the phone, holds a
 * wakelock, sets an alarm or schedules work: callers are things that already run (the home screen resuming, Tune or Timeline
 * opening, the charger receiver while Ultimate's process is alive, the Rules service if it is already watching the battery).
 *
 * Every accepted reading also reconciles [ChargeLog], so charging sessions missed while Ultimate was not running are still
 * recorded (marked as approximate, with times bounded by readings).
 */
object BatterySampler {
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "battery-sampler").apply { isDaemon = true } }

    /** Reads the sticky ACTION_BATTERY_CHANGED; null when Android reports no level (never turned into 0). */
    fun read(context: Context, nowMs: Long = System.currentTimeMillis(), source: String = "", elapsedMs: Long = SystemClock.elapsedRealtime()): BatterySample? {
        val intent = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() ?: return null
        return withDevice(context, fromBroadcast(intent, nowMs, bootCount(context), source, elapsedMs))
    }

    /** Turns a battery broadcast into a sample; null when level or scale is missing or out of range. */
    fun fromBroadcast(intent: Intent, nowMs: Long, boot: Int?, source: String, elapsedMs: Long? = null): BatterySample? {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        val charging = plugged > 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return BatterySample(
            nowMs, (level * 100 / scale).coerceIn(0, 100), charging, boot, source,
            elapsedMs = elapsedMs, plugged = plugged.takeIf { it >= 0 }, tempDeciC = temp.takeIf { it != Int.MIN_VALUE },
        )
    }

    /** Adds what only the phone's services report (charge counter, screen on, Battery Saver); anything unreadable stays null. */
    private fun withDevice(context: Context, s: BatterySample?): BatterySample? {
        s ?: return null
        val bm = context.getSystemService(BatteryManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        return s.copy(
            // Unsupported hardware reports Long.MIN_VALUE (or 0); that is "unavailable", never a 0 µAh reading.
            chargeCounterUah = runCatching { bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) }.getOrNull()?.takeIf { it > 0 },
            interactive = runCatching { pm?.isInteractive }.getOrNull(),
            powerSave = runCatching { pm?.isPowerSaveMode }.getOrNull(),
        )
    }

    /** Android's public boot counter (Settings.Global.BOOT_COUNT, API 24+); null if this phone does not report it. */
    fun bootCount(context: Context): Int? = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrNull()?.takeIf { it >= 0 }

    /** Reads and records now, on the calling thread. Returns what the log decided, or null with no reading. */
    fun sampleNow(context: Context, source: String, nowMs: Long = System.currentTimeMillis()): BatteryLog.Decision? {
        val s = read(context, nowMs, source) ?: return null
        return record(context, s)
    }

    /** Records a sample built elsewhere (e.g. from a broadcast the Rules service already received). */
    fun record(context: Context, sample: BatterySample): BatteryLog.Decision {
        val decision = BatteryRepository.get(context).record(sample)
        if (decision == BatteryLog.Decision.Accepted) runCatching { ChargeLog.reconcile(context, sample.charging, sample.levelPct, sample.atMs) }
        return decision
    }

    /** [sampleNow] off the main thread; safe to call from onResume. */
    fun sampleAsync(context: Context, source: String) {
        val app = context.applicationContext
        runCatching { io.execute { runCatching { sampleNow(app, source) } } }
    }

    /** [record] off the main thread, for a broadcast received on the main thread. */
    fun recordAsync(context: Context, intent: Intent, source: String) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        runCatching { io.execute { runCatching { withDevice(app, fromBroadcast(intent, now, bootCount(app), source, elapsed))?.let { record(app, it) } } } }
    }
}

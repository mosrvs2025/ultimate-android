package app.ultimate.drive

import android.content.*
import android.os.*
import java.io.File

internal object ReviewLog {
    private var log: DriveJournal? = null
    private var origin = 0L
    private var first: Int? = null
    private var sampler: Runnable? = null
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private fun time() = SystemClock.elapsedRealtime() - origin
    fun file(c: Context, id: Long) = File(c.noBackupFilesDir, "drive-review/$id")

    @Synchronized fun start(c: Context) {
        val app = c.applicationContext
        origin = SystemClock.elapsedRealtime()
        log = DriveJournal()
        first = null
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName,0).versionName }.getOrNull()
        event("Ultimate ${version ?: "unknown"} · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        sampler = object : Runnable {
            override fun run() {
                sample(app)
                handler.postDelayed(this,30000)
            }
        }.also { it.run() }
    }

    private fun sample(c: Context): Int? {
        val b = runCatching { c.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val scale = b?.getIntExtra("scale",-1) ?: -1
        val pct = b?.getIntExtra("level",-1)?.takeIf { it >= 0 && scale > 0 }?.let { it * 100 / scale }
        if (first == null) first = pct
        val temp = b?.getIntExtra("temperature",Int.MIN_VALUE)?.takeUnless { it == Int.MIN_VALUE }?.div(10f)
        val heat = if (Build.VERSION.SDK_INT >= 29) runCatching { c.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull() else null
        event("battery % ${pct ?: "unknown"} · battery °C ${temp ?: "unknown"} · thermal status ${heat ?: "unknown"} · plug code ${b?.getIntExtra("plugged",-1)}")
        return pct
    }

    @Synchronized fun event(text: String) { log?.record(time(),text) }
    @Synchronized fun check(duration: Long, lead: Boolean) { log?.check(time(),duration,lead) }
    @Synchronized fun finish(c: Context, id: Long, keep: Boolean) {
        sampler?.let { handler.removeCallbacks(it) }
        sampler = null
        val last = sample(c)
        event("Device battery drop in percentage points ${last?.let { n -> first?.minus(n) } ?: "unknown"} including charging")
        val data = log
        log = null
        if (keep && data != null) runCatching {
            val dest = file(c,id)
            dest.parentFile?.mkdirs()
            dest.writeText(data.render())
        }.onFailure { file(c,id).delete() }
    }
}

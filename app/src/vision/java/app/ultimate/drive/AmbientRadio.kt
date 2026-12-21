package app.ultimate.drive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.location.Location
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class Cell(val lat: Int, val lon: Int) {
    override fun toString() = "%.3f, %.3f".format(java.util.Locale.US,lat/1000.0,lon/1000.0)
}

internal data class Signal(
    val label: String, val kind: String, val first: Long, val last: Long,
    val peak: Int, val samples: Int, val cells: List<Cell>
)

internal class Atlas {
    val entries = linkedMapOf<String,Signal>()
    fun read(rows: JSONArray) {
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val label = row.getString("id")
            val at = row.getLong("at")
            val power = row.getInt("dbm")
            val old = entries[label]
            val cells = old?.cells.orEmpty()
            val cell = if (row.has("latE3")) Cell(row.getInt("latE3"),row.getInt("lonE3")) else null
            entries[label] = Signal(label,row.getString("kind"),old?.first ?: at,at,
                maxOf(old?.peak ?: power,power),(old?.samples ?: 0)+1,
                if (cell == null || cell in cells) cells else (cells + cell).takeLast(64))
        }
    }
}

internal object RadioView {
    val rows = mutableStateOf<List<Signal>>(emptyList())
    val status = mutableStateOf("")
    fun clear() { rows.value = emptyList(); status.value = "" }
}

/** Receive advertisements and Android's cached Wi-Fi results only. No connections or probes. */
@SuppressLint("MissingPermission")
internal class AmbientRadio(private val ctx: Context, private val start: Long) {
    private val atlas = Atlas()
    private val ids = mutableMapOf<String,String>()
    private val last = mutableMapOf<String,Long>()
    private val fixes = ArrayDeque<Location>()
    private var pending = JSONArray()
    private var scanner: BluetoothLeScanner? = null
    private var ble = "BLE unavailable"
    private var wifi = "Waiting for Wi-Fi"
    private var nextWifi = 0L
    private var closed = false
    private var limited = false
    private val callback = object : ScanCallback() {
        override fun onScanFailed(errorCode: Int) { ble = "BLE paused ($errorCode)" }
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (closed) return
            runCatching {
                record("BLE",result.device.address,result.timestampNanos/1000000,result.rssi,"Bluetooth LE")
            }.onFailure { ble = "BLE unavailable" }
        }
    }
    fun begin() {
        RadioView.clear()
        runCatching {
            scanner = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
            scanner?.let {
                it.startScan(callback)
                ble = "BLE scanning"
            }
        }
        RadioView.status.value = ble
    }
    fun fix(location: Location) {
        if (location.hasAccuracy() && location.accuracy in 0f..40f && location.elapsedRealtimeNanos/1000000 >= start) {
            fixes.addLast(Location(location))
            if (fixes.size > 45) fixes.removeFirst()
        }
    }
    private fun record(prefix: String, address: String?, t: Long, power: Int, kind: String) {
        if (address.isNullOrBlank() || address == "02:00:00:00:00:00" || power !in -127..-1 ||
            t < start || SystemClock.elapsedRealtime()-t !in 0L..30000L) return
        val key = prefix + address
        if (key !in ids && ids.size >= 4096) { limited = true; return }
        val id = ids.getOrPut(key) { "$prefix ${ids.size+1}" }
        if (t - (last[id] ?: -60000L) < 30000L) return
        last[id] = t
        val row = JSONObject().put("id",id).put("kind",kind).put("dbm",power)
            .put("at",System.currentTimeMillis() - (SystemClock.elapsedRealtime()-t))
        val fix = fixes.minByOrNull { kotlin.math.abs(it.elapsedRealtimeNanos/1000000-t) }
        if (fix != null && kotlin.math.abs(fix.elapsedRealtimeNanos/1000000-t) <= 3000) {
            row.put("latE3",(fix.latitude*1000).roundToInt()).put("lonE3",(fix.longitude*1000).roundToInt())
        }
        pending.put(row)
    }
    fun flush(row: JSONObject, now: Long) {
        if (now >= nextWifi) {
            nextWifi = now + 15000
            wifi = runCatching {
                val manager = ctx.getSystemService(WifiManager::class.java) ?: error("Wi-Fi")
                val results = manager.scanResults.filter { it.timestamp/1000 >= start && now-it.timestamp/1000 in 0L..30000L }
                results.forEach {
                    val band = when (it.frequency) {
                        in 2400..2500 -> "2.4 GHz"
                        in 4900..5924 -> "5 GHz"
                        in 5925..7125 -> "6 GHz"
                        else -> "Wi-Fi"
                    }
                    record("Wi-Fi",it.BSSID,it.timestamp/1000,it.level,band)
                }
                if (results.isEmpty()) "No recent Wi-Fi" else "Wi-Fi updated"
            }.getOrDefault("Wi-Fi unavailable")
        }
        val screen = ctx.getSystemService(PowerManager::class.java)?.isInteractive == true
        RadioView.status.value = (if (screen) ble else "BLE may pause") + " · " + wifi +
            if (limited) " · 4096 label limit" else ""
        if (pending.length() == 0) return
        row.put("signals",pending)
        atlas.read(pending)
        RadioView.rows.value = atlas.entries.values.toList()
        pending = JSONArray()
    }
    fun close() {
        closed = true
        runCatching { scanner?.stopScan(callback) }
        ids.clear()
        RadioView.status.value = "Session complete"
    }
}

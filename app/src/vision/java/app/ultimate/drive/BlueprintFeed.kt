package app.ultimate.drive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.hardware.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.*
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class Take(val header: JSONObject, val rows: List<String>)

/** One main-looper owner. No device addresses, advertisement contents or names. */
@SuppressLint("MissingPermission")
internal class BlueprintFeed(private val ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val history = History<String>(24000, 75_000_000_000L)
    private val types = listOf(Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_MAGNETIC_FIELD,Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_LIGHT,Sensor.TYPE_PRESSURE,Sensor.TYPE_PROXIMITY,Sensor.TYPE_GRAVITY,
        Sensor.TYPE_LINEAR_ACCELERATION,Sensor.TYPE_ROTATION_VECTOR,Sensor.TYPE_RELATIVE_HUMIDITY,
        Sensor.TYPE_AMBIENT_TEMPERATURE,Sensor.TYPE_GAME_ROTATION_VECTOR,36 /* hinge angle */)
    private val registered = mutableListOf<String>()
    private val last = mutableMapOf<String,Long>()
    private val trace = java.util.ArrayDeque<Float>()
    private var open = false
    private var scan: BluetoothLeScanner? = null
    private var lastRadio = 0L
    private var skipped = 0
    var radio by mutableStateOf("Off")
        private set
    var gps by mutableStateOf("Off")
        private set
    var fixTime: Long? = null
    var samples = 0L
    var wifi by mutableStateOf("Off")
        private set
    fun wifiSnapshot() {
        wifi = runCatching {
            val manager = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            val cached = manager.scanResults
            val now = SystemClock.elapsedRealtimeNanos()
            val fresh = cached.filter { it.timestamp > 0 && now-it.timestamp*1000L in 0L..30_000_000_000L }
            // Store channel conditions only. No SSIDs, BSSIDs or other device identifiers.
            wifiSeen = fresh.map { it.frequency to it.level }
            fresh.sortedByDescending { it.level }.take(32).forEach {
                add("wifi_cache", it.timestamp*1000L,JSONObject().put("mhz",it.frequency).put("rssiDbm",it.level))
            }
            if (fresh.isEmpty()) "No recent results" else "${minOf(32,fresh.size)} readings"
        }.getOrDefault("Unavailable")
    }
    var strength: Int? = null
    var lux: Float? = null
    var pressure: Float? = null
    // What the "Around you" panel reads. Held in memory only, for the screen; nothing here is written to a capture beyond the usual rows.
    var gravity: FloatArray? = null; private set
    var fieldUt: Float? = null; private set
    var azimuth: Float? = null; private set
    var humidity: Float? = null; private set
    var temperature: Float? = null; private set
    var near: Boolean? = null; private set
    var accuracyM: Float? = null; private set
    var speedMps: Float? = null; private set
    var wifiSeen: List<Pair<Int, Int>> = emptyList(); private set
    private val pressures = java.util.ArrayDeque<Pair<Long, Float>>()
    /** How much the air pressure moved over about the last minute (positive = rising), once there's half a minute to go on. */
    fun pressureChange(now: Long = SystemClock.elapsedRealtimeNanos()): Float? {
        val first = pressures.firstOrNull() ?: return null
        val lastP = pressures.lastOrNull() ?: return null
        if (now - first.first < 30_000_000_000L) return null
        return lastP.second - first.second
    }
    // Bluetooth devices heard recently: a throwaway number per device so they can be counted, kept a few seconds, never saved.
    private val heard = HashMap<Int, Pair<Int, Long>>()
    fun devices(now: Long = SystemClock.elapsedRealtimeNanos()): Pair<Int, Int?> {
        heard.entries.removeAll { now - it.value.second > 12_000_000_000L }
        return heard.size to heard.values.maxOfOrNull { it.first }
    }
    val channels get() = last.size
    fun graph() = trace.toList()
    fun start() {
        registered.clear()
        open = true
        types.forEach { type ->
            sm.getDefaultSensor(type)?.let { sensor ->
                if (runCatching { sm.registerListener(this,sensor,40_000) }.getOrDefault(false))
                    registered.add(sensor.stringType)
            }
        }
    }
    var streamStart = Long.MIN_VALUE
    var stream: ((String) -> Unit)? = null
    fun amplitude(value: Int) = add("audio_peak", SystemClock.elapsedRealtimeNanos(), JSONObject().put("peak",value))
    var experiment: BlindRun? = null
    private fun add(type: String, ns: Long, data: JSONObject) {
        if (!open) return
        val now = SystemClock.elapsedRealtimeNanos()
        experiment?.accept(type,ns,data)
        last[type] = ns
        samples++
        val line = data.put("source",type).put("eventNs",ns).put("arrivalNs",now).toString()
        history.add(now,line)
        if (ns>=streamStart) stream?.invoke(line)
    }
    private val shared = mutableMapOf<String,Pair<Long,Float>>()
    fun spectrumWifi(value: Int?) {
        if (!open || value==null || value !in -126..-1) {
            shared.remove("WiFi")
            return
        }
        val ns = SystemClock.elapsedRealtimeNanos()
        shared["WiFi"] = ns/1000000 to value.toFloat()
        add("mesh.phone.0.WiFi",ns,JSONObject().put("values",JSONArray().put(value))
            .put("unit","dBm").put("timing","phone_query"))
    }
    fun scene(now: Long) = SceneFrame(now, shared.mapNotNull { (key,pair) ->
        val age = now-pair.first
        if (age in 0..2000L) SceneValue(key,pair.second,age) else null
    })
    fun linked(slot: Int, watch: Boolean, frame: SceneFrame, trip: Long) {
        if (!open) return
        frame.values.forEach { reading ->
            val source = "mesh.${if(watch) "watch" else "phone"}.$slot.${reading.key}"
            val stamp = (frame.atMs-reading.ageMs)*1000000L
            if (stamp <= (last[source] ?: 0L)) return@forEach
            add(source,stamp,JSONObject().put("values",JSONArray().put(reading.value.toDouble()))
                .put("unit",SceneFrame.units[reading.key]).put("roundTripMs",trip)
                .put("ageAtSourceMs",reading.ageMs).put("timing","estimated_midpoint"))
        }
    }
    override fun onSensorChanged(e: SensorEvent) {
        if (!open || e.values.any { !it.isFinite() }) return
        val key = when(e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> "Motion"
            Sensor.TYPE_GYROSCOPE -> "Rotation"
            Sensor.TYPE_MAGNETIC_FIELD -> "Field"
            Sensor.TYPE_LIGHT -> "Light"
            Sensor.TYPE_PRESSURE -> "Pressure"
            else -> null
        }
        if (key != null) shared[key] = e.timestamp / 1000000L to
            (if (e.values.size >= 3) kotlin.math.sqrt(e.values.take(3).sumOf { it.toDouble()*it }).toFloat() else e.values[0])
        when(e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                if (trace.size >= 128) trace.removeFirst()
                trace.addLast(kotlin.math.sqrt(e.values.take(3).sumOf { it.toDouble()*it }).toFloat())
            }
            Sensor.TYPE_LIGHT -> lux = e.values[0]
            Sensor.TYPE_PRESSURE -> {
                pressure = e.values[0]
                val now = SystemClock.elapsedRealtimeNanos()
                if ((pressures.lastOrNull()?.first ?: 0L) < now - 1_000_000_000L) pressures.addLast(now to e.values[0])
                while (pressures.size > 2 && now - pressures.first().first > 75_000_000_000L) pressures.removeFirst()
            }
            Sensor.TYPE_GRAVITY -> gravity = e.values.copyOf(3)
            Sensor.TYPE_MAGNETIC_FIELD -> fieldUt = kotlin.math.sqrt(e.values.take(3).sumOf { it.toDouble() * it }).toFloat()
            Sensor.TYPE_ROTATION_VECTOR -> {
                val r = FloatArray(9); val o = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(r, e.values)
                SensorManager.getOrientation(r, o)
                azimuth = ((Math.toDegrees(o[0].toDouble()) + 360) % 360).toFloat()
            }
            Sensor.TYPE_RELATIVE_HUMIDITY -> humidity = e.values[0]
            Sensor.TYPE_AMBIENT_TEMPERATURE -> temperature = e.values[0]
            Sensor.TYPE_PROXIMITY -> near = e.values[0] < e.sensor.maximumRange.coerceAtMost(5f)
        }
        add(e.sensor.stringType,e.timestamp,JSONObject().put("accuracy",e.accuracy).put("values",JSONArray(e.values)))
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    fun fix(l: Location) {
        if (!open || !BlueprintClock.fresh(l.elapsedRealtimeNanos,SystemClock.elapsedRealtimeNanos())) return
        fixTime = l.elapsedRealtimeNanos
        gps = "Live"
        val row = JSONObject().put("latitude",l.latitude).put("longitude",l.longitude).put("provider",l.provider)
        accuracyM = if (l.hasAccuracy()) l.accuracy else null
        speedMps = if (l.hasSpeed()) l.speed else null
        if (l.hasAccuracy()) row.put("accuracyM",l.accuracy)
        if (l.hasSpeed()) row.put("speedMps",l.speed.toDouble())
        if (l.hasBearing()) row.put("bearingDeg",l.bearing.toDouble())
        if (l.hasAltitude()) row.put("altitudeM",l.altitude)
        add("location",l.elapsedRealtimeNanos,row)
    }
    private val listener = LocationListener { fix(it) }
    fun locate() {
        gps = runCatching {
            check(lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,listener,Looper.getMainLooper())
            "Searching"
        }.getOrDefault("Unavailable")
    }
    private val callback = object : ScanCallback() {
        override fun onScanFailed(code: Int) { if (open) radio = "Failed ($code)" }
        override fun onScanResult(type: Int, result: ScanResult) {
            if (!open) return
            val now = SystemClock.elapsedRealtimeNanos()
            runCatching { heard[result.device.address.hashCode()] = result.rssi to now }
            if (now-lastRadio < 100_000_000L) { skipped++; return }
            strength = result.rssi
            lastRadio = now
            add("ble",result.timestampNanos,JSONObject().put("rssiDbm",result.rssi))
        }
    }
    fun bluetooth() {
        radio = runCatching {
            val manager = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            val scanner = checkNotNull(manager.adapter?.bluetoothLeScanner)
            scanner.startScan(callback)
            scan = scanner
            "Scanning"
        }.getOrDefault("Unavailable")
    }
    fun frame(ns: Long, s: FrameStats) {
        add("preview",ns,JSONObject().put("meanLuma",s.mean).put("nearBlackPct",s.darkPct)
            .put("nearWhitePct",s.whitePct).put("horizontalDetail",s.detail))
    }
    fun mark(label: String, ns: Long = SystemClock.elapsedRealtimeNanos()) =
        add("marker",ns,JSONObject().put("label",label))
    fun snapshot(mark: Long, beforeSec: Int, mode: String, reason: String, clip: String? = null, includeRows: Boolean = true): Take {
        val end = SystemClock.elapsedRealtimeNanos()
        val rows = if (!includeRows) emptyList() else history.read(end,mark-beforeSec*1_000_000_000L)
        val battery = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val h = JSONObject().put("schema","ultimate.blueprint/1").put("mode",mode).put("reason",reason)
            .put("clipHint",clip).put("savedUtcMs",System.currentTimeMillis()).put("endNs",end)
            .put("triggerNs",mark).put("requestedLeadSec",beforeSec).put("rows",rows.size)
            .put("registered",JSONArray(registered)).put("gps",if (fixTime == null) gps else BlueprintClock.state(fixTime,end)).put("ble",radio)
            .put("wifiCache",wifi).put("fixNs",fixTime)
            .put("overflowSinceOpen",history.overflow).put("bleThrottledSinceOpen",skipped)
            .put("batteryPercent",battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
            .put("thermalStatus",(ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus)
            .put("clock","Elapsed realtime ns. Trigger is app request time. Media callback markers are not exposure timestamps.")
        return Take(h,rows)
    }
    fun close() {
        shared.clear()
        heard.clear()
        open = false
        sm.unregisterListener(this)
        runCatching { lm.removeUpdates(listener) }
        runCatching { scan?.stopScan(callback) }
        scan = null
    }
    companion object {
        fun enabled(c: Context) = c.getSharedPreferences("blueprint",0).getBoolean("drive",false)
        fun enable(c: Context,b: Boolean) = c.getSharedPreferences("blueprint",0).edit().putBoolean("drive",b).apply()
    }
}

internal object BlueprintFiles {
    fun root(ctx: Context) = File(ctx.noBackupFilesDir,"blueprints").apply { mkdirs() }
    fun all(ctx: Context) = root(ctx).listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") && File(it,"manifest.json").isFile }.sortedByDescending { it.name }
    fun save(ctx: Context, take: Take, media: File?, journal: File? = null): File {
        val base = root(ctx)
        val id = "${System.currentTimeMillis()}-${UUID.randomUUID()}"
        val tmp = File(base,".$id")
        check(tmp.mkdir())
        try {
            check(base.usableSpace > 64L*1024*1024)
            val data = File(tmp,"timeline.jsonl")
            if (journal != null) check(journal.renameTo(data)) else data.bufferedWriter().use { w -> take.rows.forEach { w.appendLine(it) } }
            if (media != null) {
                check(media.length() > 0)
                val name = "capture."+media.extension
                check(media.renameTo(File(tmp,name)))
                take.header.put("media",name)
            }
            val hashes = JSONObject()
            tmp.listFiles().orEmpty().forEach { f ->
                val md = MessageDigest.getInstance("SHA-256")
                f.inputStream().buffered().use { stream ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        md.update(buf,0,n)
                    }
                }
                hashes.put(f.name,md.digest().joinToString("") { "%02x".format(it) })
            }
            File(tmp,"manifest.json").writeText(take.header.put("sha256",hashes).toString(2))
            val dest = File(base,id)
            check(tmp.renameTo(dest))
            return dest
        } finally { if (tmp.exists()) tmp.deleteRecursively() }
    }
    fun export(folder: File, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            val files = checkNotNull(folder.listFiles())
            check(files.any { it.name == "manifest.json" })
            files.forEach { f ->
                zip.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

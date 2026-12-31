package app.ultimate.stir

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import app.ultimate.R
import app.ultimate.mesh.MeshManager
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Bluetooth's "for testing" company number, then "SM", a random name for this watch, and which phone it is. Nothing about you or the phone. */
internal object StirMark { const val COMPANY = 0xFFFF; private val head = byteArrayOf(0x53, 0x4D)
    fun of(run: ByteArray, who: Int) = head + run + who.toByte(); fun filter(run: ByteArray) = head + run
    val quick: ScanSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    fun only(run: ByteArray) = filter(run).let { m -> listOf(ScanFilter.Builder().setManufacturerData(COMPANY, m, ByteArray(m.size) { -1 }).build()) }
    fun ears(run: ByteArray, bad: () -> Unit = {}, hear: (Int, Int, Long) -> Unit) = object : ScanCallback() { override fun onScanResult(type: Int, r: ScanResult) { val d = r.scanRecord?.getManufacturerSpecificData(COMPANY) ?: return; if (d.size >= 7) hear(d[6].toInt(), r.rssi, r.timestampNanos / 1_000_000) }
        override fun onScanFailed(code: Int) = bad() }
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun run(s: String?): ByteArray? = s?.takeIf { Regex("[0-9a-f]{8}").matches(it) }?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray() }

/**
 * The other side: sends a short Bluetooth signal many times a second for a few minutes, because another of your phones asked. It says so in a notification with
 * Stop, and ends by itself when that phone stops asking.
 */
@SuppressLint("MissingPermission") // checked by [start]
object StirBeacon { private const val NOTE = 52_811; const val LASTS = 90_000L; private const val STOP = "app.ultimate.stir.STOP"
    private val sets = ArrayList<AdvertisingSetCallback>(); private var run: String? = null; private val main = Handler(Looper.getMainLooper()); private var app: Context? = null; private val end = Runnable { stop() }; @Volatile private var refused = 0L
    private var ears: ScanCallback? = null; private var stir = Stir(); private var me = 0
    /** What this phone feels between itself and the other helpers, by their numbers. */
    @Synchronized fun levels(): String = stir.levels().entries.joinToString(",") { "${it.key.removePrefix("ble")}:${"%.2f".format(java.util.Locale.US, it.value)}" }
    @Synchronized fun again() = stir.reset()
    class Stop : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { refused = SystemClock.elapsedRealtime(); StirBeacon.stop() } }

    /** Throws with the reason when it can't. Asking again keeps it going. */
    @Synchronized fun start(c: Context, who: String, run: ByteArray, number: Int): Int { val app = c.applicationContext; this.app = app; val name = StirMark.hex(run)
        check(refused == 0L || SystemClock.elapsedRealtime() - refused > 600_000) { "it was stopped on that phone" }
        main.removeCallbacks(end); main.postDelayed(end, LASTS); if (this.run == name && sets.isNotEmpty()) return sets.size; stop(false)
        check(Build.VERSION.SDK_INT < 31 || app.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED) { "that phone needs Nearby devices allowed for Ultimate+" }
        val a = app.getSystemService(BluetoothManager::class.java)?.adapter; check(a != null && a.isEnabled) { "Bluetooth is off there" }; val ad = checkNotNull(a.bluetoothLeAdvertiser) { "that phone can't send a Bluetooth signal" }
        val how = AdvertisingSetParameters.Builder().setLegacyMode(true).setScannable(false).setConnectable(false).setInterval(AdvertisingSetParameters.INTERVAL_LOW).setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build()
        val data = AdvertiseData.Builder().setIncludeDeviceName(false).addManufacturerData(StirMark.COMPANY, StirMark.of(run, number)).build()
        // Four at once: more readings a second. A phone that has room for fewer sends fewer.
        repeat(4) { val cb = object : AdvertisingSetCallback() { override fun onAdvertisingSetStarted(s: AdvertisingSet?, power: Int, status: Int) { if (status != ADVERTISE_SUCCESS) synchronized(StirBeacon) { sets.remove(this) } } }; if (runCatching { ad.startAdvertisingSet(how, data, null, null, null, cb) }.isSuccess) sets += cb }
        check(sets.isNotEmpty()) { "that phone couldn't start its Bluetooth signal" }; this.run = name; me = number; stir = Stir()
        val hears = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && (Build.VERSION.SDK_INT < 31 || app.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED)
        if (hears) a.bluetoothLeScanner?.let { s -> val cb = StirMark.ears(run) { n, dbm, t -> if (n != me) stir.add("ble$n", dbm, t) }; if (runCatching { s.startScan(StirMark.only(run), StirMark.quick, cb) }.isSuccess) ears = cb }
        note(app, who); return sets.size }

    @Synchronized fun stop(tell: Boolean = true) { main.removeCallbacks(end); val a = app ?: return; val ad = a.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser; sets.forEach { runCatching { ad?.stopAdvertisingSet(it) } }; sets.clear(); run = null; ears?.let { cb -> runCatching { a.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb) } }; ears = null; if (tell) runCatching { a.getSystemService(NotificationManager::class.java).cancel(NOTE) } }
    private fun note(c: Context, who: String) = runCatching { val nm = c.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("stir", "Motion sensing", NotificationManager.IMPORTANCE_LOW))
        nm.notify(NOTE, NotificationCompat.Builder(c, "stir").setSmallIcon(R.drawable.ic_stat).setContentTitle("Helping $who notice movement").setContentText("This phone sends a Bluetooth signal. Let it lie still.").setOngoing(true)
            .addAction(0, "Stop", PendingIntent.getBroadcast(c, 811, Intent(c, Stop::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build()) } }

/** The watching side. Runs only while its page is open. */
@SuppressLint("MissingPermission") // the page asks before [start]
class StirRadio(context: Context) { private val app = context.applicationContext; private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    data class State(val on: Boolean = false, /** Phones that help, by name. */ val with: List<String> = emptyList(), /** Why others don't. */ val without: Map<String, String> = emptyMap(), val phase: Stir.Phase = Stir.Phase.Learning, val learned: Float = 0f, val wifi: Boolean = false, val rate: Int = 0, val times: List<StirLog.Time> = emptyList(), val moved: Boolean = false, val problem: String? = null, /** Per line between two phones, by name, how much it wavers. [ME] is this phone. */ val lines: Map<String, Float> = emptyMap())
    val state = MutableStateFlow(State()); @Volatile var level = 0f; private set
    private var job: Job? = null; private var stir = Stir(); private val log = StirLog(); private val count = AtomicInteger(); private var scan: ScanCallback? = null; private var keen = Stir.Keen.Middle
    fun set(k: Stir.Keen) { keen = k; stir.keen = k }

    private val still = object : SensorEventListener { private val was = FloatArray(3); private var ready = false
        override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) { var d = 0f; for (i in 0..2) { d += abs(e.values[i] - was[i]); was[i] = e.values[i] }; if (!ready) { ready = true; return }
            // Picked up or pushed: every reading changes with it, so the room has to be learned again.
            if (d > 2.4f && state.value.on) { stir.reset(); state.update { it.copy(moved = true) } } } }

    fun start() { if (job != null) return; val b = app.getSystemService(BluetoothManager::class.java)?.adapter; val mesh = MeshManager.get(app); val run = ByteArray(4).also { SecureRandom().nextBytes(it) }; stir = Stir().also { it.keen = keen }; state.value = State(on = true, times = log.times)
        app.getSystemService(SensorManager::class.java).let { m -> m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { m.registerListener(still, it, SensorManager.SENSOR_DELAY_UI) } }
        job = scope.launch { var asked = 0L; var wifi = false; var wifiAt = 0L; var second = 0L; var looked = 0L; var numbers = emptyMap<Int, Pair<String, String>>(); var theirs = emptyMap<String, Float>()
            while (isActive) { val now = SystemClock.elapsedRealtime()
                if (asked == 0L || now - asked > StirBeacon.LASTS / 3) { asked = now; val s = mesh.state.value; val with = ArrayList<String>(); val without = LinkedHashMap<String, String>(); val by = HashMap<Int, Pair<String, String>>()
                    if (b == null || !b.isEnabled) without[""] = "Bluetooth is off on this phone." else s.peers.filter { it.id in s.alive }.take(4).forEachIndexed { i, p -> try { mesh.stir(p.id, mapOf("run" to StirMark.hex(run), "n" to "$i")); with += mesh.label(p); by[i] = p.id to mesh.label(p) } catch (e: Exception) { without[mesh.label(p)] = why(e.message.orEmpty()) } }
                    numbers = by; if (with.isNotEmpty() && scan == null) listen(run)
                    val alone = with.isEmpty(); if (alone != wifi) { wifi = alone; stir = Stir(alone).also { it.keen = keen } }; state.update { it.copy(with = with, without = without, wifi = wifi) } }
                if (wifi && now - wifiAt >= 3_000) { wifiAt = now; @Suppress("DEPRECATION") val i = app.getSystemService(WifiManager::class.java)?.connectionInfo; val dbm = i?.rssi?.takeIf { it in -110..-1 }; if (dbm == null) state.update { it.copy(problem = "This phone isn't on Wi-Fi, so there is nothing to feel.") } else { state.update { it.copy(problem = null) }; stir.add("wifi", dbm, now) } }
                // With three phones or more, the helpers also say what they feel between each other.
                if (numbers.size > 1 && now - looked > 900) { looked = now; val all = HashMap<String, Float>(); numbers.forEach { (_, p) -> runCatching { mesh.stir(p.first, mapOf("look" to "1"))["levels"].orEmpty().split(',').forEach { e -> val q = e.split(':'); val o = numbers[q[0].toIntOrNull()] ?: return@forEach; val v = q.getOrNull(1)?.toFloatOrNull() ?: return@forEach; val k = StirMap.key(p.second, o.second); all[k] = maxOf(all[k] ?: 0f, v) } } }; theirs = all }
                val lines = theirs + stir.levels().mapNotNull { (k, v) -> numbers[k.removePrefix("ble").toIntOrNull()]?.let { StirMap.key(ME, it.second) to v } }
                level = stir.level; val phase = stir.phase; if (phase == Stir.Phase.Moving) log.moving(System.currentTimeMillis())
                if (now - second >= 1_000) { val n = count.getAndSet(0); second = now; state.update { it.copy(rate = n) } }
                state.update { it.copy(lines = lines, phase = phase, learned = stir.learned, times = log.times, moved = it.moved && phase == Stir.Phase.Learning) }; delay(100) } } }

    private fun listen(run: ByteArray) { val s = app.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        val cb = StirMark.ears(run, { state.update { it.copy(problem = "Bluetooth couldn't start listening. Turn it off and on.") } }) { n, dbm, t -> count.incrementAndGet(); stir.add("ble$n", dbm, t) }; s.startScan(StirMark.only(run), StirMark.quick, cb); scan = cb }

    private fun why(m: String) = when { "unknown command" in m || "not lending" in m -> "needs the newest Ultimate+"; "isn't taking" in m -> "isn't taking anything from your devices"; m.startsWith("that phone ") -> m.removePrefix("that phone "); "Bluetooth is off" in m -> "has Bluetooth off"; "stopped" in m -> "was stopped there"; else -> "didn't answer" }

    fun again() { stir.reset(); val mesh = MeshManager.get(app); scope.launch { mesh.state.value.alive.forEach { runCatching { mesh.stir(it, mapOf("again" to "1")) } } }; state.update { it.copy(moved = false) } }
    fun stop() { job?.cancel(); job = null; scan?.let { cb -> runCatching { app.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb) } }; scan = null; app.getSystemService(SensorManager::class.java).unregisterListener(still); level = 0f
        if (state.value.with.isNotEmpty()) { val mesh = MeshManager.get(app); val ids = mesh.state.value.alive; scope.launch { ids.forEach { runCatching { mesh.stir(it, mapOf("stop" to "1")) } } } }; state.update { State(times = it.times) } }
    companion object { const val ME = "This phone" }
}

package app.ultimate.left

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import app.ultimate.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Where the things you turned on are remembered: one small private file, left out of backups, with only the latest place for each. */
class LeftStore private constructor(private val app: Context) {
    private val prefs = app.getSharedPreferences("left_things", Context.MODE_PRIVATE)
    private val file = File(app.noBackupFilesDir, "left-things.json")
    private val _things = MutableStateFlow(LeftThings.decode(runCatching { file.readText() }.getOrDefault("")))
    val things: StateFlow<List<Thing>> = _things
    /** Off until you turn it on. While it's off Android doesn't even wake the app for it. */
    val on get() = prefs.getBoolean("on", false)
    fun skipped(address: String) = address in prefs.getStringSet("skip", emptySet()).orEmpty()

    fun turn(on: Boolean) {
        prefs.edit().putBoolean("on", on).apply()
        app.packageManager.setComponentEnabledSetting(ComponentName(app, LeftReceiver::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        // What was connected before a gap may have let go unseen.
        if (!on) change { l -> l.map { it.copy(on = false, links = 0) } }
    }

    /** Stops following [address], and forgets where it was. */
    fun skip(address: String, skip: Boolean) {
        val s = prefs.getStringSet("skip", emptySet()).orEmpty()
        prefs.edit().putStringSet("skip", if (skip) s + address else s - address).apply()
        if (skip) change { l -> l.filter { it.address != address } }
    }

    fun forget() = change { emptyList() }

    fun change(f: (List<Thing>) -> List<Thing>) = synchronized(this) {
        val next = f(_things.value); _things.value = next
        runCatching { val tmp = File(file.path + ".new"); tmp.writeText(LeftThings.encode(next)); check(tmp.renameTo(file)) }
    }

    /** As things stand now: a connection from before the last restart, or with Bluetooth off, doesn't count. */
    fun now(): List<Thing> = LeftThings.settled(_things.value, bootAt(), runCatching { app.getSystemService(BluetoothManager::class.java).adapter?.isEnabled }.getOrNull() == true)

    companion object {
        fun bootAt() = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        /** The two full editions. The others don't have the permissions for it. */
        val here get() = BuildConfig.FLAVOR == "ultimate" || BuildConfig.FLAVOR == "ultimateplus"
        @SuppressLint("StaticFieldLeak") @Volatile private var one: LeftStore? = null
        fun get(c: Context) = one ?: synchronized(this) { one ?: LeftStore(c.applicationContext).also { one = it } }
    }
}

/** What this needs from Android, and the reading that uses it. */
object LeftAndroid {
    private fun has(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    /** Hearing about Bluetooth, and location. Asked for together, only when you turn it on. */
    val first = listOfNotNull(Manifest.permission.BLUETOOTH_CONNECT.takeIf { Build.VERSION.SDK_INT >= 31 }, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun bluetooth(c: Context) = Build.VERSION.SDK_INT < 31 || has(c, Manifest.permission.BLUETOOTH_CONNECT)
    fun location(c: Context) = has(c, Manifest.permission.ACCESS_FINE_LOCATION) || has(c, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun always(c: Context) = has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    /** A paired device as a [Thing]; null for anything not paired, or that has no name. */
    @SuppressLint("MissingPermission")
    fun thing(d: BluetoothDevice): Thing? = runCatching {
        if (d.bondState != BluetoothDevice.BOND_BONDED) return null
        val name = (if (Build.VERSION.SDK_INT >= 30) d.alias else null)?.takeIf { it.isNotBlank() } ?: d.name?.takeIf { it.isNotBlank() } ?: return null
        val c = d.bluetoothClass
        Thing(d.address, name, ThingKind.of(c?.majorDeviceClass ?: 0, c?.deviceClass ?: 0, name))
    }.getOrNull()

    @SuppressLint("MissingPermission")
    fun paired(c: Context): List<Thing> = if (!bluetooth(c)) emptyList() else runCatching { c.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().mapNotNull(::thing).sortedBy { it.name.lowercase() } }.getOrDefault(emptyList())

    fun spot(l: Location) = Spot(l.latitude, l.longitude, kotlin.math.ceil(l.accuracy.toDouble()).toInt().coerceAtLeast(1), System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000)

    /** The best place Android already has, without measuring again. */
    @SuppressLint("MissingPermission")
    fun known(c: Context): Spot? {
        if (!location(c)) return null
        val lm = c.getSystemService(LocationManager::class.java) ?: return null
        val all = lm.getProviders(true).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }.map(::spot)
        val now = System.currentTimeMillis()
        // The sharpest of the recent ones; failing that, the newest.
        return all.filter { LeftThings.fresh(it, now) }.minByOrNull { it.accuracy } ?: all.maxByOrNull { it.at }
    }

    /** Measures once, for at most [ms]. [done] is called exactly once, on the main thread. */
    @SuppressLint("MissingPermission")
    fun measure(c: Context, ms: Long, done: (Spot?) -> Unit) {
        val lm = c.getSystemService(LocationManager::class.java)
        val on = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        val from = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in on }
        if (from == null || !location(c)) { done(null); return }
        val main = android.os.Handler(android.os.Looper.getMainLooper()); val stop = CancellationSignal(); var over = false
        fun end(s: Spot?) { if (over) return; over = true; main.removeCallbacksAndMessages(null); done(s) }
        main.postDelayed({ stop.cancel(); end(null) }, ms)
        runCatching { LocationManagerCompat.getCurrentLocation(lm, from, stop, c.mainExecutor) { l -> end(l?.let(::spot)) } }.onFailure { end(null) }
    }
}

/**
 * Android tells it when a paired device connects or lets go. When one lets go it notes the time, then the place: one Android already has if it
 * is fresh, or one measurement of a few seconds. Nothing runs in between. It is switched off in the manifest until you turn this on.
 */
class LeftReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED && action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        val store = LeftStore.get(context)
        if (!store.on || !LeftAndroid.bluetooth(context)) return
        val d: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)) ?: return
        val t = LeftAndroid.thing(d) ?: return
        if (store.skipped(t.address)) return
        val now = System.currentTimeMillis()
        // Android 13 and later say which kind of link it was.
        val link = intent.getIntExtra("android.bluetooth.device.extra.TRANSPORT", 0).takeIf { it in 1..2 } ?: 0
        store.change { LeftThings.settled(it, LeftStore.bootAt(), true) }
        if (action == BluetoothDevice.ACTION_ACL_CONNECTED) { store.change { LeftThings.connected(it, t, now, link) }; return }
        LeftThings.unlinked(store.things.value, t.address, link)?.let { still -> store.change { still }; return }
        store.change { LeftThings.left(it, t, now) }
        val known = LeftAndroid.known(context)?.takeIf { LeftThings.fresh(it, now) }
        if (known != null && known.accuracy <= 50) { store.change { LeftThings.placed(it, t.address, now, known) }; return }
        // Android gives a receiver about ten seconds.
        val wait = goAsync()
        LeftAndroid.measure(context.applicationContext, 7_000) { s ->
            (s?.takeIf { it.accuracy <= 200 } ?: known)?.let { p -> store.change { LeftThings.placed(it, t.address, now, p) } }
            runCatching { wait.finish() }
        }
    }
}

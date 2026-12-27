package app.ultimate.identities

import android.annotation.SuppressLint
import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityNr
import android.telephony.TelephonyManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class RadioKind(val label: String, val many: String) { Wifi("Wi-Fi", "Wi-Fi networks"), Tower("Cell tower", "cell towers"), Bluetooth("Bluetooth", "Bluetooth devices") }

/** One thing the phone can hear. [key] is a salted code for its address, never the address itself. [named] is false for a device that keeps its name to itself. */
data class Heard(val kind: RadioKind, val key: String, val name: String, val dbm: Int, val detail: String = "", val named: Boolean = true, val yours: Boolean = false)

/** How strongly something is heard. It is not a distance: a wall can make a near thing faint. */
object Nearness {
    /** 1 for right here, 0 for barely heard. Each kind of radio has its own usual range. */
    fun of(kind: RadioKind, dbm: Int): Float {
        val (strong, weak) = when (kind) { RadioKind.Wifi -> -35 to -92; RadioKind.Bluetooth -> -45 to -100; RadioKind.Tower -> -70 to -120 }
        return ((dbm - weak).toFloat() / (strong - weak)).coerceIn(0f, 1f)
    }
    fun words(near: Float) = when { near > 0.75f -> "Very strong"; near > 0.5f -> "Strong"; near > 0.25f -> "Fair"; else -> "Faint" }

    /** Where a dot sits round the circle, in degrees. A phone can't tell which way a signal comes from, so this only keeps each one in its own spot from scan to scan. */
    fun spot(key: String): Float = ((key.hashCode() * -1640531527 ushr 8) % 3600) / 10f
}

/** One thing in a saved blueprint: how it was heard, and in how many of the scans, the last being number [last]. */
data class Mark(val kind: RadioKind, val key: String, val name: String, val dbm: Int, val seen: Int, val last: Int)

/** Where a place is, as well as the phone knew: [within] metres. */
data class Spot(val lat: Double, val lon: Double, val within: Int, val at: Long)

/** What a place sounds like to the phone's radios, gathered over [scans] scans. Kept only when asked for, only on this phone. */
data class Blueprint(val place: String, val label: String, val firstMs: Long, val lastMs: Long, val scans: Int, val marks: List<Mark>, val fresh: Boolean = true, val spot: Spot? = null) {
    /** Things that are part of the place, not passing by: heard in at least half the scans. */
    val regulars get() = marks.filter { it.seen * 2 >= scans }
}

/** How a scan compares with a blueprint. [match] is the share of the place's regulars that are here now, strong ones counting more; null with nothing to go on. */
data class Compared(val match: Float?, val new: Set<String>, val missing: List<Mark>)

object Blueprints {
    private const val MOST = 150
    /** Something not heard for this many scans in a row was only passing by. */
    private const val GONE_AFTER = 6

    fun merge(old: Blueprint?, place: String, label: String, heard: List<Heard>, now: Long, spot: Spot? = null): Blueprint {
        val n = (old?.scans ?: 0) + 1
        val before = old?.marks.orEmpty().associateBy { it.key }
        // A device that hides its name also changes its address every few minutes, so it can't belong to a place.
        val here = heard.filter { it.named }.distinctBy { it.key }.map { h ->
            val m = before[h.key]
            Mark(h.kind, h.key, h.name, if (m == null) h.dbm else (m.dbm * 0.7f + h.dbm * 0.3f).roundToInt(), (m?.seen ?: 0) + 1, n)
        }
        val keys = here.mapTo(HashSet()) { it.key }
        val away = before.values.filter { it.key !in keys && n - it.last < GONE_AFTER }
        return Blueprint(place, label, old?.firstMs ?: now, now, n, (here + away).sortedWith(compareByDescending<Mark> { it.seen }.thenByDescending { it.dbm }).take(MOST), old?.fresh ?: true, better(old?.spot, spot))
    }

    /** The sharper of two, unless it is so old that the place may have been drawn wrong. */
    fun better(old: Spot?, new: Spot?): Spot? = if (old == null || new != null && new.within <= old.within) new ?: old else old

    /** The blueprints of two entries that are one place. */
    fun join(a: Blueprint?, b: Blueprint?, place: String, label: String): Blueprint? {
        if (a == null || b == null) return (a ?: b)?.copy(place = place, label = label)
        val n = a.scans + b.scans; val here = b.marks.associateBy { it.key }; val also = a.marks.associateBy { it.key }
        val marks = (here.keys + also.keys).map { k -> val x = also[k]; val y = here[k]; if (x != null && y != null) y.copy(dbm = (x.dbm + y.dbm) / 2, seen = x.seen + y.seen, last = n) else (x ?: y!!).copy(last = n) }
        return Blueprint(place, label, minOf(a.firstMs, b.firstMs), maxOf(a.lastMs, b.lastMs), n, marks.sortedWith(compareByDescending<Mark> { it.seen }.thenByDescending { it.dbm }).take(MOST), b.fresh, better(b.spot, a.spot))
    }

    /** With the details kept for every place: soon after the first look, then as often as any other. */
    fun wanted(b: Blueprint?, now: Long) = b == null || now - b.lastMs >= if (b.scans < 3 || b.spot == null && b.scans < 8) 20 * 60_000L else REFRESH_MS

    fun compare(b: Blueprint, heard: List<Heard>): Compared {
        val here = heard.mapTo(HashSet()) { it.key }; val known = b.marks.mapTo(HashSet()) { it.key }
        // Bluetooth things come and go with people, so only what is fixed in place says where you are.
        val fixed = b.regulars.filter { it.kind != RadioKind.Bluetooth }
        fun weight(m: Mark) = 0.2f + Nearness.of(m.kind, m.dbm)
        val all = fixed.sumOf { weight(it).toDouble() }
        return Compared(
            if (all == 0.0) null else (fixed.filter { it.key in here }.sumOf { weight(it).toDouble() } / all).toFloat(),
            heard.filter { it.named && it.key !in known }.mapTo(HashSet()) { it.key }, b.regulars.filter { it.key !in here },
        )
    }

    /** Whether a scan made on its own really came from this place. With a radio or permission off nothing matches, so nothing changes. */
    fun sameSpot(b: Blueprint, heard: List<Heard>) = (compare(b, heard).match ?: 0f) >= 0.4f

    const val REFRESH_MS = 6 * 3_600_000L
    /** Whether to quietly scan again: the person wants it kept fresh, they are there now for sure, and it has been a while. */
    fun due(b: Blueprint?, sureness: Double, now: Long) = b != null && b.fresh && sureness >= 0.5 && now - b.lastMs >= REFRESH_MS

    fun encode(all: Collection<Blueprint>): String = JSONArray().apply { all.forEach { b -> put(JSONObject().put("place", b.place).put("label", b.label).put("first", b.firstMs).put("last", b.lastMs).put("scans", b.scans).put("fresh", b.fresh).apply { b.spot?.let { put("spot", JSONArray().put(it.lat).put(it.lon).put(it.within).put(it.at)) } }
        .put("marks", JSONArray().apply { b.marks.forEach { put(JSONObject().put("k", it.kind.name).put("id", it.key).put("n", it.name).put("d", it.dbm).put("s", it.seen).put("l", it.last)) } })) } }.toString()
    fun decode(text: String): List<Blueprint> = JSONArray(text).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { o ->
        Blueprint(o.getString("place"), o.getString("label"), o.getLong("first"), o.getLong("last"), o.getInt("scans"),
            o.getJSONArray("marks").let { m -> List(m.length()) { k -> m.getJSONObject(k).let { Mark(RadioKind.valueOf(it.getString("k")), it.getString("id"), it.getString("n"), it.getInt("d"), it.getInt("s"), it.getInt("l")) } } }, o.optBoolean("fresh", true),
            o.optJSONArray("spot")?.let { Spot(it.getDouble(0), it.getDouble(1), it.getInt(2), it.getLong(3)) })
    } } }
}

/** The saved blueprints, in the app's own storage. */
class BlueprintStore(context: Context) {
    private val file = android.util.AtomicFile(File(context.applicationContext.filesDir, "place-blueprints.json"))
    @Synchronized fun load(): Map<String, Blueprint> = runCatching { Blueprints.decode(file.readFully().toString(Charsets.UTF_8)) }.getOrDefault(emptyList()).associateBy { it.place }
    @Synchronized fun save(all: Map<String, Blueprint>) {
        if (all.isEmpty()) { file.delete(); return }
        val out = file.startWrite()
        try { out.write(Blueprints.encode(all.values).toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
}

/** Everything the phone can hear, asked for once: Wi-Fi networks, cell towers and Bluetooth devices. Nothing is joined, paired with or sent. */
@SuppressLint("MissingPermission")
class RadioScanner(context: Context, private val hasher: () -> RadioHasher) {
    private val app = context.applicationContext
    private fun ok(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun declared(p: String) = runCatching { app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.contains(p) == true }.getOrDefault(false)

    /** What Android still has to be asked for before a full scan. */
    fun needed(): List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
    }.filter { declared(it) && !ok(it) }

    /** What will be missing from a scan, in plain words, or null when nothing is. */
    fun missing(): String? = when {
        !ok(Manifest.permission.ACCESS_FINE_LOCATION) -> "Android only shows networks and towers to apps with precise location."
        app.getSystemService(LocationManager::class.java)?.isLocationEnabled == false -> "Location is off on this phone, so Android hides networks and towers. Turn it on in the pull-down."
        Build.VERSION.SDK_INT >= 31 && !ok(Manifest.permission.BLUETOOTH_SCAN) -> "Bluetooth devices need the Nearby devices permission."
        app.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true -> "Bluetooth is off, so its devices won't show."
        else -> null
    }

    /** Where the phone already knows it is, from the last few minutes. Nothing new is switched on for it. */
    fun spot(now: Long = System.currentTimeMillis()): Spot? {
        if (!ok(Manifest.permission.ACCESS_FINE_LOCATION)) return null
        val m = app.getSystemService(LocationManager::class.java) ?: return null
        return runCatching { m.getProviders(true) }.getOrDefault(emptyList()).mapNotNull { p -> runCatching { m.getLastKnownLocation(p) }.getOrNull() }
            .filter { it.hasAccuracy() && it.accuracy <= 250f && SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 5 * 60_000_000_000L }.minByOrNull { it.accuracy }
            ?.let { Spot(it.latitude, it.longitude, it.accuracy.roundToInt().coerceAtLeast(1), now) }
    }

    /** Listens for [seconds], giving [onHeard] everything so far about twice a second. */
    suspend fun scan(seconds: Int = 12, onHeard: (List<Heard>) -> Unit = {}): List<Heard> = withContext(Dispatchers.Default) {
        val h = hasher(); val found = ConcurrentHashMap<String, Heard>()
        fun add(x: Heard) { found.merge(x.key, x) { a, b -> if (b.dbm >= a.dbm) b.copy(name = if (b.named) b.name else a.name, named = a.named || b.named) else a.copy(name = if (a.named) a.name else b.name, named = a.named || b.named) } }
        val wifi = app.getSystemService(WifiManager::class.java); val phone = app.getSystemService(TelephonyManager::class.java)
        val fine = ok(Manifest.permission.ACCESS_FINE_LOCATION)
        val blue = app.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled && (Build.VERSION.SDK_INT < 31 || ok(Manifest.permission.BLUETOOTH_SCAN)) }
        val mine = if (Build.VERSION.SDK_INT < 31 || ok(Manifest.permission.BLUETOOTH_CONNECT)) runCatching { blue?.bondedDevices.orEmpty().associate { it.address to it.name.orEmpty() } }.getOrDefault(emptyMap()) else emptyMap()
        val ear = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val address = r.device?.address ?: return
                val name = mine[address]?.ifBlank { null } ?: r.scanRecord?.deviceName?.trim()?.ifBlank { null }
                add(Heard(RadioKind.Bluetooth, h.hashBluetoothAddress(address) ?: return, name ?: maker(r), r.rssi, if (address in mine) "Paired with you" else "", named = name != null, yours = address in mine))
            }
        }
        try {
            if (fine) @Suppress("DEPRECATION") runCatching { wifi?.startScan() }
            runCatching { blue?.bluetoothLeScanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), ear) }
            if (fine) runCatching { phone?.requestCellInfoUpdate(app.mainExecutor, object : TelephonyManager.CellInfoCallback() { override fun onCellInfo(cells: MutableList<CellInfo>) { cells.mapNotNull { tower(it, h) }.forEach(::add) } }) }
            repeat(seconds * 2) {
                if (fine) {
                    @Suppress("DEPRECATION") val on = runCatching { wifi?.connectionInfo?.bssid }.getOrNull()
                    // Android hands back old results when asked too often; ones over a minute old may be from somewhere else.
                    runCatching { wifi?.scanResults.orEmpty() }.getOrDefault(emptyList()).filter { SystemClock.elapsedRealtime() - it.timestamp / 1000 < 60_000 }.forEach { r ->
                        @Suppress("DEPRECATION") val name = r.SSID.orEmpty()
                        add(Heard(RadioKind.Wifi, h.hashWifiBssid(r.BSSID) ?: return@forEach, name.ifBlank { "Hidden network" }, r.level, band(r.frequency) + if (r.BSSID == on) " · you're on it" else "", yours = r.BSSID == on))
                    }
                }
                onHeard(found.values.sortedByDescending { Nearness.of(it.kind, it.dbm) }); delay(500)
            }
        } finally { runCatching { blue?.bluetoothLeScanner?.stopScan(ear) } }
        found.values.sortedByDescending { Nearness.of(it.kind, it.dbm) }
    }

    /**
     * Listens until it is cancelled, for walking around a place: each thing heard, with when it was heard on the phone's own clock (elapsedRealtime).
     * Android allows about four Wi-Fi looks in two minutes, so Wi-Fi comes in steps while Bluetooth keeps coming.
     */
    suspend fun follow(onHeard: (Heard, Long) -> Unit): Unit = withContext(Dispatchers.Default) {
        val h = hasher(); val wifi = app.getSystemService(WifiManager::class.java)
        val blue = app.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled && (Build.VERSION.SDK_INT < 31 || ok(Manifest.permission.BLUETOOTH_SCAN)) }
        val mine = if (Build.VERSION.SDK_INT < 31 || ok(Manifest.permission.BLUETOOTH_CONNECT)) runCatching { blue?.bondedDevices.orEmpty().associate { it.address to it.name.orEmpty() } }.getOrDefault(emptyMap()) else emptyMap()
        val ear = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val address = r.device?.address ?: return
                // Only what gives a name or is yours: other people's phones and watches passing by stay out of your map.
                val name = mine[address]?.ifBlank { null } ?: r.scanRecord?.deviceName?.trim()?.ifBlank { null } ?: return
                onHeard(Heard(RadioKind.Bluetooth, h.hashBluetoothAddress(address) ?: return, name, r.rssi, yours = address in mine), r.timestampNanos / 1_000_000)
            }
        }
        val told = HashMap<String, Long>()
        try {
            runCatching { blue?.bluetoothLeScanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), ear) }
            var n = 0
            while (true) {
                if (ok(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    @Suppress("DEPRECATION") if (n % 31 == 0) runCatching { wifi?.startScan() }
                    @Suppress("DEPRECATION") val on = runCatching { wifi?.connectionInfo?.bssid }.getOrNull()
                    runCatching { wifi?.scanResults.orEmpty() }.getOrDefault(emptyList()).forEach { r ->
                        val at = r.timestamp / 1000
                        // The same result is handed out again and again; each is told once.
                        if (SystemClock.elapsedRealtime() - at < 20_000 && told.put(r.BSSID, at) != at) {
                            @Suppress("DEPRECATION") val name = r.SSID.orEmpty()
                            h.hashWifiBssid(r.BSSID)?.let { k -> onHeard(Heard(RadioKind.Wifi, k, name.ifBlank { "Hidden network" }, r.level, band(r.frequency), yours = r.BSSID == on), at) }
                        }
                    }
                }
                n++; delay(1_000)
            }
        } finally { runCatching { blue?.bluetoothLeScanner?.stopScan(ear) } }
    }

    private fun band(mhz: Int) = when { mhz < 3000 -> "2.4 GHz"; mhz < 5925 -> "5 GHz"; else -> "6 GHz" }

    /** A device that gives no name still says who made its radio. */
    private fun maker(r: ScanResult): String {
        val m = r.scanRecord?.manufacturerSpecificData
        return when { m == null || m.size() == 0 -> "Unnamed device"; else -> when (m.keyAt(0)) { 0x4C -> "Something by Apple"; 0x75 -> "Something by Samsung"; 0xE0 -> "Something by Google"; 0x06 -> "Something by Microsoft"; 0x87 -> "Something by Garmin"; else -> "Unnamed device" } }
    }

    private fun tower(c: CellInfo, h: RadioHasher): Heard? {
        fun of(tech: String, who: CharSequence?, id: String, dbm: Int): Heard? {
            if (dbm >= 0 || dbm < -160) return null
            val name = who?.toString()?.ifBlank { null }
            return Heard(RadioKind.Tower, h.hashTower("$tech:$id") ?: return null, listOfNotNull(name, tech).joinToString(" "), dbm, if (c.isRegistered) "Your phone is on it" else "Next in line", yours = c.isRegistered)
        }
        return when {
            c is CellInfoLte -> c.cellIdentity.let { of("4G", it.operatorAlphaLong, "${it.earfcn}/${it.pci}", c.cellSignalStrength.dbm) }
            c is CellInfoNr -> (c.cellIdentity as? CellIdentityNr)?.let { of("5G", it.operatorAlphaLong, "${it.nrarfcn}/${it.pci}", c.cellSignalStrength.dbm) }
            c is CellInfoWcdma -> c.cellIdentity.let { of("3G", it.operatorAlphaLong, "${it.uarfcn}/${it.psc}", c.cellSignalStrength.dbm) }
            c is CellInfoGsm -> c.cellIdentity.let { of("2G", it.operatorAlphaLong, "${it.arfcn}/${it.bsic}", c.cellSignalStrength.dbm) }
            else -> null
        }
    }
}

package app.ultimate.world

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.AtomicFile
import app.ultimate.identities.RadioScanner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The map of your places, in the edition that has it. */
object World {
    fun page(c: Context): android.content.Intent? = android.content.Intent().setClassName(c, "app.ultimate.world.WorldActivity").takeIf { it.resolveActivity(c.packageManager) != null }
}

/** What was heard while you walked around, in the app's own storage. It never leaves the phone by itself. */
class WorldStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, "world-heard.json"))
    @Synchronized fun load(): List<Hearing> = runCatching { decode(file.readFully().toString(Charsets.UTF_8)) }.getOrDefault(emptyList())
    @Synchronized fun save(all: List<Hearing>) {
        if (all.isEmpty()) { file.delete(); return }
        val out = file.startWrite(); try { out.write(encode(all).toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
    companion object {
        fun encode(all: List<Hearing>) = JSONArray().apply { all.forEach { put(JSONArray().put(it.key).put(it.kind).put(it.name).put(it.dbm).put(it.lat).put(it.lon).put(it.within).put(it.at).put(it.yours)) } }.toString()
        fun decode(t: String): List<Hearing> = JSONArray(t).let { a -> List(a.length()) { i -> a.getJSONArray(i).let { Hearing(it.getString(0), it.getString(1), it.getString(2), it.getInt(3), it.getDouble(4), it.getDouble(5), it.getInt(6), it.getLong(7), it.getBoolean(8)) } } }
    }
}

/** Maps a place while you walk around it. It runs only while its page is on the screen: whoever calls [walk] stops it by leaving. */
class WorldWalk(private val context: Context, private val radios: RadioScanner) {
    data class Live(val step: Step? = null, val heard: List<Hearing> = emptyList(), /** Why nothing can be placed, in plain words. */ val stuck: String? = null)
    private val state = MutableStateFlow(Live()); val live = state.asStateFlow()

    @SuppressLint("MissingPermission")
    suspend fun walk() {
        radios.missing()?.let { m -> state.value = Live(stuck = m); if (radios.needed().any { it.endsWith("FINE_LOCATION") }) return }
        val where = context.getSystemService(LocationManager::class.java); val trail = Trail(); val lock = Any()
        val feet = object : LocationListener {
            override fun onLocationChanged(l: Location) { if (!l.hasAccuracy()) return
                val s = Step(l.elapsedRealtimeNanos / 1_000_000, l.latitude, l.longitude, l.accuracy.toInt().coerceAtLeast(1)); synchronized(lock) { trail.add(s) }; state.value = state.value.copy(step = s, stuck = null) }
            override fun onProviderDisabled(p: String) { state.value = state.value.copy(stuck = "Location is off. Turn it on in the pull-down.") }
            override fun onProviderEnabled(p: String) { state.value = state.value.copy(stuck = null) }
        }
        try {
            val by = where.getProviders(true).let { p -> when { android.os.Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in p -> LocationManager.FUSED_PROVIDER; LocationManager.GPS_PROVIDER in p -> LocationManager.GPS_PROVIDER; else -> null } }
            if (by == null) { state.value = Live(stuck = "Location is off. Turn it on in the pull-down."); return }
            withContext(Dispatchers.Main) { where.requestLocationUpdates(by, 1_000L, 0f, feet, Looper.getMainLooper()) }
            radios.follow { h, at ->
                val s = synchronized(lock) { trail.at(at) }?.takeIf { it.within <= 35 } ?: return@follow
                val x = Hearing(h.key, h.kind.label, h.name, h.dbm, s.lat, s.lon, s.within, System.currentTimeMillis() - (SystemClock.elapsedRealtime() - at), h.yours)
                synchronized(lock) { state.value = state.value.let { it.copy(heard = it.heard + x) } }
            }
        } finally { where.removeUpdates(feet) }
    }
}

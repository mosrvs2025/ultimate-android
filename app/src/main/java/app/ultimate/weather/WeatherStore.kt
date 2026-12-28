package app.ultimate.weather

import android.content.Context
import android.location.Location
import android.os.SystemClock
import app.ultimate.BuildConfig
import app.ultimate.orb.Heaven
import app.ultimate.orb.SkyMath
import app.ultimate.orb.Spot2
import app.ultimate.shift.ShiftKeeper
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * The weather where you are, only after you said yes. It is asked for while you look at home, at most every 45 minutes, and never in the background.
 * Editions without internet have the sun and the moon, which need no asking.
 */
object WeatherStore {
    val can get() = forTests || BuildConfig.HAS_NETWORK
    var forTests = false
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("weather", Context.MODE_PRIVATE)
    val flow = MutableStateFlow<Weather?>(null)
    /** null: never asked. */ val allowed = MutableStateFlow<Boolean?>(null)
    val fahrenheit = MutableStateFlow(false)
    private var read = false; private val one = Mutex(); private var tried = 0L

    @Synchronized fun load(c: Context) { if (read) return; read = true; val p = prefs(c); allowed.value = if (p.contains("on")) p.getBoolean("on", false) else null; fahrenheit.value = p.getBoolean("f", WeatherTalk.fahrenheit())
        if (allowed.value == true && flow.value == null) flow.value = WeatherTalk.parse(p.getString("said", null)); p.getString("spot", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { Heaven.spot = Spot2(it[0], it[1]) } }
    fun allow(c: Context, on: Boolean) { allowed.value = on; tried = 0; prefs(c).edit().putBoolean("on", on).apply(); if (!on) { flow.value = null; prefs(c).edit().remove("said").remove("asked").apply() } }
    fun units(c: Context, f: Boolean) { fahrenheit.value = f; prefs(c).edit().putBoolean("f", f).apply() }

    /** What the phone already knows of where it is. Nothing is switched on for it. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun known(c: Context): Location? { if (!ShiftKeeper.mayPlace(c)) return null; val m = c.getSystemService(android.location.LocationManager::class.java) ?: return null
        return runCatching { m.getProviders(true) }.getOrDefault(emptyList()).mapNotNull { p -> runCatching { m.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.elapsedRealtimeNanos } }

    /** Finds the place and, once allowed, the weather there. False: Android won't say where this is. */
    suspend fun refresh(c: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        load(c); if (!one.tryLock()) return@withContext true
        try {
            var at = known(c); val old = at == null || SystemClock.elapsedRealtimeNanos() - at.elapsedRealtimeNanos > 3 * 3_600_000_000_000L; val ask = can && allowed.value == true
            if (old && ask && (force || SystemClock.elapsedRealtime() - tried > WAIT)) at = ShiftKeeper.whereAmI(c) ?: at
            if (at != null) { Heaven.spot = Spot2(at.latitude, at.longitude); prefs(c).edit().putString("spot", "${"%.2f".format(java.util.Locale.US, at.latitude)},${"%.2f".format(java.util.Locale.US, at.longitude)}").apply() }
            val spot = Heaven.spot; if (!ask) return@withContext spot != null; if (spot == null) return@withContext false
            val fresh = flow.value?.let { System.currentTimeMillis() - prefs(c).getLong("asked", 0) in 0..45 * Weather.MIN } == true
            if ((fresh || SystemClock.elapsedRealtime() - tried < WAIT && tried != 0L) && !force) return@withContext true
            tried = SystemClock.elapsedRealtime(); val text = get(WeatherTalk.url(spot.lat, spot.lon)); val w = WeatherTalk.parse(text)
            // Switched off while it was on its way: then it isn't kept.
            if (w != null && allowed.value == true) { flow.value = w; prefs(c).edit().putString("said", text).putLong("asked", System.currentTimeMillis()).apply() }
            true
        } finally { one.unlock() }
    }
    private const val WAIT = 10 * 60_000L
    private fun get(url: String): String? = runCatching { val c = URL(url).openConnection() as HttpURLConnection
        try { c.setRequestProperty("User-Agent", "UltimateAndroid/3"); c.connectTimeout = 8_000; c.readTimeout = 10_000; if (c.responseCode == 200) c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8) else null } finally { c.disconnect() } }.getOrNull()

    fun spot(now: Long = System.currentTimeMillis()): Spot2 = Heaven.spot ?: SkyMath.guess(ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault()))
    fun line(now: Long, h24: Boolean): String? = flow.value?.let { WeatherTalk.line(it, now, SkyMath.sun(now, spot(now)).up, fahrenheit.value, ZoneId.systemDefault(), h24) }
    /** What to say to a question about the sky, or null when this phone can't know. */
    fun answer(c: Context, text: String, now: Long = System.currentTimeMillis()): String? { load(c); val z = ZoneId.systemDefault(); val s = spot(now); val (rise, set) = SkyMath.day(now, s, z)
        return WeatherTalk.answer(text, flow.value, now, SkyMath.sun(now, s).up, rise, set, SkyMath.phaseName(SkyMath.phase(now)), fahrenheit.value, z, android.text.format.DateFormat.is24HourFormat(c)) }
}

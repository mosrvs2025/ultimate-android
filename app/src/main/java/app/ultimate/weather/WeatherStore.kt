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
    /** The place you picked. Null: where this phone is. */
    val chosen = MutableStateFlow<Town?>(null)
    /** Where this phone is, in words: "in Springfield" or "near Springfield". */
    val here = MutableStateFlow<String?>(null)
    /** What the weather is of, to put behind a temperature. */
    fun place(): String? = chosen.value?.let { "in ${it.name}" } ?: here.value
    private var read = false; private val one = Mutex(); private var tried = 0L

    @Synchronized fun load(c: Context) { if (read) return; read = true; val p = prefs(c); allowed.value = if (p.contains("on")) p.getBoolean("on", false) else null; fahrenheit.value = p.getBoolean("f", WeatherTalk.fahrenheit())
        if (allowed.value == true && flow.value == null) flow.value = WeatherTalk.parse(p.getString("said", null)); chosen.value = p.getString("town", null)?.let(Towns::read); here.value = p.getString("near", null)?.substringAfter('|', "")?.ifBlank { null }
        p.getString("spot", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { Heaven.spot = Spot2(it[0], it[1]) }; chosen.value?.let { Heaven.spot = Spot2(it.lat, it.lon) } }
    fun allow(c: Context, on: Boolean) { allowed.value = on; tried = 0; prefs(c).edit().putBoolean("on", on).apply(); if (!on) { flow.value = null; prefs(c).edit().remove("said").remove("asked").apply() } }
    /** From now on the weather, the sun and the moon of [t], or of where the phone is when it is null. */
    fun choose(c: Context, t: Town?) { load(c); if (t == chosen.value) return; val p = prefs(c); val e = p.edit(); tried = 0; flow.value = null; e.remove("said").remove("asked")
        if (t == null) { e.remove("town"); Heaven.spot = p.getString("spot", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { Spot2(it[0], it[1]) } }
        else { Heaven.spot = Spot2(t.lat, t.lon); e.putString("town", t.line()).putString("lately", (listOf(t) + lately(c).filter { it.lat != t.lat || it.lon != t.lon }).take(4).joinToString("\n") { it.line() }) }
        e.apply(); chosen.value = t }
    /** Places you picked before. */
    fun lately(c: Context): List<Town> = prefs(c).getString("lately", null)?.lines()?.mapNotNull(Towns::read).orEmpty()
    fun forget(c: Context, t: Town) = prefs(c).edit().putString("lately", lately(c).filter { it != t }.joinToString("\n") { it.line() }).apply()
    /** Asks Open-Meteo for places called [typed]. Null: no answer. */
    suspend fun search(typed: String): List<Town>? = withContext(Dispatchers.IO) { if (!can) null else Towns.parse(get(Towns.url(typed))) }
    /** The clock of the place shown. */
    fun zone(): ZoneId = chosen.value?.let { runCatching { ZoneId.of(flow.value?.zone) }.getOrNull() } ?: ZoneId.systemDefault()
    fun units(c: Context, f: Boolean) { fahrenheit.value = f; prefs(c).edit().putBoolean("f", f).apply() }

    /** What the phone already knows of where it is. Nothing is switched on for it. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun known(c: Context): Location? { if (!ShiftKeeper.mayPlace(c)) return null; val m = c.getSystemService(android.location.LocationManager::class.java) ?: return null
        return runCatching { m.getProviders(true) }.getOrDefault(emptyList()).mapNotNull { p -> runCatching { m.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.elapsedRealtimeNanos } }

    /** Finds the place and, once allowed, the weather there. False: Android won't say where this is. */
    suspend fun refresh(c: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        load(c); if (force) one.lock() else if (!one.tryLock()) return@withContext true
        val town = chosen.value
        try {
            // A place you picked needs no looking where the phone is.
            var at = if (town != null) null else known(c); val old = at == null || SystemClock.elapsedRealtimeNanos() - at.elapsedRealtimeNanos > 3 * 3_600_000_000_000L; val ask = can && allowed.value == true
            if (town == null && old && ask && (force || SystemClock.elapsedRealtime() - tried > WAIT)) at = ShiftKeeper.whereAmI(c) ?: at
            if (at != null && chosen.value == null) { Heaven.spot = Spot2(at.latitude, at.longitude); prefs(c).edit().putString("spot", "${"%.2f".format(java.util.Locale.US, at.latitude)},${"%.2f".format(java.util.Locale.US, at.longitude)}").apply() }
            if (town == null) name(c)
            val spot = town?.let { Spot2(it.lat, it.lon) } ?: Heaven.spot; if (!ask) return@withContext spot != null; if (spot == null) return@withContext false
            val fresh = flow.value?.let { System.currentTimeMillis() - prefs(c).getLong("asked", 0) in 0..45 * Weather.MIN } == true
            if ((fresh || SystemClock.elapsedRealtime() - tried < WAIT && tried != 0L) && !force) return@withContext true
            tried = SystemClock.elapsedRealtime(); val text = get(WeatherTalk.url(spot.lat, spot.lon)); val w = WeatherTalk.parse(text)
            // Switched off while it was on its way: then it isn't kept.
            if (w != null && allowed.value == true && chosen.value == town) { flow.value = w; prefs(c).edit().putString("said", text).putLong("asked", System.currentTimeMillis()).apply() }
            true
        } finally { one.unlock() }
    }
    /** What this place is called, from the list on the phone, once for each kilometre you are at. */
    private fun name(c: Context) { val p = prefs(c); val spot = p.getString("spot", null) ?: return; if (p.getString("near", null)?.substringBefore('|') == spot) return
        val (lat, lon) = spot.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return
        val words = Towns.each(c) { Towns.near(it, lat, lon) }?.let { (t, inside) -> (if (inside) "in " else "near ") + t.name }; p.edit().putString("near", "$spot|${words.orEmpty()}").apply(); here.value = words }
    /** The answer about another place somebody named, or null when that is no town we know or the weather isn't on. */
    suspend fun elsewhere(c: Context, text: String, now: Long = System.currentTimeMillis()): Pair<String, Town>? = withContext(Dispatchers.IO) { load(c); if (!can || allowed.value != true) return@withContext null
        val said = WeatherTalk.where(text) ?: return@withContext null; val t = Towns.each(c) { Towns.find(it, said) } ?: return@withContext null
        val w = WeatherTalk.parse(get(WeatherTalk.url(t.lat, t.lon))) ?: return@withContext null; val z = runCatching { ZoneId.of(w.zone) }.getOrDefault(ZoneId.systemDefault()); val s = Spot2(t.lat, t.lon); val (rise, set) = SkyMath.day(now, s, z)
        WeatherTalk.answer(text, w, now, SkyMath.sun(now, s).up, rise, set, SkyMath.phaseName(SkyMath.phase(now)), fahrenheit.value, z, android.text.format.DateFormat.is24HourFormat(c))?.let { it to t } }
    private const val WAIT = 10 * 60_000L
    private fun get(url: String): String? = runCatching { val c = URL(url).openConnection() as HttpURLConnection
        try { c.setRequestProperty("User-Agent", "UltimateAndroid/3"); c.connectTimeout = 8_000; c.readTimeout = 10_000; if (c.responseCode == 200) c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8) else null } finally { c.disconnect() } }.getOrNull()

    fun spot(now: Long = System.currentTimeMillis()): Spot2 = Heaven.spot ?: SkyMath.guess(ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault()))
    fun line(now: Long, h24: Boolean): String? = flow.value?.let { WeatherTalk.line(it, now, SkyMath.sun(now, spot(now)).up, fahrenheit.value, zone(), h24, place()) }
    /** What to say to a question about the sky, or null when this phone can't know. */
    fun answer(c: Context, text: String, now: Long = System.currentTimeMillis()): String? { load(c); val z = zone(); val s = spot(now); val (rise, set) = SkyMath.day(now, s, z)
        return WeatherTalk.answer(text, flow.value, now, SkyMath.sun(now, s).up, rise, set, SkyMath.phaseName(SkyMath.phase(now)), fahrenheit.value, z, android.text.format.DateFormat.is24HourFormat(c), place()) }
}

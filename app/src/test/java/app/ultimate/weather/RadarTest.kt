package app.ultimate.weather

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class RadarTest {
    private val n = RadarBox.SIDE; private val lat = 40.0; private val lon = -100.0; private val b = RadarBox.of(lat, lon)!!
    /** A patchy band of rain with ragged edges, [left] points from the left. */
    private fun band(left: Int, wide: Int = 40, strong: Float = 32f, up: Int = 0) = FloatArray(n * n) { i -> val x = i % n; val y = i / n - up; val edge = left + (y * 7 % 11) + if (y in 60..90) 12 else 0; if (x in edge..edge + wide && y in 20..180) strong - (y % 5) - 3f * kotlin.math.sin((x - left) * 0.45f) - 3f * kotlin.math.sin((x - left) * 0.17f + y * 0.1f) else Radar.NONE }
    private fun hour(air: Air, c: Double = 9.0, cloud: Int? = 40) = Hour(0, c, air, null, cloud, 5.0)
    @Test fun `it asks for a square and not for your place`() { val u = Radar.url(RadarBox.of(40.1234, -100.4321)!!); assertTrue(u, "bbox=-101.5,39.0,-99.5,41.0" in u); assertFalse("40.12" in u); assertEquals(RadarBox.of(40.1, -100.1), RadarBox.of(39.9, -99.9)); assertNull(RadarBox.of(48.8, 2.3)); assertNull("not over Hawaii", RadarBox.of(21.3, -157.8))
        for (i in 0..200) { val la = 25 + i * 0.12; val lo = -124 + i * 0.28; val q = RadarBox.of(la, lo)!!; assertTrue(q.x(lo) in 70.0..130.0 && q.y(la) in 70.0..130.0) }; assertTrue("time=1970-01-01T00:10:00Z" in Radar.url(b, 10 * 60_000L + 7)) }
    @Test fun `the colours are what the legend says`() { assertNull(Radar.dbz(0x00FFFFFF)); assertEquals(20f, Radar.dbz(0xFF27D649.toInt())!!, 1.5f); assertEquals(38f, Radar.dbz(0xFFF5CC15.toInt())!!, 2.5f); assertTrue(Radar.dbz(0xFFDB0606.toInt())!! in 47f..52f); assertTrue(Radar.dbz(0xFF486FA9.toInt())!! < Radar.LIGHT) }
    @Test fun `rain over you is rain and one dot is not`() { val over = Radar.at(band(85), b, lat, lon); assertTrue("$over", over.strong!! >= Radar.WET && !over.clear); val d = FloatArray(n * n) { Radar.NONE }; d[100 * n + 100] = 40f; assertNull(Radar.at(d, b, lat, lon).strong); assertFalse(Radar.at(d, b, lat, lon).clear); assertEquals(Echo(null, true), Radar.at(FloatArray(n * n) { Radar.NONE }, b, lat, lon)) }
    @Test fun `it sees where the rain goes`() { val (x, y) = Radar.drift(band(30), band(40, up = 6))!!; assertEquals(10f, x, 2f); assertEquals(6f, y, 2f); assertNull("nothing to follow", Radar.drift(FloatArray(n * n) { Radar.NONE }, band(40))) }
    @Test fun `and when it is here`() { // 10 points in 20 minutes; its front edge is about 25 points away, so some 50 minutes.
        val c = Radar.coming(band(20), band(25), band(30), 20f, b, lat, lon); assertTrue("$c", c.rain!! in 35..60 && c.dry == null)
        val out = Radar.coming(band(70, 24), band(75, 24), band(80, 24), 20f, b, lat, lon); assertTrue("$out", out.dry!! in 5..45 && out.rain == null); assertEquals("it goes away from you", Coming(null, null), Radar.coming(band(40), band(35), band(30), 20f, b, lat, lon)); assertEquals("they don't agree", Coming(null, null), Radar.coming(band(20), band(50), band(30), 20f, b, lat, lon)) }
    @Test fun `the radar and the forecast settle it together`() {
        assertEquals(Air.Rain, Radar.air(Echo(28f, false), hour(Air.Part), 0.0)); assertEquals(Air.Snow, Radar.air(Echo(28f, false), hour(Air.Part, -3.0), 0.0)); assertEquals(Air.Storm, Radar.air(Echo(53f, false), hour(Air.Part), 0.0))
        assertNull("faint, and the sun is out", Radar.air(Echo(14f, false), hour(Air.Clear, cloud = 10), 0.0)); assertEquals(Air.Drizzle, Radar.air(Echo(14f, false), hour(Air.Cloudy, cloud = 95), 0.0))
        assertEquals("forecast rain that isn't there", Air.Cloudy, Radar.air(Echo(null, true), hour(Air.Rain), 0.0)); assertNull("mountains can hide it from the radar", Radar.air(Echo(null, true), hour(Air.Rain), 0.9)); assertNull(Radar.air(Echo(null, false), hour(Air.Rain), 0.0)); assertNull(Radar.air(Echo(null, true), hour(Air.Clear), 0.0)) }
    @Test fun `what is so now goes before the forecast and only for a while`() { val t = 1_800_000_000_000L; val z = ZoneId.of("UTC"); val hours = (0..12).map { Hour(t + it * Weather.HOUR, 10.0, Air.Part, 5, 30, 5.0) }; val w = Weather(t, 10.0, null, Air.Part, 30, 5.0, hours, emptyList())
        val wet = w.copy(now = Now(t, Air.Rain, t + 12 * Weather.MIN, force = 0.5f, dryAt = t + 22 * Weather.MIN)); assertEquals("50° · Rain · Stops in about 20 min", WeatherTalk.line(wet, t, true, true, z, false)); assertEquals(0.5f, app.ultimate.launcher.HomeSky.of(t, app.ultimate.orb.Spot2(40.0, -100.0), wet).rain, 0f)
        assertEquals(Air.Part, wet.around(t + 13 * Weather.MIN)!!.air); assertEquals("yesterday stays as it was", Air.Part, wet.around(t - 40 * Weather.MIN)!!.air)
        val soon = w.copy(now = Now(t, Air.Part, t + 12 * Weather.MIN, rainAt = t + 17 * Weather.MIN)); assertEquals("50° · Some clouds · Rain in about 15 min", WeatherTalk.line(soon, t, true, true, z, false)); assertEquals(t + 17 * Weather.MIN, WeatherTalk.soon(soon, t)!!.at); assertNull(WeatherTalk.soon(w, t)) }
    @Test fun `quarters of an hour say it closer than hours`() { val t = 1_800_000_000_000L; val q = (0..11).map { t + it * 15 * Weather.MIN to if (it in 3..11) 0.4 else 0.0 }; val w = Weather(t, 10.0, null, Air.Cloudy, 90, 5.0, listOf(Hour(t, 10.0, Air.Cloudy, 5, 90, 5.0)), emptyList(), quarters = q); val z = ZoneId.of("UTC")
        assertEquals("Rain around ${WeatherTalk.clock(t + 45 * Weather.MIN, z, true)}", WeatherTalk.next(w, t, z, true)); assertNull("one quarter alone is noise", WeatherTalk.next(w.copy(quarters = q.map { it.first to if (it.first == q[3].first) 0.4 else 0.0 }), t, z, true)) }
    @Test fun `you know best for an hour`() { val t = System.currentTimeMillis(); val w = Weather(t, 10.0, null, Air.Cloudy, 90, 5.0, emptyList(), emptyList()); WeatherStore.flow.value = w; WeatherStore.tell(Air.Rain, t); assertEquals(Air.Rain, WeatherStore.flow.value!!.around(t + 5 * Weather.MIN)!!.air); assertTrue(WeatherStore.flow.value!!.now!!.told); WeatherStore.tell(null, t); assertEquals(Air.Cloudy, WeatherStore.flow.value!!.around(t)!!.air); WeatherStore.allow(org.robolectric.RuntimeEnvironment.getApplication(), false); assertNull(WeatherStore.flow.value) }
}

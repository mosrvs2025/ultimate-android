package app.ultimate

import app.ultimate.launcher.HomeSky
import app.ultimate.orb.SkyMath
import app.ultimate.orb.Spot2
import app.ultimate.weather.Air
import app.ultimate.weather.Weather
import app.ultimate.weather.WeatherTalk
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WeatherTest {
    private val la = ZoneId.of("America/Los_Angeles"); private val spot = Spot2(34.05, -118.24)
    private fun at(h: Int, m: Int = 0, d: Int = 28, mo: Int = 12) = ZonedDateTime.of(2026, mo, d, h, m, 0, 0, la).toInstant().toEpochMilli()
    companion object {
        /** A made-up day: dry until 15:00, then rain until 19:00. */
        fun said(noon: Long): String { val from = noon / 1000 - 12 * 3600; val t = (0 until 72).map { from + it * 3600L }; fun wet(i: Int) = i in 15..18
            return """{"current":{"time":${noon / 1000},"temperature_2m":12.2,"apparent_temperature":9.0,"weather_code":3,"cloud_cover":88,"wind_speed_10m":14.0},"hourly":{"time":$t,"temperature_2m":${t.indices.map { 8.0 + it % 24 / 3.0 }},"weather_code":${t.indices.map { if (wet(it)) 61 else 2 }},"precipitation_probability":${t.indices.map { if (wet(it)) 80 else if (it == 40) null else 5 }},"cloud_cover":${t.indices.map { 40 }},"wind_speed_10m":${t.indices.map { 10 }}},"daily":{"time":[$from,${from + 86400}],"temperature_2m_max":[14.0,18.0],"temperature_2m_min":[7.0,6.0],"weather_code":[61,0]}}""" }
    }
    private val w = WeatherTalk.parse(said(at(12)))!!
    private fun ask(q: String, now: Long = at(12), w: Weather? = this.w) = SkyMath.day(now, spot, la).let { (r, s) -> WeatherTalk.answer(q, w, now, SkyMath.sun(now, spot).up, r, s, SkyMath.phaseName(SkyMath.phase(now)), true, la, false) }

    @Test fun itReadsWhatTheServiceSays() { assertEquals(Air.Cloudy, w.air); assertEquals(72, w.hours.size); assertNull(w.hours[40].chance); assertEquals(2, w.days.size); assertNull(WeatherTalk.parse("{}")); assertNull(WeatherTalk.parse("not json")); assertNull(WeatherTalk.parse(null)) }
    @Test fun oneLineSaysWhatChanges() { assertEquals("54° · Cloudy · Rain around 3 PM", WeatherTalk.line(w, at(12), true, true, la, false)); assertEquals("13° · Rain · Dry around 19:00", WeatherTalk.line(w, at(16), true, false, la, true)); assertNull("too old to say", WeatherTalk.line(w, at(12) + 9 * 86_400_000L, true, true, la, false)) }
    @Test fun rainIsAnnouncedShortlyBeforeAndNotWhileItRains() { assertNull(WeatherTalk.soon(w, at(12))); assertEquals(at(15), WeatherTalk.soon(w, at(14))!!.at); assertNull(WeatherTalk.soon(w, at(16))) }
    @Test fun heKnowsAQuestionAboutTheSky() {
        for (q in listOf("what's the weather", "will it rain today", "do i need a jacket", "when is sunset", "is it a full moon", "how cold is it", "what's the weather tomorrow", "what's the weather like in the morning")) assertTrue(q, WeatherTalk.asks(q))
        for (q in listOf("write a poem about rain and the weather", "is my phone hot", "what's the weather in paris", "play purple rain", "how hot is the battery")) assertFalse(q, WeatherTalk.asks(q))
    }
    @Test fun andAnswersIt() {
        assertEquals("54° and cloudy, feels like 48°. Rain around 3 PM. High of 57°, low of 45°.", ask("what's the weather")); assertEquals("Yes. Rain around 3 PM.", ask("do i need an umbrella")); assertEquals("Tomorrow: sunny, 43° to 64°.", ask("what's the weather tomorrow"))
        assertTrue(ask("when is sunset", w = null)!!.startsWith("The sun sets at 4:5")); assertNull("nothing made up without a forecast", ask("will it rain", w = null)); assertEquals("Full moon tonight.", ask("is it a full moon", at(20, d = 23)))
    }
    @Test fun theSunRisesWhenItDoes() {
        fun near(t: Long?, h: Int, m: Int, d: Int, mo: Int) = assertTrue("${t?.let { java.util.Date(it) }}", abs(t!! - at(h, m, d, mo)) < 5 * 60_000L)
        SkyMath.day(at(12), spot, la).let { (r, s) -> near(r, 6, 57, 28, 12); near(s, 16, 52, 28, 12) }; SkyMath.day(at(12, d = 21, mo = 6), spot, la).let { (r, s) -> near(r, 5, 42, 21, 6); near(s, 20, 8, 21, 6) }
        assertEquals("no sunset in a polar summer", null to null, SkyMath.day(at(12, d = 21, mo = 6), Spot2(78.0, 15.0), ZoneId.of("Europe/Oslo"))); assertEquals(0.0, SkyMath.sun(at(11, 54), spot).past, 2.0)
    }
    @Test fun theMoonIsTheRealOne() { assertEquals(0.5f, SkyMath.phase(at(17, 28, d = 23)), 0.02f); SkyMath.phase(at(16, 52, d = 8)).let { assertTrue("$it", it < 0.02f || it > 0.98f) }
        // A full moon comes up about when the sun goes down.
        assertEquals(0.0, SkyMath.moon(at(16, 50, d = 23), spot).high, 9.0) }
    @Test fun theSkyOverHomeFollows() {
        val noon = HomeSky.of(at(12), spot, null); assertEquals(1f, noon.heaven.sun, 0f); assertEquals(0f, noon.rain, 0f); val seat = HomeSky.seat(noon.sun); assertTrue("$seat", seat.y < 0.3f && seat.x in 0.6f..0.76f)
        assertTrue(HomeSky.seat(SkyMath.sun(at(8), spot)).x < 0.56f); assertTrue(HomeSky.seat(SkyMath.sun(at(16), spot)).x > 0.8f); assertEquals(0f, HomeSky.of(at(23), spot, null).heaven.sun, 0f)
        assertEquals(0.75f, HomeSky.of(at(16), spot, w).rain, 0f); assertEquals(0f, HomeSky.of(at(20), spot, w).rain, 0f)
    }
    @Test fun onlyTheRoundedPlaceLeaves() { val u = WeatherTalk.url(34.05223, -118.24368); assertTrue(u, "latitude=34.05&longitude=-118.24&" in u) }
}

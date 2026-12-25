package app.ultimate

import app.ultimate.keeps.KeepTalk
import app.ultimate.keeps.Keepsake
import app.ultimate.keeps.SkyMath
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class KeepsakeTest {
    private val zone = ZoneId.of("America/Denver")
    private fun utc(s: String) = LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun here(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    @Test fun `the sun stands where it stood`() {
        // Equinox noon on the equator is overhead; midwinter noon in Greenwich is 90 - 51.48 - 23.44 degrees up; midnight is as far below.
        assertEquals(90.0, SkyMath.sun(utc("2026-03-20T12:07:30"), 0.0, 0.0), 1.0)
        assertEquals(15.1, SkyMath.sun(utc("2026-12-21T11:58:00"), 51.48, 0.0), 0.3)
        assertEquals(-61.96, SkyMath.sun(utc("2026-12-21T23:58:00"), 51.48, 0.0), 0.4)
        // Sunrise and sunset at Greenwich on 21 June 2026 are 03:43 and 20:21 UTC.
        assertEquals(-0.83, SkyMath.sun(utc("2026-06-21T03:43:00"), 51.48, 0.0), 0.5); assertEquals(-0.83, SkyMath.sun(utc("2026-06-21T20:21:30"), 51.48, 0.0), 0.5)
    }
    @Test fun `the moon has its real shape`() {
        assertEquals(0.5f, SkyMath.moon(utc("2026-12-24T01:28:00")), 0.02f); assertEquals("full moon", SkyMath.moonName(SkyMath.moon(utc("2026-12-24T01:28:00"))))
        // A day either side it still looks full; four days on it doesn't.
        assertEquals("full moon", SkyMath.moonName(SkyMath.moon(utc("2026-12-25T04:40:00")))); assertEquals("waning moon", SkyMath.moonName(SkyMath.moon(utc("2026-12-28T04:40:00"))))
        // The total eclipse of 12 August 2026 was at new moon.
        val p = SkyMath.moon(utc("2026-08-12T17:37:00")); assertTrue("$p", p < 0.025f || p > 0.975f)
    }
    @Test fun `it comes back on its day, the longest ago first`() {
        val now = here("2027-12-25T11:00:00")
        val year = Keepsake(here("2026-12-25T20:10:00"), note = "Everyone laughing"); val month = Keepsake(here("2027-11-25T09:00:00"), place = "Work"); val week = Keepsake(here("2027-12-18T09:00:00"))
        assertEquals("A year ago today: \u201cEveryone laughing\u201d Want to see it?", KeepTalk.back(listOf(week, month, year), now, zone)!!.text)
        assertEquals("A month ago today you kept a moment, at Work. Want to see it?", KeepTalk.back(listOf(week, month), now, zone)!!.text)
        assertEquals("A week ago today you kept a moment. Want to see it?", KeepTalk.back(listOf(week), now, zone)!!.text)
        assertNull(KeepTalk.back(listOf(Keepsake(now), Keepsake(here("2027-12-20T09:00:00"))), now, zone))
    }
    @Test fun `it only says what it has`() {
        assertEquals("Got it. I'm keeping this one.", KeepTalk.kept(Keepsake(1)))
        assertEquals("Got it. I'm keeping this one, with \u201cNight Drive\u201d and your heart at 72.", KeepTalk.kept(Keepsake(1, song = "Night Drive \u00b7 Someone", bpm = 72)))
    }
    @Test fun `a place you named is known the next time, near it and not far`() {
        val a = Keepsake(1, place = "The lake", lat = 40.0, lon = -105.0)
        assertEquals("The lake", KeepTalk.named(listOf(a), 40.0008, -105.0)); assertNull(KeepTalk.named(listOf(a), 40.003, -105.0)); assertNull(KeepTalk.named(listOf(a.copy(place = "")), 40.0, -105.0))
    }
    @Test fun `it is read back as it was written`() {
        val k = Keepsake(5, "a \"note\"", "Home", 40.1, -105.2, 81, "Song \u00b7 One", "walking", "Carts", listOf(0, 50, 100)); assertEquals(k, Keepsake.of(JSONObject(k.json().toString()))); assertEquals(Keepsake(6), Keepsake.of(JSONObject(Keepsake(6).json().toString())))
    }
}

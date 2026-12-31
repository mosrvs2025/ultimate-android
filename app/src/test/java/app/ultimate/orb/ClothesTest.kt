package app.ultimate.orb

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ClothesTest {
    @Test fun clothesSwingAndComeToRest() {
        val s = Sway(); repeat(20) { assertTrue(s.step(1f, 0f, 0f, 0f, 1 / 60f)) }; assertTrue("${s.hat}", s.hat < -5f); assertTrue("${s.hang}", s.hang > 8f); assertTrue(s.blowX < -0.4f); assertTrue(s.whirl > 0f)
        s.step(0f, 0f, 1f, 0f, 1 / 60f); s.step(0f, 0f, 0.9f, 0f, 1 / 60f); assertTrue("a hit makes the hat hop", s.lift > 0f)
        var n = 0; while (s.step(0f, 0f, 0f, 0f, 1 / 60f)) assertTrue("never rests", ++n < 600); assertEquals(0f, s.hat, 0f); assertEquals(0f, s.lift, 0f)
    }
    @Test fun nothingFliesOffHim() { val s = Sway(); val r = kotlin.random.Random(3); repeat(4_000) { s.step(r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2, r.nextFloat(), r.nextFloat() * 2 - 1, r.nextFloat() * 0.1f); assertTrue(kotlin.math.abs(s.hat) <= 34f && kotlin.math.abs(s.hang) <= 65f && s.lift in 0f..0.13f && s.blowX.isFinite()) } }
    @Test fun everyTrickEndsAsItBegan() { for (t in Trick.entries) { assertEquals(Pose.NONE, t.at(0f)); assertEquals(Pose.NONE, t.at(1f)); for (e in listOf(0.004f, 0.996f)) t.at(e).let { p -> assertTrue("$t $p", kotlin.math.abs(p.y) < 0.02f && kotlin.math.abs(p.lean) < 3f && p.wink < 0.1f) }; assertNotEquals(Pose.NONE, t.at(0.5f)) } }
    @Test fun tricksGoWithTheClothes() { fun of(n: String) = Trick.of(Style.SETS.first { it.first == n }.second)
        assertEquals(Trick.Blast, of("Astronaut")); assertEquals(Trick.Fly, of("Hero")); assertEquals(Trick.Magic, of("Wizard")); assertEquals(Trick.Tip, of("Cowboy")); assertEquals(Trick.Wiggle, of("Kitty")); assertEquals(Trick.Twirl, Trick.of(Style())) }
    @Test fun sunByDayMoonByNight() {
        val la = ZoneId.of("America/Los_Angeles"); fun at(m: Int, d: Int, h: Int, min: Int = 0) = Heaven.at(ZonedDateTime.of(2026, m, d, h, min, 0, 0, la))
        assertEquals(1f, at(12, 28, 12).sun, 0f); assertEquals(0f, at(12, 28, 22).sun, 0f); assertEquals(0f, at(12, 28, 3).sun, 0f); assertEquals("still light on a summer evening", 1f, at(6, 21, 19).sun, 0f); assertEquals("dark by then in winter", 0f, at(12, 21, 19).sun, 0f)
        assertTrue(at(12, 28, 16, 40).low > 0.6f); assertEquals(0f, at(12, 28, 12).low, 0f)
        // A full moon on 24 December 2026 and a new one on 9 December.
        assertEquals(0.5f, at(12, 23, 18).phase, 0.03f); assertTrue(at(12, 8, 17).phase.let { it < 0.03f || it > 0.97f })
    }
    @Test fun whereYouTouchHim() { assertEquals(Rack.Hat, Racks.part(0f, -0.4f)); assertEquals(Rack.Eyes, Racks.part(0.1f, 0f)); assertEquals(Rack.Mouth, Racks.part(0f, 0.14f)); assertEquals(Rack.Neck, Racks.part(0f, 0.36f)); assertEquals(Rack.Body, Racks.part(0.42f, 0.05f)); assertNull(Racks.part(0.7f, 0f)) }
    @Test fun roundTheRack() { val l = Racks.of(Rack.Hat, Style()); assertEquals("Cap", Racks.next(l, 1)!!.name); assertEquals(Topper.entries.last().label, Racks.next(l, -1)!!.name); assertEquals("a mix starts at the first", "No outfit", Racks.next(Racks.of(Rack.Sets, Style(Paint.Lava, Topper.Bunny)), 1)!!.name) }
    @Test fun youCanAskForTheMoon() { assertEquals(Paint.Heaven, DressTalk.read("turn into the moon")?.paint); assertEquals(Neck.Jetpack, DressTalk.read("put on your jetpack")?.neck); assertEquals("Astronaut", DressTalk.read("dress up as an astronaut")?.set) }
}

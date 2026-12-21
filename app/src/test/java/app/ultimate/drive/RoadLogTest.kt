package app.ultimate.drive

import app.ultimate.ask.AskRow
import app.ultimate.ask.RoadAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone
import kotlin.math.sin

/** The drive log, with made-up drives. */
class RoadLogTest {
    private val t0 = 1_800_000_000_000L
    private fun trip(start: Long, min: Int = 10, m: Double = 8_000.0, stopped: Long = 60_000) = Trip(start, start + min * 60_000L, m, 500_000, stopped, 25f, 3, 0, 0, 0, 0, 0, 0, listOf(39.0 to -76.0, 39.05 to -76.0))
    private fun bump(at: Long, lat: Double, g: Float = 0.6f) = RoadEvent(RoadEventKind.Bump, at, lat, -76.0, g, 12f)

    /** Feeds [s] seconds at 50 Hz, phone upright (gravity along y), with [push] m/s² at each moment. */
    private fun feel(b: RoadBump, s: Int, mps: Float?, push: (Int) -> Triple<Float, Float, Float>): List<Float> { b.gravity(0f, 9.81f, 0f); return (0 until s * 50).mapNotNull { i -> val (x, y, z) = push(i); b.sample(1_000_000L + i * 20, x, y, z, mps) } }

    @Test fun feelsAPotholeButNotTheRestOfDriving() {
        val road = { i: Int -> (sin(i * 1.7) * 0.6).toFloat() }
        val hit = feel(RoadBump(), 20, 13f) { i -> Triple(0f, if (i in 600..603) 9f else road(i), 0f) }
        assertEquals(1, hit.size); assertEquals(9f / 9.81f, hit[0], 0.01f)
        assertTrue("cornering and braking push sideways", feel(RoadBump(), 20, 13f) { i -> Triple(if (i > 500) 7f else 0f, road(i), if (i in 700..800) -8f else 0f) }.isEmpty())
        assertTrue("picked up at a light", feel(RoadBump(), 20, 0f) { i -> Triple(0f, if (i in 600..620) 9f else 0f, 0f) }.isEmpty())
        assertTrue("no speed, no guess", feel(RoadBump(), 20, null) { i -> Triple(0f, if (i in 600..603) 9f else 0f, 0f) }.isEmpty())
    }

    @Test fun aLooseHolderIsNotAThousandPotholes() {
        val hits = feel(RoadBump(), 60, 13f) { i -> Triple(0f, (sin(i * 1.7) * 5).toFloat(), 0f) }
        // It may count one or two while it learns how much this holder shakes.
        assertTrue("${hits.size}", hits.size <= 3)
    }

    @Test fun theSameHoleOnThreeDrivesIsOneBadSpot() {
        val trips = listOf(trip(t0), trip(t0 + 86_400_000), trip(t0 + 2 * 86_400_000))
        val all = trips.mapIndexed { i, t -> bump(t.startMs + 60_000, 39.02 + i * 0.00008, 0.5f + i * 0.3f) } + bump(t0 + 120_000, 39.03, 1.4f)
        val s = RoadMath.spots(all, trips)
        assertEquals(2, s.size); assertEquals(3, s[0].drives); assertEquals(1.1f, s[0].strongest, 0.01f)
        val r = RoadMath.report(s, TimeZone.getTimeZone("UTC"))
        assertTrue(r, "on 3 drives" in r && "maps?q=39.02008,-76.00000" in r)
        // The report never says where a drive began or ended.
        assertFalse("39.00000" in r || "39.05000" in r)
    }

    @Test fun saysWhatWasCuriousAndOnlyThat() {
        val trips = listOf(trip(t0 + 3 * 86_400_000, 22, stopped = 9 * 60_000L)) + (0..2).map { trip(t0 + it * 86_400_000L) }.reversed()
        val last = trips[0]; val b = last.startMs
        val all = listOf(bump(t0 + 60_000, 39.02), bump(b + 60_000, 39.02, 1.3f), bump(b + 70_000, 39.021), bump(b + 80_000, 39.022), bump(b + 90_000, 39.023), RoadEvent(RoadEventKind.SuddenStop, b + 200_000, 39.03, -76.0, 0f, 15f))
        val c = RoadMath.curious(last, all, trips, RoadSignals(b, 41, listOf("Dad's hotspot")), true).map { it.first }
        for (w in listOf("Sudden stop", "34 mph", "Hardest bump", "hit on 2 drives", "Rough stretch: 4 bumps", "12 min longer", "Stood still for 9 min", "Dad's hotspot", "41 Wi-Fi")) assertTrue("$w in $c", c.any { w in it })
        assertTrue(RoadMath.curious(trip(t0), emptyList(), listOf(trip(t0)), null, true).isEmpty())
    }

    @Test fun onlyNetworksThatComeAlongAreNamed() {
        val r = RoadRadio()
        repeat(6) { i -> r.seen(i * 20_000L, 39.0 + i * 0.004, -76.0, "car", "My car"); r.seen(i * 20_000L, 39.0 + i * 0.004, -76.0, "shop$i", "Shop $i") }
        repeat(3) { r.seen(it * 20_000L, 39.0 + it * 0.001, -76.0, "near", "House") }
        assertEquals(8, r.count); assertEquals(listOf("My car"), r.travelling())
    }

    @Test fun survivesTheFile() {
        val e = bump(t0, 39.12345, 1.25f); assertEquals(e, RoadEvent.decode(e.encode()))
        val s = RoadSignals(t0, 12, listOf("A", "B")); assertEquals(s, RoadSignals.decode(s.encode()))
        assertNull(RoadEvent.decode("rubbish")); assertNull(RoadSignals.decode(e.encode())); assertNull(RoadEvent.decode(s.encode()))
    }

    @Test fun answersQuestionsAboutADrive() {
        val trips = listOf(trip(t0 + 86_400_000), trip(t0)); val b = trips[0].startMs
        val all = listOf(bump(t0 + 60_000, 39.02), bump(b + 60_000, 39.02, 1.3f), bump(b + 200_000, 39.04))
        val opened = mutableListOf<String>(); val a = RoadAnswers(true, { "Today" }, { "3 pm" })
        fun ask(q: String, clips: List<Pair<Long, String>> = emptyList()) = a.answer(q, trips.take(1), trips, all, emptyList(), clips, "on your last drive", false, { la, _, _ -> opened += "map $la" }, { opened += it }, { opened += it }, AskRow("more") {})
        val bumps = ask("where were the bumps on my last drive")
        assertEquals("2 bumps on your last drive", bumps.title); assertEquals("Big bump, hit on 2 drives", bumps.rows[0].title)
        bumps.rows[0].run(); assertTrue(opened.last().startsWith("map 39.02")); bumps.more!!.run(); assertTrue("Big bump" in opened.last())
        val c = ask("anything curious", listOf(b + 30_000 to "content://clip")); assertEquals("${c.rows.size} things stood out", c.title); c.rows.first { "Hardest" in it.title }.run(); assertEquals("content://clip", opened.last())
        assertEquals("5.0 mi on your last drive", ask("how far did i drive").title)
        assertEquals("No hard braking on your last drive", ask("did i brake hard").title)
    }
}

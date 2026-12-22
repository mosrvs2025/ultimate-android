package app.ultimate.timeline

import app.ultimate.drive.Trip
import app.ultimate.health.HealthDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import java.util.TimeZone

/** A made-up month, with things planted in it to find, and months of pure chance where nothing should be. */
class DeepFindingsTest {
    private val utc = TimeZone.getTimeZone("UTC"); private val H = 3_600_000L; private val D = 24 * H
    private val today = 20_030L; private val now = today * D + 18 * H

    /** Late nights every other day, and short sleep and few steps after them. */
    private fun planted(): Triple<List<Moment>, List<HealthDay>, List<Trip>> {
        val r = Random(3); val m = ArrayList<Moment>(); val h = ArrayList<HealthDay>(); val t = ArrayList<Trip>()
        for (d in today - 30..today) {
            val day = d * D; val lateNight = d % 2 == 0L
            fun play(from: Long, min: Int, app: String, who: String) = m.add(Moment(Source.Watched, day + from, "x", who, app, end = day + from + min * 60_000L))
            play(20 * H, 40, "YouTube", "Chess Daily")
            // The night after day d: ends at 3 am or at 11 pm.
            if (lateNight) { play(D + H, 60, "YouTube", "Deep Space"); play(D + 2 * H, 60, "YouTube", "Deep Space") } else play(22 * H + 30 * 60_000, 30, "Suno", "")
            repeat(20 + r.nextInt(10)) { m.add(Moment(Source.Notification, day + 9 * H + it * 20 * 60_000L, "N$it", app = listOf("Mail", "Chat", "News")[it % 3])) }
            if (d == today - 9) repeat(60) { m.add(Moment(Source.Photo, day + 13 * H + it * 60_000L, "Camera", app = "Camera")) } else if (d % 2 == 1L) repeat(3) { m.add(Moment(Source.Photo, day + 13 * H + it, "Camera", app = "Camera")) }
            repeat(if (d < today - 15) 4 + r.nextInt(2) else 9 + r.nextInt(3)) { m.add(Moment(Source.Screenshot, day + 20 * H + it * 60_000L, "Screenshot")) }
            val afterLate = (d - 1) % 2 == 0L
            h += HealthDay(d, steps = (if (afterLate) 4_000L else 8_000L) + r.nextInt(900), sleepMin = (if (afterLate) 300L else 450L) + r.nextInt(30), restingHr = 58L + r.nextInt(3))
            if (d % 4 == 0L) t += Trip(day + 17 * H, day + 17 * H + 1_800_000, 16_000.0, 1_500_000, 300_000, 25f, 3, 0, 0, 0, 0, 1, 0, listOf(40.0 to -75.0, 40.1 to -75.1))
        }
        return Triple(m.filter { it.at <= now }.sortedBy { it.at }, h, t)
    }
    private fun say() = planted().let { (m, h, t) -> DeepFindings.find(m, h, t, now, zone = utc) }

    @Test fun findsWhatWasPlanted() {
        val all = say(); val s = all.map { it.finding.text }; s.forEach { println("DEEP $it") }
        assertTrue(s.any { it.startsWith("After more than") && "you walked more" in it })
        assertTrue(s.any { "you slept less" in it }); assertTrue(s.any { it.startsWith("Screenshots are up") })
        assertTrue(s.any { it.startsWith("Your most unusual day was") && "60 photos" in it }); assertEquals(today - 9, all.first { "unusual" in it.finding.text }.finding.day)
        assertTrue(s.any { it.startsWith("Deep Space is a night thing: 100%") }); assertTrue(s.any { it.startsWith("The last thing you play at night") })
        assertTrue(s.any { it == "All 7 drives ended at the same place." || "drives ended at the same place" in it })
    }

    /** The point of the strictness: thirty months of dice should produce next to no links and no changes. */
    @Test fun saysNothingAboutChance() {
        var links = 0; var changes = 0
        repeat(30) { seed ->
            val r = Random(seed + 100L); val m = ArrayList<Moment>(); val h = ArrayList<HealthDay>()
            for (d in today - 30..today) { val day = d * D
                repeat(10 + r.nextInt(30)) { m.add(Moment(Source.Notification, day + r.nextInt(24) * H, "N$it", app = "A${r.nextInt(3)}")) }
                repeat(2 + r.nextInt(12)) { m.add(Moment(Source.Screenshot, day + r.nextInt(24) * H, "Screenshot")) }
                repeat(1 + r.nextInt(6)) { m.add(Moment(Source.Clip, day + r.nextInt(24) * H, "c")) }
                val at = day + (21 + r.nextInt(6)) * H; m.add(Moment(Source.Watched, at, "x", "", "YouTube", end = at + (20 + r.nextInt(100)) * 60_000L))
                h += HealthDay(d, steps = 3_000L + r.nextInt(8_000), sleepMin = 280L + r.nextInt(220), restingHr = 55L + r.nextInt(10)) }
            DeepFindings.find(m, h, emptyList(), now, zone = utc).forEach { if (it.theme == Theme.Links) links++; if (it.finding.text.contains("% in the last")) changes++ }
        }
        println("CHANCE links=$links changes=$changes in 30 months"); assertTrue("links $links", links <= 4); assertTrue("changes $changes", changes <= 4)
    }

    @Test fun aNewPhoneSaysNothing() {
        assertTrue(DeepFindings.find(emptyList(), emptyList(), emptyList(), now, zone = utc).isEmpty())
        assertTrue(DeepFindings.find(planted().first.filter { it.at > now - 2 * D }, emptyList(), emptyList(), now, zone = utc).none { it.theme == Theme.Links || it.theme == Theme.Changes })
    }

    @Test fun reportLeadsWithItAndLeavesOutWhatYouSwitchOff() {
        val (m, _, _) = planted(); val deep = say()
        val text = AboutMe.build(m, listOf("You unlocked your phone about 80 times a day."), listOf("Chrome"), now, zone = utc, deep = deep); println(text)
        assertTrue(text.indexOf("## What goes together") in 1 until text.indexOf("## Daily rhythm")); assertTrue("doesn't show that one causes" in text)
        val without = AboutMe.build(m, emptyList(), emptyList(), now, zone = utc, deep = deep.filter { !it.health && !it.drives }); assertFalse("steps" in without || "sleep" in without || "drives" in without)
        assertEquals("a number is said once", 1, Regex("You took \\d+ photos").findAll(text).count()); assertTrue(text, "60 of them on one Friday" in text); assertFalse("## Photos" in text)
    }

    @Test fun savedPicturesAreNotTheCamera() {
        val m = (0 until 12).map { Moment(Source.Photo, now - it * D, "Art", app = "Art") } + (0 until 12).map { Moment(Source.Photo, now - it * D, "Camera", app = "Camera") }
        assertTrue(DeepFindings.find(m, emptyList(), emptyList(), now, zone = utc).any { it.finding.text == "12 pictures were saved by apps, most in Art (12). Your own camera took 12." })
        assertTrue(TimelineMath.insights(m, now, utc).any { it.startsWith("You took 12 photos") })
    }
}

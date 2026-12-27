package app.ultimate.health

import app.ultimate.air.BodyPose
import app.ultimate.air.CoachBuzz
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.PI
import kotlin.math.cos

class GhostTest {
    @get:Rule val tmp = TemporaryFolder()
    private val B = BodyPose
    /** Somebody standing at [x], hips going down by [down]. */
    private fun body(x: Float, down: Float, size: Float = 1f): BodyPose { val p = MutableList(33) { Triple(0f, 0f, 0f) }; fun set(i: Int, dx: Float, y: Float) { p[i] = Triple(x + dx * size, 0.6f + (y - 0.6f) * size, 0.9f) }
        set(B.L_SHOULDER, 0.08f, 0.35f + down); set(B.R_SHOULDER, -0.08f, 0.35f + down); set(B.L_HIP, 0.05f, 0.6f + down); set(B.R_HIP, -0.05f, 0.6f + down); set(B.L_KNEE, 0.06f, 0.75f + down / 2); set(B.R_KNEE, -0.06f, 0.75f + down / 2); set(B.L_ANKLE, 0.05f, 0.9f); set(B.R_ANKLE, -0.05f, 0.9f); return BodyPose(p, 0) }
    private fun set(reps: Int, every: Long, depth: Float = 0.95f, id: String = "a", ex: Exercise = Exercise.SQUAT): Ghost { val r = GhostRecorder(ex, 1_000); val ms = reps * every
        for (t in 0..ms step 40) { r.sample(1_000 + t, body(0.5f, 0.1f * (1 - cos(2 * PI * t / every).toFloat()) / 2), false); if (t > 0 && t % every < 40) r.rep(1_000 + t, depth) }; return r.done(id, 5, ms) }

    @Test fun aSetIsKeptAndDoneAgainAtItsOwnPace() {
        val g = set(6, 2_000); assertEquals(6, g.score); val back = Ghost.read(g.text())!!; assertEquals(g, back); assertNull(Ghost.read("junk")); assertNull(Ghost.read(g.text().dropLast(3)))
        assertEquals(0, back.repsAt(1_900)); assertEquals(3, back.repsAt(6_100)); fun hip(t: Long) = back.bodyAt(t)!![B.L_HIP - B.L_SHOULDER]!!.second
        assertEquals("up", 0.6f, hip(2_000), 0.02f); assertEquals("down", 0.7f, hip(3_000), 0.02f); assertEquals("in between it moves smoothly", 0.65f, hip(2_500), 0.02f); assertNull(back.bodyAt(12_500)); assertTrue(g.text().length < 10_000)
    }
    @Test fun aLateLookDoesNotSpeedItUp() { val r = GhostRecorder(Exercise.SQUAT, 0); r.sample(0, body(0.5f, 0f), false); r.sample(1_000, body(0.5f, 0.1f), false); val g = r.done("a", 0, 1_000); assertEquals(9 * MotionStrip.WIDTH, g.frames.length) }
    @Test fun itStandsBesideYouAsLargeAsYouAre() {
        val g = Stand.body(body(0.5f, 0f), false); val from = Stand.of(g)!!; assertFalse(from.lying); val you = Stand.of(body(0.3f, 0f, 0.8f), false)!!
        val out = GhostPlace.beside(g, from, you); val at = Stand.of(out)!!; assertEquals(you.torso, at.torso, 0.005f); assertTrue("on the side with room", at.x > you.x + 0.15f); assertEquals(you.y, at.y, 0.01f); assertTrue(GhostPlace.beside(g, from, you.copy(x = 0.7f)).filterNotNull().all { it.first < 0.7f })
        val floor = you.copy(lying = true); assertEquals(floor.x, Stand.of(GhostPlace.beside(g, from, floor))!!.x, 0.01f); assertTrue(Stand.of(GhostPlace.beside(g, from, floor))!!.y < floor.y)
        assertNull("no body, no place", Stand.of(List(Ghost.POINTS) { null }))
    }
    /** A whole race: [mine] is when each of your reps is done. */
    private fun race(g: Ghost, mine: List<Long>, depth: Float = 0.95f): List<Pair<Long, GhostRace.Said>> { val r = GhostRace(g); var n = 0; val out = ArrayList<Pair<Long, GhostRace.Said>>()
        for (t in 0..(mine.last() + 1_000) step 40) { val rep = n < mine.size && t >= mine[n]; if (rep) n++; r.feed(n, t, if (rep) depth else null)?.let { out += t to it } }; return out }
    @Test fun itSaysWhenYouPassItAndWhenItIsBeaten() {
        val said = race(set(10, 2_000), (1..12).map { it * 1_700L }).map { it.second.words }; assertEquals("You're ahead.", said.first()); assertTrue("$said", said.contains("That's your best. One more.")); assertEquals("New best!", said.last()); assertEquals(1, said.count { it == "New best!" })
    }
    @Test fun itSaysWhenYouFallBehindButDoesNotNag() {
        val said = race(set(15, 2_000), (1..10).map { it * 2_900L }); assertEquals("Two behind.", said.first().second.words); assertEquals(CoachBuzz.Behind, said.first().second.buzz); assertEquals("once is enough", 1, said.count { it.second.buzz == CoachBuzz.Behind }); assertTrue(said.zipWithNext().all { (a, b) -> b.first - a.first >= GhostRace.QUIET })
    }
    @Test fun keepingPaceIsQuiet() = assertTrue(race(set(12, 2_000), (1..10).map { it * 2_000L + 300 }).isEmpty())
    @Test fun itNoticesWhenItWentFurther() { val said = race(set(12, 2_000), (1..9).map { it * 2_000L + 300 }, 0.78f).map { it.second.words }; assertEquals(listOf("You went further last time."), said) }
    @Test fun holdingAPlankIsRacedInSeconds() {
        val g = Ghost("p", Exercise.PLANK, 0, 40_500, emptyList(), ""); assertEquals(40, g.score); val r = GhostRace(g); assertNull(r.feed(30, 30_000, null)); assertEquals("10 s to your best", r.gap()); assertNull(r.feed(40, 40_000, null)); assertEquals(CoachBuzz.Best, r.feed(41, 41_000, null)?.buzz); assertEquals("Past your best", r.gap()); assertNull(r.feed(50, 50_000, null))
    }
    @Test fun onlyABetterSetTakesItsPlace() {
        val s = GhostStore(tmp.root.resolve("ghosts")); assertNull(s.of(Exercise.SQUAT)); assertFalse("nothing counted", s.offer(set(0, 2_000))); assertTrue(s.offer(set(8, 2_000, id = "a"))); assertFalse(s.offer(set(7, 1_000, id = "b"))); assertFalse(s.offer(set(8, 2_500, id = "c"))); assertTrue("faster", s.offer(set(8, 1_500, id = "d"))); assertTrue(s.offer(set(9, 3_000, id = "e")))
        assertEquals("e", s.of(Exercise.SQUAT)?.id); assertNull(s.of(Exercise.LUNGE)); s.forget("a"); assertNotNull(s.of(Exercise.SQUAT)); s.forget("e"); assertNull(s.of(Exercise.SQUAT))
    }
    @Test fun theWatchUnderstandsEveryWord() { CoachBuzz.entries.forEach { assertEquals(it, CoachBuzz.read(it.wire())) }; assertNull(CoachBuzz.read("coach:Dance")); assertNull(CoachBuzz.read("wand:on")) }
}

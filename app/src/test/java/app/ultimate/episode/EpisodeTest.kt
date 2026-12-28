package app.ultimate.episode

import app.ultimate.journal.JournalPage
import app.ultimate.keeps.Keepsake
import app.ultimate.shift.Shift
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** A day told as a film: in order, true, and nothing where there is nothing. */
class EpisodeTest {
    private val zone = ZoneId.of("America/Los_Angeles"); private val day = LocalDate.of(2026, 3, 2); private fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val shift = Shift(at(9), at(13), minutes = List(240) { 40 }); private val page = JournalPage(1, at(20), "# Rain\nWalked home with Sam. #walks\n- [ ] milk", 4)

    @Test fun `an empty day has no episode`() { assertEquals(emptyList<Scene>(), Episode.of(DayFacts(day), zone)); assertEquals(emptyList<Scene>(), Episode.of(DayFacts(day, listOf(Shift(at(9), at(9, 3)) to null)), zone)) }

    @Test fun `it goes by the clock, from an opening to an ending`() {
        val s = Episode.of(DayFacts(day, listOf(shift to null), listOf(Keepsake(at(11), "Sunny bench", bpm = 88)), listOf(Shot("a", at(8)), Shot("v", at(15), 9_000)), listOf(page), listOf(page)), zone)
        assertEquals(listOf("open", "a", "steps${at(9)}", "kept${at(11)}", "v", "page1", "end"), s.map { it.id }); assertEquals("Episode 61", (s[0] as Scene.Open).title); assertEquals(at(8), s[0].at); assertTrue(s.zipWithNext().all { (a, b) -> a.at <= b.at }); assertEquals(s.size, s.map { it.id }.toSet().size)
        assertTrue("4 h at work, and 9,600 steps." in s[2].say); assertTrue("Your heart was at 88." in s[3].say); assertEquals("Rain. Walked home with Sam.", (s[5] as Scene.Written).words); assertFalse("one star isn't a constellation", "stars" in s.last().say)
        assertEquals("the same day tells the same story", s, Episode.of(DayFacts(day, listOf(shift to null), listOf(Keepsake(at(11), "Sunny bench", bpm = 88)), listOf(Shot("a", at(8)), Shot("v", at(15), 9_000)), listOf(page), listOf(page)), zone))
    }

    @Test fun `counted runs are told as about, and steps when there are none`() {
        fun say(vararg r: Pair<String, Int>) = Episode.of(DayFacts(day, listOf(shift to Walked(List(10) { Walked.Dot(at(9) + it, it.toFloat(), 0f, 0) }, r.toList()))), zone)[1]
        assertTrue("About 12 runs of pushing carts." in say("Pushing carts" to 12).say); assertTrue("About 1 run of" in say("Pushing carts" to 1).say); assertTrue(say() is Scene.Steps)
    }

    @Test fun `a hundred photos become a few, spread over the day`() {
        val s = Episode.of(DayFacts(day, shots = List(100) { Shot("p$it", at(8) + it * 60_000L) }), zone).filterIsInstance<Scene.Picture>(); assertEquals(Episode.PICTURES, s.size); assertEquals("p0", s.first().id); assertEquals("p99", s.last().id); assertEquals(1, s.count { it.say.isNotEmpty() })
        assertEquals(listOf(1, 3), Episode.spread(listOf(1, 2, 3), 2)); assertEquals(listOf(1), Episode.spread(listOf(1, 2), 1))
    }

    @Test fun `long pages are cut at a sentence, and scenes wait for the voice`() {
        val q = Episode.quote(JournalPage(1, 0, "This is a sentence that is long enough to stop at. " + "And on it goes ".repeat(30))); assertEquals("This is a sentence that is long enough to stop at.", q); assertTrue(Episode.quote(JournalPage(1, 0, "word ".repeat(90))).let { it.length <= 171 && it.endsWith("\u2026") })
        val k = Scene.Kept(Keepsake(1), "Hi."); assertEquals(4.5f, Episode.seconds(k, 1f)); assertEquals(9.1f, Episode.seconds(k, 8f), 0.001f)
    }

    @Test fun `the voice fits the film's sound`() {
        val a = FloatArray(24_000) { 0.5f }; assertEquals(48_000, Pcm.turn(a, 24_000).size); val (b, r) = Pcm.read(Pcm.wav(Pcm.turn(a, 24_000), 2f))!!; assertEquals(Pcm.RATE, r); assertEquals(96_000, b.size); assertEquals(0f, b[1000], 0f); assertEquals(0.49f, b[40_000], 0.02f); assertEquals(0f, b[90_000], 0f); assertNull(Pcm.read(ByteArray(60)))
    }

    @Test fun `asking for it`() { val p = VoiceParser(emptyList()); listOf("play today's episode", "make an episode of my day", "today's episode", "turn my day into a movie", "make my episode").forEach { assertEquals(it, Say.Episode(), p.parse(it)) }; listOf("play yesterday's episode", "make an episode of yesterday").forEach { assertEquals(it, Say.Episode(true), p.parse(it)) }
        listOf("play some music", "play the next episode of the news", "what's today", "make this video smaller").forEach { assertFalse(it, p.parse(it) is Say.Episode) } }
}

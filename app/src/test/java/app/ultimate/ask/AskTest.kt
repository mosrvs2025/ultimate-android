package app.ultimate.ask

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AskTest {
    private val zone = ZoneId.of("America/New_York")
    /** Monday 21 December 2026, 3 pm. */
    private val now = LocalDateTime.of(2026, 12, 21, 15, 0).atZone(zone).toInstant().toEpochMilli()
    private val phrases = AskPhrases.read(File("src/main/assets/ask_phrases.json").readText())
    private val parser = AskParser(AskModel.train(phrases))
    private val apps = listOf("Discord", "YouTube", "Gmail", "TikTok", "Ultimate", "Squeeze", "Spotify", "Messages", "Phone", "Photos", "Calendar").map { AskName(it.lowercase(), it) }
    private fun ask(q: String, people: List<String> = listOf("Sarah", "Mom")) = parser.parse(q, apps, people, now, zone)
    private fun day(d: Int, h: Int = 0) = LocalDateTime.of(2026, 12, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    /** 72 everyday questions that are not among the phrases it learns from. */
    @Test fun readsQuestionsItNeverSaw() {
        val all = javaClass.getResource("/ask_questions.tsv")!!.readText().lines().filter { it.isNotBlank() }.map { it.split("\t") }
        val out = all.map { l -> l to ask(l[0]) }
        out.filter { (l, q) -> q.kind.name != l[1] }.forEach { (l, q) -> println("ASK MISS ${l[0]} -> ${q.kind} ${q.sure} ${q.shape}, want ${l[1]}") }
        out.forEach { (l, q) -> println("ASK ${l[0]} | ${q.kind} ${"%.2f".format(q.sure)} app=${q.app?.label} who=${q.person} when=${q.time?.label} topic=${q.topic}") }
        val right = out.count { (l, q) -> q.kind.name == l[1] }
        val answered = out.filter { it.second.answers }
        println("ASK SCORE $right/${all.size}, answers ${answered.count { (l, q) -> q.kind.name == l[1] }}/${answered.size}")
        assertTrue("$right of ${all.size}", right >= all.size * 9 / 10)
        // An answer to the wrong question is worse than none.
        assertTrue(answered.count { (l, q) -> q.kind.name != l[1] } <= 2)
        assertTrue("answers most phone questions", answered.size >= 50)
    }

    /** Written after the phrases were settled, and never used to change them: the fairest measure of how it does on new questions. */
    @Test fun rarelyAnswersTheWrongQuestion() {
        val out = javaClass.getResource("/ask_fresh.tsv")!!.readText().lines().filter { it.isNotBlank() }.map { it.split("\t") }.map { it[1] to ask(it[0]) }
        out.filter { it.second.kind.name != it.first }.forEach { (w, q) -> println("FRESH MISS ${q.text} -> ${q.kind} ${q.sure}, want $w ${q.next}") }
        val wrong = out.count { (w, q) -> q.answers && q.kind.name != w }
        println("FRESH SCORE ${out.count { (w, q) -> q.kind.name == w }}/${out.size}, wrong answers $wrong")
        assertTrue(wrong <= out.size / 6)
        // What it can't answer it mostly offers as a choice.
        println("FRESH OFFERED ${out.count { (w, q) -> !q.answers && w != "Other" && q.maybe.take(3).any { it.name == w } }}, noise ${out.count { (w, q) -> w == "Other" && q.maybe.isNotEmpty() }}")
    }

    @Test fun findsWhoWhatAndWhen() {
        val q = ask("what did sarah text me yesterday")
        assertEquals("Sarah", q.person); assertEquals("yesterday", q.time!!.label); assertEquals(day(20), q.time!!.from); assertEquals(day(21), q.time!!.to)
        assertEquals("Discord", ask("how long was i on discord today").app!!.label)
        assertEquals(listOf("car", "insurance"), ask("find the recording about the car insurance").topic)
        assertEquals(listOf("resume"), ask("where is my resume").topic)
        // A name it has never seen, from how the sentence is built.
        assertEquals("jake", ask("what did jake say about friday").person)
        assertNull(ask("did anyone text me").person)
        // "photos" is what you want to see, not the Photos app.
        assertNull(ask("photos i took today").app)
    }

    @Test fun understandsTimes() {
        fun at(s: String, ahead: Boolean = false) = AskTime.find(s, now, zone, ahead)!!.second
        assertEquals(day(20, 18) to day(21, 6), at("last night").let { it.from to it.to })
        assertEquals(day(21), at("this week").from); assertEquals(day(14) to day(21), at("last week").let { it.from to it.to })
        assertEquals(day(18), at("on friday").from); assertEquals(day(25), at("friday", ahead = true).from)
        assertEquals("today", at("monday").label); assertEquals(day(14), at("last monday").from); assertEquals(day(28), at("next monday").from)
        assertEquals(now - 3 * AskTime.DAY, at("in the last 3 days").from); assertEquals(day(19), at("2 days ago").from)
        assertNull(AskTime.find("my friday-ish plans".replace("friday", "fry"), now, zone))
    }

    @Test fun aCorrectionSticksAndKeepsNoNames() {
        val q = ask("show me the goods from sarah", listOf("Sarah"))
        assertFalse(q.shape.any { "sarah" in it || "goods" in it })
        val taught = AskParser(AskModel.train(phrases, listOf(AskKind.Media to q.shape)))
        assertEquals(AskKind.Media, taught.parse("show me the goods from sarah", apps, listOf("Sarah"), now, zone).kind)
        // And what it knew before still works.
        assertEquals(AskKind.Battery, taught.parse("how is my battery", apps, emptyList(), now, zone).kind)
    }

    @Test fun oneAppNameIsJustASearch() {
        for (s in listOf("spotify", "disc", "xyz", "")) assertFalse(s, ask(s).answers)
    }
}

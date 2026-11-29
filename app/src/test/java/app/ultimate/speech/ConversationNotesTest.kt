package app.ultimate.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notes picked from a transcript (never written by a model) and comparing against another transcript. Made-up conversation only. */
class ConversationNotesTest {
    private fun doc(vararg l: Pair<Long, String>, speakers: List<String> = emptyList(), who: List<Int?> = emptyList()) =
        TranscriptDoc("u", l.mapIndexed { i, (t, s) -> Line(t, t + 4_000, s, who.getOrNull(i)) }, speakers)

    // Two topics, a long pause between them, about three minutes each.
    private val call = doc(
        0L to "Let's start with the budget for the garden project this spring.",
        20_000L to "The budget covers soil, plants and the new garden shed.",
        60_000L to "What is the total budget for the garden?",
        90_000L to "We decided to keep the garden budget under two thousand.",
        130_000L to "I'll send the garden budget spreadsheet by Friday.",
        200_000L to "Now the school trip to the museum in May.",
        230_000L to "The museum trip needs a bus and two teachers.",
        260_000L to "Can you book the bus for the museum trip?",
        300_000L to "We agreed the museum trip is on the twelfth.",
        330_000L to "Okay.",
    )

    @Test fun everyNoteIsALineOfTheTranscriptWithItsTime() {
        val n = ConversationNotes.build(call)
        val all = n.keyPoints + n.quotes + n.questions + n.decisions + n.actions
        assertTrue(all.isNotEmpty())
        all.forEach { assertEquals(call.lines[it.line].text, it.text); assertEquals(call.lines[it.line].startMs, it.startMs) }
    }

    @Test fun questionsDecisionsAndActionsAreFoundByHowTheyAreWorded() {
        val n = ConversationNotes.build(call)
        assertEquals(listOf(2, 7), n.questions.map { it.line })
        assertEquals(listOf(3, 8), n.decisions.map { it.line })
        assertEquals(listOf(4, 7), n.actions.map { it.line })
    }

    @Test fun keyPointsCoverTheWholeConversationNotOneMinute() {
        val n = ConversationNotes.build(call, maxPoints = 4)
        assertTrue(n.keyPoints.size in 2..4)
        assertTrue("from both halves", n.keyPoints.any { it.startMs < 180_000 } && n.keyPoints.any { it.startMs >= 180_000 })
        assertFalse("filler is never a key point", n.keyPoints.any { it.text == "Okay." })
    }

    @Test fun chaptersSplitAtTheChangeOfTopic() {
        val ch = ConversationNotes.chapters(call)
        assertEquals(2, ch.size); assertEquals(5, ch[1].firstLine)
        assertTrue(ch[0].title.lowercase(), "garden" in ch[0].title.lowercase() || "budget" in ch[0].title.lowercase())
        assertTrue(ch[1].title.lowercase(), "museum" in ch[1].title.lowercase() || "trip" in ch[1].title.lowercase())
    }

    @Test fun askingFindsTheLinesThatAnswerWithTheirTimes() {
        val a = ConversationNotes.ask(call, "When is the museum trip?")
        assertTrue(a.isNotEmpty()); assertTrue(a.first().text.contains("museum"))
        assertEquals("nothing meaningful asked, nothing found", emptyList<ConversationNotes.Note>(), ConversationNotes.ask(call, "what is it?"))
    }

    @Test fun anEmptyTranscriptHasNoNotes() {
        val n = ConversationNotes.build(TranscriptDoc("u", emptyList()))
        assertTrue(n.chapters.isEmpty() && n.keyPoints.isEmpty() && n.actions.isEmpty())
    }

    // ---- comparing

    @Test fun srtVttAndBracketedLinesAreRead() {
        val srt = TranscriptCompare.parse("1\n00:00:01,000 --> 00:00:03,500\nAlex: Hello there\n\n2\n00:00:04,000 --> 00:00:06,000\nHow are you?\n")
        assertEquals(listOf(TranscriptCompare.Cue(1_000, 3_500, "Alex", "Hello there"), TranscriptCompare.Cue(4_000, 6_000, null, "How are you?")), srt)
        val vtt = TranscriptCompare.parse("WEBVTT\n\n00:01.000 --> 00:02.000\n<v Sam>Yes please\n")
        assertEquals(listOf(TranscriptCompare.Cue(1_000, 2_000, "Sam", "Yes please")), vtt)
        val plain = TranscriptCompare.parse("[0:05] Alex: First\n[1:02:03] Sam: Second")
        assertEquals(5_000L, plain[0].startMs); assertEquals(3_723_000L, plain[0].endMs); assertEquals("Sam", plain[1].speaker)
    }

    @Test fun wordSimilarityIsWordEditDistance() {
        assertEquals(1f, TranscriptCompare.similarity("Hello, there!", "hello there"), 0f)
        assertEquals(0.75f, TranscriptCompare.similarity("we meet on friday", "we meet on monday"), 0.001f)
        assertEquals(0f, TranscriptCompare.similarity("abc", "xyz"), 0f)
    }

    @Test fun differencesInWordsAndSpeakersAreFlaggedAndAgreementIsNot() {
        val ours = doc(0L to "We meet on Friday at noon", 5_000L to "Bring the slides please", speakers = listOf("Alex", "Sam"), who = listOf(0, 1))
        val theirs = listOf(
            TranscriptCompare.Cue(0, 4_000, "Alex", "We meet on Friday at noon"),
            TranscriptCompare.Cue(5_000, 9_000, "Alex", "Bring the slides please"),
            TranscriptCompare.Cue(10_000, 14_000, null, "Something we never heard"),
        )
        val d = TranscriptCompare.compare(ours, theirs)
        assertEquals(2, d.size)
        assertTrue("speaker attribution differs", d[0].speakerDiffers); assertEquals("Sam", d[0].ourSpeaker); assertEquals(1f, d[0].wordMatch, 0f)
        assertEquals("their line matches nothing we heard there", 0f, d[1].wordMatch, 0f)
    }
}

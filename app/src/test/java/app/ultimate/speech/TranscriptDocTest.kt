package app.ultimate.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Long files are transcribed whole, in bounded windows; transcripts are corrected and written out faithfully. */
class TranscriptDocTest {
    private val step = Chunker.WINDOW_MS

    /** Synthetic levels for [minutes] of talk: bursts of speech with pauses, all generated, no real recording involved. */
    private fun talk(minutes: Int, seed: Int = 1): FloatArray {
        val r = Random(seed); val n = (minutes * 60_000L / step).toInt()
        val out = FloatArray(n); var i = 0
        while (i < n) {
            val speak = 20 + r.nextInt(120); val pause = 3 + r.nextInt(25)
            for (k in 0 until speak) if (i + k < n) out[i + k] = 400f + r.nextInt(2000)
            i += speak
            for (k in 0 until pause) if (i + k < n) out[i + k] = 20f + r.nextInt(60)
            i += pause
        }
        return out
    }

    /** Runs the transcriber's window loop over [levels] exactly as Transcriber does, returning the chunks it would recognise. */
    private fun run(levels: FloatArray): Pair<List<LongRange>, Int> {
        val endMs = levels.size * step
        val out = mutableListOf<LongRange>(); var cursor = 0L; var windows = 0
        while (cursor < endMs) {
            windows++
            check(windows < 10_000) { "the loop must end" }
            val windowEnd = minOf(cursor + TranscribePlan.WINDOW_MS, endMs)
            val decodeEnd = minOf(windowEnd + TranscribePlan.OVERLAP_MS, endMs)
            val last = decodeEnd >= endMs
            val from = (cursor / step).toInt(); val to = (decodeEnd / step).toInt()
            val chunks = Chunker.split(levels.copyOfRange(from, to))
            val (kept, next) = TranscribePlan.keep(chunks, ((windowEnd - cursor) / step).toInt(), to - from, last)
            kept.forEach { out += (cursor + it.first * step) until (cursor + (it.last + 1) * step) }
            val n = cursor + next * step
            cursor = if (last || n <= cursor) endMs else n
        }
        return out to windows
    }

    @Test fun aThreeHourRecordingIsCoveredWholeWithNothingTwiceAndNothingSkipped() {
        val levels = talk(180)
        val (chunks, windows) = run(levels)
        // Every loud moment is inside exactly one chunk.
        val covered = IntArray(levels.size)
        chunks.forEach { c -> for (t in (c.first / step).toInt() until ((c.last + 1) / step).toInt()) covered[t]++ }
        for (t in levels.indices) {
            assertTrue("moment ${t * step} ms heard more than once", covered[t] <= 1)
            if (levels[t] >= 120f) assertEquals("speech at ${t * step} ms must be transcribed", 1, covered[t])
        }
        assertTrue("in order, no overlap", chunks.zipWithNext().all { (a, b) -> a.last < b.first })
        assertTrue("about one window per five minutes, not one huge decode: $windows", windows in 30..45)
        assertTrue("the last speech near the end is included", chunks.last().last >= (levels.size - 200) * step)
    }

    @Test fun recordingsJustOverTwentyMinutesAreNotCutAtTwenty() {
        val levels = talk(25, seed = 7)
        val (chunks, _) = run(levels)
        assertTrue("speech after 20 minutes is transcribed", chunks.any { it.first > 20 * 60_000L })
    }

    @Test fun aFileShorterThanOneWindowIsOneWindowAndSilenceGivesNothing() {
        val (chunks, windows) = run(talk(3))
        assertEquals(1, windows); assertTrue(chunks.isNotEmpty())
        val (none, _) = run(FloatArray(6000) { 30f })
        assertTrue(none.isEmpty())
    }

    @Test fun theWindowAlwaysMovesOnEvenWhenNothingIsKept() {
        val (kept, next) = TranscribePlan.keep(emptyList(), 3000, 3200, last = false)
        assertTrue(kept.isEmpty()); assertEquals(3000, next)
        val (_, cut) = TranscribePlan.keep(listOf(0 until 50, 2990 until 3060), 3000, 3200, last = false)
        assertEquals("a sentence crossing the window's end is finished, and the next window starts after it", 3060, cut)
        assertEquals(0.5f, TranscribePlan.progress(0, 1000, 250, 500, 0.5f), 0.001f)
    }

    private val doc = TranscriptDoc("content://x", listOf(
        Line(0, 2_000, "Hello there", confidence = 0.9f), Line(2_000, 5_000, "Shall we start, \"Sam\"?", confidence = 0.3f), Line(5_000, 9_000, "Yes, let's go."),
    ), speakers = listOf("Alex", "Sam"), engine = "Test", durationMs = 9_000)

    @Test fun correctionsAreMarkedAndNeverInventSpeakers() {
        val a = TranscriptEdit.setText(doc, 0, "Hello, there")
        assertTrue(a.lines[0].edited); assertFalse(a.lines[1].edited)
        assertEquals("the same text is no change", doc, TranscriptEdit.setText(doc, 0, "Hello there"))
        val b = TranscriptEdit.setSpeaker(doc, 1, 1)
        assertEquals(1, b.lines[1].speaker)
        assertEquals("a speaker that doesn't exist is refused", doc, TranscriptEdit.setSpeaker(doc, 1, 7))
        assertEquals(listOf("Alex", "Sam", "Speaker 3"), TranscriptEdit.addSpeaker(doc).first.speakers)
        assertEquals("Samantha", TranscriptEdit.renameSpeaker(doc, 1, " Samantha ").speakers[1])
        assertEquals(doc, TranscriptEdit.renameSpeaker(doc, 1, "  "))
    }

    @Test fun splittingDividesTheTimeAndJoiningKeepsTheLowerConfidence() {
        val s = TranscriptEdit.split(doc, 2, 4) // "Yes," | "let's go."
        assertEquals(4, s.lines.size); assertEquals("Yes,", s.lines[2].text); assertEquals("let's go.", s.lines[3].text)
        assertEquals(s.lines[2].endMs, s.lines[3].startMs); assertTrue(s.lines[2].endMs in 5_001..8_999)
        assertEquals("nothing on one side is no split", doc, TranscriptEdit.split(doc, 2, 0))
        val j = TranscriptEdit.mergeNext(doc, 0)
        assertEquals(2, j.lines.size); assertEquals(0L, j.lines[0].startMs); assertEquals(5_000L, j.lines[0].endMs); assertEquals(0.3f, j.lines[0].confidence!!, 0f)
        assertEquals("the last line has nothing to join", doc, TranscriptEdit.mergeNext(doc, 2))
    }

    @Test fun playbackFindsTheLineAndSearchFindsWords() {
        assertEquals(0, TranscriptEdit.lineAt(doc.lines, 0)); assertEquals(1, TranscriptEdit.lineAt(doc.lines, 2_000)); assertEquals(2, TranscriptEdit.lineAt(doc.lines, 8_999))
        assertNull(TranscriptEdit.lineAt(doc.lines, 9_000)); assertNull(TranscriptEdit.lineAt(emptyList(), 10))
        assertEquals(listOf(1), TranscriptEdit.search(doc, "START sam")); assertEquals(emptyList<Int>(), TranscriptEdit.search(doc, "  "))
        assertTrue(TranscriptEdit.uncertain(doc.lines[1])); assertFalse(TranscriptEdit.uncertain(doc.lines[2]))
    }

    @Test fun speakingTimeAddsUpOnlyLabelledLines() {
        val d = TranscriptEdit.setSpeaker(TranscriptEdit.setSpeaker(TranscriptEdit.setSpeaker(doc, 0, 0), 1, 1), 2, 0)
        assertEquals(mapOf(0 to 6_000L, 1 to 3_000L), TranscriptEdit.speakingTime(d))
        assertEquals(emptyMap<Int, Long>(), TranscriptEdit.speakingTime(doc))
    }

    @Test fun captionFormatsHaveExactTimesAndSpeakers() {
        val d = TranscriptEdit.setSpeaker(doc, 0, 0)
        val srt = TranscriptExport.write(d, TranscriptFormat.Srt)
        assertTrue(srt.startsWith("1\n00:00:00,000 --> 00:00:02,000\nAlex: Hello there\n\n2\n00:00:02,000 --> 00:00:05,000\n"))
        val vtt = TranscriptExport.write(d, TranscriptFormat.Vtt)
        assertTrue(vtt.startsWith("WEBVTT\n\n00:00:00.000 --> 00:00:02.000\n<v Alex>Hello there"))
        assertEquals("01:02:03,004", TranscriptExport.stamp(3_723_004, ','))
        assertEquals("1:02:03", TranscriptExport.clock(3_723_004)); assertEquals("2:05", TranscriptExport.clock(125_000))
    }

    @Test fun csvAndJsonEscapeWhatTheyMust() {
        val csv = TranscriptExport.write(doc, TranscriptFormat.Csv).lines()
        assertEquals("start_ms,end_ms,speaker,text,confidence,edited", csv[0])
        assertEquals("2000,5000,,\"Shall we start, \"\"Sam\"\"?\",0.300,false", csv[2])
        val json = TranscriptExport.write(doc, TranscriptFormat.Json)
        assertTrue(json.contains("\"text\":\"Shall we start, \\\"Sam\\\"?\""))
        assertTrue(json.contains("\"confidence\":null")); assertTrue(json.contains("\"speaker\":null"))
        assertEquals("\"a\\nb\\u0001\"", TranscriptExport.quote("a\nb\u0001"))
    }

    @Test fun textAndMarkdownSayWhatIsMissingAndWhatWasCorrected() {
        val partial = TranscriptEdit.setText(doc, 2, "Yes, let's begin.").copy(complete = false, coveredMs = 9_000, durationMs = 3_600_000)
        val md = TranscriptExport.write(partial, TranscriptFormat.Markdown, "Team call")
        assertTrue(md.startsWith("# Team call")); assertTrue(md.contains("Only the first 0:09 of 1:00:00 was transcribed.")); assertTrue(md.contains("Yes, let's begin. ✎"))
        assertEquals("[0:00] Hello there", TranscriptExport.write(doc, TranscriptFormat.Txt).lines()[0])
    }
}

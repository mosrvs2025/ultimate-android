package app.ultimate.speech

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A saved transcript reads back exactly (it uses Android's JSON reader, so it runs under Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranscriptCodecTest {
    @Test fun aTranscriptReadsBackExactly() {
        val d = TranscriptDoc("content://media/1", listOf(
            Line(0, 1_500, "Quotes \"and\" new\nlines", speaker = 1, confidence = 0.75f, edited = true), Line(1_500, 3_000, "Plain", speaker = null, confidence = null),
        ), speakers = listOf("Alex", "Sam"), engine = "Android on-device recogniser", language = "en-US", createdAt = 123, coveredMs = 3_000, durationMs = 7_200_000, complete = false)
        assertEquals(d, TranscriptCodec.decode(TranscriptExport.json(d)))
    }

    @Test fun damagedPartsAreSkippedNotFatal() {
        val got = TranscriptCodec.decode("""{"uri":"u","speakers":["A"],"lines":[{"startMs":0,"endMs":10,"text":"ok","speaker":5},{"text":"no times"},7]}""")
        assertEquals(1, got.lines.size); assertEquals(null, got.lines[0].speaker); assertEquals(true, got.complete)
    }
}

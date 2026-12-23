package app.ultimate

import app.ultimate.voice.Endpoint
import app.ultimate.voice.VoiceHelper
import app.ultimate.voice.VoiceWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VoicePartsTest {
    /** Loudness every 50 ms: [quiet] is the room or the road, [voice] the talking. */
    private fun run(quiet: Float, voice: Float, vararg parts: Pair<Boolean, Long>): Pair<Endpoint.Now, Long> {
        val e = Endpoint(); val r = Random(4); var at = 0L
        for ((talk, ms) in parts) repeat((ms / 50).toInt()) { at += 50; val db = (if (talk) voice else quiet) + r.nextFloat() * 5 - 2.5f; val n = e.hear(db, 50); if (n == Endpoint.Now.Done || n == Endpoint.Now.Nothing) return n to at }
        return e.now to at
    }

    @Test fun stopsSoonAfterYouDoInAQuietRoom() { val (n, at) = run(-60f, -28f, false to 500, true to 1_500, false to 4_000); assertEquals(Endpoint.Now.Done, n); assertTrue("$at", at in 2_800..3_200) }
    @Test fun andOverRoadNoise() { val (n, at) = run(-38f, -20f, false to 500, true to 1_500, false to 4_000); assertEquals(Endpoint.Now.Done, n); assertTrue("$at", at in 2_800..3_200) }
    @Test fun aBreathInTheMiddleIsNotTheEnd() { val (n, at) = run(-50f, -24f, false to 300, true to 800, false to 600, true to 800, false to 3_000); assertEquals(Endpoint.Now.Done, n); assertTrue("$at", at >= 3_300) }
    @Test fun givesUpWhenNobodySpeaks() { val (n, at) = run(-40f, -40f, false to 20_000); assertEquals(Endpoint.Now.Nothing, n); assertEquals(6_000L, at) }
    @Test fun neverListensForLong() { val (_, at) = run(-50f, -20f, false to 300, true to 60_000); assertTrue("$at", at <= 15_000) }

    @Test fun answersSoundLikeSpeech() {
        assertEquals("Parked 2 hours ago. Today at 3:10 PM, good to about 8 m.", VoiceWords.of("Parked 2 h ago", "Today at 3:10 PM · good to about 8 m"))
        assertEquals("1 mile, 25 miles an hour.", VoiceWords.of("1 mi · 25 mph"))
        assertEquals("Which one?", VoiceWords.of("Which one?"))
        assertEquals("1 minute 30 seconds", VoiceHelper.span(90)); assertEquals("10 minutes", VoiceHelper.span(600))
    }
}

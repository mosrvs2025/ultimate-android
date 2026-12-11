package app.ultimate

import app.ultimate.holo.HoloWords
import app.ultimate.holo.InkMind
import app.ultimate.holo.SqueezeBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class InkTest {
    private fun run(mind: InkMind, s: InkMind.Senses, ms: Long = 3000): InkMind.Pose { var p = mind.pose; var t = 0L; while (t < ms) { p = mind.step(s, 16); t += 16 }; return p }

    @Test fun calmWithNothingGoingOn() {
        val p = run(InkMind(), InkMind.Senses())
        assertEquals(InkMind.Mood.CALM, p.mood)
        assertTrue(p.reach < 0.01f && p.purr < 0.01f && p.squint < 0.01f && p.duck < 0.01f)
    }

    @Test fun aHandNearbyMakesItLeanInAndPurr() {
        val m = InkMind()
        val far = run(m, InkMind.Senses(handM = 0.35, handConfidence = 9.0, handSide = 1f))
        assertEquals(InkMind.Mood.CURIOUS, far.mood)
        assertTrue(far.lean > 0.5f); assertTrue(far.purr < 0.1f)
        val close = run(m, InkMind.Senses(handM = 0.08, handConfidence = 9.0, handSide = -1f))
        assertEquals(InkMind.Mood.PURRING, close.mood)
        assertTrue(close.reach > far.reach); assertTrue(close.purr > 0.9f); assertTrue(close.lean < -0.5f)
        // Taking the hand away settles it again.
        val gone = run(m, InkMind.Senses(), 4000)
        assertTrue(gone.reach < 0.05f && gone.purr < 0.05f)
    }

    @Test fun echoNoiseIsIgnored() {
        // Echo's confidence under about 5 is the room's own jitter, and NaN means nothing moved.
        assertTrue(run(InkMind(), InkMind.Senses(handM = 0.1, handConfidence = 2.0)).reach < 0.01f)
        assertTrue(run(InkMind(), InkMind.Senses(handM = Double.NaN, handConfidence = 9.0)).reach < 0.01f)
        assertTrue(run(InkMind(), InkMind.Senses(handM = 1.2, handConfidence = 9.0)).reach < 0.01f)
    }

    @Test fun brightLightOrASuddenFlashMakesItSquint() {
        assertEquals(InkMind.Mood.DAZZLED, run(InkMind(), InkMind.Senses(lux = 20000f)).mood)
        val m = InkMind()
        run(m, InkMind.Senses(lux = 80f), 20000)
        // A torch in a dim room: 80 → 600 lux is far below "bright" but eight times the room.
        assertTrue(run(m, InkMind.Senses(lux = 600f), 1500).squint > 0.8f)
        // Left on for a few minutes, it gets used to it.
        assertTrue(run(m, InkMind.Senses(lux = 600f), 240_000).squint < 0.05f)
        // An ordinary room doesn't.
        assertTrue(run(InkMind(), InkMind.Senses(lux = 300f)).squint < 0.01f)
    }

    @Test fun closingTheFoldHidesIt() {
        assertTrue(run(InkMind(), InkMind.Senses(hingeDeg = 90f)).duck < 0.01f)
        val half = run(InkMind(), InkMind.Senses(hingeDeg = 42f)).duck
        assertTrue(half in 0.4f..0.6f)
        val hid = run(InkMind(), InkMind.Senses(hingeDeg = 10f))
        assertTrue(hid.duck > 0.99f); assertEquals(InkMind.Mood.HIDING, hid.mood)
    }

    @Test fun itBreathesWithYourHeart() {
        assertEquals(InkMind.BREATH_REST_HZ, run(InkMind(), InkMind.Senses()).breathHz, 0.01f)
        // A fresh calm 72 bpm: about 18 breaths a minute.
        assertEquals(0.3f, run(InkMind(), InkMind.Senses(heartBpm = 72, heartAgeMs = 10_000), 15000).breathHz, 0.01f)
        // Racing heart: Ink slows to six a minute and says why.
        val racing = run(InkMind(), InkMind.Senses(heartBpm = 118, heartAgeMs = 10_000), 15000)
        assertEquals(InkMind.GUIDE_HZ, racing.breathHz, 0.01f); assertEquals(InkMind.Mood.SOOTHING, racing.mood)
        // An old reading is ignored.
        assertEquals(InkMind.BREATH_REST_HZ, run(InkMind(), InkMind.Senses(heartBpm = 118, heartAgeMs = 600_000), 15000).breathHz, 0.01f)
        val guide = run(InkMind(), InkMind.Senses(breatheGuide = true), 15000)
        assertEquals(InkMind.GUIDE_HZ, guide.breathHz, 0.01f); assertEquals(InkMind.Mood.BREATHING, guide.mood)
    }

    @Test fun guidedBreathIsFourSecondsInSixOut() {
        assertEquals(-1f, InkMind.guideBreath(0.0), 1e-4f)
        assertEquals(1f, InkMind.guideBreath(0.4), 1e-4f)
        assertEquals(-1f, InkMind.guideBreath(0.999999), 1e-3f)
        assertTrue(InkMind.inhaling(0.1)); assertTrue(!InkMind.inhaling(0.5))
        // At 0.1 Hz a breath lasts 10 s: in for 4, out for 6.
        assertEquals(4.0, InkMind.INHALE_SHARE / InkMind.GUIDE_HZ, 1e-3)
    }

    @Test fun squeezeBoxLoudnessFollowsTheFold() {
        val box = SqueezeBox()
        box.chord = SqueezeBox.Chord.C
        // Folding at 150°/s is a full push; holding still lets the bellows sag.
        var t = 0L; var deg = 90f
        repeat(30) { deg += 2.4f; t += 16; box.hinge(deg, t) }
        assertTrue("pressure ${box.pressure}", box.pressure > 0.9f)
        repeat(60) { t += 16; box.hinge(deg, t) }
        assertTrue(box.pressure < 0.1f)
        val loud = FloatArray(4410)
        repeat(30) { deg -= 2.4f; t += 16; box.hinge(deg, t) }
        repeat(10) { box.render(loud) }
        val peak = loud.maxOf { abs(it) }
        assertTrue("peak $peak", peak > 0.1f && peak <= 1f)
        // No chord, no sound.
        box.chord = null
        val quiet = FloatArray(4410); repeat(20) { box.render(quiet) }
        assertTrue(quiet.maxOf { abs(it) } < 0.01f)
        assertEquals(261.63, SqueezeBox.freq(60), 0.01)
    }

    @Test fun inkWordsSayWhatEachButtonDoes() {
        assertNull(HoloWords.inkTip(false, false, false, true, null))
        assertTrue(HoloWords.inkTip(true, false, false, true, null)!!.contains("nothing is recorded"))
        assertTrue(HoloWords.inkTip(false, true, false, true, 88)!!.contains("88 bpm"))
        assertTrue(HoloWords.inkTip(false, false, true, true, null)!!.contains("open and close"))
        assertTrue(HoloWords.inkTip(false, false, true, false, null)!!.contains("Hold a chord to play it"))
        InkMind.Mood.entries.forEach { assertTrue(InkMind.caption(it).isNotBlank()) }
    }
}

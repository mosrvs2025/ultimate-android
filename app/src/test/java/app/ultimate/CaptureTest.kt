package app.ultimate

import app.ultimate.capture.CaptureActivity
import app.ultimate.capture.CaptureLook
import app.ultimate.capture.CaptureMath
import app.ultimate.capture.Hear
import app.ultimate.capture.HoldBack
import app.ultimate.capture.Mixer
import app.ultimate.capture.Mode
import app.ultimate.capture.PauseClock
import app.ultimate.capture.Rewind
import app.ultimate.capture.SoundQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    @Test fun theVideoKeepsTheScreensShape() {
        assertEquals(1080 to 1256, CaptureMath.size(1856, 2160, 1080)) // the Fold, open
        assertEquals("never larger than the screen", 968 to 2376, CaptureMath.size(968, 2376, 1080))
        for ((w, h) in listOf(1856 to 2160, 968 to 2376, 1081 to 2399)) for (s in listOf(1440, 1080, 720)) CaptureMath.size(w, h, s).let { assertTrue("$it", it.first % 2 == 0 && it.second % 2 == 0) }
    }

    @Test fun pausesAreTakenOutOfPictureAndSoundAlike() {
        val p = PauseClock(); assertEquals(500L, p.map(500))
        p.pause(1_000); assertTrue(p.paused); assertNull(p.map(1_000)); assertEquals(999L, p.map(999)); p.resume(4_000); assertFalse(p.paused)
        assertNull("still nothing from the middle", p.map(2_500)); assertEquals(1_000L, p.map(4_000)); assertEquals(1_500L, p.map(4_500))
        p.pause(5_000); p.pause(5_500); p.resume(6_000); p.resume(7_000); assertEquals(2_000L, p.map(6_000))
    }

    @Test fun theEndCanBeCut() {
        fun run(upTo: Long, cut: Boolean): List<Long> { val h = HoldBack<Long>(1_800) { it }; val out = ArrayList<Long>(); for (t in 0..upTo step 100) { h.add(t); out += h.ready() }; return out + h.rest(cut) }
        assertEquals((0L..10_000 step 100).toList(), run(10_000, cut = false))
        assertEquals("the last 1.8 s are gone", 8_100L, run(10_000, cut = true).last())
        assertEquals("a tiny recording stays whole", 2_000L, run(2_000, cut = true).last())
    }

    @Test fun bothSoundsEndUpInOneTrack() {
        val mic = SoundQueue(8).apply { put(shortArrayOf(100, 200), 2) }; val phone = SoundQueue(8).apply { put(shortArrayOf(10, 20, 30, 40, 50, 60), 6) }; val out = ShortArray(6)
        Mixer.mix(mic, phone, 3, out); assertEquals("silence where the voice had nothing", listOf<Short>(110, 120, 230, 240, 50, 60), out.toList())
        Mixer.mix(SoundQueue(2).apply { put(shortArrayOf(30_000), 1) }, SoundQueue(2).apply { put(shortArrayOf(30_000, -30_000), 2) }, 1, out); assertEquals("too loud is clamped", listOf<Short>(32767, 0), out.take(2))
        Mixer.mix(null, null, 3, out); assertTrue(out.all { it == 0.toShort() })
        val q = SoundQueue(3).apply { put(shortArrayOf(1, 2, 3, 4), 4) }; assertEquals("late sound is dropped, not piled up", listOf<Short>(2, 3, 4, 0), List(4) { q.next() })
    }

    @Test fun itAsksOnlyForWhatItUses() {
        fun ask(m: Mode, l: CaptureLook) = CaptureActivity.needs(m, l).filter { "NOTIF" !in it }.map { it.substringAfterLast('.') }
        assertEquals(emptyList<String>(), ask(Mode.Screen, CaptureLook(hear = Hear.Nothing))); assertEquals(listOf("RECORD_AUDIO"), ask(Mode.Screen, CaptureLook()))
        assertEquals(listOf("CAMERA"), ask(Mode.Camera, CaptureLook(cameraSound = false))); assertEquals(listOf("RECORD_AUDIO", "CAMERA"), ask(Mode.Screen, CaptureLook(face = true)))
    }

    @Test fun readableNumbers() {
        assertEquals("0:07", CaptureMath.clock(7_900)); assertEquals("1:01:01", CaptureMath.clock(3_661_000)); assertEquals("48 MB", CaptureMath.size(48_300_000)); assertEquals("1.5 GB", CaptureMath.size(1_500_000_000))
        assertEquals(0f, CaptureMath.loud(ShortArray(64)), 0f); assertEquals(1f, CaptureMath.loud(ShortArray(64) { 30_000 }), 0f)
    }

    @Test fun aScreenRecordingIsSmallFromTheStart() {
        val normal = CaptureMath.minute(1080, 2652, 30, Hear.Me); assertTrue("$normal", normal in 10_000_000..20_000_000)
        assertTrue("the old format needs more", CaptureMath.bitrate(1080, 2652, 30, small = false) > CaptureMath.bitrate(1080, 2652, 30))
        val smooth = CaptureMath.bitrate(1080, 2652, 60).toDouble() / CaptureMath.bitrate(1080, 2652, 30); assertEquals(1.5, smooth, 0.01)
        assertEquals("a tiny picture still gets enough to read", 700_000, CaptureMath.bitrate(320, 480, 30))
        assertEquals("no sound, no bytes for it", CaptureMath.minute(1080, 2400, 30, Hear.Me) - 480_000, CaptureMath.minute(1080, 2400, 30, Hear.Nothing))
    }

    @Test fun anArrowPointsWhereItEnds() {
        fun at(x: Int, y: Int) = androidx.compose.ui.geometry.Offset(x.toFloat(), y.toFloat())
        val (l, r) = app.ultimate.capture.InkMath.head(at(0, 0), at(200, 0), 40f)
        assertTrue(l.x < 200 && r.x < 200); assertEquals(l.x, r.x, 0.01f); assertEquals(-l.y, r.y, 0.01f)
        val ink = app.ultimate.capture.Ink(androidx.compose.ui.graphics.Color.Red, true, listOf(at(5, 5), at(8, 5)))
        assertTrue("a slip is no arrow", !app.ultimate.capture.InkMath.keep(ink, 16f)); assertTrue("but it is a dot", app.ultimate.capture.InkMath.keep(ink.copy(arrow = false), 16f))
    }

    private data class P(val at: Long, val key: Boolean, val sound: Boolean = false, val size: Int = 10)
    /** Pictures every 100, a whole one every 2000, and sound that arrives a little late. */
    private fun film(r: Rewind<P>, upTo: Long, size: Int = 10) { for (t in 0..upTo step 100) { r.add(P(t, t % 2_000 == 0L, size = size)); if (t >= 150) r.add(P(t - 150, false, sound = true)) } }
    private fun ring(keep: Long, most: Long = Long.MAX_VALUE) = Rewind<P>(keep, most, { it.at }, { it.key && !it.sound }, { it.size })

    @Test fun rewindHasTheLastWhileAndStartsAtAWholePicture() {
        val r = ring(30_000); assertEquals(0L, r.held); assertTrue(r.last(30_000).isEmpty()); film(r, 95_300)
        val got = r.last(30_000); assertTrue(got.first().let { it.key && !it.sound }); assertEquals(95_300L, got.last { !it.sound }.at)
        assertTrue("at least what you asked for, and hardly more", got.first().at in 63_300L..65_300L); assertTrue("no sound from before the picture", got.all { it.at >= got.first().at }); assertTrue(got.any { it.sound }); assertEquals(30_000L, r.held)
        assertTrue("the rest is forgotten", r.bytes < 10L * 2 * 330); val less = r.last(5_000); assertTrue(less.first().at in 88_300L..90_300L)
    }
    @Test fun rewindCanLeaveOutTheShade() {
        val r = ring(30_000); film(r, 60_000); assertEquals(58_200L, r.last(30_000, cut = 1_800).last { !it.sound }.at)
        val young = ring(30_000); film(young, 3_000); assertEquals("nothing to spare yet", 3_000L, young.last(30_000, cut = 1_800).last { !it.sound }.at); assertEquals(3_000L, young.held)
    }
    @Test fun rewindNeverFillsTheMemory() { val r = ring(120_000, most = 50_000); film(r, 200_000, size = 1_000); assertTrue("${r.bytes}", r.bytes < 75_000); assertTrue("it says how far it really reaches", r.held in 1_000L..8_000L); assertTrue(r.last(120_000).first().key) }
}

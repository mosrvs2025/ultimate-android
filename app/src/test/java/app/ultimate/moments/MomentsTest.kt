package app.ultimate.moments

import app.ultimate.rules.SenseNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentsTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L
    private fun rec(ago: Long, ms: Long = 5 * min, named: Boolean = false) = RecordingFacts("r1", "content://r/1", "Recording 1", ms, now - ago, named)
    private fun big(ago: Long, bytes: Long = 412_000_000) = VideoFacts("content://v/1", bytes, now - ago)
    private fun small(ago: Long, after: Long = 9_000_000) = SmallVideoFacts("s1", "content://v/2", 412_000_000, after, now - ago)
    private fun what(m: Moment?) = m!!.actions.map { it.what }

    @Test fun nothingGoingOnShowsNothing() {
        assertNull(Moments.pick(MomentFacts(now)))
        assertNull(Moments.pick(MomentFacts(now, drive = DriveFacts(now, driving = false))))
    }

    @Test fun aDriveComesBeforeAnythingYouMade() {
        val f = MomentFacts(now, DriveFacts(now, true, "My car", maps = AppRef("m", "Maps"), music = AppRef("s", "Spotify"), otherPhone = Triple("p", "Flip", false)), rec(min), big(min), small(min))
        val m = Moments.pick(f)!!
        assertEquals(MomentKind.Driving, m.kind)
        assertEquals("Connected to My car", m.because)
        assertEquals(listOf(MomentDo.OpenDrive, MomentDo.StartDashCam, MomentDo.OpenMaps, MomentDo.OpenMusic, MomentDo.OtherCamera), what(m))
        // Put away, the newest thing you made is next.
        assertEquals(MomentKind.Recording, Moments.pick(f, MomentMemory().dismissed(m, now))!!.kind)
    }

    @Test fun theDashCamIsOnlyOfferedWhenItCanStart() {
        assertFalse(MomentDo.StartDashCam in what(Moments.pick(MomentFacts(now, DriveFacts(now, true, dashOn = true)))))
        assertFalse(MomentDo.StartDashCam in what(Moments.pick(MomentFacts(now, DriveFacts(now, true, offerCam = false)))))
    }

    @Test fun theNewestThingWinsAndOldOnesAreGone() {
        assertEquals(MomentKind.BigVideo, Moments.pick(MomentFacts(now, recording = rec(10 * min), bigVideo = big(min)))!!.kind)
        assertEquals(MomentKind.Recording, Moments.pick(MomentFacts(now, recording = rec(min), bigVideo = big(10 * min)))!!.kind)
        assertNull(Moments.pick(MomentFacts(now, recording = rec(46 * min), bigVideo = big(46 * min), smallVideo = small(46 * min))))
        // A clock set back doesn't bring up things "from the future".
        assertNull(Moments.pick(MomentFacts(now, recording = rec(-min))))
        assertNull(Moments.pick(MomentFacts(now, recording = rec(min, ms = 4_000), bigVideo = big(min, 20_000_000))))
    }

    @Test fun recordingButtonsFitTheRecording() {
        assertEquals(listOf(MomentDo.Transcript, MomentDo.NameIt, MomentDo.ShareRecording), what(Moments.pick(MomentFacts(now, recording = rec(min)))))
        val done = Moments.pick(MomentFacts(now, recording = rec(min, named = true)))!!
        assertEquals(listOf("Transcript", "Share"), done.actions.map { it.label })
    }

    @Test fun aSqueezedVideoReplacesTheBigOneAndDiscordOnlyGetsWhatFits() {
        val f = MomentFacts(now, bigVideo = big(10 * min), smallVideo = small(min), discord = true)
        val m = Moments.pick(f)!!
        assertEquals("412 MB is now 9.0 MB", m.because)
        assertEquals(listOf(MomentDo.ShareDiscord, MomentDo.ShareVideo), what(m))
        assertNull(Moments.pick(f, MomentMemory().used(m, finish = true)))
        assertEquals(listOf(MomentDo.ShareVideo), what(Moments.pick(f.copy(smallVideo = small(min, 20_000_000)))))
        assertEquals(listOf(MomentDo.ShareVideo), what(Moments.pick(f.copy(discord = false))))
        assertEquals(listOf(MomentDo.Shrink), what(Moments.pick(MomentFacts(now, bigVideo = big(min)))))
    }

    @Test fun puttingAKindAwayThreeTimesRestsItForTwoWeeks() {
        fun m(i: Int) = Moment(MomentKind.BigVideo, "video:$i", "", "", emptyList())
        val two = MomentMemory().dismissed(m(1), now).dismissed(m(2), now)
        assertFalse(two.resting(MomentKind.BigVideo, now))
        // Using one in between starts the count again.
        assertFalse(two.used(m(3), true).dismissed(m(4), now).resting(MomentKind.BigVideo, now))
        val three = two.dismissed(m(3), now)
        assertTrue(three.hides(m(9), now + 13 * 86_400_000L))
        assertFalse(three.hides(m(9), now + 15 * 86_400_000L))
        assertFalse(three.hides(Moment(MomentKind.Recording, "recording:1", "", "", emptyList()), now))
        assertFalse(three.awake().hides(m(9), now))
        assertTrue("still put away", three.awake().hides(m(3), now))
    }

    @Test fun aStoppedDashCamShowsEvenWhenDrivingRests() {
        var mem = MomentMemory()
        repeat(3) { mem = mem.dismissed(Moment(MomentKind.Driving, "drive:$it", "", "", emptyList()), now) }
        assertNull(Moments.pick(MomentFacts(now, DriveFacts(now, true)), mem))
        val m = Moments.pick(MomentFacts(now, DriveFacts(0, false, interruptedSince = now - min)), mem)!!
        assertTrue(m.urgent)
        assertEquals("Resume", m.actions.first().label)
        assertNull(Moments.pick(MomentFacts(now, DriveFacts(0, false, interruptedSince = now - min)), mem.dismissed(m, now)))
    }

    @Test fun rulesCanUseTheDriveAndTheRecorder() {
        val keys = SenseNames.choices.map { it.first }
        assertTrue(keys.containsAll(listOf("drive:car_on", "drive:car_off", "drive:dash_on", "drive:dash_off", "recorder:saved")))
        assertEquals("drive:car_off", SenseNames.leaveKeyFor("drive:car_on"))
        assertEquals("drive:dash_off", SenseNames.leaveKeyFor("drive:dash_on"))
        assertNull(SenseNames.leaveKeyFor("drive:car_off"))
        assertNull(SenseNames.leaveKeyFor("recorder:saved"))
    }

    @Test fun sizesAndLengthsReadNaturally() {
        assertEquals("1.2 GB", Moments.size(1_234_000_000)); assertEquals("412 MB", Moments.size(412_300_000))
        assertEquals("30 seconds", Moments.length(30_000)); assertEquals("a minute", Moments.length(61_000)); assertEquals("5 minutes", Moments.length(5 * min)); assertEquals("1 h 5 min", Moments.length(65 * min))
    }
}

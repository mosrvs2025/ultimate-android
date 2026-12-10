package app.ultimate.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshWordsTest {
    private val flip = "Galaxy Z Flip6"

    @Test fun theRawTorchErrorFromTheRecordingBecomesPlainWords() {
        val m = MeshWords.error("turn on the flashlight on $flip", "CAMERA_IN_USE (4): setTorchMode:3714: Torch for camera \"0\" is not available due to an existing camera user", flip)
        assertEquals("Couldn't turn on the flashlight on Galaxy Z Flip6: its camera is busy. Try again in a moment.", m)
        assertFalse("setTorchMode" in m)
    }

    @Test fun anOlderPhoneSaysUpdateItInsteadOfUnknownCommand() {
        val m = MeshWords.error("ring $flip", "unknown command", flip)
        assertEquals("Couldn't ring Galaxy Z Flip6: it needs the newest Ultimate+. Update it on Galaxy Z Flip6.", m)
    }

    @Test fun commonReasonsSayWhatToDo() {
        assertTrue(MeshWords.error("ring $flip", "this phone is not lending its sensors: turn on \"Lend this phone\" in Octopus Mesh there", flip).contains("Lend this phone"))
        assertTrue(MeshWords.error("record on $flip", "this phone is already recording", flip).endsWith("$flip is already recording."))
        assertTrue(MeshWords.error("ring $flip", "Read timed out", flip).contains("didn't answer"))
        assertTrue(MeshWords.error("ring $flip", null, flip).endsWith("no reason given. Try again."))
    }

    @Test fun anythingTechnicalIsNeverShownAsIs() {
        val m = MeshWords.error("flip the camera on $flip", "java.lang.NullPointerException at org.webrtc.Foo.bar(Foo.java:12)", flip)
        assertEquals("Couldn't flip the camera on Galaxy Z Flip6: something went wrong on Galaxy Z Flip6. Try again.", m)
        assertTrue(MeshWords.looksTechnical("CAMERA_ERROR (3)"))
        assertFalse(MeshWords.looksTechnical("the camera is still starting"))
    }

    @Test fun plainReasonsPassThroughShortAndTidy() {
        assertEquals("Couldn't ring $flip: the camera is still starting.", MeshWords.error("ring $flip", "The camera is still starting", flip))
        assertTrue(MeshWords.error("x".repeat(200), "nope", flip).length <= MeshWords.MAX)
    }
}

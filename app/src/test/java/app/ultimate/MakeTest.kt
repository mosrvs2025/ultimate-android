package app.ultimate

import app.ultimate.capture.Capture
import app.ultimate.make.Make
import app.ultimate.make.MakeDo
import app.ultimate.make.MakeOf
import app.ultimate.make.MakeTalk
import app.ultimate.make.Maker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class MakeTest {
    private val mb = 1024L * 1024; private val discord = Make(MakeDo.Fit(10, "Discord"), MakeOf.Video)

    @Test fun `only a sentence about one of your files counts`() {
        listOf("save that video", "play my last video", "open discord", "how is my last video doing", "make it smaller", "send my last video", "shrink", "make a video", "turn the music down", "take a photo", "get the music", "transcribe this", "make my last video fit 9999 mb").forEach { assertNull(it, Make.parse(it)) }
    }
    @Test fun `it says what really happened`() {
        assertEquals("Your video fits Discord now: 8.7 MB, from 214 MB.", MakeTalk.done(discord, 214 * mb, (8.7 * mb).toLong()))
        assertEquals("I got your video down to 12 MB, but that's still over Discord's 10 MB. A shorter clip would fit.", MakeTalk.done(discord, 900 * mb, 12 * mb))
        assertEquals("Your video already fits Discord. It's 6 MB.", MakeTalk.done(discord, 6 * mb, null))
        assertEquals("Your video is 30 MB and wouldn't get smaller, so it won't fit Discord.", MakeTalk.done(discord, 30 * mb, null))
        assertEquals("Your screen recording is 40 MB now, from 90 MB.", MakeTalk.done(Make(MakeDo.Smaller, MakeOf.Screen), 90 * mb, 40 * mb))
        assertEquals("I didn't hear anyone talking in your recording.", MakeTalk.words(Make(MakeDo.Words, MakeOf.Voice), "  "))
    }
    @Test fun `it aims under what has to fit`() { listOf(1, 10, 16, 25, 50, 500).forEach { val f = MakeDo.Fit(it); assertTrue("$it", MakeTalk.aim(f) * 1_000_000L < MakeTalk.limit(f)); assertTrue(MakeTalk.aim(f) >= 1) } }
    @Test fun `yours means what you filmed`() {
        assertTrue(Maker.yours(MakeOf.Video, "DCIM/Camera/")); assertTrue(Maker.yours(MakeOf.Video, Capture.CAMERA + "/")); assertTrue(Maker.yours(MakeOf.Screen, "DCIM/Screen recordings/")); assertTrue(Maker.yours(MakeOf.Screen, Capture.SCREENS + "/")); assertTrue(Maker.yours(MakeOf.Photo, "DCIM/Camera/"))
        listOf("Movies/Squeeze/", "Movies/Ultimate Studio/", "Download/", "DCIM/Screen recordings/").forEach { assertFalse(it, Maker.yours(MakeOf.Video, it)) }; assertFalse(Maker.yours(MakeOf.Photo, "DCIM/Screenshots/"))
    }
    @Test fun `a recipe gets its own video back, not one from before`() {
        val src = app.ultimate.squeeze.model.Source(1, 1, 1, 1, 30f, 1, 1, true, false, "video/avc"); val old = android.net.Uri.parse("content://a/1"); val new = android.net.Uri.parse("content://a/2")
        fun item(id: Int, u: android.net.Uri, out: String) = app.ultimate.squeeze.engine.Item(id, u, "v", src, app.ultimate.squeeze.model.Planner.plan(src, app.ultimate.squeeze.model.Settings(), app.ultimate.squeeze.model.Capabilities(hevc = true, av1 = false)), app.ultimate.squeeze.engine.Status.Done(android.net.Uri.parse(out), 1, null))
        val jobs = listOf(item(0, old, "content://o/1"), item(1, new, "content://o/2"), item(2, old, "content://o/3"))
        fun got(u: android.net.Uri) = (app.ultimate.recipes.ToolActions.resultFor(jobs, u) as app.ultimate.squeeze.engine.Status.Done).output.toString()
        assertEquals("content://o/2", got(new)); assertEquals("content://o/3", got(old)); assertNull(app.ultimate.recipes.ToolActions.resultFor(jobs, android.net.Uri.parse("content://a/9")))
    }
}

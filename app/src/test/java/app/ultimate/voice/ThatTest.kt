package app.ultimate.voice

import app.ultimate.ask.AskName
import app.ultimate.make.MakeDo
import app.ultimate.make.MakeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThatTest {
    private val p = VoiceParser(listOf(AskName("com.discord", "Discord"), AskName("suno", "Suno")))
    private val now = 1_800_000_000_000L

    @Test fun sendingThat() {
        fun to(t: String) = (p.parse(t) as? Say.That)?.to
        assertEquals("discord", to("send that to discord")); assertEquals("discord", to("Hey, can you post this on Discord please?")); assertEquals("", to("share it")); assertEquals("sam", to("text that to Sam")); assertEquals("email", to("email that"))
    }

    @Test fun doingSomethingToThat() {
        fun d(t: String) = (p.parse(t) as? Say.That)?.make
        assertEquals(MakeDo.Smaller, d("make that smaller")); assertEquals(MakeDo.Smaller, d("shrink it")); assertEquals(MakeDo.Fit(10, "Discord"), d("make it fit discord")); assertEquals(MakeDo.Words, d("transcribe that")); assertEquals(MakeDo.Sound, d("turn this into an mp3"))
    }

    /** These already meant something else. */
    @Test fun otherSentencesAreLeftAlone() = listOf("keep that", "save that", "clip that", "turn it up", "make it louder", "turn that off", "play that again", "what song is this", "save this moment", "make that video smaller", "remember this", "write down that i need milk",
        "send alfie to my flip", "skip this", "pause it").forEach { assertFalse(it, p.parse(it) is Say.That) }

    @Test fun thatIsTheNewestThingFromJustNowThatFits() {
        val photo = Thing("photo", now - 60_000, of = MakeOf.Photo); val video = Thing("video", now - 300_000, of = MakeOf.Video); val link = Thing("link you copied", now - 5_000, text = "https://example.com"); val old = Thing("video", now - 3_600_000, of = MakeOf.Video)
        val all = listOf(old, video, photo, link)
        assertEquals(link, ThatWords.pick(all, now)); assertEquals(photo, ThatWords.pick(all, now) { ThatWords.fits(MakeDo.Smaller, it.of) }); assertEquals(video, ThatWords.pick(all, now) { ThatWords.fits(MakeDo.Sound, it.of) })
        assertNull("an hour ago isn't just now, so it asks", ThatWords.pick(listOf(old), now)); assertTrue(ThatWords.fits(MakeDo.Words, MakeOf.Voice)); assertFalse(ThatWords.fits(MakeDo.Words, MakeOf.Photo))
    }
}

package app.ultimate

import app.ultimate.ask.AskName
import app.ultimate.make.Chain
import app.ultimate.make.ChainEnd
import app.ultimate.make.ChainTalk
import app.ultimate.make.MakeDo
import app.ultimate.make.MakeOf
import app.ultimate.make.Stuff
import app.ultimate.voice.FromAfar
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several things asked for in one sentence, as speech writes them down. */
class ChainTest {
    private val p = VoiceParser(listOf(AskName("com.discord", "Discord"), AskName("gm", "Gmail"), AskName("yt", "YouTube")))
    private fun read(t: String) = when (val s = p.parse(t)) {
        is Say.Steps -> (listOf(s.chain.of?.name ?: "that") + (s.chain.plan(s.chain.of?.let(Chain::stuff) ?: Stuff.entries.first { k -> s.chain.plan(k) != null }) ?: listOf("?")).map { if (it is MakeDo.Fit) "Fit${it.mb}" else "$it" } +
            listOfNotNull(when (val e = s.chain.end) { null -> null; is ChainEnd.Send -> "send:${e.to}"; else -> "$e".substringBefore('@') })).joinToString(" ")
        else -> s::class.simpleName!!
    }

    @Test fun `one sentence, several steps`() {
        """
squeeze my last video and send it to discord|Video Smaller send:discord
Hey Alfie, can you shrink my last video and then send it to my computer please?|Video Smaller Computer
make my last video fit discord and send it to discord|Video Fit10 send:discord
take my last recording, clean it up, write it down and put it in my journal|Voice Clean Words Journal
take my last recording and clean it up and write it down and put it in my journal|Voice Clean Words Journal
transcribe my last voice memo and sum it up|Voice Words Sum
sum up my last recording|Voice Words Sum
sum up my last recording and put it in my notes|Voice Words Sum Note
pull the sound out of my last video and take out the wind and noise|Video Clean
take the background noise out of my last recording|Voice Clean
clean up my last recording and send it to gmail|Voice Clean send:gmail
write down what I said in my last recording and copy it|Voice Words Copy
put my last recording in my journal|Voice Words Journal
make my last photo smaller and email it|Photo Smaller send:email
send my last video to discord|Video send:discord
send my last screen recording to my laptop|Screen Computer
make it smaller and send it to discord|that Smaller send:discord
sum that up and save it as a note|that Words Sum Note
shrink my last video and save it and send it to discord|Video Smaller send:discord
transcribe my last video and give me the short version and copy that|Video Words Sum Copy
""".trim().lines().forEach { l -> val (said, want) = l.split('|'); assertEquals(said, want, read(said)) }
    }

    @Test fun `half a sentence is never run`() {
        listOf("squeeze my last video and order a pizza", "transcribe my last photo and copy it", "make my last recording smaller and send it to discord", "send it to discord and then make it smaller", "shrink my last video and",
            "remind me to shrink my last video and send it to dad", "what's in my last video and who made it", "play my last video and turn it up", "note buy milk and eggs", "keep this moment and send it to mom",
            "write in my journal that I made a video and sent it to dad", "take a photo and send it to mom").forEach { assertFalse("$it -> ${read(it)}", p.parse(it) is Say.Steps) }
        // One step alone stays what it was.
        assertTrue(p.parse("make my last video smaller") is Say.Do); assertTrue(p.parse("send that to discord") is Say.That); assertTrue(p.parse("make it smaller") is Say.That)
    }

    @Test fun `steps have to fit what it is by then`() {
        assertNull(Chain(MakeOf.Video, listOf(MakeDo.Sound, MakeDo.Smaller)).plan(Stuff.Film))
        assertNull(Chain(MakeOf.Photo, listOf(MakeDo.Words)).plan(Stuff.Photo))
        assertEquals(listOf(MakeDo.Sum), Chain(null, listOf(MakeDo.Sum)).plan(Stuff.Words))
        assertEquals(listOf(MakeDo.Smaller), Chain(MakeOf.Photo, listOf(MakeDo.Fit(10))).plan(Stuff.Photo))
    }

    @Test fun `he says what he will do and where he stopped reading`() {
        assertEquals("Clean the noise out, write down what's said and put it in your journal.", ChainTalk.plan(listOf(MakeDo.Clean, MakeDo.Words), ChainEnd.Journal))
        assertEquals("Make it smaller, then you send it on Discord.", ChainTalk.plan(listOf(MakeDo.Smaller), ChainEnd.Send("discord"), "Discord"))
        assertEquals("Sum it up.", ChainTalk.plan(listOf(MakeDo.Sum), null))
        assertEquals("Short.", ChainTalk.short(" Short. ", 100)); assertTrue(ChainTalk.short("Short.", ChainTalk.MOST + 1).contains("first part only"))
        assertTrue(ChainTalk.sum("x".repeat(20_000)).length < ChainTalk.MOST + 60)
    }

    @Test fun `from the watch, only what needs no tap on the phone`() {
        assertTrue(FromAfar.fits(p.parse("sum up my last recording and put it in my notes"))); assertTrue(FromAfar.fits(p.parse("make my last video smaller")))
        assertFalse(FromAfar.fits(p.parse("shrink my last video and send it to discord")))
    }
}

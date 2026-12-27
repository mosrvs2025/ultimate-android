package app.ultimate

import app.ultimate.launcher.StyleMath
import app.ultimate.orb.*
import app.ultimate.voice.Say
import app.ultimate.voice.SmallTalk
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Test

class WardrobeTest {
    @Test fun aStyleSurvivesBeingKept() {
        for ((_, s) in Style.SETS) for (t in Temper.entries) assertEquals(s.copy(temper = t), Style.decode(s.copy(temper = t).encode()))
        assertEquals(Style(), Style.decode(null)); assertEquals(Style(Paint.Mint), Style.decode("Mint,HatFromTheFuture"))
    }
    @Test fun aSurpriseIsAlwaysNewAndKeepsHisManner() { var s = Style(temper = Temper.Grumpy); val r = kotlin.random.Random(4); repeat(300) { val n = Style.shuffle(s, r); assertFalse(n.sameLook(s)); assertEquals(Temper.Grumpy, n.temper); s = n } }
    @Test fun aNameIsShortAndNeverEmpty() {
        assertEquals("Alfie", Called.tidy("  ")); assertEquals("Alfie", Called.tidy("...")); assertEquals("Mr. Max", Called.tidy(" Mr.   Max\n")); assertEquals("José", Called.tidy("José")); assertTrue(Called.tidy("Abcdefghijklmnopqrstuvwxyz").length <= Called.MOST)
    }
    @Test fun youCanSayIt() {
        val p = VoiceParser(emptyList()); fun d(s: String) = (p.parse(s) as? Say.Dress)?.what
        assertEquals("Max", d("Your name is Max now")?.name); assertEquals("Mr Bean", d("I'm going to call you mr bean")?.name); assertEquals("Biscuit", d("change your name to biscuit")?.name)
        assertEquals(Topper.Wizard, d("Wear a wizard hat")?.top); assertEquals(Topper.Cat, d("put on your cat ears please")?.top); assertEquals(Specs.Shades, d("put on some sunglasses")?.specs); assertEquals(Neck.Cape, d("wear a cape")?.neck)
        assertEquals(Topper.None, d("take off your hat")?.top); assertEquals("Pirate", d("dress up as a pirate")?.set); assertEquals(Temper.Grumpy, d("be grumpy")?.temper); assertEquals(true, d("change your outfit")?.shuffle)
        for (s in listOf("put on some music", "call mom", "I'll call you back", "I'll call you later", "take the next exit", "try again", "be quiet", "what's your name", "put on jazz")) assertNull(s, d(s))
    }
    @Test fun heAnswersToHisName() {
        assertEquals("I'm Max. I live on this phone", SmallTalk.answer("who are you", "Max")?.first); assertNotNull(SmallTalk.answer("hey max", "Max")); assertNotNull(SmallTalk.answer("thanks Mr. Max", "Mr. Max")); assertNotNull(SmallTalk.answer("hey alfie", "Max"))
    }
    @Test fun everyTemperHasItsOwnWords() {
        for (t in Temper.entries) for (p in Play.entries) assertTrue(PlayTalk.all(p, t).isNotEmpty())
        for (t in Temper.entries.drop(1)) assertNotEquals(PlayTalk.all(Play.Splat), PlayTalk.all(Play.Splat, t))
    }
    /** Turning the ring a hair never makes an app jump, appear or vanish. */
    @Test fun theRingFlows() {
        var a = 150f; var f = StyleMath.dialFade(a); var s = StyleMath.dialSwell(a); assertEquals(0f, f, 0f)
        while (a < 300f) { a += 0.25f; val g = StyleMath.dialFade(a); val z = StyleMath.dialSwell(a); assertTrue(kotlin.math.abs(g - f) < 0.05f); assertTrue(kotlin.math.abs(z - s) < 0.02f); f = g; s = z }
        assertEquals(0f, f, 0f); assertEquals(1f, StyleMath.dialFade(180f), 0f); assertEquals(1.35f, StyleMath.dialSwell(225f), 0.001f)
        for (v in listOf(-900f, -100f, 0f, 40f, 900f)) for (o in listOf(0f, 7f, 100f)) { val r = StyleMath.dialRest(o, v, 20); assertEquals(r, StyleMath.dialClamp(r, 20), 0f) }
    }
}

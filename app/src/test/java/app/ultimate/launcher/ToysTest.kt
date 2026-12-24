package app.ultimate.launcher

import app.ultimate.inbox.Waiting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToysTest {
    private fun w(pkg: String, at: Long) = Waiting("$pkg$at", pkg, pkg.uppercase(), "t", "x", at)

    /** What isn't known isn't there, rather than shown as nothing. */
    @Test fun onlyWhatIsReal() {
        assertEquals(listOf(ToyKind.Next, ToyKind.Note), ToyMath.things(ToyFacts()).map { it.kind })
        val f = ToyFacts(SideFacts(battery = 40, torch = false), steps = 9_000, goal = 8_000, song = "Song")
        assertEquals(setOf(ToyKind.Next, ToyKind.Note, ToyKind.Battery, ToyKind.Torch, ToyKind.Steps, ToyKind.Music), ToyMath.things(f).map { it.kind }.toSet())
        assertEquals(1f, f.growth!!, 0f); assertEquals("Goal reached", ToyMath.things(f).first { it.kind == ToyKind.Steps }.line)
    }
    @Test fun theBoardSaysWhoIsWaitingNewestFirst() {
        val f = ToyFacts(SideFacts(battery = 40), waiting = listOf(w("a", 1), w("b", 5), w("a", 2), w("c", 3), w("d", 0)))
        assertEquals(listOf("B" to "1 waiting", "C" to "1 waiting", "A" to "2 waiting"), ToyMath.board(f).filter { it.kind == ToyKind.News }.map { it.title to it.line })
        assertTrue(ToyMath.board(ToyFacts()).isEmpty())
    }
    @Test fun aLineAlwaysFitsItsFlaps() {
        assertEquals("CAFE WITH ZOE   3:30 PM", ToyMath.flapText(ToyThing(ToyKind.Next, "Café with Zoë 🎉", "3:30 pm"), 23))
        for (n in 0..40) for (t in listOf(ToyThing(ToyKind.Next, "A very long meeting name that goes on", "until 11:45 pm"), ToyThing(ToyKind.Battery, "100%", "Charging"), ToyThing(ToyKind.Music, "x".repeat(60), ""))) assertEquals(n, ToyMath.flapText(t, n).length)
    }
    @Test fun flapsEndOnTheirLetter() {
        for (i in 0 until 20) { assertEquals('A', ToyMath.flap('A', 'Q', 0f, i, 20)); assertEquals('Q', ToyMath.flap('A', 'Q', 1f, i, 20)) }
        assertEquals('Z', ToyMath.flap('Z', 'Z', 0.5f, 0, 20))
        assertTrue(ToyMath.flap('A', 'Q', 0.3f, 0, 20) !in "AQ")
    }
    @Test fun thePlantGrowsLeafByLeaf() {
        assertEquals(0f, ToyMath.leaf(0, 5, 0f), 0f); for (i in 0 until 5) assertEquals(1f, ToyMath.leaf(i, 5, 1f), 0f)
        assertTrue(ToyMath.leaf(0, 5, 0.4f) > ToyMath.leaf(3, 5, 0.4f))
    }
    @Test fun theCubeAlwaysStopsOnAFace() {
        for (at in listOf(-3.7f, 0f, 0.6f, 9.1f)) for (v in listOf(-80f, -2f, 0f, 3f, 80f)) { val r = ToyMath.cubeRest(at, v) - ToyMath.REST; assertEquals(Math.round(r).toFloat(), r, 0.001f); assertTrue(kotlin.math.abs(r - at) < 4.2f) }
    }
    @Test fun aQuarterTurnIsAllOfTheVolume() { assertEquals(1f, ToyMath.turned(0f, 90f), 0f); assertEquals(0f, ToyMath.turned(0.2f, -45f), 0f); assertEquals(0.75f, ToyMath.turned(0.5f, 22.5f), 0.001f) }

    /** However hard it is thrown, it stays on screen, never becomes nonsense, and comes to rest at its place. */
    @Test fun thrownBubblesComeBack() {
        val p = BubblePool(5, 90f); p.size(1000f, 1500f)
        p.all[2].vx = 9000f; p.all[2].vy = -9000f; p.all[0].vy = 9000f
        var n = 0
        while (p.step(0.016f) && n < 4000) { n++; p.all.forEach { assertTrue(it.x.isFinite() && it.y.isFinite()); assertTrue("${it.x} ${it.y}", it.x in 0f..1000f && it.y in 0f..1500f) } }
        assertTrue("still moving after $n", n in 30..1500)
        p.all.forEachIndexed { i, b -> val (x, y) = p.home(i); assertEquals(x, b.x, 8f); assertEquals(y, b.y, 8f) }
        assertFalse(p.step(0.016f))
    }

    @Test fun theCommandLineOnlyTakesWholeCommands() {
        assertEquals(PromptJob.Torch(true), PromptJobs.read("Torch on")); assertEquals(PromptJob.Torch(null), PromptJobs.read(" flashlight "))
        assertEquals(PromptJob.Note("buy Oat milk"), PromptJobs.read("note buy Oat milk"))
        assertEquals(PromptJob.Timer(10), PromptJobs.read("timer 10")); assertEquals(PromptJob.Timer(120), PromptJobs.read("timer 2h")); assertNull(PromptJobs.read("timer 0")); assertNull(PromptJobs.read("timer 9999"))
        assertEquals(PromptJob.Volume(40), PromptJobs.read("vol 40%")); assertNull(PromptJobs.read("volume 140"))
        for (app in listOf("", "no", "note", "notes", "play", "play store", "timer", "torchlight", "volume", "spotify", "3")) assertNull(app, PromptJobs.read(app))
        assertEquals("[####------]", PromptJobs.bar(0.4f)); assertEquals("[##########]", PromptJobs.bar(1.4f))
    }
    @Test fun theSwitchIsKept() { val s = SettingsCodec.extras(LauncherSettings(toys = false)); assertFalse(SettingsCodec.withExtras(LauncherSettings()) { s[it] }.toys) }
}

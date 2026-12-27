package app.ultimate

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.ultimate.core.AliveColors
import app.ultimate.core.AliveField
import app.ultimate.core.AliveMath
import app.ultimate.core.AppLook
import app.ultimate.home.GlobeMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AliveTest {
    private fun contrast(a: Color, b: Color): Float { val x = a.luminance() + 0.05f; val y = b.luminance() + 0.05f; return maxOf(x, y) / minOf(x, y) }

    @Test fun `text can be read on every surface`() {
        val s = AliveColors.scheme
        val pairs = listOf(
            "primary" to (s.onPrimary to s.primary), "primaryContainer" to (s.onPrimaryContainer to s.primaryContainer), "secondary" to (s.onSecondary to s.secondary), "secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "tertiary" to (s.onTertiary to s.tertiary), "tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer), "error" to (s.onError to s.error), "errorContainer" to (s.onErrorContainer to s.errorContainer),
            "inverse" to (s.inverseOnSurface to s.inverseSurface), "inversePrimary" to (s.inversePrimary to s.inverseSurface),
        ) + listOf(s.background, s.surface, s.surfaceVariant, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest).flatMap {
            listOf("text" to (s.onSurface to it), "quiet text" to (s.onSurfaceVariant to it), "accent" to (s.primary to it), "error text" to (s.error to it), "tertiary text" to (s.tertiary to it), "secondary text" to (s.secondary to it))
        }
        pairs.forEach { (n, p) -> assertTrue("$n ${contrast(p.first, p.second)}", contrast(p.first, p.second) >= 4.5f) }
        listOf(AliveColors.teal, AliveColors.blue, AliveColors.violet).forEach { assertTrue("button ${contrast(AliveColors.ink, it)}", contrast(AliveColors.ink, it) >= 4.5f) }
    }

    @Test fun `it moves after a touch and then rests`() {
        val f = AliveField().apply { beating = true }; assertFalse(f.awake)
        f.press(Offset(100f, 200f)); assertTrue(f.awake); assertEquals(Offset(100f, 200f), f.began)
        repeat(20) { f.step(1 / 30f) }; assertTrue(f.glow > 0.8f); assertTrue(f.rings[3] > 0f)
        f.move(Offset(300f, 200f)); repeat(20) { f.step(1 / 30f) }; assertTrue(f.light.x > 280f)
        f.release(); repeat(((AliveMath.STAYS + 0.5f) * 30).toInt()) { f.step(1 / 30f) }
        assertFalse(f.awake); assertEquals(0f, f.glow, 0f); assertTrue(f.rings.filterIndexed { i, _ -> i % 4 == 3 }.all { it == 0f })
        val still = f.clock; f.step(1f); assertEquals(still, f.clock, 0f)
    }

    @Test fun `a sky that drifts goes on slowly after a touch and never stands still`() {
        val f = AliveField().apply { beating = true; drifts = true }; f.wake(); var last = 0f
        while (f.awake) { f.step(1 / 30f); assertTrue(f.clock - last >= AliveMath.DRIFT / 30f - 1e-4f); last = f.clock }
        f.drift(0.1f); assertEquals(last + 0.07f, f.clock, 1e-3f); f.beating = false; val at = f.clock; f.drift(0.1f); assertEquals("asleep with the screen", at, f.clock, 0f)
        assertTrue(AliveMath.streak(17.5f)); assertFalse(AliveMath.streak(12f))
    }

    @Test fun `with nothing moving it a touch leaves no trace but where it was`() {
        val f = AliveField(); f.press(Offset(10f, 20f)); f.move(Offset(30f, 20f)); f.release()
        assertEquals(Offset(10f, 20f), f.began); assertFalse(f.awake); assertTrue(f.rings.all { it == 0f })
        f.mood("squeeze", true); assertEquals(AliveColors.of("squeeze").first, f.tintA); f.mood(null, true); assertEquals(AliveColors.teal, f.tintA)
    }

    @Test fun `an opening circle covers the far corner`() {
        assertEquals(500f, AliveMath.reach(Offset.Zero, Size(300f, 400f)), 0.01f)
        assertTrue(AliveMath.reach(Offset(300f, 0f), Size(300f, 400f)) >= 500f)
    }

    @Test fun `an unknown look is Alive`() { assertEquals(AppLook.Alive, AppLook.of(null)); assertEquals(AppLook.Alive, AppLook.of("Neon")); assertEquals(AppLook.Phone, AppLook.of("Phone")) }

    @Test fun `every tool on the globe can be turned to the front and touched`() {
        val n = 54; val home = List(n) { GlobeMath.place(it, n) }
        home.forEach { assertEquals(1f, it.x * it.x + it.y * it.y + it.z * it.z, 0.001f) }
        fun at(l: GlobeMath.Lie) = home.map(l::of)
        // Only pushing up and down, and only pushing sideways, from wherever it lies: together that reaches everything.
        val seen = HashSet<Int>(); for (k in 0 until 24) { var l = GlobeMath.Lie.START.roll(k * 0.262f, 0f); repeat(48) { l = l.roll(0f, 0.131f); val s = at(l); s.indices.filterTo(seen) { GlobeMath.hit(s, s[it].x, s[it].y, 0.2f) == it } } }
        assertEquals(n, seen.size)
        // What is under the finger goes where the finger goes.
        val front = GlobeMath.Spot(0f, 0f, 1f); val flat = GlobeMath.Lie(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))
        assertTrue(flat.roll(0.2f, 0f).of(front).let { it.x > 0.19f && it.y == 0f }); assertTrue(flat.roll(0f, 0.2f).of(front).let { it.y < -0.19f && it.x == 0f }); assertTrue(flat.roll(-0.2f, -0.2f).of(front).let { it.x < -0.15f && it.y > 0.15f })
        // It stays a ball after an hour of play.
        var l = GlobeMath.Lie.START; repeat(20_000) { l = l.roll(0.013f, -0.021f) }; at(l).forEach { assertEquals(1f, it.x * it.x + it.y * it.y + it.z * it.z, 0.002f) }
        val s = at(GlobeMath.Lie.START); val f = GlobeMath.facing(s)
        assertNotNull(s.getOrNull(f)); assertTrue(s[f].z > 0.9f); assertEquals(null, GlobeMath.hit(s, 3f, 3f, 0.2f))
    }
}

class PaneTest {
    @Test fun `a pane asks for a new picture only when it really moved`() {
        val f = AliveField(); f.pane(1, 50f, 60f, 20f, 10f, 8f); assertEquals(1, f.paneTurn); f.pane(1, 50f, 60f, 20f, 10f, 8f); assertEquals(1, f.paneTurn)
        f.pane(1, 0f, 0f, 0f, 0f, 0f); assertEquals(2, f.paneTurn); assertTrue("gone", f.panes.all { it == 0f })
    }
}

class WhirlTest {
    @Test fun `a circle swings the sky round, and it comes to rest by itself`() {
        val f = AliveField(); f.whirl(1); assertEquals("nothing moves while it may not", 0f, f.swing, 0f)
        f.beating = true; f.whirl(1); var fast = 0f
        repeat(600) { f.step(1 / 60f); fast = maxOf(fast, kotlin.math.abs(f.swing)) }
        assertTrue("$fast", fast in 2f..4.2f); assertTrue("${f.swung}", kotlin.math.abs(f.swung) in 3f..6f); assertEquals(0f, f.swing, 0f)
        val g = AliveField(); g.beating = true; g.whirl(-1); repeat(600) { g.step(1 / 60f) }; assertEquals("the other way", -f.swung, g.swung, 0.01f)
    }
    @Test fun `only circles reach the sky`() { assertEquals(1, app.ultimate.launcher.Whirls.way("circle_right")); assertEquals(-1, app.ultimate.launcher.Whirls.way("circle_left")); assertEquals(null, app.ultimate.launcher.Whirls.way("cast")) }
}

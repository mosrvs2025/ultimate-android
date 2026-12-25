package app.ultimate.launcher

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class NightHomeTest {
    private fun Fireflies.run(s: Float, finger: Offset? = null) = repeat((s * 40).toInt()) { step(0.025f, 2f, finger) }
    private fun Fireflies.near(p: Offset) = (0 until n).map { hypot(x[it] - p.x, y[it] - p.y) }.average()
    @Test fun `they come to a finger, and stay on the screen`() { val f = Fireflies(); f.spread(2f); f.run(3f); val p = Offset(0.7f, 1.5f); val far = f.near(p); f.run(4f, p); assertTrue("$far ${f.near(p)}", f.near(p) < 0.35 && f.near(p) < far * 0.6); f.run(15f); for (i in 0 until f.n) assertTrue("${f.x[i]} ${f.y[i]}", f.x[i] in -0.15f..1.15f && f.y[i] in -0.15f..2.15f) }
    @Test fun `left alone they go to rest, and a touch wakes them`() { val f = Fireflies(); f.run(5f); assertEquals(1f, f.shown, 0.01f); f.run(24f); assertTrue(f.resting); assertEquals(0f, f.glow(0), 0f); f.wake(); assertFalse(f.resting); f.run(2f); assertEquals(1f, f.shown, 0.01f) }
    @Test fun `choices saved before there was a night sky still load`() { assertEquals(Effects(), Effects.decode("true,true,Cube,Lamp,true,true")); assertEquals(Effects(night = false), Effects.decode(Effects(night = false).encode())) }
}

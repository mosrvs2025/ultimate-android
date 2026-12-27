package app.ultimate.wear

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moves made up the way a wrist makes them: out and back with a smooth start and stop, a little unsteady, at 50 readings a second. */
class WandTest {
    private class Hand(val wand: Wand, seed: Long = 1) {
        var t = 1_000L; val said = ArrayList<Wand.Said>(); private val rnd = Random(seed)
        fun step(x: Double, y: Double, z: Double, push: Double = 0.0) { t += 20; val n = { rnd.nextGaussian() * 0.12 }; wand.accel((push + n()).toFloat()); wand.gyro((x + n()).toFloat(), (y + n()).toFloat(), (z + n()).toFloat(), t)?.let { said += it } }
        fun rest(ms: Int) = repeat(ms / 20) { step(0.0, 0.0, 0.0) }
        fun go(ms: Int, f: (Double) -> DoubleArray) { val n = ms / 20; for (i in 0..n) { val v = f(i / n.toDouble()); step(v[0], v[1], v[2], v.getOrElse(3) { 0.0 }) } }
        /** Out and back about one axis: the speed is one smooth swing and its return. */
        fun swing(axis: Int, size: Double, ms: Int = 440) = go(ms) { p -> DoubleArray(3).also { it[axis] = size * sin(2 * PI * p) } }
        fun key() = go(540) { p -> doubleArrayOf(9 * sin(3 * PI * p), 0.6 * sin(5 * p), 0.5 * cos(4 * p)) }
        fun circle(turns: Double, ms: Int = 800) = go(ms) { p -> val a = 2 * PI * turns * p; doubleArrayOf(0.2, 3.5 * sin(a), 3.5 * cos(a)) }
        fun spells() = said.filterIsInstance<Wand.Said.Did>().map { it.spell }
    }
    private fun cast(up: Int = 1, seed: Long = 1, move: Hand.() -> Unit): List<Wand.Spell> = Hand(Wand(up), seed).run { rest(300); key(); assertTrue("awake: $said", said.contains(Wand.Said.Awake)); rest(400); move(); rest(500); spells() }

    @Test fun everyMoveIsItself() { for (seed in 1L..25L) {
        assertEquals(listOf(Wand.Spell.Left), cast(seed = seed) { swing(2, 7.0) }); assertEquals(listOf(Wand.Spell.Right), cast(seed = seed) { swing(2, -7.0) })
        assertEquals(listOf(Wand.Spell.Up), cast(seed = seed) { swing(1, -7.0) }); assertEquals(listOf(Wand.Spell.Down), cast(seed = seed) { swing(1, 7.0) })
        assertEquals(listOf(Wand.Spell.CircleLeft), cast(seed = seed) { circle(1.0) }); assertEquals(listOf(Wand.Spell.CircleRight), cast(seed = seed) { circle(-1.0) })
        assertEquals(listOf(Wand.Spell.TurnRight), cast(seed = seed) { swing(0, 8.0, 520) }); assertEquals(listOf(Wand.Spell.TurnLeft), cast(seed = seed) { swing(0, -8.0, 520) })
        assertEquals(listOf(Wand.Spell.Cast), cast(seed = seed) { go(360) { p -> doubleArrayOf(0.4, 1.0 * sin(2 * PI * p), 0.6 * sin(2 * PI * p), 16 * sin(2 * PI * p)) } })
    } }
    @Test fun pullingBackIsNotACast() = assertEquals(emptyList<Wand.Spell>(), cast { go(360) { p -> doubleArrayOf(0.0, 0.0, 0.0, -16 * sin(2 * PI * p)) } })
    @Test fun onTheOtherWristUpIsStillUp() { assertEquals(listOf(Wand.Spell.Up), cast(-1) { swing(1, 7.0) }); assertEquals(listOf(Wand.Spell.Cast), cast(-1) { go(360) { p -> doubleArrayOf(0.0, 0.5, 0.0, -16 * sin(2 * PI * p)) } }) }
    @Test fun nothingHappensUntilItIsWoken() = Hand(Wand()).run { rest(200); swing(2, 9.0); rest(300); circle(1.0); rest(300); swing(0, 9.0); rest(600); swing(1, -9.0); rest(500); assertEquals(emptyList<Wand.Said>(), said) }
    @Test fun walkingAndTalkingHandsDontWakeIt() { for (seed in 1L..10L) { val h = Hand(Wand(), seed); val r = Random(seed)
        h.go(120_000) { p -> val s = p * 120; doubleArrayOf(2.6 * sin(2 * PI * 0.9 * s) + 1.5 * r.nextGaussian(), 3 * sin(2 * PI * 0.9 * s + 1), 2.5 * sin(2 * PI * 1.8 * s)) }
        assertNull("${h.said}", h.said.firstOrNull()) } }
    @Test fun wokenByMistakeItGoesBackToSleep() = Hand(Wand()).run { key(); rest(5_000); assertEquals(listOf(Wand.Said.Awake, Wand.Said.Faded), said); swing(2, 7.0); rest(400); assertEquals(2, said.size) }
}

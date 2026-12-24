package app.ultimate.wear

import app.ultimate.wear.WristPointer.Fit
import app.ultimate.wear.WristPointer.Training
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A made-up arm: it points somewhere (heading, height, roll) and gives the readings a watch on it would. */
private class Arm(val hand: Int = 1, var roll: Float = 0f) {
    var heading = 0f; var height = 0f; var now = 1_000L
    private fun axes(): Array<FloatArray> {
        // World: x forward, y left, z up. The forearm f, and the watch's own y and z axes, rolled about it.
        val f = floatArrayOf(cos(height) * cos(heading), cos(height) * sin(heading), sin(height))
        val l = floatArrayOf(-sin(heading), cos(heading), 0f)
        val n = floatArrayOf(f[1] * l[2] - f[2] * l[1], f[2] * l[0] - f[0] * l[2], f[0] * l[1] - f[1] * l[0])
        val y = FloatArray(3) { l[it] * cos(roll) + n[it] * sin(roll) }; val z = FloatArray(3) { -l[it] * sin(roll) + n[it] * cos(roll) }
        return if (hand == 1) arrayOf(f, y, z) else arrayOf(FloatArray(3) { -f[it] }, FloatArray(3) { -y[it] }, z)
    }
    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    /** Moves over [ms], 20 ms at a time, giving each reading to [to]. The turning is measured from the axes themselves. */
    fun move(ms: Int, right: Float = 0f, up: Float = 0f, twist: Float = 0f, to: (FloatArray, FloatArray, Long, Float) -> Unit) {
        val n = ms / 20
        repeat(n) {
            val a = axes(); heading -= right / n; height += up / n; roll += twist / n; val b = axes(); val dt = 0.02f
            val w = floatArrayOf(dot(b[1], a[2]) - dot(b[2], a[1]), dot(b[2], a[0]) - dot(b[0], a[2]), dot(b[0], a[1]) - dot(b[1], a[0])).map { it / 2 / dt }.toFloatArray()
            now += 20; to(w, FloatArray(3) { 9.81f * b[it][2] }, now, dt)
        }
    }
}

class WristPointerTest {
    private fun deg(d: Int) = (d * PI / 180).toFloat()

    @Test fun pointingRightAndUpMovesTheCursorThereHoweverTheWristIsRolled() {
        for (hand in intArrayOf(1, -1)) for (roll in listOf(0, 40, 90, 200)) {
            val p = WristPointer(Fit(hand)); val arm = Arm(hand, deg(roll))
            arm.move(500, right = 0.2f) { w, g, t, dt -> assertFalse(p.feed(w, g, t, dt)) }
            assertEquals("right, hand $hand roll $roll", 0.5f + 0.2f / 0.70f, p.x, 0.03f); assertEquals(0.5f, p.y, 0.03f)
            arm.move(500, up = 0.15f) { w, g, t, dt -> p.feed(w, g, t, dt) }
            assertEquals("up, hand $hand roll $roll", 0.5f - 0.15f / 0.55f, p.y, 0.03f)
        }
    }

    @Test fun aTwistTapsOnceAndLeavesTheCursorAlone() {
        val p = WristPointer(); val arm = Arm(); var taps = 0
        arm.move(400, right = 0.15f) { w, g, t, dt -> p.feed(w, g, t, dt) }
        arm.move(300) { w, g, t, dt -> p.feed(w, g, t, dt) }
        val x = p.x; val y = p.y
        arm.move(120, twist = 0.8f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        arm.move(140, twist = -0.8f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        arm.move(300) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        assertEquals(1, taps); assertEquals(x, p.x, 0.01f); assertEquals(y, p.y, 0.01f)
    }

    @Test fun turningTheWristOverWithoutComingBackIsNotATap() {
        val p = WristPointer(); val arm = Arm(); var taps = 0
        arm.move(300, twist = 1.5f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        arm.move(900) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        arm.move(1_000, twist = -1.5f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }
        assertEquals(0, taps)
    }

    @Test fun aFastSwingIsNotATap() {
        val p = WristPointer(); val arm = Arm(); var taps = 0
        repeat(3) { arm.move(140, right = 0.8f, twist = 0.3f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ }; arm.move(140, right = -0.8f, twist = -0.3f) { w, g, t, dt -> if (p.feed(w, g, t, dt)) taps++ } }
        assertEquals(0, taps)
    }

    @Test fun anArmHangingDownMovesNothing() {
        val p = WristPointer(); val arm = Arm().apply { height = deg(-80) }
        arm.move(600, right = 1f) { w, g, t, dt -> p.feed(w, g, t, dt) }
        assertTrue(p.resting); assertEquals(0.5f, p.x, 0.001f)
    }

    @Test fun trainingLearnsWhichWristAndHowFarYouSwing() {
        for (hand in intArrayOf(1, -1)) {
            val tr = Training(); val arm = Arm(hand, deg(30)).apply { height = deg(-85) }
            val feed = { w: FloatArray, g: FloatArray, t: Long, dt: Float -> tr.feed(w, g, t, dt); Unit }
            arm.move(1_200, to = feed); assertEquals(Training.Step.Across, tr.step)
            arm.move(800, up = deg(85), to = feed); arm.move(700, to = feed)
            // Going to the left edge first is not the sweep.
            arm.move(500, right = -0.4f, to = feed); arm.move(700, to = feed); assertEquals(Training.Step.Across, tr.step)
            arm.move(700, right = 0.8f, to = feed); arm.move(700, to = feed); assertEquals(Training.Step.Up, tr.step)
            arm.move(500, up = -0.3f, to = feed); arm.move(700, to = feed); assertEquals(Training.Step.Up, tr.step)
            arm.move(600, up = 0.6f, to = feed); arm.move(700, to = feed); assertEquals(Training.Step.Done, tr.step)
            assertEquals(hand, tr.fit.hand); assertEquals(0.72f, tr.fit.wide, 0.05f); assertEquals(0.54f, tr.fit.tall, 0.05f)
            assertEquals(tr.fit, Fit.read(tr.fit.save()))
        }
    }

    @Test fun aTinySweepAsksForABiggerOne() {
        val tr = Training(); val arm = Arm().apply { height = deg(-85) }
        val feed = { w: FloatArray, g: FloatArray, t: Long, dt: Float -> tr.feed(w, g, t, dt); Unit }
        arm.move(1_200, to = feed); arm.move(800, up = deg(85), to = feed); arm.move(700, to = feed)
        arm.move(300, right = 0.15f, to = feed); arm.move(700, to = feed)
        assertEquals(Training.Step.Across, tr.step); assertEquals("A little bigger", tr.hint)
    }

    @Test fun brokenSavedTrainingIsIgnored() { for (s in listOf(null, "", "0,1,1", "1,NaN,1", "1,0.5", "1,9,1")) assertNull(s, Fit.read(s)) }
}

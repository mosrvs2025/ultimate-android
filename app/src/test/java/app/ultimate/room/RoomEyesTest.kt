package app.ultimate.room

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** A made-up person walks in a made-up room, seen by made-up phones whose pictures are a little wrong, as real ones are. */
class RoomEyesTest {
    /** A phone standing somewhere, turned and tilted, that knows only its own picture and which way is up. */
    private class Phone(val at: V3, val turn: Double, val tilt: Double, val roll: Double, val clock: Long = 0, seed: Long = 1, val noise: Double = 0.006, val guess: Double = 0.06, val scale: Double = 1.0) {
        val r = Random(seed); val place = EyePlace(turn, at)
        // The camera's own axes in the room.
        private val z0 = place.way(V3(0.0, -sin(tilt), cos(tilt))); private val down0 = place.way(V3(0.0, -cos(tilt), -sin(tilt))); private val x0 = place.way(V3(1.0, 0.0, 0.0))
        private val x = x0 * cos(roll) + down0 * sin(roll); private val y = down0 * cos(roll) - x0 * sin(roll)
        fun cam(p: V3) = (p - at).let { V3(it dot x, it dot y, it dot z0) }
        val up = V3(x.y, y.y, z0.y)
        fun look(body: List<V3>, now: Long, hidden: Set<Int> = emptySet()): EyeLook { val hips = cam((body[23] + body[24]) * 0.5); fun g(s: Double) = r.nextGaussian() * s
            return EyeLook(now - clock, up, body.mapIndexed { i, p -> val c = cam(p); val b = (c - hips) * scale; EyeJoint(c.x / c.z + g(noise), c.y / c.z + g(noise), if (i in hidden || c.z < 0.3 || abs(c.x / c.z) > 0.75 || abs(c.y / c.z) > 0.95) 0.1 else 0.9, V3(b.x + g(guess * 0.5), b.y + g(guess * 0.5), b.z + g(guess))) }) }
    }
    /** 33 joints as the pose model numbers them; only the ones that matter are placed with care. Floor at -1.2: the first phone stands on a shelf. */
    private fun person(x: Double, z: Double, face: Double, arm: V3 = V3(0.25, 0.9, 0.15)): List<V3> { fun j(s: Double, h: Double, f: Double) = V3(x + cos(face) * s + sin(face) * f, h - 1.2, z - sin(face) * s + cos(face) * f)
        val l = Array(33) { j(0.0, 1.0, 0.0) }; for (i in 0..10) l[i] = j((i - 5) * 0.012, 1.6 + (i % 3) * 0.02, 0.09); l[11] = j(0.19, 1.42, 0.0); l[12] = j(-0.19, 1.42, 0.0); l[13] = j(0.27, 1.15, 0.05); l[14] = j(-0.27, 1.15, 0.05); l[15] = j(arm.x, arm.y, arm.z); l[16] = j(-0.26, 0.92, 0.12)
        for (i in 17..22) l[i] = l[if (i % 2 == 1) 15 else 16] + V3(0.02, 0.03, 0.01); l[23] = j(0.11, 0.95, 0.0); l[24] = j(-0.11, 0.95, 0.0); l[25] = j(0.12, 0.5, 0.04); l[26] = j(-0.12, 0.5, 0.0); for (i in 27..32) l[i] = j(if (i % 2 == 1) 0.12 else -0.12, 0.07, (i - 27) * 0.03); return l.toList() }
    private fun walk(a: Phone, b: Phone, seconds: Int = 20, line: Boolean = false): Pair<List<EyeLook>, List<EyeLook>> { val one = ArrayList<EyeLook>(); val two = ArrayList<EyeLook>()
        fun at(t: Long): List<V3> { val s = t / 1000.0; return if (line) person(0.0, 2.6 + sin(s * 0.7) * 0.9, 0.0) else person(sin(s * 0.55) * 0.9, 2.7 + sin(s * 0.38 + 1) * 0.9, s * 0.3) }
        for (t in 0L until seconds * 1000L step 90) { one += a.look(at(t), t); two += b.look(at(t + 37), t + 37) }; return one to two }
    private val one = Phone(V3.ZERO, 0.0, 0.12, 0.03, seed = 3)
    private val two = Phone(V3(2.4, 0.35, 1.2), -1.25, 0.2, -0.05, clock = 180, seed = 4)
    private fun turnOff(a: Double, b: Double) = Math.toDegrees(abs(((a - b + 3 * PI) % (2 * PI)) - PI))

    @Test fun twentySecondsOfWalkingTellWhereTheOtherPhoneStands() {
        val (a, b) = walk(one, two); val f = RoomFit.solve(a, b)!!
        assertTrue("miss ${f.miss} pairs ${f.pairs}", f.good); assertTrue("turned ${turnOff(f.place.turn, two.turn)} deg wrong", turnOff(f.place.turn, two.turn) < 2.5)
        assertTrue("${(f.place.at - two.at).length} m wrong: ${f.place.at}", (f.place.at - two.at).length < 0.15); assertTrue("clock ${f.offset}", abs(f.offset - 180) <= 45)
    }
    @Test fun itHoldsForOtherRooms() { for ((k, p) in listOf(Triple(V3(-1.8, -0.4, 0.6), 1.0, 0.0), Triple(V3(0.4, 0.2, 5.4), PI - 0.1, 0.15), Triple(V3(1.5, 0.9, 0.2), -0.6, 0.35)).withIndex()) {
        val q = Phone(p.first, p.second, p.third, 0.1, clock = -120, seed = 20L + k); val (a, b) = walk(one, q); val f = RoomFit.solve(a, b); assertNotNull("room $k", f)
        assertTrue("room $k: ${(f!!.place.at - q.at).length} m, ${turnOff(f.place.turn, q.turn)} deg, miss ${f.miss}", (f.place.at - q.at).length < 0.3 && turnOff(f.place.turn, q.turn) < 4 && f.good) } }
    @Test fun aHandIsFoundInTheRoom() {
        val (a, b) = walk(one, two); val f = RoomFit.solve(a, b)!!; val off = ArrayList<Double>(); val alone = ArrayList<Double>()
        for (k in 0 until 60) { val p = person(0.3 * sin(k * 0.3), 2.5, 0.2, V3(0.45, 1.1 + 0.3 * sin(k * 0.2), 0.3)); val la = one.look(p, 0); val body = RoomMeet.body(0, listOf(EyePlace.FIRST to la, f.place to two.look(p, 0)))!!; off += (body.joints[15]!! - p[15]).length; la.alone(15)?.let { alone += (it - p[15]).length } }
        val mid = off.sorted()[30]; assertTrue("$mid m", mid < 0.09); assertTrue("two see better than one: $mid, ${alone.sorted()[alone.size / 2]}", mid < alone.sorted()[alone.size / 2])
    }
    @Test fun aHandOnlyOnePhoneSeesIsStillThere() {
        val (a, b) = walk(one, two); val f = RoomFit.solve(a, b)!!; val off = (0 until 40).map { val p = person(0.1, 2.5, 0.2); val body = RoomMeet.body(0, listOf(EyePlace.FIRST to one.look(p, 0, setOf(15)), f.place to two.look(p, 0)))!!; (body.joints[15]!! - p[15]).length }.sorted()[20]
        assertTrue("$off m", off < 0.22)
    }
    @Test fun oneStraightLineIsNotEnoughAndItSaysSo() { val (a, b) = walk(one, two, line = true); assertNull(RoomFit.solve(a, b)) }
    @Test fun standingStillIsNotEnough() { val l = (0L until 20_000 step 90).map { one.look(person(0.0, 2.5, 0.0), it) }; val m = (0L until 20_000 step 90).map { two.look(person(0.0, 2.5, 0.0), it) }; assertNull(RoomFit.solve(l, m)) }
    @Test fun aPhoneThatWasMovedShows() { val (a, b) = walk(one, two); val f = RoomFit.solve(a, b)!!; val nudged = Phone(two.at + V3(0.0, 0.0, 0.3), two.turn + 0.2, two.tilt, two.roll, seed = 9)
        fun moved(q: Phone): Boolean { val d = EyeDrift(f.miss); return (0 until 120).any { k -> val p = person(0.2 * sin(k * 0.1), 2.4, 0.1); RoomMeet.body(0, listOf(EyePlace.FIRST to one.look(p, 0), f.place to q.look(p, 0)))?.let(d::update) == true } }
        assertFalse(moved(two)); assertTrue(moved(nudged)) }
    /** Real pictures are blurrier than made-up ones: joints a few centimetres off, bodies guessed eight percent too big, by one phone more than the other. */
    @Test fun messyCamerasStillWorkWellEnough() {
        val a = Phone(V3.ZERO, 0.0, 0.12, 0.03, seed = 31, noise = 0.018, guess = 0.12, scale = 1.08); val b = Phone(two.at, two.turn, two.tilt, two.roll, clock = 90, seed = 32, noise = 0.018, guess = 0.12, scale = 0.97)
        val (x, y) = walk(a, b); val f = RoomFit.solve(x, y)!!; println("MESSY miss=${f.miss} off=${(f.place.at - b.at).length} turn=${turnOff(f.place.turn, b.turn)} clock=${f.offset}")
        assertTrue("miss ${f.miss}", f.good); assertTrue("${(f.place.at - b.at).length}", (f.place.at - b.at).length < 0.35); assertTrue(turnOff(f.place.turn, b.turn) < 5)
        val off = (0 until 60).map { k -> val p = person(0.2, 2.5, 0.2 + k * 0.01); (RoomMeet.body(0, listOf(EyePlace.FIRST to a.look(p, 0), f.place to b.look(p, 0)))!!.joints[15]!! - p[15]).length }.sorted()[30]; println("MESSY hand=$off"); assertTrue("$off", off < 0.25)
    }

    @Test fun aSpotCountsOnceUntilYouLeaveIt() { val s = AirSpot("a", "Lamp", V3(1.0, 0.0, 2.0), "torch"); val t = SpotTouch(); val inIt = listOf(V3(1.05, 0.05, 2.0)); val out = listOf(V3(1.6, 0.0, 2.0))
        assertNull(t.update(inIt, listOf(s), 0)); assertNull(t.update(inIt, listOf(s), 300)); assertEquals(s, t.update(inIt, listOf(s), 460)); assertNull(t.update(inIt, listOf(s), 3_000))
        t.update(out, listOf(s), 3_100); assertNull(t.update(inIt, listOf(s), 3_200)); assertEquals(s, t.update(inIt, listOf(s), 3_700)) }
    @Test fun passingThroughASpotDoesNothing() { val s = AirSpot("a", "Lamp", V3(1.0, 0.0, 2.0), "torch"); val t = SpotTouch(); for (k in 0..20) assertNull(t.update(listOf(V3(0.5 + k * 0.05, 0.0, 2.0)), listOf(s), k * 40L)) }
    @Test fun youPointAtOnePhoneNotTheOther() { val phones = mapOf("fold" to V3.ZERO, "flip" to V3(2.4, 0.3, 1.2)); val eyes = V3(0.0, 0.45, 2.6); val shoulder = V3(0.2, 0.2, 2.6); val p = PointAt(); val hand = eyes + (phones["flip"]!! - eyes).unit() * 0.7
        assertNull(p.update(eyes, shoulder, hand, phones, 0)); assertEquals("flip", p.update(eyes, shoulder, hand, phones, 650)); assertNull("said once", p.update(eyes, shoulder, hand, phones, 900)); assertEquals("flip", p.chosen)
        assertNull("an arm hanging down points at nothing", PointAt().run { update(eyes, shoulder, shoulder + V3(0.05, -0.6, 0.0), phones, 0); update(eyes, shoulder, shoulder + V3(0.05, -0.6, 0.0), phones, 900) }) }
    @Test fun aLookSurvivesTheTrip() { val l = one.look(person(0.2, 2.5, 0.3), 1234); val r = EyeWire.readAll(EyeWire.write(listOf(l, l))); assertEquals(2, r.size); val q = r[0]; assertEquals(1234, q.at); assertTrue(EyeWire.write(l).length < 1_000)
        for (i in 0..32) { assertEquals(l.joints[i].a, q.joints[i].a, 0.0003); assertEquals(l.joints[i].body.z, q.joints[i].body.z, 0.003) }; assertNull(EyeWire.read("1,2,3")); assertNull(EyeWire.read(EyeWire.write(l).replaceFirst(';', ':'))) }
    @Test fun spotsAndPlacesAreKept() { val l = listOf(AirSpot("1", "By the\tbed", V3(1.0, -0.2, 2.0), "torch")); assertEquals("By the bed", SpotStore.read(SpotStore.write(l)).single().name); assertEquals(l[0].at, SpotStore.read(SpotStore.write(l))[0].at); assertEquals(two.place, SpotStore.place(SpotStore.write(two.place))); assertNull(SpotStore.place("1,2")); assertTrue(SpotStore.read("junk").isEmpty()) }
    @Test fun theWalkSaysWhatIsMissing() { assertEquals(0f, WalkSoFar.of(emptyList()).part); val (a, b) = walk(one, two); val w = WalkSoFar.of(RoomFit.pairs(a, b, 180)); assertTrue("$w", w.part > 0.9f); val (c, d) = walk(one, two, line = true); assertEquals("Walk from side to side", WalkSoFar.of(RoomFit.pairs(c, d, 180)).tip) }
}

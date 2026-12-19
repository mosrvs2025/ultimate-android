package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripsTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** A light's box: dark housing, with [lit] pixels of one lamp colour. */
    private fun box(lamp: Int, lit: Int = 40, total: Int = 400) = IntArray(total) { if (it < lit) lamp else argb(25, 25, 28) }

    @Test fun readsWhichLampIsLit() {
        assertEquals(LightState.Red, TrafficLights.classify(box(argb(255, 40, 30))))
        assertEquals(LightState.Green, TrafficLights.classify(box(argb(40, 255, 160))))
        assertEquals(LightState.Amber, TrafficLights.classify(box(argb(255, 170, 20))))
    }

    @Test fun darkOrPaleBoxesAreUnknown() {
        assertEquals(LightState.Unknown, TrafficLights.classify(IntArray(400) { argb(20, 20, 20) }))
        // The sky behind an unlit light: bright but not strongly coloured.
        assertEquals(LightState.Unknown, TrafficLights.classify(IntArray(400) { argb(200, 215, 235) }))
    }

    @Test fun twoColoursTiedIsUnknown() {
        val px = IntArray(400) { when { it < 30 -> argb(255, 40, 30); it < 60 -> argb(40, 255, 160); else -> argb(25, 25, 28) } }
        assertEquals(LightState.Unknown, TrafficLights.classify(px))
    }

    private fun light(x: Float = 0.5f, size: Float = 0.06f, top: Float = 0.2f) = Seen(RoadKind.TrafficLight, x - size / 2, top, x + size / 2, top + size * 2.5f, 0.7f)

    @Test fun saysGreenOnceAfterWaitingAtRed() {
        val w = SignalWatch()
        var t = 0L
        val alerts = mutableListOf<RoadAlert>()
        repeat(10) { w.feed(t, 0f, listOf(light() to LightState.Red), emptyList()).alert?.let(alerts::add); t += 300 }
        repeat(4) { w.feed(t, 0f, listOf(light() to LightState.Green), emptyList()).alert?.let(alerts::add); t += 300 }
        assertEquals(listOf(RoadAlert.LightGreen), alerts)
        assertEquals(1, w.redWaits)
    }

    @Test fun neverSaysGreenWhileMoving() {
        val w = SignalWatch()
        var t = 0L
        repeat(10) { w.feed(t, 10f, listOf(light() to LightState.Red), emptyList()); t += 300 }
        repeat(4) { assertNull(w.feed(t, 10f, listOf(light() to LightState.Green), emptyList()).alert); t += 300 }
        assertEquals(0, w.redWaits)
    }

    @Test fun greenWithoutARedFirstSaysNothing() {
        val w = SignalWatch()
        var t = 0L
        repeat(10) { assertNull(w.feed(t, 0f, listOf(light() to LightState.Green), emptyList()).alert); t += 300 }
    }

    @Test fun picksTheLightFacingYou() {
        // A big light off at the edge and one near the middle: the middle one counts.
        val picked = SignalWatch.pick(listOf(light(x = 0.95f, size = 0.1f) to LightState.Green, light(x = 0.55f, size = 0.05f) to LightState.Red))
        assertEquals(LightState.Red, picked)
        // A light low in the picture (a reflection on the bonnet) does not.
        assertNull(SignalWatch.pick(listOf(light(top = 0.75f) to LightState.Red)))
    }

    @Test fun stopSignsAreCountedOncePerSign() {
        val w = SignalWatch()
        val sign = Seen(RoadKind.StopSign, 0.6f, 0.3f, 0.7f, 0.4f, 0.8f)
        var t = 0L
        repeat(12) { w.feed(t, 8f, emptyList(), listOf(sign)); t += 300 }
        assertEquals(1, w.stopSigns)
    }

    /** A straight drive north along a meridian: [speeds] one a second, positions following them. */
    private fun drive(speeds: List<Float>, accuracy: Float = 5f): TripLog {
        val log = TripLog(0)
        var lat = 37.0
        speeds.forEachIndexed { i, v ->
            log.add(TripPoint(i * 1000L, lat, -122.0, v, accuracy))
            lat += v / 111_195.0
        }
        return log
    }

    @Test fun distanceAndTimesAddUp() {
        val t = drive(List(60) { 15f }).finish(60_000, 0, 0, 0, 0)
        assertEquals(59 * 15.0, t.distanceM, 10.0)
        assertEquals(15f, t.maxMps, 0.01f)
        assertEquals(59_000L, t.movingMs)
        assertEquals(15f, t.avgMovingMps, 0.5f)
        assertEquals(100, t.smoothness)
    }

    @Test fun aHardBrakeIsCountedOnce() {
        // 20 m/s, then down to 0 in about four seconds (5 m/s²), then waiting.
        val speeds = List(10) { 20f } + listOf(15f, 10f, 5f, 0f) + List(10) { 0f }
        val t = drive(speeds).finish(24_000, 0, 0, 0, 0)
        assertEquals(1, t.hardBrakes)
        assertEquals(1, t.stops)
        assertTrue(t.smoothness < 100)
    }

    @Test fun gentleDrivingHasNoHardMoments() {
        val speeds = (0..20).map { it * 1f } + List(10) { 20f } + (20 downTo 0).map { it * 1f }
        val t = drive(speeds).finish(60_000, 0, 0, 0, 0)
        assertEquals(0, t.hardBrakes); assertEquals(0, t.hardStarts)
    }

    @Test fun vagueFixesDoNotAddDistance() {
        val t = drive(List(30) { 15f }, accuracy = 80f).finish(30_000, 0, 0, 0, 0)
        assertEquals(0.0, t.distanceM, 0.01)
    }

    @Test fun tripsSurviveBeingSaved() {
        val t = drive(List(40) { 12f }).finish(40_000, 2, 1, 3, 1)
        val back = Trip.decode(t.encode())!!
        assertEquals(t.copy(distanceM = back.distanceM, maxMps = back.maxMps, route = back.route), back)
        assertEquals(t.distanceM, back.distanceM, 0.1)
        assertEquals(t.route.size, back.route.size)
        assertNull(Trip.decode("not a trip"))
    }

    @Test fun routesAreKeptSmall() {
        val t = drive(List(3000) { 30f }).finish(3_000_000, 0, 0, 0, 0)
        assertTrue(t.route.size <= TripLog.MAX_ROUTE)
    }

    @Test fun tripWordsReadNaturally() {
        assertEquals("1.0 mi", TripText.distance(1609.344, true))
        assertEquals("12 km", TripText.distance(12_000.0, false))
        assertEquals("1 h 5 min", TripText.duration(65 * 60_000L))
        val t = drive(List(10) { 10f }).finish(10_000, 0, 0, 2, 0)
        assertTrue(TripText.moments(t).contains("waited at 2 red lights"))
    }
}

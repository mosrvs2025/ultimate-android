package app.ultimate.drive

import app.ultimate.drive.ParkSense.Say
import org.junit.Assert.*
import org.junit.Test

class ParkSenseTest {
    private val p = ParkSense(); private var t = 0L
    private val held = floatArrayOf(0f, 9.6f, 2f); private val hand = floatArrayOf(2f, 4f, 8.7f); private val floor = floatArrayOf(9.5f, 1f, 2f)
    /** [s] seconds at a speed (null for no GPS) with the phone one way up. Everything it said. */
    private fun go(s: Int, mps: Float?, g: FloatArray = held, traffic: Boolean = false): List<Say> = buildList {
        repeat(s * 10) { i -> t += 100; if (traffic) p.traffic(t); p.down(t, g[0], g[1], g[2])?.let(::add); if (i % 10 == 0 && mps != null) p.speed(t, mps)?.let(::add) } }

    @Test fun takingThePhoneOutOnceStoppedIsParked() {
        assertTrue(go(60, 15f).isEmpty()); assertTrue(go(20, 0f).isEmpty())
        assertEquals(listOf(Say.Parked), go(5, 0f, hand)); assertEquals(ParkSense.Why.Lifted, p.why)
        // Said once.
        assertTrue(go(60, 0f, hand).isEmpty())
    }

    @Test fun aLightOrAQueueIsNotParking() {
        go(60, 15f); assertTrue(go(120, 0f, traffic = true).isEmpty())
        // Picking it up at a red light says nothing for a good while.
        assertTrue(go(20, 0f, hand, traffic = true).isEmpty())
        // The light is out of its sight now, but it was red: it only asks, and late.
        assertEquals(listOf(Say.Maybe), go(60, 0f, hand))
        assertTrue(go(30, 10f).none { it == Say.Parked || it == Say.Maybe })
    }

    @Test fun stillForAWhileOnlyAsks() {
        go(60, 15f); assertEquals(listOf(Say.Maybe), go(90, 0f)); assertEquals(ParkSense.Why.Still, p.why)
        // Driving on takes it back, and the next stop starts afresh.
        assertEquals(listOf(Say.Moving), go(10, 12f)); assertTrue(go(20, 0f).isEmpty())
        // "Still driving" isn't asked again at this stop.
        assertEquals(listOf(Say.Maybe), go(40, 0f)); p.no(); assertTrue(go(120, 0f).isEmpty())
    }

    @Test fun theCarsBluetoothGoingOffIsParkedEvenWithNoGps() {
        go(5, 15f); p.car(t, true); go(30, 15f); go(3, 0f); assertNull(p.car(t, false)); assertEquals(listOf(Say.Parked), go(4, 0f)); assertEquals(ParkSense.Why.CarLeft, p.why)
        val q = ParkSense(); var n = 0L; repeat(20) { n += 1_000; q.speed(n, 12f) }; q.car(n, true)
        // A garage: no fix for a while, then the car goes off. A drop on the move is only Bluetooth being Bluetooth.
        n += 10_000; q.car(n, false); n += 2_500; assertEquals(Say.Parked, q.down(n, 0f, 9.6f, 2f) ?: q.speed(n, null))
        val r = ParkSense(); n = 0; repeat(20) { n += 1_000; r.speed(n, 12f) }; r.car(n, true); r.car(n, false); repeat(20) { n += 1_000; assertNull(r.speed(n, 12f)) }
    }

    @Test fun fallingOutWhileDrivingIsASlipNotParking() {
        go(60, 15f); assertEquals(Say.Slipped, go(2, 15f, floor).first())
        // Lying still in its new place: that's how it sits now, and stopping there isn't parking.
        assertEquals(listOf(Say.Settled), go(5, 15f, floor)); assertTrue(go(20, 0f, floor).isEmpty())
        // Put back: another slip, settled again.
        assertEquals(listOf(Say.Slipped, Say.Settled), go(8, 15f, held))
    }

    @Test fun neverDroveNeverParks() { assertTrue(go(300, 0f).isEmpty()); assertTrue(go(10, 0f, hand).isEmpty()) }
}

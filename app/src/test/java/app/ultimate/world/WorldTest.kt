package app.ultimate.world

import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldTest {
    // A made-up spot in the sea.
    private val lat = 10.0; private val lon = -30.0
    private fun at(e: Double, n: Double, src: Pair<Double, Double>, i: Int = 0): Hearing {
        val d = kotlin.math.hypot(e - src.first, n - src.second).coerceAtLeast(1.0)
        return Hearing("k", "Wi-Fi", "Test net", (-40 - 27 * log10(d)).toInt(), lat + n / 111_132.0, lon + e / (111_132.0 * cos(Math.toRadians(lat))), 6, 1_000L + i)
    }
    private fun off(p: Pin, src: Pair<Double, Double>) = WorldMath.metres(p.lat, p.lon, lat + src.second / 111_132.0, lon + src.first / (111_132.0 * cos(Math.toRadians(lat))))

    @Test fun `walking round something finds it`() {
        val src = 12.0 to -7.0; val walk = (0 until 24).map { val a = it * Math.PI / 12; at(25 * kotlin.math.cos(a), 25 * kotlin.math.sin(a), src, it) }
        val p = WorldMath.pin(walk)!!; assertTrue("${off(p, src)} within ${p.within}", off(p, src) <= p.within); assertTrue(off(p, src) < 15.0)
    }
    @Test fun `heard from one spot only it admits how little it knows`() {
        val src = 30.0 to 0.0; val p = WorldMath.pin(List(20) { at(0.0, 0.0, src, it) })!!; assertTrue("${p.within}", p.within >= 30)
    }
    @Test fun `a phone that didn't know where it was says nothing`() = assertNull(WorldMath.pin(listOf(at(0.0, 0.0, 5.0 to 0.0).copy(within = 400))))
    @Test fun `a long stay is one hearing, a walk is many`() {
        val still = List(50) { at(0.0, 0.0, 9.0 to 0.0, it) }; val walk = List(5) { at(20.0 + it * 15, 0.0, 9.0 to 0.0, it) }
        assertEquals(6, WorldMath.thin(still + walk).size)
    }

    private val evening = List(24) { if (it >= 18 || it < 2) 9 else 0 }
    private val place = WorldPlace("Reef", lat, lon, 12, 0L, 86_400_000L * 9, 14, evening, listOf(PlaceThing("Wi-Fi", "Pearl | net", -48, 1f), PlaceThing("Bluetooth", "Buoy", -80, 0.5f)))
    private fun write(c: WorldChoice) = WorldExport.markdown(listOf(place), listOf(WorldMath.pin(listOf(at(0.0, 0.0, 5.0 to 0.0)))!!), c, 86_400_000L * 10, ZoneId.of("UTC"))

    @Test fun `hours over midnight are one stretch`() { assertEquals("18-02", WorldExport.usual(evening)); assertNull(WorldExport.usual(List(24) { 0 })) }
    @Test fun `exact spots stay out unless you ask for them`() {
        val safe = write(WorldChoice()); assertFalse(safe, "10.0000" in safe || "-30.0000" in safe); assertTrue("I left out exact locations" in safe)
        assertTrue("10.00000, -30.00000" in write(WorldChoice(exact = true)))
    }
    @Test fun `what is switched off isn't in the file`() {
        val t = write(WorldChoice(wifi = false, times = false)); assertFalse("Pearl" in t || "Test net" in t || "18-02" in t); assertTrue("Buoy" in t)
    }
    @Test fun `a name can't break the table`() = assertTrue("Pearl net" in write(WorldChoice()))
    @Test fun `something heard between two steps is put between them`() {
        val t = Trail(); t.add(Step(1_000, 10.0, 20.0, 5)); t.add(Step(3_000, 12.0, 20.0, 9)); val s = t.at(2_000)!!
        assertEquals(11.0, s.lat, 1e-9); assertEquals(9, s.within); assertEquals(12.0, t.at(6_000)!!.lat, 0.0); assertNull("too long ago", t.at(8_000)); assertNull(Trail().at(1))
    }
}

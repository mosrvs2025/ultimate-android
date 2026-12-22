package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up networks and roads. */
class WifiLogTest {
    @Test fun placesEachWhereItWasStrongest() {
        val r = RoadRadio()
        // North at about 20 m/s, heard at three strengths.
        for (i in 0..20) r.moved(i * 1_000L, 40.0 + i * 0.00018, -75.0)
        listOf(2_000L to -80, 10_000L to -50, 18_000L to -75).forEach { (t, dbm) -> val (la, lo) = r.where(t)!!; r.seen(t, la, lo, "aa", "Cafe", dbm, 5_180, true) }
        val s = r.spots { "x$it" }.single()
        assertEquals(40.0018, s.lat, 1e-6); assertEquals(-50, s.dbm); assertEquals(10_000L, s.atMs); assertEquals("5 GHz", s.band); assertTrue(s.open); assertEquals("xaa", s.id); assertEquals(3, s.seen)
        assertNull("no fix near then: better no place than a wrong one", r.where(40_000)); assertEquals(1, r.count)
    }

    @Test fun savedAndReadBack() {
        val s = WifiSpot("ab12", "Bob's\tWi-Fi", 40.12345, -75.54321, -61, 5L, 2_437, false, 4, 1_700)
        assertEquals(s.copy(name = "Bob's Wi-Fi"), WifiSpot.decode(s.encode())); assertTrue(s.moving); assertNull(WifiSpot.decode("nonsense")); assertEquals("", WifiSpot.decode(s.copy(name = "").encode())!!.name)
    }

    @Test fun listsNamesAndGroupsDots() {
        val a = WifiSpot("1", "Shop", 40.0, -75.0, -50, 10, open = true); val b = a.copy(id = "2", lat = 40.00005, atMs = 11, dbm = -80, open = false); val c = a.copy(id = "3", name = "", lat = 40.01, atMs = 5, open = false); val d = c.copy(id = "4", name = "Alpha", atMs = 20)
        val all = listOf(a, b, c, d)
        assertEquals(listOf("Shop", "Alpha", ""), WifiMath.names(all).map { it.name }); assertEquals("1", WifiMath.names(all)[0].best.id); assertEquals(listOf("Alpha"), WifiMath.names(all, "alp").map { it.name })
        assertEquals(listOf(2, 2), WifiMath.dots(all).map { it.size })
        assertEquals(1, WifiMath.filter(all, WifiFilter.Open, emptyMap()).size); assertEquals(listOf("4"), WifiMath.filter(all, WifiFilter.Before, mapOf("4" to 2)).map { it.id })
        val f = WifiMath.facts(all, mapOf("4" to 2)); assertTrue(f.toString(), "1 had no password" in f && "1 you've passed on earlier drives" in f); assertFalse(f.any { "common" in it })
    }
}

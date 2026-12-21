package app.ultimate.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveLogicTest {
    @Test fun carBluetoothStartsAndEndsADrive() {
        val d = DriveDetector()
        assertEquals(DriveDetector.Why.Car, d.onCar(true)?.why)
        // Standing at a light with the car connected never ends it.
        for (t in 0..600 step 5) assertNull(d.onSpeed(t * 1000L, 0f))
        assertTrue(d.state.driving)
        assertFalse(d.onCar(false)!!.driving)
    }

    @Test fun speedStartsADriveOnlyWhenItLasts() {
        val d = DriveDetector()
        // 10 m/s for 15 s is not yet a drive; a 20 s gap starts the count again.
        for (t in 0..15) assertNull(d.onSpeed(t * 1000L, 10f))
        assertNull(d.onSpeed(36_000, 10f))
        for (t in 37..55) assertNull(d.onSpeed(t * 1000L, 10f))
        val on = d.onSpeed(56_000, 10f)
        assertEquals(DriveDetector.Why.Speed, on?.why)
        // Walking pace never starts one.
        val w = DriveDetector()
        for (t in 0..120) assertNull(w.onSpeed(t * 1000L, 1.4f))
    }

    @Test fun aLongStopEndsADriveNoticedFromSpeed() {
        val d = DriveDetector()
        for (t in 0..20) d.onSpeed(t * 1000L, 12f)
        assertTrue(d.state.driving)
        // A 2-minute light does not end it.
        for (t in 21..140) assertNull(d.onSpeed(t * 1000L, 0f))
        assertTrue(d.state.driving)
        d.onSpeed(141_000, 12f)
        // Parked for 5 minutes does.
        var off: DriveDetector.State? = null
        for (t in 142..460) d.onSpeed(t * 1000L, 0f)?.let { off = it }
        assertFalse(off!!.driving)
        assertFalse(d.state.driving)
        // Fixes that make no sense are ignored.
        assertNull(DriveDetector().onSpeed(0, 200f))
        assertNull(DriveDetector().onSpeed(0, Float.NaN))
    }

    @Test fun aSpeedDriveNobodyWatchedEndsAfterABreak() {
        val d = DriveDetector()
        for (t in 0..20) d.onSpeed(t * 1000L, 12f)
        d.expire(60_000); assertTrue(d.state.driving)
        assertFalse(d.expire(20_000 + 3_600_000L)!!.driving)
        // With the car still connected it's still a drive.
        val c = DriveDetector().apply { onCar(true) }
        assertNull(c.expire(3_600_000L)); assertTrue(c.state.driving)
    }

    @Test fun bumpsNeedTwoReadingsAndCoolDown() {
        val b = Impact.Bump()
        val hit = 3f * Impact.G
        assertFalse(b.sample(0, hit, 0f, 0f))          // one spike: the phone rattling
        assertFalse(b.sample(20, 0f, 0f, 1f))
        assertFalse(b.sample(40, hit, 0f, 0f))
        assertTrue(b.sample(60, 0f, hit, 0f))           // two in a row: a hit
        assertFalse(b.sample(80, hit, 0f, 0f)); assertFalse(b.sample(100, hit, 0f, 0f))   // the same crash, not a new one
        assertTrue(b.sample(11_000, hit, 0f, 0f) || b.sample(11_020, hit, 0f, 0f))
        // Hard braking (about 0.8 g) is not a bump.
        val c = Impact.Bump()
        for (t in 0..50) assertFalse(c.sample(t * 20L, 0.8f * Impact.G, 0f, 0f))
    }

    @Test fun suddenStopsFromGps() {
        val s = Impact.SuddenStop()
        assertFalse(s.sample(0, 20f)); assertFalse(s.sample(1_000, 19f))
        assertTrue(s.sample(2_000, 10f))                // lost 10 m/s in 2 s
        val g = Impact.SuddenStop()
        // Slowing down normally for a light is not one.
        var t = 0L; var v = 20f
        while (v > 0f) { assertFalse(g.sample(t, v)); t += 1_000; v -= 2f }
    }

    @Test fun loopDeletesTheOldestButNeverTheOneRecording() {
        val mb = 1_000_000L
        val clips = (0 until 6).map { DashLoop.Clip("c$it", it * 60_000L, 100 * mb) }
        // 600 MB in a 350 MB loop: the three oldest go.
        assertEquals(listOf("c0", "c1", "c2"), DashLoop.toDelete(clips, 350 * mb, 50_000 * mb, recording = "c5").map { it.name })
        // The phone nearly full: delete until 1 GB is free, even under the limit.
        assertEquals(listOf("c0", "c1"), DashLoop.toDelete(clips, 4_000 * mb, 800 * mb, recording = "c5").map { it.name })
        // Never the clip being written.
        assertEquals(listOf("c1"), DashLoop.toDelete(listOf(DashLoop.Clip("c0", 0, 500 * mb), DashLoop.Clip("c1", 60_000, 500 * mb)), 100 * mb, 50_000 * mb, recording = "c0").map { it.name })
        assertEquals(emptyList<DashLoop.Clip>(), DashLoop.toDelete(clips, 4_000 * mb, 50_000 * mb, null))
    }

    @Test fun keepTakesTheClipBeforeWhenTheMomentIsEarly() {
        val clips = listOf(DashLoop.Clip("a", 0, 1), DashLoop.Clip("b", 60_000, 1), DashLoop.Clip("c", 120_000, 1))
        assertEquals(listOf("b", "c"), DashLoop.around(clips, 125_000).map { it.name })
        assertEquals(listOf("c"), DashLoop.around(clips, 170_000).map { it.name })
        assertEquals(listOf("a"), DashLoop.around(clips, 5_000).map { it.name })
        assertEquals(emptyList<DashLoop.Clip>(), DashLoop.around(emptyList(), 5_000))
    }

    @Test fun clipNamesRoundTrip() {
        val t = 1_765_000_000_000L
        val n = DashLoop.name(t)
        assertTrue(n.matches(Regex("""dash_\d{8}_\d{6}\.mp4""")))
        assertEquals(t / 1000, DashLoop.startOf(n)!! / 1000)
        assertNull(DashLoop.startOf("holiday.mp4"))
    }

    @Test fun wordsAndNumbers() {
        assertEquals("45", DriveText.speed(20f, mph = true))
        assertEquals("72", DriveText.speed(20f, mph = false))
        assertEquals("–", DriveText.speed(null, true))
        assertEquals("4:05", DriveText.elapsed(245_000))
        assertEquals("1.4 GB", DriveText.size(1_400_000_000))
        assertEquals("350 MB", DriveText.size(350_000_000))
        assertTrue(DriveText.milesHere("us")); assertFalse(DriveText.milesHere("DE"))
        val st = DriveText.stamp(0, 13.4f, true, 51.5007, -0.1246)
        assertTrue(st, st.contains("30 mph") && st.contains("51.50070, -0.12460"))
        assertFalse(DriveText.stamp(0, null, true, null, null).contains("mph"))
        assertEquals(2, DriveText.stampLines(0, 13.4f, true, 51.5, -0.12).size)
        assertEquals(1, DriveText.stampLines(0, 13.4f, true, null, null).size)
    }

    @Test fun navigationLinks() {
        assertEquals("google.navigation:q=1+Main+St%2C+Springfield", DriveNav.uri(" 1 Main St, Springfield ", NavApp.Maps))
        assertEquals("https://waze.com/ul?q=Home+Depot&navigate=yes", DriveNav.uri("Home Depot", NavApp.Waze))
        assertEquals("geo:0,0?q=Work", DriveNav.uri("Work", NavApp.Any))
        assertEquals(listOf("Gym", "Home", "Work"), DriveNav.remember(listOf("Home", "gym", "Work"), "Gym"))
        assertEquals(5, DriveNav.remember(listOf("a", "b", "c", "d", "e"), "f").size)
        assertEquals(listOf("a"), DriveNav.remember(listOf("a"), "  "))
    }

    @Test fun carsAreGuessedFromTheirBluetooth() {
        assertTrue(CarGuess.looksLikeCar(0x0420, "Whatever"))
        assertTrue(CarGuess.looksLikeCar(null, "Toyota Camry"))
        assertTrue(CarGuess.looksLikeCar(0, "SYNC"))
        assertFalse(CarGuess.looksLikeCar(0x0418, "Galaxy Buds"))
    }
}

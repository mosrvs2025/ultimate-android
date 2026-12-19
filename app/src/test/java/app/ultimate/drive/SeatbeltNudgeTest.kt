package app.ultimate.drive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatbeltNudgeTest {
    private val drive = 1_000_000L

    @Test fun showsAtTheStartOfADrive() {
        assertTrue(SeatbeltNudge.show(true, drive, 0, 0, 0, drive))
        assertTrue(SeatbeltNudge.show(true, drive, 0, 0, drive, drive + 60_000))
    }

    @Test fun neverWithoutADriveOrWhenSwitchedOff() {
        assertFalse(SeatbeltNudge.show(true, 0, 0, 0, 0, drive))
        assertFalse(SeatbeltNudge.show(false, drive, 0, 0, 0, drive))
    }

    @Test fun goesAwayByItselfAfterAFewMinutes() {
        assertFalse(SeatbeltNudge.show(true, drive, 0, 0, drive, drive + SeatbeltNudge.SHOW_FOR_MS + 1))
    }

    @Test fun dismissedStaysGoneThatDriveButComesBackNextDrive() {
        assertFalse(SeatbeltNudge.show(true, drive, drive, drive + 5_000, drive, drive + 10_000))
        val next = drive + 3_600_000
        assertTrue(SeatbeltNudge.show(true, next, drive, drive + 5_000, next, next + 1_000))
    }

    @Test fun aChimeAfterDismissingBringsItBackOnce() {
        val chime = drive + 120_000
        assertTrue(SeatbeltNudge.show(true, drive, drive, drive + 5_000, drive, chime + 1_000, chimeAtMs = chime))
        assertFalse(SeatbeltNudge.show(true, drive, drive, chime + 2_000, drive, chime + 3_000, chimeAtMs = chime))
        assertFalse(SeatbeltNudge.show(true, drive, drive, drive + 5_000, drive, chime + SeatbeltNudge.SHOW_FOR_MS + 1, chimeAtMs = chime))
    }
}

package app.ultimate.drive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveCheckpointTest {
    @Test fun acceptsRecentSameSessionSample() {
        assertTrue(DriveCheckpoint.matches(1000L, 1000L, 1000L))
        assertTrue(DriveCheckpoint.matches(1000L, 126000L, 127000L))
        assertTrue(DriveCheckpoint.matches(1000L, 126000L, 141000L))
    }

    @Test fun rejectsUnrelatedSamples() {
        assertFalse(DriveCheckpoint.matches(0L, 1000L, 2000L))
        assertFalse(DriveCheckpoint.matches(1001L, 1000L, 2000L))
        assertFalse(DriveCheckpoint.matches(1000L, 126000L, 141001L))
        assertFalse(DriveCheckpoint.matches(1000L, 126000L, 125999L))
    }

    @Test fun pairsCrashRecordWithExitReport() {
        assertTrue(DriveCheckpoint.sameCrash(126_000L, 127_500L))
        assertTrue(DriveCheckpoint.sameCrash(127_500L, 126_000L))
        assertFalse(DriveCheckpoint.sameCrash(100_000L, 127_500L))
    }
}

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
}

package app.ultimate.squeeze.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class QueueTest {
    @Test fun keepsFirstSettingsAndSkipsBusyUris() {
        val batch = listOf("a" to "Tiny", "b" to "Manual", "b" to "Tiny", "c" to "Balanced")
        assertEquals(listOf(batch[1], batch[3]), additionalItems(batch, setOf("a")) { it.first })
    }

    @Test fun ignoresAnEntireDuplicateBatch() {
        assertEquals(emptyList<String>(), additionalItems(listOf("a", "b"), setOf("a", "b")) { it })
    }

    @Test fun onlyRetriesInterruptedOrFailedWork() {
        val skipped = Status.Skipped("Already small")
        assertSame(skipped, skipped.retryStatus())
        assertSame(Status.Queued, Status.Cancelled.retryStatus())
        assertSame(Status.Queued, Status.Failed("Read error").retryStatus())
    }
}

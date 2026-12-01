package app.ultimate.battery

import app.ultimate.tune.BatterySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared battery log: throttle, retention (7 days, 3000 cap), clock changes, codec, and the repository around it. */
class BatteryLogTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min

    private class MemStore(var text: String? = null) : SampleStore {
        var writes = 0
        override fun read() = text
        override fun write(text: String) { this.text = text; writes++ }
    }

    private fun s(at: Long, level: Int, charging: Boolean = false, boot: Int? = 7) = BatterySample(at, level, charging, boot, "test")

    @Test fun throttleKeepsAtMostOneSampleEveryFiveMinutes() {
        val first = s(now, 80)
        assertEquals(BatteryLog.Decision.Accepted, BatteryLog.decide(emptyList(), first))
        assertEquals(BatteryLog.Decision.Throttled, BatteryLog.decide(listOf(first), s(now + 4 * min + 59_000, 79)))
        assertEquals(BatteryLog.Decision.Accepted, BatteryLog.decide(listOf(first), s(now + 5 * min, 79)))
    }

    @Test fun chargingOrBootChangesAreNeverThrottled() {
        val first = s(now, 80)
        assertEquals("plugging in inside 5 min is kept", BatteryLog.Decision.Accepted, BatteryLog.decide(listOf(first), s(now + min, 80, charging = true)))
        assertEquals("a reboot inside 5 min is kept", BatteryLog.Decision.Accepted, BatteryLog.decide(listOf(first), s(now + min, 80, boot = 8)))
    }

    @Test fun unreadableLevelsAreRejectedNeverStoredAsZero() {
        assertEquals(BatteryLog.Decision.Invalid, BatteryLog.decide(emptyList(), s(now, -1)))
        assertEquals(BatteryLog.Decision.Invalid, BatteryLog.decide(emptyList(), s(now, 101)))
        assertEquals(BatteryLog.Decision.Invalid, BatteryLog.decide(emptyList(), s(0, 50)))
        val (list, d) = BatteryLog.append(listOf(s(now, 80)), s(now + hour, -1))
        assertEquals(BatteryLog.Decision.Invalid, d)
        assertEquals(listOf(s(now, 80)), list)
    }

    @Test fun retentionKeepsSevenDays() {
        val old = s(now - 7 * 24 * hour - min, 90)
        val edge = s(now - 7 * 24 * hour, 89)
        val (list, _) = BatteryLog.append(listOf(old, edge), s(now, 50))
        assertEquals(listOf(edge, s(now, 50)), list)
    }

    @Test fun retentionCapsAtThreeThousandKeepingTheNewest() {
        // 3100 samples inside 7 days (2 min apart, which only charging flips allow).
        val many = (0 until 3100).map { i -> s(now - (3100 - i) * 2 * min, 50, charging = i % 2 == 0) }
        val (list, d) = BatteryLog.append(many, s(now, 50, charging = true))
        assertEquals(BatteryLog.Decision.Accepted, d)
        assertEquals(BatteryLog.MAX_SAMPLES, list.size)
        assertEquals(now, list.last().atMs)
        assertTrue(list.zipWithNext().all { (a, b) -> a.atMs <= b.atMs })
    }

    @Test fun clockMovedBackDropsFutureSamplesSoTheThrottleStillWorks() {
        val future = s(now + 3 * hour, 70)
        val (list, d) = BatteryLog.append(listOf(s(now - hour, 80), future), s(now, 75))
        assertEquals(BatteryLog.Decision.Accepted, d)
        assertEquals(listOf(s(now - hour, 80), s(now, 75)), list)
        assertEquals(BatteryLog.Decision.Throttled, BatteryLog.decide(list, s(now + min, 75)))
    }

    @Test fun codecRoundTripsAndSurvivesCorruption() {
        val list = listOf(s(now, 80), BatterySample(now + hour, 70, true, null, "home"))
        assertEquals(list, BatteryLog.decode(BatteryLog.encode(list)))
        assertEquals(emptyList<BatterySample>(), BatteryLog.decode("not json"))
        assertEquals(emptyList<BatterySample>(), BatteryLog.decode(null))
        assertEquals(1, BatteryLog.decode("[[1800000000000,80,0,7,\"a\"],[\"bad\"],[1800000000001,-5,0,7,\"b\"]]").size)
    }

    @Test fun repositoryWritesOnlyAcceptedSamplesAndPersists() {
        val store = MemStore()
        val repo = BatteryRepository(store)
        assertEquals(BatteryLog.Decision.Accepted, repo.record(s(now, 80)))
        assertEquals(BatteryLog.Decision.Throttled, repo.record(s(now + min, 80)))
        assertEquals(1, store.writes)
        assertEquals(1, repo.revision.value)
        assertEquals(BatteryLog.Decision.Accepted, repo.record(s(now + 6 * min, 79)))
        // A fresh repository on the same store reads the same log (shared by Tune, Timeline and Home).
        val again = BatteryRepository(store)
        assertEquals(listOf(s(now, 80), s(now + 6 * min, 79)), again.samples())
        assertEquals(s(now + 6 * min, 79), again.latest())
        assertEquals(1, again.since(now + min).size)
    }

    @Test fun repositoryImportsTunesOlderSamplesOnceWithoutBootIds() {
        val store = MemStore()
        var asked = 0
        val legacy = listOf(BatterySample(now - hour, 90, false), BatterySample(now, 85, false), BatterySample(now + min, -3, false))
        val repo = BatteryRepository(store) { asked++; legacy }
        assertEquals(2, repo.samples().size)
        assertNull(repo.samples().first().boot)
        BatteryRepository(store) { asked++; legacy }.samples()
        assertEquals("legacy samples are imported only when no log exists", 1, asked)
    }

    @Test fun repositoryIsSafeUnderConcurrentWrites() {
        val repo = BatteryRepository(MemStore())
        val threads = (0 until 8).map { t -> Thread { repeat(50) { i -> repo.record(s(now + (t * 50 + i) * 6 * min, 50)) } } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        val list = repo.samples()
        assertTrue(list.zipWithNext().all { (a, b) -> a.atMs <= b.atMs })
        assertTrue(list.size <= BatteryLog.MAX_SAMPLES)
    }
}

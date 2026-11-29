package app.ultimate.tune

import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies Android-facing TuneCollector behaviour under Robolectric: real Ultimate cache deletion
 * and safe handling of unresolvable intents without crashing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class TuneCollectorTest {
    @Test fun clearUltimateCacheActuallyDeletesFilesAndReportsFreedBytes() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val collector = TuneCollector(app)
        // Start clean
        collector.clearUltimateCache()
        assertEquals(0L, collector.measureUltimateCacheBytes())

        val nested = File(app.cacheDir, "tune-test/sub").apply { mkdirs() }
        val f1 = File(app.cacheDir, "temp1.bin").apply { writeBytes(ByteArray(4096) { 1 }) }
        val f2 = File(nested, "temp2.bin").apply { writeBytes(ByteArray(8192) { 2 }) }
        assertTrue(f1.exists() && f2.exists())

        val measured = collector.measureUltimateCacheBytes()
        assertEquals(12_288L, measured)

        val freed = collector.clearUltimateCache()
        assertEquals(12_288L, freed)
        assertEquals(0L, collector.measureUltimateCacheBytes())
        assertTrue("Root cacheDir itself stays intact", app.cacheDir.exists())
    }

    @Test fun openTargetDegradesGracefullyWhenNoActivityResolves() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val collector = TuneCollector(app)
        val result = collector.openTarget(TuneTarget.BatteryOptimizationList)
        // Default Robolectric PackageManager has no registered system Settings activities, so it must not crash.
        assertTrue(result.message.isNotBlank())
    }
}

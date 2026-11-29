package app.ultimate.identities

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Tests on-device incremental place learning (confirm, correct, rename, forget),
 * versioned JSON codec round-trips, corrupt-file recovery, export and full delete-all
 * against real app-private storage via Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class IdentityLearningAndStorageTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val hasher = RadioHasher("learning_storage_test_salt_9876543210")

    private fun frameWithWifi(bssid1: String, bssid2: String, rssi1: Int = -50, rssi2: Int = -62, lux: Double = 240.0, hour: Int = 18): SignalFrame {
        val scan = hasher.hashWifiScan(mapOf(bssid1 to rssi1, bssid2 to rssi2))
        return SignalFrame(
            timestampMs = 100_000L,
            motion = MotionFeatures(regime = MotionRegime.Still, sampleCount = 60, stillDurationMs = 15_000L),
            light = LightProximitySnapshot(lux = lux, near = false),
            time = TimeSnapshot(hourOfDay = hour, dayOfWeek = 3),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(bssid1),
                connectedWifiRssiDbm = rssi1,
                wifiScanHashes = scan,
            ),
        )
    }

    @Test fun correctionUpdatesModelSoRescoringPicksGymInsteadOfWork() {
        val workFrame = frameWithWifi("aa:11:22:33:44:01", "aa:11:22:33:44:02", rssi1 = -52, rssi2 = -64, lux = 400.0, hour = 10)
        // Start with a Work place trained on this Wi-Fi.
        var data = PlaceLearner.correct(
            data = IdentityStorageData(),
            predictedPlaceId = null,
            targetKind = IdentityKind.Work,
            targetLabel = "Work",
            frame = workFrame,
            nowMs = 1_000L,
        )
        val initialDecision = IdentityScorer.score(workFrame, data.places, data.examples)
        assertEquals(IdentityKind.Work, initialDecision.identity.kind)
        val workPlaceId = initialDecision.identity.placeId!!

        // User says: "This is actually Gym!"
        data = PlaceLearner.correct(
            data = data,
            predictedPlaceId = workPlaceId,
            targetKind = IdentityKind.Gym,
            targetLabel = "Gym",
            frame = workFrame,
            nowMs = 2_000L,
        )

        // Immediately re-scoring the exact same frame now predicts Gym cleanly!
        val correctedDecision = IdentityScorer.score(workFrame, data.places, data.examples)
        assertEquals(IdentityKind.Gym, correctedDecision.identity.kind)
        assertTrue("Corrected Gym confidence >= 0.75, got ${correctedDecision.confidence}", correctedDecision.confidence >= 0.75)
        assertTrue(data.examples.any { it.targetKind == IdentityKind.Gym && it.wrongPlaceId == workPlaceId })
    }

    @Test fun confirmUpdatesIncrementalCentroidRenameAndForgetWork() {
        val f1 = frameWithWifi("10:20:30:40:50:01", "10:20:30:40:50:02", rssi1 = -50, rssi2 = -60, lux = 40.0, hour = 21)
        val f2 = frameWithWifi("10:20:30:40:50:01", "10:20:30:40:50:02", rssi1 = -62, rssi2 = -70, lux = 30.0, hour = 22)

        // Create initial Home place.
        var data = PlaceLearner.correct(IdentityStorageData(), null, IdentityKind.Home, "Home", f1, nowMs = 1_000L)
        val placeId = data.places.single().id
        val ap1Hash = hasher.hashWifiBssid("10:20:30:40:50:01")!!
        val rssiBefore = data.places.single().wifiCentroid[ap1Hash]!!
        assertEquals(-50.0, rssiBefore, 0.1)

        // Confirm with a second reading -> incremental centroid shifts toward -62 and sampleCount increases.
        data = PlaceLearner.confirm(data, placeId, f2, nowMs = 5_000L)
        val updated = data.places.single()
        assertTrue(updated.confirmed)
        assertEquals(3, updated.sampleCount)
        val rssiAfter = updated.wifiCentroid[ap1Hash]!!
        assertTrue("Expected centroid between -50 and -62, got $rssiAfter", rssiAfter < -51.0 && rssiAfter > -61.0)

        // Rename to a custom name ("Loft studio") -> becomes Custom identity with slug "loft_studio".
        data = PlaceLearner.rename(data, placeId, "Loft studio", nowMs = 6_000L)
        assertEquals("Loft studio", data.places.single().label)
        assertEquals(IdentityKind.Custom, data.places.single().identityKind)
        val afterRename = IdentityScorer.score(f2, data.places, data.examples)
        assertEquals("Loft studio", afterRename.identity.label)
        assertEquals("identity:loft_studio", afterRename.identity.enterKey)

        // Forget -> removes place and examples; re-scoring drops to Unknown.
        data = PlaceLearner.forget(data, placeId, nowMs = 7_000L)
        assertTrue(data.places.isEmpty())
        assertTrue(data.examples.isEmpty())
        val afterForget = IdentityScorer.score(f2, data.places, data.examples)
        assertEquals(IdentityKind.Unknown, afterForget.identity.kind)
    }

    @Test fun versionedCodecRoundTripCorruptRecoveryAndRealDiskDeleteAll() {
        val frame = frameWithWifi("aa:bb:cc:dd:ee:01", "aa:bb:cc:dd:ee:02")
        val original = PlaceLearner.correct(
            IdentityStorageData(config = IdentityConfig(enabled = true, micBandsEnabled = false, coarseGpsEnabled = false)),
            null,
            IdentityKind.Home,
            "Home",
            frame,
            nowMs = 42_000L,
        )

        // 1. Versioned JSON round-trip.
        val json = IdentityStoreCodec.encode(original)
        assertTrue(json.contains("\"schemaVersion\":${IdentityStoreCodec.SCHEMA_VERSION}"))
        val decoded = IdentityStoreCodec.decode(json)
        assertFalse(decoded.recoveredFromCorrupt)
        assertEquals(IdentityStoreCodec.SCHEMA_VERSION, decoded.sourceSchemaVersion)
        assertEquals(original.config, decoded.data.config)
        assertEquals(original.places.size, decoded.data.places.size)
        assertEquals(original.places.single().label, decoded.data.places.single().label)
        assertEquals(original.places.single().connectedWifiHashes, decoded.data.places.single().connectedWifiHashes)
        assertEquals(original.examples.size, decoded.data.examples.size)

        // 2. Corrupt / truncated JSON recovers cleanly without throwing.
        val corrupt = IdentityStoreCodec.decode("{ not valid json !!!")
        assertTrue(corrupt.recoveredFromCorrupt)
        assertTrue(corrupt.data.places.isEmpty())

        // 3. Real app-private file save -> load -> corrupt recovery -> export -> deleteAll.
        val store = IdentityStore(context)
        val saltBefore = store.installSalt()
        store.save(original)
        assertTrue(store.storageBytes() > 50L)

        val reloaded = store.load()
        assertFalse(reloaded.recoveredFromCorrupt)
        assertEquals(1, reloaded.data.places.size)

        // Export is pretty-printed valid JSON.
        val exported = store.exportJson(reloaded.data)
        assertTrue(exported.contains("\n"))
        assertFalse(IdentityStoreCodec.decode(exported).recoveredFromCorrupt)

        // Corrupt the on-disk file directly and verify store recovers cleanly.
        File(context.filesDir, IdentityStore.FILE_NAME).writeText("{ broken truncated")
        val recovered = store.load()
        assertTrue(recovered.recoveredFromCorrupt)
        assertTrue(recovered.data.places.isEmpty())

        // Save again then deleteAll: file removed, state empty, install salt rotated.
        store.save(original)
        assertTrue(store.storageBytes() > 0L)
        store.deleteAll(rotateSalt = true)
        assertEquals(0L, store.storageBytes())
        assertTrue(store.load().data.places.isEmpty())
        assertNotEquals("deleteAll should rotate the install salt", saltBefore, store.installSalt())
    }
}

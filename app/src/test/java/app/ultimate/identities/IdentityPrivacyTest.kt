package app.ultimate.identities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Privacy invariants for the Identities engine:
 *  - No raw SSIDs, BSSIDs, Bluetooth MACs or GPS coordinates are ever persisted or exported.
 *  - Hashes are deterministic per install salt and unlinkable across installs.
 *  - Mic spectrum bands default OFF, compute real band energies, and ALWAYS zero the PCM buffer.
 *  - Coarse GPS and Identities itself default OFF.
 */
class IdentityPrivacyTest {

    @Test fun defaultsAreStrictOptInWithMicAndGpsOff() {
        assertFalse("Identities must be OFF by default", IdentityConfig.DEFAULT.enabled)
        assertFalse("Mic bands must be OFF by default", IdentityConfig.DEFAULT.micBandsEnabled)
        assertFalse("Coarse GPS must be OFF by default", IdentityConfig.DEFAULT.coarseGpsEnabled)
    }

    @Test fun radioHasherIsSaltedPerInstallAndNeverPersistsRawIdentifiers() {
        val rawSsid = "MySecretHomeWiFi_5G"
        val rawBssid = "a4:2b:8c:19:fe:01"
        val rawBtMac = "dc:a6:32:77:88:99"
        val rawLat = 37.774929
        val rawLon = -122.419416

        val hasherA = RadioHasher("install_salt_alpha_00000000000000")
        val hasherB = RadioHasher("install_salt_bravo_11111111111111")

        val hWifiA = hasherA.hashWifiBssid(rawBssid)!!
        val hWifiB = hasherB.hashWifiBssid(rawBssid)!!
        assertTrue(RadioHasher.looksHashed(hWifiA))
        assertEquals(hWifiA, hasherA.hashWifiBssid(rawBssid.uppercase()))
        assertNotEquals("Different installs must produce unlinkable hashes", hWifiA, hWifiB)

        val hSsidA = hasherA.hashWifiSsid("\"$rawSsid\"")!!
        val hBtA = hasherA.hashBluetoothAddress(rawBtMac)!!
        val hCellA = hasherA.hashCoarseCell(rawLat, rawLon)!!

        val frame = SignalFrame(
            timestampMs = 5_000L,
            motion = MotionFeatures(regime = MotionRegime.Still, sampleCount = 50),
            light = LightProximitySnapshot(lux = 45.0, near = false),
            radio = RadioSnapshot(
                connectedWifiHash = hWifiA,
                wifiScanHashes = hasherA.hashWifiScan(mapOf(rawBssid to -49, "11:22:33:44:55:66" to -72)),
                connectedBluetoothHashes = setOf(hBtA),
                bluetoothHints = mapOf(hBtA to BtHint.CarAudio),
            ),
            coarseGps = CoarseLocationSnapshot(speedMps = 0.0, cellHash = hCellA),
        )

        val stored = PlaceLearner.correct(IdentityStorageData(), null, IdentityKind.Home, "Home", frame, nowMs = 5_000L)
        val encoded = IdentityStoreCodec.encode(stored, pretty = true)

        // None of the raw identifiers or raw coordinates may appear anywhere in persisted/exported JSON.
        for (secret in listOf(rawSsid, rawBssid, rawBssid.uppercase(), rawBtMac, "11:22:33:44:55:66", "37.7749", "-122.4194")) {
            assertFalse("Raw identifier leaked into JSON: $secret", encoded.contains(secret, ignoreCase = true))
        }
        assertFalse("SSID hash should not contain raw SSID", hSsidA.contains(rawSsid, ignoreCase = true))

        // Sensed bus signal must also never leak raw identifiers.
        val decision = IdentityScorer.score(frame, stored.places, stored.examples)
        val signals = IdentityBusPublisher.signalsFor(IdentityTransition(IdentityId.UNKNOWN, decision.identity, decision, 5_000L))
        val busDump = signals.joinToString(" ") { "${it.key} ${it.label} ${it.data}" }
        for (secret in listOf(rawSsid, rawBssid, rawBtMac, "37.7749", "-122.4194")) {
            assertFalse("Raw identifier leaked onto senses bus: $secret", busDump.contains(secret, ignoreCase = true))
        }
    }

    @Test fun micBandAnalyzerSeparatesBandsAndZeroesPcmBufferImmediately() {
        val sampleRate = 16_000
        val n = 2_048

        // 1. 90 Hz sine wave (low cabin rumble) -> lowBand dominates AND input buffer is scrubbed to all zeros!
        val rumblePcm = ShortArray(n) { i ->
            (18_000.0 * sin(2.0 * PI * 90.0 * i / sampleRate)).toInt().toShort()
        }
        assertTrue("Buffer starts non-zero", rumblePcm.any { it.toInt() != 0 })
        val rumbleBands = MicBandAnalyzer.extractAndScrub(rumblePcm, sampleRate)
        assertNotNull(rumbleBands)
        assertTrue("PCM buffer MUST be zeroed before returning", rumblePcm.all { it.toInt() == 0 })
        assertTrue("Low band should dominate 90 Hz signal (got ${rumbleBands!!.lowBand})", rumbleBands.lowBand > 0.75)
        assertTrue("90 Hz rumble triggers looksLikeCabinRumble", rumbleBands.looksLikeCabinRumble)

        // 2. 1000 Hz sine wave (speech band) -> speechBand dominates AND buffer is scrubbed!
        val speechPcm = ShortArray(n) { i ->
            (14_000.0 * sin(2.0 * PI * 1_000.0 * i / sampleRate)).toInt().toShort()
        }
        val speechBands = MicBandAnalyzer.extractAndScrub(speechPcm, sampleRate)
        assertNotNull(speechBands)
        assertTrue("Speech PCM buffer MUST be zeroed", speechPcm.all { it.toInt() == 0 })
        assertTrue("Speech band should dominate 1 kHz signal (got ${speechBands!!.speechBand})", speechBands.speechBand > 0.75)
        assertFalse("1 kHz speech is not cabin rumble", speechBands.looksLikeCabinRumble)

        // 3. Near-silence -> quiet room floor, buffer zeroed.
        val quietPcm = ShortArray(n) { 1 }
        val quietBands = MicBandAnalyzer.extractAndScrub(quietPcm, sampleRate)
        assertNotNull(quietBands)
        assertTrue(quietPcm.all { it.toInt() == 0 })
        assertTrue("Quiet room rmsDb < -52 dBFS, got ${quietBands!!.rmsDb}", quietBands.looksLikeQuietRoom)
    }
}

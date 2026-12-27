package app.ultimate.identities

import app.ultimate.spatial.Fingerprints
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for Sensors CSV parsing, IMU motion feature extraction, transparent
 * evidence scoring across all identities, ambiguous & permissions-denied Unknown degradation,
 * GPS-off radio place recognition (reusing Spatial's Fingerprints.similarity), and
 * hysteresis / dwell anti-flapping.
 */
class IdentityScorerTest {
    private val hasher = RadioHasher("test_install_salt_for_unit_tests_0123456789")
    private val traces: JSONObject by lazy {
        JSONObject(loadResource("identities/radio_traces.json"))
    }

    private fun loadResource(path: String): String =
        javaClass.classLoader!!.getResourceAsStream(path)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun parseFixture(name: String, stillMs: Long = 0L): MotionFeatureExtractor.ExtractedBurst {
        val csv = loadResource("identities/$name")
        val samples = SensorsCsvParser.parse(csv)
        assertTrue("fixture $name should parse samples", samples.size >= 50)
        return MotionFeatureExtractor.extract(samples, stillDurationMs = stillMs)
    }

    private fun hashedScan(jsonObj: JSONObject): Map<String, Int> {
        val raw = LinkedHashMap<String, Int>()
        jsonObj.keys().forEach { k -> raw[k] = jsonObj.getInt(k) }
        return hasher.hashWifiScan(raw)
    }

    private fun hashedBt(jsonObj: JSONObject, key: String = "bt"): Set<String> {
        val arr = jsonObj.optJSONArray(key) ?: return emptySet()
        return (0 until arr.length()).mapNotNull { hasher.hashBluetoothAddress(arr.getString(it)) }.toSet()
    }

    private fun learnedPlacesFromFixtures(): List<LearnedPlace> {
        val p = traces.getJSONObject("places")
        val homeObj = p.getJSONObject("home")
        val workObj = p.getJSONObject("work")
        val gymObj = p.getJSONObject("gym")
        val carObj = p.getJSONObject("car")

        val homeScan = hashedScan(homeObj.getJSONObject("scan"))
        val workScan = hashedScan(workObj.getJSONObject("scan"))
        val gymScan = hashedScan(gymObj.getJSONObject("scan"))

        return listOf(
            LearnedPlace(
                id = "place_home",
                identityKind = IdentityKind.Home,
                label = "Home",
                confirmed = true,
                sampleCount = 12,
                wifiCentroid = homeScan.mapValues { it.value.toDouble() },
                wifiExemplars = listOf(homeScan),
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid(homeObj.getString("connectedBssid"))),
                bluetoothHashes = hashedBt(homeObj),
                lightMeanLog = kotlin.math.log10(40.0 + 1.0),
                lightM2Log = 0.25,
                lightCount = 6,
                hourHistogram = List(24) { h -> if (h >= 19 || h <= 7) 4 else 1 },
            ),
            LearnedPlace(
                id = "place_work",
                identityKind = IdentityKind.Work,
                label = "Work",
                confirmed = true,
                sampleCount = 10,
                wifiCentroid = workScan.mapValues { it.value.toDouble() },
                wifiExemplars = listOf(workScan),
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid(workObj.getString("connectedBssid"))),
                bluetoothHashes = hashedBt(workObj),
                lightMeanLog = kotlin.math.log10(420.0 + 1.0),
                lightM2Log = 0.15,
                lightCount = 6,
                hourHistogram = List(24) { h -> if (h in 9..17) 5 else 0 },
            ),
            LearnedPlace(
                id = "place_gym",
                identityKind = IdentityKind.Gym,
                label = "Gym",
                confirmed = true,
                sampleCount = 6,
                wifiCentroid = gymScan.mapValues { it.value.toDouble() },
                wifiExemplars = listOf(gymScan),
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid(gymObj.getString("connectedBssid"))),
                bluetoothHashes = hashedBt(gymObj),
            ),
            LearnedPlace(
                id = "place_car",
                identityKind = IdentityKind.Car,
                label = "Car",
                confirmed = true,
                sampleCount = 8,
                bluetoothHashes = hashedBt(carObj),
                carBluetoothHashes = hashedBt(carObj),
            ),
        )
    }

    @Test fun csvFixturesExtractDistinctMotionRegimesAndLightStates() {
        val home = parseFixture("home_dim_evening.csv")
        assertEquals(MotionRegime.Still, home.motion.regime)
        assertTrue(home.motion.flat)
        assertFalse(home.motion.faceDown)
        assertEquals(38.0, home.light.lux!!, 1.0)
        assertFalse(home.light.near!!)

        val sleep = parseFixture("sleeping_dark_night.csv", stillMs = 25 * 60_000L)
        assertEquals(MotionRegime.Still, sleep.motion.regime)
        assertTrue(sleep.motion.faceDown)
        assertTrue(sleep.light.faceDownOnSurface)
        assertTrue(sleep.light.veryDark)

        val walk = parseFixture("walking_outdoor.csv")
        assertEquals(MotionRegime.Walking, walk.motion.regime)
        assertTrue("cadence should be walking range: ${walk.motion.stepCadenceSpm}", walk.motion.stepCadenceSpm in 90.0..130.0)
        assertTrue(walk.light.outdoorDaylight)

        val car = parseFixture("car_highway_vibration.csv")
        assertEquals(MotionRegime.VehicleVibration, car.motion.regime)
        assertTrue("dominant vibration freq >= 3 Hz: ${car.motion.dominantFreqHz}", car.motion.dominantFreqHz >= 3.0)
        assertTrue("vehicle magnetic variance >= 2.5 uT: ${car.motion.magStdUt}", car.motion.magStdUt >= 2.5)

        val gym = parseFixture("gym_active_workout.csv")
        assertEquals(MotionRegime.ActiveExercise, gym.motion.regime)
        assertTrue("high accel std: ${gym.motion.accelStdMps2}", gym.motion.accelStdMps2 > 3.2)

        val rock = parseFixture("rocking_gentle.csv")
        assertEquals(MotionRegime.Rocking, rock.motion.regime)
    }

    @Test fun gpsOffStillFindsHomeAndWorkFromHashedWifiFingerprints() {
        val places = learnedPlacesFromFixtures()
        val homeObj = traces.getJSONObject("places").getJSONObject("home")
        val workObj = traces.getJSONObject("places").getJSONObject("work")

        // Confirm direct reuse of Spatial's Fingerprints.similarity on hashed keys.
        val homeScan = hashedScan(homeObj.getJSONObject("scan"))
        val simHome = Fingerprints.similarity(homeScan, places.first { it.identityKind == IdentityKind.Home }.wifiCentroidInt())
        assertTrue("Spatial Fingerprints.similarity on salted hashes should be ~1.0, got $simHome", simHome > 0.95)

        // Home evening, coarseGps = null (GPS OFF).
        val homeBurst = parseFixture("home_dim_evening.csv")
        val homeFrame = SignalFrame(
            timestampMs = 1_000L,
            motion = homeBurst.motion,
            light = homeBurst.light,
            barometer = homeBurst.barometer,
            time = TimeSnapshot(hourOfDay = 20, dayOfWeek = 3),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(homeObj.getString("connectedBssid")),
                wifiScanHashes = homeScan,
            ),
            coarseGps = null,
        )
        val homeDecision = IdentityScorer.score(homeFrame, places)
        assertEquals(IdentityKind.Home, homeDecision.identity.kind)
        assertTrue("Home confidence should be high (got ${homeDecision.confidence})", homeDecision.confidence in 0.78..0.98)
        assertTrue("Explanation cites reason & pct: ${homeDecision.explanation}", homeDecision.explanation.startsWith("Home, because"))
        assertTrue(homeDecision.evidence.any { it.signal == SignalKind.Wifi && it.supports })

        // Work bright desk, weekday 11:00, coarseGps = null (GPS OFF).
        val workBurst = parseFixture("work_bright_desk.csv")
        val workFrame = SignalFrame(
            timestampMs = 2_000L,
            motion = workBurst.motion,
            light = workBurst.light,
            barometer = workBurst.barometer,
            time = TimeSnapshot(hourOfDay = 11, dayOfWeek = 2),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(workObj.getString("connectedBssid")),
                wifiScanHashes = hashedScan(workObj.getJSONObject("scan")),
            ),
            coarseGps = null,
        )
        val workDecision = IdentityScorer.score(workFrame, places)
        assertEquals(IdentityKind.Work, workDecision.identity.kind)
        assertTrue("Work confidence should be high (got ${workDecision.confidence})", workDecision.confidence in 0.78..0.98)
    }

    @Test fun aCartIsNotACar() {
        val shaking = parseFixture("car_highway_vibration.csv").motion.copy(magStdUt = 6.0); val watch = "w1"
        val car = LearnedPlace(id = "c", identityKind = IdentityKind.Car, label = "Car", confirmed = true, sampleCount = 5, bluetoothHashes = setOf(watch, "mitsu"), carBluetoothHashes = setOf(watch, "mitsu"))
        fun kind(f: SignalFrame) = IdentityScorer.score(f, listOf(car)).identity.kind
        // Shaking and metal alone, or with the watch that was once with you in the car.
        assertTrue(kind(SignalFrame(timestampMs = 1L, motion = shaking)) != IdentityKind.Car)
        assertTrue(kind(SignalFrame(timestampMs = 1L, motion = shaking, radio = RadioSnapshot(connectedBluetoothHashes = setOf(watch), bluetoothHints = mapOf(watch to BtHint.Wearable)))) != IdentityKind.Car)
        assertTrue(kind(SignalFrame(timestampMs = 1L, motion = shaking, radio = RadioSnapshot(connectedBluetoothHashes = setOf(watch), bluetoothHints = mapOf(watch to BtHint.CarAudio), personalBluetoothHashes = setOf(watch)))) != IdentityKind.Car)
        // The car itself, or real speed, still is.
        assertEquals(IdentityKind.Car, kind(SignalFrame(timestampMs = 1L, motion = shaking, radio = RadioSnapshot(connectedBluetoothHashes = setOf("mitsu")))))
        assertEquals(IdentityKind.Car, kind(SignalFrame(timestampMs = 1L, motion = shaking, coarseGps = CoarseLocationSnapshot(speedMps = 14.0, cellHash = null, accuracyM = 20.0))))
        assertTrue(kind(SignalFrame(timestampMs = 1L, motion = shaking, onFoot = true, radio = RadioSnapshot(connectedBluetoothHashes = setOf("mitsu")))) != IdentityKind.Car)
    }
    @Test fun workIsKnownByItsLocation() {
        val work = LearnedPlace(id = "w", identityKind = IdentityKind.Work, label = "Work", confirmed = true, sampleCount = 5, bluetoothHashes = setOf("watch"), coarseCellHashes = setOf("cell"))
        val home = LearnedPlace(id = "h", identityKind = IdentityKind.Home, label = "Home", confirmed = true, sampleCount = 50, bluetoothHashes = setOf("watch"))
        val f = SignalFrame(timestampMs = 1L, time = TimeSnapshot(hourOfDay = 22, dayOfWeek = 6), radio = RadioSnapshot(connectedBluetoothHashes = setOf("watch"), personalBluetoothHashes = setOf("watch")), coarseGps = CoarseLocationSnapshot(speedMps = null, cellHash = "cell", accuracyM = 30.0))
        assertEquals(IdentityKind.Work, IdentityScorer.score(f, listOf(home, work)).identity.kind)
    }

    @Test fun scoresCarGymSleepingWalkingAndCustomIdentities() {
        val places = learnedPlacesFromFixtures()
        val p = traces.getJSONObject("places")

        // 1. Car: highway vibration + car Bluetooth head unit (and NOT walking).
        val carBurst = parseFixture("car_highway_vibration.csv")
        val carBt = hashedBt(p.getJSONObject("car"))
        val carFrame = SignalFrame(
            timestampMs = 10_000L,
            motion = carBurst.motion,
            light = carBurst.light,
            time = TimeSnapshot(hourOfDay = 17, dayOfWeek = 4),
            radio = RadioSnapshot(
                connectedBluetoothHashes = carBt,
                bluetoothHints = carBt.associateWith { BtHint.CarAudio },
            ),
        )
        val carDecision = IdentityScorer.score(carFrame, places)
        assertEquals(IdentityKind.Car, carDecision.identity.kind)
        assertTrue("Car confidence >= 0.85, got ${carDecision.confidence}", carDecision.confidence >= 0.85)
        assertTrue(carDecision.evidence.any { it.signal == SignalKind.Bluetooth && it.supports })
        assertTrue(carDecision.evidence.any { it.signal == SignalKind.Motion && it.supports })

        // 2. Walking: walking CSV overrides Car even if a stale BT hint existed without speed.
        val walkBurst = parseFixture("walking_outdoor.csv")
        val walkFrame = SignalFrame(
            timestampMs = 20_000L,
            motion = walkBurst.motion,
            light = walkBurst.light,
            barometer = walkBurst.barometer,
            time = TimeSnapshot(hourOfDay = 12, dayOfWeek = 6),
        )
        val walkDecision = IdentityScorer.score(walkFrame, places)
        assertEquals(IdentityKind.Walking, walkDecision.identity.kind)
        assertTrue("Walking confidence >= 0.80, got ${walkDecision.confidence}", walkDecision.confidence >= 0.80)

        // 3. Sleeping at Home: long stillness + face-down dark room + charging + night beats Home Wi-Fi!
        val sleepBurst = parseFixture("sleeping_dark_night.csv", stillMs = 35 * 60_000L)
        val homeObj = p.getJSONObject("home")
        val sleepFrame = SignalFrame(
            timestampMs = 30_000L,
            screenOn = false,
            motion = sleepBurst.motion,
            light = sleepBurst.light,
            power = PowerSnapshot(charging = true, plugType = PlugKind.Wireless, batteryPct = 82),
            time = TimeSnapshot(hourOfDay = 2, dayOfWeek = 3),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(homeObj.getString("connectedBssid")),
                wifiScanHashes = hashedScan(homeObj.getJSONObject("scan")),
            ),
            health = HealthSnapshot(inSleepSession = true, recentHeartRateBpm = 54, restingHeartRateBpm = 58),
        )
        val sleepDecision = IdentityScorer.score(sleepFrame, places)
        assertEquals(IdentityKind.Sleeping, sleepDecision.identity.kind)
        assertTrue("Sleeping confidence >= 0.90, got ${sleepDecision.confidence}", sleepDecision.confidence >= 0.90)

        // 4. Gym: learned Gym Wi-Fi + active workout motion + elevated HR.
        val gymBurst = parseFixture("gym_active_workout.csv")
        val gymObj = p.getJSONObject("gym")
        val gymFrame = SignalFrame(
            timestampMs = 40_000L,
            motion = gymBurst.motion,
            light = gymBurst.light,
            time = TimeSnapshot(hourOfDay = 18, dayOfWeek = 2),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(gymObj.getString("connectedBssid")),
                wifiScanHashes = hashedScan(gymObj.getJSONObject("scan")),
            ),
            health = HealthSnapshot(recentHeartRateBpm = 142, restingHeartRateBpm = 60, activeWorkout = true),
        )
        val gymDecision = IdentityScorer.score(gymFrame, places)
        assertEquals(IdentityKind.Gym, gymDecision.identity.kind)
        assertTrue("Gym confidence >= 0.85, got ${gymDecision.confidence}", gymDecision.confidence >= 0.85)

        // 5. Custom place ("Kitchen at night") recognized cleanly.
        val kitchenScan = hasher.hashWifiScan(mapOf("cc:dd:ee:00:11:22" to -46, "cc:dd:ee:00:11:23" to -61))
        val kitchenPlace = LearnedPlace(
            id = "place_kitchen",
            identityKind = IdentityKind.Custom,
            label = "Kitchen at night",
            confirmed = true,
            sampleCount = 4,
            wifiCentroid = kitchenScan.mapValues { it.value.toDouble() },
            wifiExemplars = listOf(kitchenScan),
            connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid("cc:dd:ee:00:11:22")),
        )
        val kitchenFrame = SignalFrame(
            timestampMs = 50_000L,
            motion = parseFixture("home_dim_evening.csv").motion,
            light = LightProximitySnapshot(lux = 35.0, near = false),
            time = TimeSnapshot(hourOfDay = 22, dayOfWeek = 5),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid("cc:dd:ee:00:11:22"),
                wifiScanHashes = kitchenScan,
            ),
        )
        val customDecision = IdentityScorer.score(kitchenFrame, places + kitchenPlace)
        assertEquals(IdentityKind.Custom, customDecision.identity.kind)
        assertEquals("Kitchen at night", customDecision.identity.label)
        assertEquals("identity:kitchen_at_night", customDecision.identity.enterKey)
    }

    @Test fun permissionsDeniedOrThinEvidenceDegradesToUnknown() {
        val places = learnedPlacesFromFixtures()

        // No IMU, no light, no radio, no health — ONLY clock time (2 AM) and charging!
        val deniedFrame = SignalFrame(
            timestampMs = 1_000L,
            screenOn = false,
            power = PowerSnapshot(charging = true, plugType = PlugKind.Ac, batteryPct = 90),
            time = TimeSnapshot(hourOfDay = 2, dayOfWeek = 2),
            statuses = mapOf(
                SignalKind.Wifi to SignalStatus(SignalKind.Wifi, SignalAvailability.PermissionDenied, "Denied"),
                SignalKind.Bluetooth to SignalStatus(SignalKind.Bluetooth, SignalAvailability.PermissionDenied, "Denied"),
                SignalKind.Steps to SignalStatus(SignalKind.Steps, SignalAvailability.PermissionDenied, "Denied"),
                SignalKind.Health to SignalStatus(SignalKind.Health, SignalAvailability.PermissionDenied, "Denied"),
            ),
        )
        val decision = IdentityScorer.score(deniedFrame, places)
        assertEquals(IdentityKind.Unknown, decision.identity.kind)
        assertEquals(0.0, decision.confidence, 1e-6)
        assertTrue(decision.thinEvidence)

        // Single brief stillness reading in normal indoor light with zero radio permissions -> still Unknown.
        val briefStill = SignalFrame(
            timestampMs = 2_000L,
            motion = MotionFeatures(regime = MotionRegime.Still, sampleCount = 50, stillDurationMs = 4_000L),
            light = LightProximitySnapshot(lux = 180.0, near = false),
            time = TimeSnapshot(hourOfDay = 14, dayOfWeek = 3),
        )
        val thinDecision = IdentityScorer.score(briefStill, places)
        assertEquals(IdentityKind.Unknown, thinDecision.identity.kind)
        assertTrue(thinDecision.thinEvidence)
    }

    @Test fun ambiguousOverlappingRadioDegradesHonestlyToUnknown() {
        val places = learnedPlacesFromFixtures()
        val overlapScan = hashedScan(traces.getJSONObject("ambiguousHomeWorkOverlapScan"))
        // Equal partial overlap with both Home and Work, no connected AP, neutral light & time.
        val ambiguousFrame = SignalFrame(
            timestampMs = 5_000L,
            motion = MotionFeatures(regime = MotionRegime.Still, sampleCount = 50, stillDurationMs = 10_000L),
            light = LightProximitySnapshot(lux = 110.0, near = false),
            time = TimeSnapshot(hourOfDay = 13, dayOfWeek = 6),
            radio = RadioSnapshot(wifiScanHashes = overlapScan),
        )
        val decision = IdentityScorer.score(ambiguousFrame, places)
        assertEquals(IdentityKind.Unknown, decision.identity.kind)
        assertTrue("Expected ambiguous or thin Unknown, got $decision", decision.ambiguous || decision.thinEvidence)
        assertTrue("Candidates should expose runner-up scores for debug panel", decision.candidates.size >= 2)
    }

    @Test fun trackerHysteresisAndDwellPreventFlapping() {
        val places = learnedPlacesFromFixtures()
        val tracker = IdentityTracker(dwellMs = 30_000L, fastDwellMs = 15_000L, unknownDwellMs = 45_000L)

        val homeObj = traces.getJSONObject("places").getJSONObject("home")
        val homeFrame = SignalFrame(
            timestampMs = 0L,
            motion = parseFixture("home_dim_evening.csv").motion,
            light = LightProximitySnapshot(lux = 40.0, near = false),
            time = TimeSnapshot(hourOfDay = 20, dayOfWeek = 3),
            radio = RadioSnapshot(
                connectedWifiHash = hasher.hashWifiBssid(homeObj.getString("connectedBssid")),
                wifiScanHashes = hashedScan(homeObj.getJSONObject("scan")),
            ),
        )
        val walkBurst = parseFixture("walking_outdoor.csv")
        val walkFrame = SignalFrame(
            timestampMs = 0L,
            motion = walkBurst.motion,
            light = walkBurst.light,
            time = TimeSnapshot(hourOfDay = 20, dayOfWeek = 3),
        )

        // First frame at t=0 starts dwell, does not commit instantly.
        assertNull(tracker.update(IdentityScorer.score(homeFrame.copy(timestampMs = 0L), places), 0L))
        assertEquals(IdentityKind.Unknown, tracker.current.kind)

        // After fastDwellMs (15s) of consistent high-confidence Home (>0.82), commits cleanly once.
        val enteredHome = tracker.update(IdentityScorer.score(homeFrame.copy(timestampMs = 16_000L), places), 16_000L)
        assertNotNull(enteredHome)
        assertEquals(IdentityKind.Unknown, enteredHome!!.previous.kind)
        assertEquals(IdentityKind.Home, enteredHome.current.kind)

        // Rapid alternating noise (Walking for 5s, Home for 5s, Walking for 5s, Home for 5s) MUST NOT flap!
        assertNull(tracker.update(IdentityScorer.score(walkFrame.copy(timestampMs = 21_000L), places), 21_000L))
        assertNull(tracker.update(IdentityScorer.score(homeFrame.copy(timestampMs = 26_000L), places), 26_000L))
        assertNull(tracker.update(IdentityScorer.score(walkFrame.copy(timestampMs = 31_000L), places), 31_000L))
        assertNull(tracker.update(IdentityScorer.score(homeFrame.copy(timestampMs = 36_000L), places), 36_000L))
        assertEquals("Must still hold Home with zero flapping", IdentityKind.Home, tracker.current.kind)

        // Sustained Walking held past fastDwellMs switches cleanly once.
        assertNull(tracker.update(IdentityScorer.score(walkFrame.copy(timestampMs = 40_000L), places), 40_000L))
        val enteredWalk = tracker.update(IdentityScorer.score(walkFrame.copy(timestampMs = 56_000L), places), 56_000L)
        assertNotNull(enteredWalk)
        assertEquals(IdentityKind.Home, enteredWalk!!.previous.kind)
        assertEquals(IdentityKind.Walking, enteredWalk.current.kind)
    }
}

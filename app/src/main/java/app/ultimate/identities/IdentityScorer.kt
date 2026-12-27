package app.ultimate.identities

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Transparent on-device evidence scorer for environment identities (pure Kotlin, zero Android types).
 *
 * Scoring model (aligned with Ultimate's noisy-OR witness philosophy in `SpatialMath` and `IntentEngine`):
 *  - Independent supporting witnesses combine via noisy-OR: `P+ = 1 - prod(1 - w_i)`
 *  - Contradicting witnesses attenuate multiplicatively: `P- = prod(1 - |w_j|)`
 *  - Candidate confidence: `S = min(0.98, P+ * P-)` (honest uncertainty: never claims 100%).
 *  - Every decision carries the full ordered [EvidenceItem] list so the UI explains itself plainly:
 *    e.g. "Home, because familiar Home Wi-Fi and dim room, 86%".
 *  - Strict honesty guards:
 *      1. Time of day and charging state alone NEVER lock an identity; at least one physical or radio
 *         witness is required.
 *      2. Thin evidence (< [MIN_CONFIDENCE]) or close ties (margin < [AMBIGUITY_MARGIN]) degrade
 *         honestly to [IdentityId.UNKNOWN] while keeping runner-up scores visible.
 */
object IdentityScorer {
    const val MIN_CONFIDENCE = 0.48
    const val AMBIGUITY_MARGIN = 0.08
    const val MAX_CONFIDENCE = 0.98

    private const val SLEEP_STILL_STRONG_MS = 20L * 60_000L
    private const val SLEEP_STILL_MODERATE_MS = 10L * 60_000L

    fun score(
        frame: SignalFrame,
        places: List<LearnedPlace> = emptyList(),
        examples: List<LabeledExample> = emptyList(),
    ): IdentityDecision {
        // Guard 1: if no real physical or radio witness was observed (e.g. all permissions denied and
        // sensors quiet), never fabricate an identity from clock time or battery state.
        if (!frame.hasPhysicalOrRadioWitness) {
            return IdentityDecision(
                identity = IdentityId.UNKNOWN,
                confidence = 0.0,
                explanation = "Unknown — waiting for active sensors or optional radio permissions",
                evidence = emptyList(),
                candidates = emptyList(),
                ambiguous = false,
                thinEvidence = true,
                evaluatedAtMs = frame.timestampMs,
            )
        }

        val candidates = ArrayList<CandidateScore>()

        // 1. Place-backed candidates (Home, Work, Gym, plus any confirmed/learned Custom places).
        val homePlaces = places.filter { it.identityKind == IdentityKind.Home }
        val workPlaces = places.filter { it.identityKind == IdentityKind.Work }
        val gymPlaces = places.filter { it.identityKind == IdentityKind.Gym }
        val carPlaces = places.filter { it.identityKind == IdentityKind.Car }
        val customPlaces = places.filter { it.identityKind == IdentityKind.Custom && it.confirmed }

        if (homePlaces.isNotEmpty() || examples.any { it.targetKind == IdentityKind.Home }) {
            candidates += scorePlaceIdentity(IdentityKind.Home, homePlaces, places, examples, frame)
        }
        if (workPlaces.isNotEmpty() || examples.any { it.targetKind == IdentityKind.Work }) {
            candidates += scorePlaceIdentity(IdentityKind.Work, workPlaces, places, examples, frame)
        }
        // Gym can also trigger from active exercise / Health Connect workout even before a Gym Wi-Fi is learned.
        candidates += scoreGym(gymPlaces, places, examples, frame)

        for (custom in customPlaces) {
            candidates += scorePlaceIdentity(IdentityKind.Custom, listOf(custom), places, examples, frame)
        }

        // 2. State / activity identities: Car, Sleeping, Walking.
        candidates += scoreCar(carPlaces, places, examples, frame)
        candidates += scoreSleeping(frame)
        candidates += scoreWalking(frame)

        val ranked = candidates
            .filter { it.confidence > 0.0 || it.evidence.isNotEmpty() }
            .sortedByDescending { it.confidence }

        val top = ranked.firstOrNull()
        val runnerUp = ranked.getOrNull(1)

        // Guard 2: top candidate must have at least one active witness and clear MIN_CONFIDENCE.
        if (top == null || !top.hasActiveWitness || top.confidence < MIN_CONFIDENCE) {
            val detail = if (top != null && top.confidence >= 0.25) {
                "Unknown — weak hint of ${top.identity.label} (${pct(top.confidence)}%), evidence is too thin"
            } else {
                "Unknown — not enough matching sensor or radio evidence"
            }
            return IdentityDecision(
                identity = IdentityId.UNKNOWN,
                confidence = 0.0,
                explanation = detail,
                evidence = top?.evidence.orEmpty(),
                candidates = ranked,
                ambiguous = false,
                thinEvidence = true,
                evaluatedAtMs = frame.timestampMs,
            )
        }

        // Guard 3: if two distinct candidates are close above threshold, report honest ambiguity.
        val margin = if (runnerUp != null) top.confidence - runnerUp.confidence else 1.0
        if (runnerUp != null && runnerUp.confidence >= MIN_CONFIDENCE - 0.04 && margin < AMBIGUITY_MARGIN) {
            return IdentityDecision(
                identity = IdentityId.UNKNOWN,
                confidence = (top.confidence * 0.5).coerceAtMost(0.45),
                explanation = "Unknown — evidence is split between ${top.identity.label} (${pct(top.confidence)}%) and ${runnerUp.identity.label} (${pct(runnerUp.confidence)}%)",
                evidence = top.evidence,
                candidates = ranked,
                ambiguous = true,
                thinEvidence = false,
                evaluatedAtMs = frame.timestampMs,
            )
        }

        val sentence = formatSentence(top.identity.label, top.confidence, top.evidence)
        return IdentityDecision(
            identity = top.identity,
            confidence = top.confidence,
            explanation = sentence,
            evidence = top.evidence,
            candidates = ranked,
            ambiguous = false,
            thinEvidence = false,
            evaluatedAtMs = frame.timestampMs,
        )
    }

    /** Combines supporting weights via noisy-OR and contradicting weights via multiplicative attenuation. */
    fun combineEvidence(items: List<EvidenceItem>): Double {
        var failProb = 1.0
        var surviveProb = 1.0
        var hasSupport = false
        for (item in items) {
            val w = item.weight.coerceIn(0.0, 0.98)
            if (w <= 0.0) continue
            if (item.supports) {
                hasSupport = true
                failProb *= (1.0 - w)
            } else {
                surviveProb *= (1.0 - w)
            }
        }
        if (!hasSupport) return 0.0
        val positive = 1.0 - failProb
        return (positive * surviveProb).coerceIn(0.0, MAX_CONFIDENCE)
    }

    private fun scorePlaceIdentity(
        kind: IdentityKind,
        matchingPlaces: List<LearnedPlace>,
        allPlaces: List<LearnedPlace>,
        examples: List<LabeledExample>,
        frame: SignalFrame,
    ): CandidateScore {
        // Pick the strongest matching learned place for this identity kind (if multiple exist).
        val bestPlace = matchingPlaces.maxByOrNull { placeRawRadioScore(it, frame) }
        val identity = bestPlace?.identityId ?: IdentityId.builtIn(kind)
        val ev = ArrayList<EvidenceItem>()
        var hasRadioOrPlaceWitness = false

        if (bestPlace != null) {
            // 1. Wi-Fi scan fingerprint similarity (direct reuse of Spatial's Fingerprints.similarity).
            val sim = PlaceLearner.bestWifiSimilarity(frame.radio.wifiScanHashes, bestPlace)
            when {
                sim >= 0.60 -> {
                    hasRadioOrPlaceWitness = true
                    ev += EvidenceItem(SignalKind.Wifi, "familiar ${identity.label} Wi-Fi (${pct(sim)}% match)", 0.74, true)
                }
                sim >= 0.35 -> {
                    hasRadioOrPlaceWitness = true
                    ev += EvidenceItem(SignalKind.Wifi, "partial ${identity.label} Wi-Fi (${pct(sim)}% match)", 0.54, true)
                }
                sim >= 0.20 -> {
                    hasRadioOrPlaceWitness = true
                    ev += EvidenceItem(SignalKind.Wifi, "weak ${identity.label} Wi-Fi overlap", 0.30, true)
                }
            }

            // 2. Connected Wi-Fi AP hash (works even when scan list is empty or throttled).
            val connHash = frame.radio.connectedWifiHash
            if (connHash != null) {
                when {
                    connHash in bestPlace.excludedWifiHashes -> {
                        ev += EvidenceItem(SignalKind.Wifi, "connected Wi-Fi was corrected away from ${identity.label}", 0.62, false)
                    }
                    connHash in bestPlace.connectedWifiHashes -> {
                        hasRadioOrPlaceWitness = true
                        // Avoid double-counting full strength if scan similarity already scored high.
                        val w = if (sim >= 0.60) 0.24 else 0.70
                        ev += EvidenceItem(SignalKind.Wifi, "connected to ${identity.label} Wi-Fi", w, true)
                    }
                    else -> {
                        val belongsElsewhere = allPlaces.any { other ->
                            other.id != bestPlace.id && other.confirmed && connHash in other.connectedWifiHashes
                        }
                        if (belongsElsewhere) {
                            ev += EvidenceItem(SignalKind.Wifi, "connected to another saved place's Wi-Fi", 0.68, false)
                        }
                    }
                }
            }

            // 3. Bluetooth paired/connected device hash.
            // What you carry is with you everywhere, so it says nothing about where you are.
            val sharedBt = (frame.radio.connectedBluetoothHashes - frame.radio.personalBluetoothHashes) intersect bestPlace.bluetoothHashes
            if (sharedBt.isNotEmpty()) {
                hasRadioOrPlaceWitness = true
                ev += EvidenceItem(SignalKind.Bluetooth, "paired Bluetooth device from ${identity.label}", 0.52, true)
            }

            // 4. Optional coarse GPS cell hash (ONLY when user enabled coarse GPS).
            val cell = frame.coarseGps?.cellHash
            if (cell != null && cell in bestPlace.coarseCellHashes) {
                hasRadioOrPlaceWitness = true
                ev += EvidenceItem(SignalKind.CoarseGps, "your location is around ${identity.label}", 0.56, true)
            }

            // 5. Learned light consistency (only reinforces when a place witness exists).
            val lux = frame.light.lux
            if (hasRadioOrPlaceWitness && lux != null) {
                val meanLog = bestPlace.lightMeanLog
                if (meanLog != null && bestPlace.lightCount >= 2) {
                    val obsLog = log10(lux.coerceAtLeast(0.0) + 1.0)
                    val tol = max(0.55, (bestPlace.lightStdLog() ?: 0.35) * 2.0)
                    if (abs(obsLog - meanLog) <= tol) {
                        ev += EvidenceItem(SignalKind.Light, lightPhrase(lux), 0.24, true)
                    }
                } else if (kind == IdentityKind.Home && lux in 5.0..200.0) {
                    ev += EvidenceItem(SignalKind.Light, lightPhrase(lux), 0.20, true)
                } else if (kind == IdentityKind.Work && frame.light.brightIndoor) {
                    ev += EvidenceItem(SignalKind.Light, lightPhrase(lux), 0.22, true)
                }
            }

            // 6. Learned or soft time-of-day prior (strictly reinforcing, never standalone).
            if (hasRadioOrPlaceWitness) {
                val learnedHour = bestPlace.hourAffinity(frame.time.hourOfDay)
                if (learnedHour >= 0.45) {
                    ev += EvidenceItem(SignalKind.Time, "typical hour for ${identity.label}", 0.18 * learnedHour, true)
                } else if (kind == IdentityKind.Home && frame.time.isEveningHomeHours) {
                    ev += EvidenceItem(SignalKind.Time, "evening or weekend hours", 0.14, true)
                } else if (kind == IdentityKind.Work && frame.time.isWorkHours) {
                    ev += EvidenceItem(SignalKind.Time, "weekday work hours", 0.16, true)
                }
            }

            // 7. Indoor stillness reinforces stationary places (Home / Work / Custom).
            if (hasRadioOrPlaceWitness && frame.motion.regime == MotionRegime.Still && !frame.light.veryDark) {
                ev += EvidenceItem(SignalKind.Motion, "phone is still", 0.16, true)
            }
        }

        // 8. Labeled examples from user confirmations & corrections.
        val exampleMatch = bestExampleMatch(examples, bestPlace?.id, kind, identity.label, frame)
        if (exampleMatch >= 0.65) {
            hasRadioOrPlaceWitness = true
            ev += EvidenceItem(
                SignalKind.Wifi,
                "matches your saved label for ${identity.label}",
                (0.58 * exampleMatch).coerceAtMost(0.58),
                true,
            )
        }
        val wrongMatch = bestNegativeExampleMatch(examples, bestPlace?.id, frame)
        if (wrongMatch >= 0.65) {
            ev += EvidenceItem(
                SignalKind.Wifi,
                "you previously corrected this pattern away from ${identity.label}",
                0.62,
                false,
            )
        }

        // 9. Contradictions: driving in a car argues strongly against stationary indoor places.
        if (frame.radio.carBluetoothConnected && frame.motion.regime == MotionRegime.VehicleVibration) {
            ev += EvidenceItem(SignalKind.Bluetooth, "driving with car Bluetooth", 0.80, false)
        } else if (frame.coarseGps?.speedMps != null && frame.coarseGps.speedMps >= 6.0) {
            ev += EvidenceItem(SignalKind.CoarseGps, "moving at vehicle speed", 0.78, false)
        }

        val conf = if (hasRadioOrPlaceWitness) combineEvidence(ev) else 0.0
        return CandidateScore(
            identity = identity,
            confidence = conf,
            evidence = ev.sortedByDescending { it.weight },
            matchedPlaceId = bestPlace?.id,
            hasActiveWitness = hasRadioOrPlaceWitness,
        )
    }

    private fun scoreGym(
        gymPlaces: List<LearnedPlace>,
        allPlaces: List<LearnedPlace>,
        examples: List<LabeledExample>,
        frame: SignalFrame,
    ): CandidateScore {
        val base = scorePlaceIdentity(IdentityKind.Gym, gymPlaces, allPlaces, examples, frame)
        val ev = ArrayList(base.evidence)
        var hasWitness = base.hasActiveWitness

        if (frame.health.activeWorkout == true) {
            hasWitness = true
            ev += EvidenceItem(SignalKind.Health, "Health Connect workout in progress", 0.66, true)
        }
        val hr = frame.health.recentHeartRateBpm
        val resting = frame.health.restingHeartRateBpm ?: 65
        if (hr != null && (hr >= 120 || hr >= resting + 40)) {
            hasWitness = true
            ev += EvidenceItem(SignalKind.Health, "elevated heart rate ($hr bpm)", 0.44, true)
        }
        if (frame.motion.regime == MotionRegime.ActiveExercise) {
            hasWitness = true
            ev += EvidenceItem(SignalKind.Motion, "high-energy workout motion", 0.46, true)
        }
        if (frame.audioBands?.looksLikeGymOrCrowd == true) {
            ev += EvidenceItem(SignalKind.MicBands, "loud ambient room sound", 0.20, true)
        }
        if (frame.radio.carBluetoothConnected) {
            ev += EvidenceItem(SignalKind.Bluetooth, "car Bluetooth rules out Gym", 0.84, false)
        }
        if (frame.health.inSleepSession == true) {
            ev += EvidenceItem(SignalKind.Health, "sleep session rules out Gym", 0.90, false)
        }
        // Without a learned Gym place, avoid calling ordinary quiet sitting "Gym".
        val hasExerciseEvidence = frame.health.activeWorkout == true ||
            frame.motion.regime == MotionRegime.ActiveExercise ||
            (hr != null && hr >= 120)
        val validWitness = base.hasActiveWitness || (hasExerciseEvidence && ev.count { it.supports } >= 2)
        val conf = if (validWitness) combineEvidence(ev) else 0.0
        return CandidateScore(
            identity = base.identity,
            confidence = conf,
            evidence = ev.sortedByDescending { it.weight },
            matchedPlaceId = base.matchedPlaceId,
            hasActiveWitness = validWitness,
        )
    }

    private fun scoreCar(
        carPlaces: List<LearnedPlace>,
        allPlaces: List<LearnedPlace>,
        examples: List<LabeledExample>,
        frame: SignalFrame,
    ): CandidateScore {
        val bestCarPlace = carPlaces.maxByOrNull { placeRawRadioScore(it, frame) }
        val ev = ArrayList<EvidenceItem>()
        var hasWitness = false

        val matchedCarBt = frame.radio.carBluetoothConnected ||
            carPlaces.any { p -> (frame.radio.carCandidates intersect (p.carBluetoothHashes + p.bluetoothHashes)).isNotEmpty() }
        if (matchedCarBt) {
            hasWitness = true
            ev += EvidenceItem(SignalKind.Bluetooth, "connected to car Bluetooth", 0.76, true)
        }
        // Shaking and nearby metal only back up a car that something else has seen: a cart, a lift or a shop floor feels the same.
        if (frame.motion.regime == MotionRegime.VehicleVibration) {
            val freqLabel = if (frame.motion.dominantFreqHz > 0.5) {
                String.format(Locale.US, " (%.1f Hz)", frame.motion.dominantFreqHz)
            } else {
                ""
            }
            ev += EvidenceItem(SignalKind.Motion, "vehicle-like vibration$freqLabel", 0.58, true)
        }
        if (frame.motion.magStdUt >= 2.8 && frame.motion.regime != MotionRegime.Walking && frame.motion.stepCadenceSpm < 20.0) {
            ev += EvidenceItem(
                SignalKind.Motion,
                String.format(Locale.US, "shifting magnetic field (%.1f µT)", frame.motion.magStdUt),
                0.28,
                true,
            )
        }
        val speed = frame.coarseGps?.speedMps
        if (speed != null && speed >= 5.5) {
            hasWitness = true
            val kmh = (speed * 3.6).roundToInt()
            ev += EvidenceItem(SignalKind.CoarseGps, "travelling at $kmh km/h", 0.72, true)
        }
        if (frame.audioBands?.looksLikeCabinRumble == true && frame.motion.regime != MotionRegime.Walking) {
            ev += EvidenceItem(SignalKind.MicBands, "low-frequency cabin rumble", 0.28, true)
        }
        if (hasWitness && frame.power.charging == true && frame.motion.regime == MotionRegime.VehicleVibration) {
            ev += EvidenceItem(SignalKind.Charging, "charging while moving", 0.16, true)
        }

        val exMatch = bestExampleMatch(examples, bestCarPlace?.id, IdentityKind.Car, IdentityKind.Car.defaultLabel, frame)
        if (exMatch >= 0.65) {
            ev += EvidenceItem(SignalKind.Bluetooth, "matches your saved Car label", 0.52, true)
        }

        // Contradictions: walking steps clearly rule out Car.
        if (frame.motion.regime == MotionRegime.Walking || frame.motion.stepCadenceSpm >= 45.0) {
            ev += EvidenceItem(SignalKind.Steps, "walking steps rule out Car", 0.88, false)
        }
        if (frame.onFoot) ev += EvidenceItem(SignalKind.Steps, "your watch says you're walking", 0.90, false)
        // Connected to a confirmed Home or Work Wi-Fi with strong RSSI and no car BT argues against Car.
        val connWifi = frame.radio.connectedWifiHash
        if (!matchedCarBt && connWifi != null) {
            val fixedWifi = allPlaces.any {
                it.confirmed && (it.identityKind == IdentityKind.Home || it.identityKind == IdentityKind.Work) &&
                    connWifi in it.connectedWifiHashes
            }
            if (fixedWifi && (frame.radio.connectedWifiRssiDbm == null || frame.radio.connectedWifiRssiDbm >= -72)) {
                ev += EvidenceItem(SignalKind.Wifi, "connected to fixed indoor Wi-Fi", 0.74, false)
            }
        }
        if (!matchedCarBt && (speed == null || speed < 2.0) && frame.motion.stillDurationMs >= 10L * 60_000L) {
            ev += EvidenceItem(SignalKind.Motion, "still for over 10 min without car Bluetooth", 0.72, false)
        }

        val conf = if (hasWitness) combineEvidence(ev) else 0.0
        return CandidateScore(
            identity = bestCarPlace?.identityId ?: IdentityId.CAR,
            confidence = conf,
            evidence = ev.sortedByDescending { it.weight },
            matchedPlaceId = bestCarPlace?.id,
            hasActiveWitness = hasWitness,
        )
    }

    private fun scoreSleeping(frame: SignalFrame): CandidateScore {
        val ev = ArrayList<EvidenceItem>()
        var hasPhysicalWitness = false

        if (frame.health.inSleepSession == true) {
            hasPhysicalWitness = true
            ev += EvidenceItem(SignalKind.Health, "Health Connect sleep session", 0.80, true)
        }
        when {
            frame.motion.regime == MotionRegime.Still && frame.motion.stillDurationMs >= SLEEP_STILL_STRONG_MS -> {
                hasPhysicalWitness = true
                val mins = (frame.motion.stillDurationMs / 60_000L).coerceAtLeast(1L)
                ev += EvidenceItem(SignalKind.Motion, "still for $mins min", 0.58, true)
            }
            frame.motion.regime == MotionRegime.Still && frame.motion.stillDurationMs >= SLEEP_STILL_MODERATE_MS -> {
                hasPhysicalWitness = true
                val mins = (frame.motion.stillDurationMs / 60_000L).coerceAtLeast(1L)
                ev += EvidenceItem(SignalKind.Motion, "still for $mins min", 0.38, true)
            }
            frame.motion.regime == MotionRegime.Rocking && frame.time.isNightHours && frame.light.veryDark -> {
                hasPhysicalWitness = true
                ev += EvidenceItem(SignalKind.Motion, "gentle nighttime movement", 0.24, true)
            }
        }

        val lux = frame.light.lux
        when {
            frame.light.veryDark -> {
                hasPhysicalWitness = true
                ev += EvidenceItem(SignalKind.Light, "very dark (${lux?.roundToInt() ?: 0} lux)", 0.46, true)
            }
            frame.light.darkRoom -> {
                hasPhysicalWitness = true
                ev += EvidenceItem(SignalKind.Light, "dark room (${lux?.roundToInt() ?: 0} lux)", 0.28, true)
            }
        }

        if (frame.light.faceDownOnSurface) {
            hasPhysicalWitness = true
            ev += EvidenceItem(SignalKind.Proximity, "face-down on a surface", 0.36, true)
        } else if (frame.motion.flat && frame.power.charging == true && frame.motion.regime == MotionRegime.Still) {
            ev += EvidenceItem(SignalKind.Charging, "flat and charging", 0.32, true)
        } else if (frame.power.charging == true && frame.time.isNightHours) {
            ev += EvidenceItem(SignalKind.Charging, "charging at night", 0.22, true)
        }

        val hr = frame.health.recentHeartRateBpm
        val resting = frame.health.restingHeartRateBpm ?: 62
        if (hr != null && hr in 38..(resting + 4)) {
            hasPhysicalWitness = true
            ev += EvidenceItem(SignalKind.Health, "calm heart rate ($hr bpm)", 0.32, true)
        }

        if (hasPhysicalWitness && frame.time.isNightHours) {
            ev += EvidenceItem(SignalKind.Time, "nighttime hours", 0.26, true)
        }
        if (hasPhysicalWitness && !frame.screenOn) {
            ev += EvidenceItem(SignalKind.Time, "screen is off", 0.16, true)
        }
        if (hasPhysicalWitness && frame.audioBands?.looksLikeQuietRoom == true) {
            ev += EvidenceItem(SignalKind.MicBands, "quiet room sound floor", 0.18, true)
        }

        // Contradictions: active movement, bright light, car Bluetooth, or high heart rate.
        if (frame.motion.regime == MotionRegime.Walking ||
            frame.motion.regime == MotionRegime.VehicleVibration ||
            frame.motion.regime == MotionRegime.ActiveExercise ||
            frame.motion.stepCadenceSpm >= 15.0
        ) {
            ev += EvidenceItem(SignalKind.Motion, "active movement rules out Sleeping", 0.92, false)
        }
        if (lux != null && lux >= 80.0) {
            ev += EvidenceItem(SignalKind.Light, "bright light (${lux.roundToInt()} lux)", 0.84, false)
        }
        if (frame.radio.carBluetoothConnected) {
            ev += EvidenceItem(SignalKind.Bluetooth, "car Bluetooth rules out Sleeping", 0.86, false)
        }
        if (hr != null && hr >= 95) {
            ev += EvidenceItem(SignalKind.Health, "elevated heart rate ($hr bpm)", 0.70, false)
        }

        // Guard: require at least 2 supporting signals (or direct Health Connect sleep) so a phone
        // dropped briefly in a dark pocket is never misclassified as Sleeping.
        val enoughSleepEvidence = frame.health.inSleepSession == true ||
            (hasPhysicalWitness && (frame.motion.stillDurationMs >= SLEEP_STILL_MODERATE_MS || frame.light.faceDownOnSurface) && ev.count { it.supports } >= 3)
        val conf = if (enoughSleepEvidence) combineEvidence(ev) else 0.0
        return CandidateScore(
            identity = IdentityId.SLEEPING,
            confidence = conf,
            evidence = ev.sortedByDescending { it.weight },
            hasActiveWitness = enoughSleepEvidence,
        )
    }

    private fun scoreWalking(frame: SignalFrame): CandidateScore {
        val ev = ArrayList<EvidenceItem>()
        var hasWitness = false

        if (frame.motion.regime == MotionRegime.Walking) {
            hasWitness = true
            val freqStr = if (frame.motion.dominantFreqHz > 0.5) {
                String.format(Locale.US, " (%.1f Hz)", frame.motion.dominantFreqHz)
            } else {
                ""
            }
            ev += EvidenceItem(SignalKind.Motion, "walking gait$freqStr", 0.68, true)
        }
        val spm = frame.motion.stepCadenceSpm
        when {
            spm in 60.0..155.0 -> {
                hasWitness = true
                ev += EvidenceItem(SignalKind.Steps, "${spm.roundToInt()} steps/min cadence", 0.66, true)
            }
            spm in 35.0..59.9 -> {
                hasWitness = true
                ev += EvidenceItem(SignalKind.Steps, "slow walking (${spm.roundToInt()} steps/min)", 0.44, true)
            }
        }
        val speed = frame.coarseGps?.speedMps
        if (hasWitness && speed != null && speed in 0.6..2.5) {
            ev += EvidenceItem(
                SignalKind.CoarseGps,
                String.format(Locale.US, "walking speed (%.1f km/h)", speed * 3.6),
                0.34,
                true,
            )
        }
        val baroDelta = frame.barometer.deltaHpaPerMin
        if (hasWitness && baroDelta != null && abs(baroDelta) >= 0.12) {
            ev += EvidenceItem(SignalKind.Barometer, "elevation change detected", 0.14, true)
        }
        if (hasWitness && frame.light.outdoorDaylight) {
            ev += EvidenceItem(SignalKind.Light, "outdoor daylight", 0.16, true)
        }

        // Contradictions: prolonged stillness, charging on a cable, or driving speed.
        if (frame.motion.regime == MotionRegime.Still && spm < 10.0) {
            ev += EvidenceItem(SignalKind.Motion, "phone is still", 0.90, false)
        }
        if (frame.power.charging == true && (frame.power.plugType == PlugKind.Ac || frame.power.plugType == PlugKind.Wireless)) {
            ev += EvidenceItem(SignalKind.Charging, "plugged into stationary charger", 0.78, false)
        }
        if (frame.radio.carBluetoothConnected && (speed == null || speed >= 5.0)) {
            ev += EvidenceItem(SignalKind.Bluetooth, "car Bluetooth connected", 0.80, false)
        }

        val conf = if (hasWitness) combineEvidence(ev) else 0.0
        return CandidateScore(
            identity = IdentityId.WALKING,
            confidence = conf,
            evidence = ev.sortedByDescending { it.weight },
            hasActiveWitness = hasWitness,
        )
    }

    private fun placeRawRadioScore(place: LearnedPlace, frame: SignalFrame): Double {
        val sim = PlaceLearner.bestWifiSimilarity(frame.radio.wifiScanHashes, place)
        val connBonus = if (frame.radio.connectedWifiHash != null && frame.radio.connectedWifiHash in place.connectedWifiHashes) 0.5 else 0.0
        val btBonus = if (((frame.radio.connectedBluetoothHashes - frame.radio.personalBluetoothHashes) intersect place.bluetoothHashes).isNotEmpty()) 0.35 else 0.0
        val cellBonus = if (frame.coarseGps?.cellHash?.let { it in place.coarseCellHashes } == true) 0.3 else 0.0
        val confirmedBonus = if (place.confirmed) 0.1 else 0.0
        return sim + connBonus + btBonus + cellBonus + confirmedBonus
    }

    private fun bestExampleMatch(
        examples: List<LabeledExample>,
        placeId: String?,
        kind: IdentityKind,
        label: String,
        frame: SignalFrame,
    ): Double {
        return examples
            .filter { ex ->
                (placeId != null && ex.placeId == placeId) ||
                    (ex.targetKind == kind && ex.targetLabel.equals(label, ignoreCase = true))
            }
            .maxOfOrNull { ex -> if (kind == IdentityKind.Car) ex.copy(bluetoothHashes = ex.bluetoothHashes - (frame.radio.connectedBluetoothHashes - frame.radio.carCandidates)).matchScore(frame) else ex.matchScore(frame) }
            ?: 0.0
    }

    private fun bestNegativeExampleMatch(
        examples: List<LabeledExample>,
        placeId: String?,
        frame: SignalFrame,
    ): Double {
        if (placeId == null) return 0.0
        return examples
            .filter { it.wrongPlaceId == placeId }
            .maxOfOrNull { it.matchScore(frame) }
            ?: 0.0
    }

    private fun lightPhrase(lux: Double): String = when {
        lux < 10.0 -> "dark room (${lux.roundToInt()} lux)"
        lux < 150.0 -> "dim room (${lux.roundToInt()} lux)"
        lux < 1_200.0 -> "bright room (${lux.roundToInt()} lux)"
        else -> "daylight (${lux.roundToInt()} lux)"
    }

    private fun formatSentence(label: String, confidence: Double, evidence: List<EvidenceItem>): String {
        val topReasons = evidence.filter { it.supports }.sortedByDescending { it.weight }.take(2)
        val pctStr = "${pct(confidence)}%"
        return when (topReasons.size) {
            0 -> "$label, $pctStr"
            1 -> "$label, because ${topReasons[0].summary}, $pctStr"
            else -> "$label, because ${topReasons[0].summary} and ${topReasons[1].summary}, $pctStr"
        }
    }

    private fun pct(v: Double): Int = (v.coerceIn(0.0, 1.0) * 100.0).roundToInt()
}

/**
 * Hysteresis & dwell stabilizer on top of [IdentityScorer].
 *
 * Prevents flapping when signals wobble near a boundary:
 *  - Entering an identity from [IdentityId.UNKNOWN] requires [enterConfidence].
 *  - Staying in the current identity holds down to [exitConfidence] (dead-band) unless a
 *    challenger beats it by at least [switchMargin].
 *  - Any candidate identity change must remain the preferred winner for [dwellMs] (shorter
 *    [fastDwellMs] for high-confidence >= 0.82 readings, longer [unknownDwellMs] before dropping
 *    to Unknown) before committing and emitting an [IdentityTransition].
 */
class IdentityTracker(
    private val enterConfidence: Double = 0.50,
    private val exitConfidence: Double = 0.36,
    private val switchMargin: Double = 0.10,
    private val dwellMs: Long = 30_000L,
    private val fastDwellMs: Long = 15_000L,
    private val unknownDwellMs: Long = 45_000L,
) {
    var current: IdentityId = IdentityId.UNKNOWN
        private set
    var currentDecision: IdentityDecision = IdentityDecision(
        identity = IdentityId.UNKNOWN,
        confidence = 0.0,
        explanation = "Unknown — sensing has not started yet",
        evidence = emptyList(),
        candidates = emptyList(),
        thinEvidence = true,
    )
        private set

    private var pending: IdentityId? = null
    private var pendingSinceMs: Long = 0L

    /**
     * Feeds a raw [decision] evaluated at [nowMs]. Returns an [IdentityTransition] ONLY when
     * the committed stable identity changes; returns null while holding steady or dwelling.
     */
    fun update(decision: IdentityDecision, nowMs: Long = decision.evaluatedAtMs): IdentityTransition? {
        val desired = selectDesired(decision)

        if (desired.slug == current.slug && desired.kind == current.kind) {
            pending = null
            // Refresh confidence & explanation for the current committed identity.
            val curCandidate = decision.candidates.firstOrNull { sameIdentity(it.identity, current) }
            currentDecision = if (current.kind == IdentityKind.Unknown) {
                decision
            } else if (curCandidate != null) {
                decision.copy(
                    identity = current,
                    confidence = curCandidate.confidence,
                    evidence = curCandidate.evidence,
                    explanation = if (sameIdentity(decision.identity, current)) decision.explanation
                    else "${current.label} (holding, ${(curCandidate.confidence * 100).roundToInt()}%)",
                )
            } else {
                currentDecision.copy(evaluatedAtMs = nowMs)
            }
            return null
        }

        // First frame from cold start with no committed identity yet: still require dwell unless
        // dwellMs == 0, or if pending matches desired check elapsed dwell time.
        if (pending == null || !sameIdentity(pending!!, desired)) {
            pending = desired
            pendingSinceMs = nowMs
            // If dwell is configured to 0 (e.g. instant mode), commit immediately.
            if (requiredDwell(desired, decision) > 0L) return null
        }

        val elapsed = (nowMs - pendingSinceMs).coerceAtLeast(0L)
        if (elapsed < requiredDwell(desired, decision)) {
            return null
        }

        val previous = current
        current = desired
        pending = null
        currentDecision = decision.copy(identity = desired)
        return IdentityTransition(previous = previous, current = desired, decision = currentDecision, atMs = nowMs)
    }

    /** Immediately commits a user correction without waiting for dwell. */
    fun forceCommit(identity: IdentityId, decision: IdentityDecision, nowMs: Long): IdentityTransition? {
        pending = null
        val previous = current
        current = identity
        currentDecision = decision.copy(identity = identity, evaluatedAtMs = nowMs)
        return if (sameIdentity(previous, identity)) null
        else IdentityTransition(previous = previous, current = identity, decision = currentDecision, atMs = nowMs)
    }

    fun reset() {
        current = IdentityId.UNKNOWN
        pending = null
        pendingSinceMs = 0L
        currentDecision = IdentityDecision(
            identity = IdentityId.UNKNOWN,
            confidence = 0.0,
            explanation = "Unknown — sensing is off",
            evidence = emptyList(),
            candidates = emptyList(),
            thinEvidence = true,
        )
    }

    private fun selectDesired(decision: IdentityDecision): IdentityId {
        if (current.kind == IdentityKind.Unknown) {
            return if (decision.identity.kind != IdentityKind.Unknown && decision.confidence >= enterConfidence) {
                decision.identity
            } else {
                IdentityId.UNKNOWN
            }
        }

        // We currently hold a committed non-Unknown identity. Apply dead-band hysteresis.
        val currentScore = decision.candidates.firstOrNull { sameIdentity(it.identity, current) }?.confidence ?: 0.0
        val rawWinner = decision.identity

        if (sameIdentity(rawWinner, current)) return current

        if (rawWinner.kind == IdentityKind.Unknown) {
            // Stay in current identity as long as its own score stays above exitConfidence!
            return if (currentScore >= exitConfidence && !decision.thinEvidence) current else IdentityId.UNKNOWN
        }

        // A challenger identity won raw scoring. Require either current dropped below exitConfidence
        // OR challenger beats current by at least switchMargin.
        val challengerScore = decision.confidence
        return if (currentScore < exitConfidence || challengerScore >= currentScore + switchMargin) {
            rawWinner
        } else {
            current
        }
    }

    private fun requiredDwell(desired: IdentityId, decision: IdentityDecision): Long = when {
        desired.kind == IdentityKind.Unknown -> unknownDwellMs
        decision.confidence >= 0.82 -> min(dwellMs, fastDwellMs)
        else -> dwellMs
    }

    private fun sameIdentity(a: IdentityId, b: IdentityId): Boolean =
        a.kind == b.kind && a.slug == b.slug
}

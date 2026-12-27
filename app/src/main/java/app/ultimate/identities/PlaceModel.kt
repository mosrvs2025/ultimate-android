package app.ultimate.identities

import app.ultimate.spatial.Fingerprints
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * An on-device learned place fingerprint built strictly from salted radio hashes and
 * summary statistics (light, stillness, time-of-day histogram).
 *
 * No raw SSIDs, BSSIDs, Bluetooth MACs, GPS coordinates, photos or audio are ever stored here.
 */
data class LearnedPlace(
    val id: String,
    val identityKind: IdentityKind,
    val label: String,
    val confirmed: Boolean = false,
    val sampleCount: Int = 1,
    /** Salted BSSID hash -> running mean RSSI dBm. */
    val wifiCentroid: Map<String, Double> = emptyMap(),
    /** Up to [MAX_EXEMPLARS] diverse hashed Wi-Fi scan snapshots for Spatial Fingerprints.similarity. */
    val wifiExemplars: List<Map<String, Int>> = emptyList(),
    /** Salted connected-AP hashes observed here. */
    val connectedWifiHashes: Set<String> = emptySet(),
    /** Salted Wi-Fi hashes explicitly ruled out by user corrections ("not this place"). */
    val excludedWifiHashes: Set<String> = emptySet(),
    /** Salted Bluetooth device hashes observed here (head unit, speaker, headphones). */
    val bluetoothHashes: Set<String> = emptySet(),
    /** Salted Bluetooth device hashes specifically tagged as vehicle / car audio. */
    val carBluetoothHashes: Set<String> = emptySet(),
    /** Salted ~550 m coarse cell hashes (ONLY populated when user opted into coarse GPS). */
    val coarseCellHashes: Set<String> = emptySet(),
    /** Online Welford mean of log10(lux + 1). */
    val lightMeanLog: Double? = null,
    /** Online Welford sum-of-squared-deviations (M2) of log10(lux + 1). */
    val lightM2Log: Double = 0.0,
    val lightCount: Int = 0,
    /** 24-bin visit histogram by local hour of day (0..23). */
    val hourHistogram: List<Int> = List(24) { 0 },
    val weekdayCount: Int = 0,
    val weekendCount: Int = 0,
    val stillFraction: Double = 0.5,
    val createdAtMs: Long = 0L,
    val lastSeenMs: Long = 0L,
) {
    val identityId: IdentityId
        get() = if (identityKind == IdentityKind.Custom) {
            IdentityId.custom(label, id)
        } else {
            IdentityId(identityKind, label.ifBlank { identityKind.defaultLabel }, id)
        }

    /** Integer centroid map ready to pass directly into [Fingerprints.similarity]. */
    fun wifiCentroidInt(): Map<String, Int> =
        wifiCentroid.mapValues { (_, v) -> v.roundToInt() }

    /** Standard deviation of log10(lux + 1), or null when fewer than 2 light observations exist. */
    fun lightStdLog(): Double? =
        if (lightCount >= 2) sqrt((lightM2Log / (lightCount - 1)).coerceAtLeast(0.0)) else null

    /** Smoothed time-of-day probability ratio for [hourOfDay] relative to uniform 1/24. */
    fun hourAffinity(hourOfDay: Int): Double {
        if (hourHistogram.size != 24) return 0.0
        val total = hourHistogram.sum()
        if (total < 3) return 0.0
        val h = hourOfDay.coerceIn(0, 23)
        // Smooth over adjacent hours (+/-1 h) so a 1-hour shift doesn't look alien.
        val prev = hourHistogram[(h + 23) % 24]
        val cur = hourHistogram[h]
        val next = hourHistogram[(h + 1) % 24]
        val smoothed = (cur * 2.0 + prev + next + 0.5) / (total * 4.0 + 12.0)
        // Uniform is 1/24 ≈ 0.0417; map 0..0.20 smoothly into 0..1.
        return ((smoothed - 0.025) / 0.14).coerceIn(0.0, 1.0)
    }

    /** Total hashed radio identifiers kept for this place (for UI summary). */
    val radioSignatureCount: Int
        get() = (wifiCentroid.keys + connectedWifiHashes + bluetoothHashes).size

    companion object {
        const val MAX_EXEMPLARS = 5
        const val MAX_WIFI_KEYS = 24
    }
}

/**
 * Compact privacy-safe labeled example saved when a user confirms or corrects an identity.
 * Contains ONLY salted radio hashes, motion regime, coarse light bucket and hour.
 */
data class LabeledExample(
    val id: String,
    val placeId: String?,
    val targetKind: IdentityKind,
    val targetLabel: String,
    val wrongPlaceId: String? = null,
    val connectedWifiHash: String? = null,
    val topWifiHashes: Set<String> = emptySet(),
    val bluetoothHashes: Set<String> = emptySet(),
    val motionRegime: MotionRegime = MotionRegime.Unknown,
    val lightBucket: Int? = null, // 0=dark, 1=dim, 2=bright indoor, 3=daylight
    val hourOfDay: Int = 12,
    val charging: Boolean? = null,
    val createdAtMs: Long = 0L,
) {
    /** Similarity 0..1 between this labeled example and a live [SignalFrame]. */
    fun matchScore(frame: SignalFrame): Double {
        var matchedWeight = 0.0
        var possibleWeight = 0.0

        if (connectedWifiHash != null) {
            possibleWeight += 3.0
            if (frame.radio.connectedWifiHash == connectedWifiHash) matchedWeight += 3.0
        }
        if (topWifiHashes.isNotEmpty()) {
            possibleWeight += 2.5
            val liveKeys = frame.radio.wifiScanHashes.keys
            if (liveKeys.isNotEmpty()) {
                val overlap = (topWifiHashes intersect liveKeys).size.toDouble() /
                    (topWifiHashes union liveKeys).size.toDouble()
                matchedWeight += 2.5 * overlap
            }
        }
        if (bluetoothHashes.isNotEmpty()) {
            possibleWeight += 2.5
            val shared = (bluetoothHashes intersect frame.radio.connectedBluetoothHashes).size
            if (shared > 0) matchedWeight += 2.5
        }
        if (motionRegime != MotionRegime.Unknown) {
            possibleWeight += 1.2
            if (frame.motion.regime == motionRegime) matchedWeight += 1.2
        }
        if (lightBucket != null && frame.light.lux != null) {
            possibleWeight += 0.8
            if (PlaceLearner.lightBucket(frame.light.lux) == lightBucket) matchedWeight += 0.8
        }
        if (possibleWeight <= 0.0) return 0.0
        return (matchedWeight / possibleWeight).coerceIn(0.0, 1.0)
    }
}

/** Complete persisted on-device dataset. */
data class IdentityStorageData(
    val schemaVersion: Int = IdentityStoreCodec.SCHEMA_VERSION,
    val config: IdentityConfig = IdentityConfig.DEFAULT,
    val places: List<LearnedPlace> = emptyList(),
    val examples: List<LabeledExample> = emptyList(),
    val updatedAtMs: Long = 0L,
)

/**
 * Pure incremental on-device learner: confirms places, applies user corrections,
 * renames and forgets places, and proposes recurring unconfirmed clusters.
 */
object PlaceLearner {
    const val MAX_PLACES = 40
    const val UNNAMED = "Unlabelled place "
    const val MAX_EXAMPLES = 64

    fun lightBucket(lux: Double?): Int? = when {
        lux == null -> null
        lux < 15.0 -> 0
        lux < 150.0 -> 1
        lux < 1_500.0 -> 2
        else -> 3
    }

    /** Confirms an existing place and folds [frame]'s statistics into its centroid & exemplars. */
    /** Whether [frame] can really have come from [place]. Something never heard on the radio has nothing to compare, so it can. */
    fun fits(place: LearnedPlace, frame: SignalFrame): Boolean {
        val r = frame.radio
        if (place.radioSignatureCount == 0) return true
        return (r.connectedWifiHash != null && r.connectedWifiHash in place.connectedWifiHashes) || bestWifiSimilarity(r.wifiScanHashes, place) >= 0.3 ||
            (place.identityKind == IdentityKind.Car && r.carCandidates.any { it in place.carBluetoothHashes || it in place.bluetoothHashes })
    }

    /** The place that sounds like [frame], named or not, or null when none is close enough. */
    fun soundsLike(data: IdentityStorageData, frame: SignalFrame): LearnedPlace? = data.places.map { it to bestWifiSimilarity(frame.radio.wifiScanHashes, it) }.filter { it.second >= 0.55 }.maxByOrNull { it.second }?.first

    /** Two entries that are the same place become one: [into] keeps its name and gains everything [from] knew. */
    fun join(data: IdentityStorageData, from: String, into: String, nowMs: Long): IdentityStorageData {
        val a = data.places.firstOrNull { it.id == from } ?: return data; val b = data.places.firstOrNull { it.id == into } ?: return data
        if (from == into) return data
        val na = a.sampleCount.coerceAtLeast(1).toDouble(); val nb = b.sampleCount.coerceAtLeast(1).toDouble()
        val wifi = (a.wifiCentroid.keys + b.wifiCentroid.keys).associateWith { k -> val x = a.wifiCentroid[k]; val y = b.wifiCentroid[k]; if (x != null && y != null) (x * na + y * nb) / (na + nb) else x ?: y!! }
            .entries.sortedByDescending { it.value }.take(LearnedPlace.MAX_WIFI_KEYS).associate { it.key to it.value }
        val lights = a.lightCount + b.lightCount; val ma = a.lightMeanLog ?: 0.0; val mb = b.lightMeanLog ?: 0.0
        val one = b.copy(
            confirmed = true, sampleCount = a.sampleCount + b.sampleCount, wifiCentroid = wifi, wifiExemplars = (b.wifiExemplars.take(3) + a.wifiExemplars.take(2) + b.wifiExemplars.drop(3) + a.wifiExemplars.drop(2)).distinct().take(LearnedPlace.MAX_EXEMPLARS),
            connectedWifiHashes = b.connectedWifiHashes + a.connectedWifiHashes, excludedWifiHashes = b.excludedWifiHashes - a.wifiCentroid.keys - a.connectedWifiHashes,
            bluetoothHashes = b.bluetoothHashes + a.bluetoothHashes, carBluetoothHashes = b.carBluetoothHashes + a.carBluetoothHashes, coarseCellHashes = b.coarseCellHashes + a.coarseCellHashes,
            lightMeanLog = if (lights == 0) null else (ma * a.lightCount + mb * b.lightCount) / lights, lightCount = lights,
            lightM2Log = if (a.lightCount == 0 || b.lightCount == 0) a.lightM2Log + b.lightM2Log else a.lightM2Log + b.lightM2Log + (ma - mb) * (ma - mb) * a.lightCount * b.lightCount / lights,
            hourHistogram = List(24) { (a.hourHistogram.getOrNull(it) ?: 0) + (b.hourHistogram.getOrNull(it) ?: 0) }, weekdayCount = a.weekdayCount + b.weekdayCount, weekendCount = a.weekendCount + b.weekendCount,
            stillFraction = (a.stillFraction * na + b.stillFraction * nb) / (na + nb), createdAtMs = kotlin.math.min(a.createdAtMs, b.createdAtMs), lastSeenMs = max(a.lastSeenMs, b.lastSeenMs))
        return data.copy(places = data.places.filterNot { it.id == from }.map { if (it.id == into) one else it },
            examples = data.examples.map { if (it.placeId == from) it.copy(placeId = into, targetKind = one.identityKind, targetLabel = one.label) else it }, updatedAtMs = nowMs)
    }

    fun confirm(
        data: IdentityStorageData,
        placeId: String,
        frame: SignalFrame,
        nowMs: Long,
    ): IdentityStorageData {
        val target = data.places.firstOrNull { it.id == placeId } ?: return data
        // Confirmed from somewhere else: the place is right, but what is around the phone now is not what it looks like.
        if (!fits(target, frame)) return data.copy(places = data.places.map { if (it.id == placeId) it.copy(confirmed = true) else it }, updatedAtMs = nowMs)
        val updated = foldObservation(target, frame, nowMs, confirm = true, weight = 1)
        val example = buildExample(
            id = "ex_${nowMs}_${data.examples.size}",
            placeId = updated.id,
            targetKind = updated.identityKind,
            targetLabel = updated.label,
            wrongPlaceId = null,
            frame = frame,
            nowMs = nowMs,
        )
        return data.copy(
            places = data.places.map { if (it.id == placeId) updated else it },
            examples = (listOf(example) + data.examples).take(MAX_EXAMPLES),
            updatedAtMs = nowMs,
        )
    }

    /**
     * Applies an explicit user correction ("this is actually Gym" or "this is actually Kitchen").
     *
     * Updates both sides:
     *  1. Weakens/unlinks contradicting radio signatures on the wrongly predicted place (if different).
     *  2. Folds [frame] into the target place (creating it if needed) with stronger correction weight
     *     and records a [LabeledExample] so re-scoring immediately reflects the correction.
     */
    fun correct(
        data: IdentityStorageData,
        predictedPlaceId: String?,
        targetKind: IdentityKind,
        targetLabel: String,
        frame: SignalFrame,
        nowMs: Long,
    ): IdentityStorageData {
        val cleanLabel = IdentityId.sanitizeLabel(targetLabel).ifEmpty { targetKind.defaultLabel }
        val resolvedKind = resolveKindFromLabel(targetKind, cleanLabel)

        val existingTarget = findMatchingPlace(data.places, resolvedKind, cleanLabel)
        val targetId = existingTarget?.id ?: makePlaceId(resolvedKind, cleanLabel, nowMs, data.places.size)

        // 1. Negative update on the wrongly predicted place (if any and distinct from target).
        val adjustedPlaces = data.places.map { place ->
            if (predictedPlaceId != null && place.id == predictedPlaceId && place.id != targetId) {
                applyNegativeCorrection(place, frame)
            } else {
                place
            }
        }

        // 2. Positive update on target place (or create new confirmed place).
        val nextPlaces = if (existingTarget != null) {
            adjustedPlaces.map { place ->
                if (place.id == targetId) {
                    foldObservation(place, frame, nowMs, confirm = true, weight = 2)
                } else {
                    place
                }
            }
        } else {
            val fresh = createPlace(
                id = targetId,
                kind = resolvedKind,
                label = cleanLabel,
                confirmed = true,
                frame = frame,
                nowMs = nowMs,
                weight = 2,
            )
            trimPlaces(adjustedPlaces + fresh)
        }

        val wrongId = predictedPlaceId?.takeIf { it != targetId }
        val example = buildExample(
            id = "ex_${nowMs}_${data.examples.size}",
            placeId = targetId,
            targetKind = resolvedKind,
            targetLabel = cleanLabel,
            wrongPlaceId = wrongId,
            frame = frame,
            nowMs = nowMs,
        )

        return data.copy(
            places = nextPlaces,
            examples = (listOf(example) + data.examples).take(MAX_EXAMPLES),
            updatedAtMs = nowMs,
        )
    }

    /** Renames a learned place and updates its [IdentityKind] if renamed to/from a built-in label. */
    fun rename(
        data: IdentityStorageData,
        placeId: String,
        newName: String,
        nowMs: Long,
    ): IdentityStorageData {
        val clean = IdentityId.sanitizeLabel(newName)
        if (clean.isEmpty()) return data
        var nextKind: IdentityKind? = null
        val updatedPlaces = data.places.map { place ->
            if (place.id == placeId) {
                val resolved = resolveKindFromLabel(IdentityKind.Custom, clean)
                nextKind = resolved
                place.copy(identityKind = resolved, label = clean, confirmed = true)
            } else {
                place
            }
        }
        val resolvedKind = nextKind ?: return data
        val updatedExamples = data.examples.map { ex ->
            if (ex.placeId == placeId) ex.copy(targetKind = resolvedKind, targetLabel = clean) else ex
        }
        return data.copy(places = updatedPlaces, examples = updatedExamples, updatedAtMs = nowMs)
    }

    /** Completely forgets a learned place and removes labeled examples referencing it. */
    fun forget(
        data: IdentityStorageData,
        placeId: String,
        nowMs: Long,
    ): IdentityStorageData {
        return data.copy(
            places = data.places.filterNot { it.id == placeId },
            examples = data.examples.filterNot { it.placeId == placeId },
            updatedAtMs = nowMs,
        )
    }

    /**
     * Silently updates a confirmed place's running statistics when the scorer is already highly
     * confident about it, OR registers an unconfirmed candidate place when an unfamiliar steady
     * Wi-Fi cluster is observed.
     */
    fun observe(
        data: IdentityStorageData,
        decision: IdentityDecision,
        frame: SignalFrame,
        nowMs: Long,
    ): IdentityStorageData {
        // High-confidence confirmed match: gently refine its running stats.
        val matchedId = decision.identity.placeId
        if (matchedId != null && decision.confidence >= 0.78) {
            val match = data.places.firstOrNull { it.id == matchedId }
            if (match != null && nowMs - match.lastSeenMs >= 60_000L) {
                val updated = foldObservation(match, frame, nowMs, confirm = match.confirmed, weight = 1)
                return data.copy(
                    places = data.places.map { if (it.id == matchedId) updated else it },
                    updatedAtMs = nowMs,
                )
            }
            return data
        }

        // Unfamiliar steady Wi-Fi cluster: fold into a matching unconfirmed candidate or add one.
        if (!frame.radio.hasWifi || frame.motion.regime != MotionRegime.Still) return data
        val scan = frame.radio.wifiScanHashes
        val connected = frame.radio.connectedWifiHash
        val existingCandidate = data.places.firstOrNull { p ->
            !p.confirmed && (
                (connected != null && connected in p.connectedWifiHashes) ||
                    (scan.isNotEmpty() && bestWifiSimilarity(scan, p) >= 0.55)
                )
        }
        if (existingCandidate != null) {
            if (nowMs - existingCandidate.lastSeenMs < 60_000L) return data
            val updated = foldObservation(existingCandidate, frame, nowMs, confirm = false, weight = 1)
            return data.copy(
                places = data.places.map { if (it.id == existingCandidate.id) updated else it },
                updatedAtMs = nowMs,
            )
        }

        // Only open a new unconfirmed candidate if no confirmed place already matches this Wi-Fi.
        val overlapsConfirmed = data.places.any { p ->
            p.confirmed && (
                (connected != null && connected in p.connectedWifiHashes) ||
                    (scan.isNotEmpty() && bestWifiSimilarity(scan, p) >= 0.45)
                )
        }
        if (overlapsConfirmed) return data

        // Counting them gave the same number again once the oldest had made room for a new one.
        val candidateNumber = (data.places.mapNotNull { it.label.removePrefix(UNNAMED).toIntOrNull() }.maxOrNull() ?: 0) + 1
        val candidate = createPlace(
            id = "cand_${nowMs}_${data.places.size}",
            kind = IdentityKind.Custom,
            label = "$UNNAMED$candidateNumber",
            confirmed = false,
            frame = frame,
            nowMs = nowMs,
            weight = 1,
        )
        return data.copy(
            places = trimPlaces(data.places + candidate),
            updatedAtMs = nowMs,
        )
    }

    /** Reuses Spatial's [Fingerprints.similarity] across a place's centroid and exemplars. */
    fun bestWifiSimilarity(scan: Map<String, Int>, place: LearnedPlace): Double {
        if (scan.isEmpty()) return 0.0
        var best = if (place.wifiCentroid.isNotEmpty()) {
            Fingerprints.similarity(scan, place.wifiCentroidInt())
        } else {
            0.0
        }
        for (ex in place.wifiExemplars) {
            val s = Fingerprints.similarity(scan, ex)
            if (s > best) best = s
        }
        return best
    }

    private fun resolveKindFromLabel(requested: IdentityKind, cleanLabel: String): IdentityKind {
        return when (cleanLabel.lowercase(Locale.US)) {
            "home" -> IdentityKind.Home
            "work", "office" -> IdentityKind.Work
            "car", "vehicle" -> IdentityKind.Car
            "gym", "workout" -> IdentityKind.Gym
            else -> if (requested == IdentityKind.Home || requested == IdentityKind.Work || requested == IdentityKind.Car || requested == IdentityKind.Gym) {
                if (cleanLabel.equals(requested.defaultLabel, ignoreCase = true)) requested else IdentityKind.Custom
            } else {
                IdentityKind.Custom
            }
        }
    }

    private fun findMatchingPlace(
        places: List<LearnedPlace>,
        kind: IdentityKind,
        label: String,
    ): LearnedPlace? {
        if (kind != IdentityKind.Custom) {
            places.firstOrNull { it.identityKind == kind && it.label.equals(label, ignoreCase = true) }?.let { return it }
            places.firstOrNull { it.identityKind == kind }?.let { return it }
        }
        return places.firstOrNull { it.label.equals(label, ignoreCase = true) }
    }

    private fun makePlaceId(kind: IdentityKind, label: String, nowMs: Long, index: Int): String {
        val prefix = kind.builtInSlug ?: IdentityId.slugify(label).ifEmpty { "custom" }
        return "place_${prefix}_${nowMs.toString(36)}_$index"
    }

    private fun createPlace(
        id: String,
        kind: IdentityKind,
        label: String,
        confirmed: Boolean,
        frame: SignalFrame,
        nowMs: Long,
        weight: Int,
    ): LearnedPlace {
        val base = LearnedPlace(
            id = id,
            identityKind = kind,
            label = label,
            confirmed = confirmed,
            sampleCount = 0,
            createdAtMs = nowMs,
            lastSeenMs = nowMs,
        )
        return foldObservation(base, frame, nowMs, confirm = confirmed, weight = weight)
    }

    private fun foldObservation(
        place: LearnedPlace,
        frame: SignalFrame,
        nowMs: Long,
        confirm: Boolean,
        weight: Int,
    ): LearnedPlace {
        val w = weight.coerceIn(1, 4)
        val nOld = place.sampleCount.coerceAtLeast(0)
        val nNew = nOld + w

        // Incremental centroid update for Wi-Fi RSSIs (capped to strongest MAX_WIFI_KEYS).
        val nextCentroid = LinkedHashMap(place.wifiCentroid)
        val scan = frame.radio.wifiScanHashes
        for ((hash, rssi) in scan) {
            val prev = nextCentroid[hash]
            nextCentroid[hash] = if (prev == null) {
                rssi.toDouble()
            } else {
                (prev * nOld.coerceAtLeast(1) + rssi * w) / (nOld.coerceAtLeast(1) + w)
            }
        }
        val trimmedCentroid = if (nextCentroid.size > LearnedPlace.MAX_WIFI_KEYS) {
            nextCentroid.entries.sortedByDescending { it.value }.take(LearnedPlace.MAX_WIFI_KEYS)
                .associate { it.key to it.value }
        } else {
            nextCentroid
        }

        // Keep up to MAX_EXEMPLARS diverse hashed Wi-Fi scan snapshots.
        val nextExemplars = place.wifiExemplars.toMutableList()
        if (scan.isNotEmpty()) {
            val alreadyVerySimilar = nextExemplars.any { Fingerprints.similarity(scan, it) > 0.90 }
            if (!alreadyVerySimilar) {
                nextExemplars += scan.entries.sortedByDescending { it.value }.take(16).associate { it.key to it.value }
                while (nextExemplars.size > LearnedPlace.MAX_EXEMPLARS) nextExemplars.removeAt(0)
            }
        }

        // Connected Wi-Fi & Bluetooth hashes (un-exclude if user just confirmed/corrected it here).
        val nextConnected = place.connectedWifiHashes.toMutableSet()
        val nextExcluded = place.excludedWifiHashes.toMutableSet()
        frame.radio.connectedWifiHash?.let {
            nextConnected += it
            nextExcluded -= it
        }
        // Your watch is with you in the car as well, but it isn't the car.
        val nextBt = place.bluetoothHashes + if (place.identityKind == IdentityKind.Car) frame.radio.carCandidates else frame.radio.connectedBluetoothHashes
        val nextCarBt = place.carBluetoothHashes + frame.radio.bluetoothHints
            .filterValues { it == BtHint.CarAudio }.keys - frame.radio.personalBluetoothHashes +
            if (place.identityKind == IdentityKind.Car) frame.radio.carCandidates else emptySet()

        val nextCoarse = place.coarseCellHashes + listOfNotNull(frame.coarseGps?.cellHash)

        // Online Welford update for log10(lux + 1).
        var lCount = place.lightCount
        var lMean = place.lightMeanLog
        var lM2 = place.lightM2Log
        frame.light.lux?.let { lux ->
            val x = log10(lux.coerceAtLeast(0.0) + 1.0)
            repeat(w) {
                lCount++
                val meanPrev = lMean ?: x
                val delta = x - meanPrev
                val meanNext = meanPrev + delta / lCount
                val delta2 = x - meanNext
                lMean = meanNext
                lM2 += delta * delta2
            }
        }

        // Hour-of-day histogram & weekday/weekend counts.
        val hist = (if (place.hourHistogram.size == 24) place.hourHistogram else List(24) { 0 }).toMutableList()
        val hour = frame.time.hourOfDay.coerceIn(0, 23)
        hist[hour] = hist[hour] + w
        val nextWeekday = place.weekdayCount + if (frame.time.isWeekday) w else 0
        val nextWeekend = place.weekendCount + if (frame.time.isWeekend) w else 0

        val isStillSample = if (frame.motion.regime == MotionRegime.Still) 1.0 else 0.0
        val nextStillFrac = if (frame.motion.hasObservation) {
            (place.stillFraction * nOld + isStillSample * w) / nNew
        } else {
            place.stillFraction
        }

        return place.copy(
            confirmed = place.confirmed || confirm,
            sampleCount = nNew,
            wifiCentroid = trimmedCentroid,
            wifiExemplars = nextExemplars,
            connectedWifiHashes = nextConnected,
            excludedWifiHashes = nextExcluded,
            bluetoothHashes = nextBt,
            carBluetoothHashes = nextCarBt,
            coarseCellHashes = nextCoarse,
            lightMeanLog = lMean,
            lightM2Log = lM2,
            lightCount = lCount,
            hourHistogram = hist,
            weekdayCount = nextWeekday,
            weekendCount = nextWeekend,
            stillFraction = nextStillFrac.coerceIn(0.0, 1.0),
            lastSeenMs = nowMs,
        )
    }

    private fun applyNegativeCorrection(place: LearnedPlace, frame: SignalFrame): LearnedPlace {
        val nextConnected = place.connectedWifiHashes.toMutableSet()
        val nextExcluded = place.excludedWifiHashes.toMutableSet()
        frame.radio.connectedWifiHash?.let {
            nextConnected -= it
            nextExcluded += it
        }
        // Drop exemplars that look almost identical to the misclassified scan.
        val scan = frame.radio.wifiScanHashes
        val filteredExemplars = if (scan.isNotEmpty()) {
            place.wifiExemplars.filter { Fingerprints.similarity(scan, it) < 0.75 }
        } else {
            place.wifiExemplars
        }
        // Remove shared scan keys from centroid if they matched strongly during a misclassification.
        val nextCentroid = if (scan.isNotEmpty() && Fingerprints.similarity(scan, place.wifiCentroidInt()) >= 0.70) {
            place.wifiCentroid.filterKeys { it !in scan.keys }
        } else {
            place.wifiCentroid
        }
        val nextBt = place.bluetoothHashes - frame.radio.connectedBluetoothHashes
        val nextCarBt = place.carBluetoothHashes - frame.radio.connectedBluetoothHashes
        return place.copy(
            wifiCentroid = nextCentroid,
            wifiExemplars = filteredExemplars,
            connectedWifiHashes = nextConnected,
            excludedWifiHashes = nextExcluded,
            bluetoothHashes = nextBt,
            carBluetoothHashes = nextCarBt,
        )
    }

    private fun buildExample(
        id: String,
        placeId: String?,
        targetKind: IdentityKind,
        targetLabel: String,
        wrongPlaceId: String?,
        frame: SignalFrame,
        nowMs: Long,
    ): LabeledExample {
        val topWifi = frame.radio.wifiScanHashes.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key }
            .toSet()
        return LabeledExample(
            id = id,
            placeId = placeId,
            targetKind = targetKind,
            targetLabel = targetLabel,
            wrongPlaceId = wrongPlaceId,
            connectedWifiHash = frame.radio.connectedWifiHash,
            topWifiHashes = topWifi,
            bluetoothHashes = frame.radio.connectedBluetoothHashes,
            motionRegime = frame.motion.regime,
            lightBucket = lightBucket(frame.light.lux),
            hourOfDay = frame.time.hourOfDay,
            charging = frame.power.charging,
            createdAtMs = nowMs,
        )
    }

    private fun trimPlaces(places: List<LearnedPlace>): List<LearnedPlace> {
        if (places.size <= MAX_PLACES) return places
        val mutable = places.toMutableList()
        while (mutable.size > MAX_PLACES) {
            val drop = mutable.filter { !it.confirmed }.minByOrNull { it.lastSeenMs }
                ?: mutable.minByOrNull { it.lastSeenMs }
                ?: break
            mutable.remove(drop)
        }
        return mutable
    }
}

/**
 * Pure versioned JSON codec for [IdentityStorageData] with corrupt-file recovery and
 * privacy-safe export.
 */
object IdentityStoreCodec {
    const val SCHEMA_VERSION = 1

    data class DecodeResult(
        val data: IdentityStorageData,
        val recoveredFromCorrupt: Boolean = false,
        val sourceSchemaVersion: Int = SCHEMA_VERSION,
    )

    fun encode(data: IdentityStorageData, pretty: Boolean = false): String {
        val root = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("updatedAtMs", data.updatedAtMs)
            .put("privacyNote", "On-device only. Radio identifiers are salted SHA-256 hashes; no raw SSIDs, MACs, GPS trails or audio buffers are stored.")
            .put(
                "config",
                JSONObject()
                    .put("enabled", data.config.enabled)
                    .put("micBandsEnabled", data.config.micBandsEnabled)
                    .put("coarseGpsEnabled", data.config.coarseGpsEnabled)
                    .put("keepDetails", data.config.keepDetails),
            )
            .put("places", JSONArray().apply { data.places.forEach { put(encodePlace(it)) } })
            .put("examples", JSONArray().apply { data.examples.forEach { put(encodeExample(it)) } })
        return if (pretty) root.toString(2) else root.toString()
    }

    fun decode(text: String?): DecodeResult {
        if (text.isNullOrBlank()) return DecodeResult(IdentityStorageData(), recoveredFromCorrupt = false)
        return runCatching {
            val root = JSONObject(text)
            val version = root.optInt("schemaVersion", 0)
            if (version <= 0) {
                return DecodeResult(IdentityStorageData(), recoveredFromCorrupt = true, sourceSchemaVersion = version)
            }
            val cfgObj = root.optJSONObject("config")
            val config = if (cfgObj != null) {
                IdentityConfig(
                    enabled = cfgObj.optBoolean("enabled", false),
                    micBandsEnabled = cfgObj.optBoolean("micBandsEnabled", false),
                    coarseGpsEnabled = cfgObj.optBoolean("coarseGpsEnabled", false),
                    keepDetails = cfgObj.optBoolean("keepDetails", false),
                )
            } else {
                IdentityConfig.DEFAULT
            }

            val placesArr = root.optJSONArray("places")
            val places = ArrayList<LearnedPlace>()
            if (placesArr != null) {
                for (i in 0 until placesArr.length()) {
                    runCatching { decodePlace(placesArr.getJSONObject(i)) }.getOrNull()?.let { places += it }
                }
            }

            val exArr = root.optJSONArray("examples")
            val examples = ArrayList<LabeledExample>()
            if (exArr != null) {
                for (i in 0 until exArr.length()) {
                    runCatching { decodeExample(exArr.getJSONObject(i)) }.getOrNull()?.let { examples += it }
                }
            }

            DecodeResult(
                data = IdentityStorageData(
                    schemaVersion = SCHEMA_VERSION,
                    config = config,
                    places = places.take(PlaceLearner.MAX_PLACES),
                    examples = examples.take(PlaceLearner.MAX_EXAMPLES),
                    updatedAtMs = root.optLong("updatedAtMs", 0L),
                ),
                recoveredFromCorrupt = false,
                sourceSchemaVersion = version,
            )
        }.getOrElse {
            DecodeResult(IdentityStorageData(), recoveredFromCorrupt = true, sourceSchemaVersion = 0)
        }
    }

    private fun encodePlace(p: LearnedPlace): JSONObject = JSONObject()
        .put("id", p.id)
        .put("kind", p.identityKind.name)
        .put("label", p.label)
        .put("confirmed", p.confirmed)
        .put("sampleCount", p.sampleCount)
        .put("wifiCentroid", JSONObject().apply { p.wifiCentroid.forEach { (k, v) -> put(k, v) } })
        .put("wifiExemplars", JSONArray().apply {
            p.wifiExemplars.forEach { ex ->
                put(JSONObject().apply { ex.forEach { (k, v) -> put(k, v) } })
            }
        })
        .put("connectedWifiHashes", JSONArray(p.connectedWifiHashes.sorted()))
        .put("excludedWifiHashes", JSONArray(p.excludedWifiHashes.sorted()))
        .put("bluetoothHashes", JSONArray(p.bluetoothHashes.sorted()))
        .put("carBluetoothHashes", JSONArray(p.carBluetoothHashes.sorted()))
        .put("coarseCellHashes", JSONArray(p.coarseCellHashes.sorted()))
        .apply { p.lightMeanLog?.let { put("lightMeanLog", it) } }
        .put("lightM2Log", p.lightM2Log)
        .put("lightCount", p.lightCount)
        .put("hourHistogram", JSONArray(p.hourHistogram))
        .put("weekdayCount", p.weekdayCount)
        .put("weekendCount", p.weekendCount)
        .put("stillFraction", p.stillFraction)
        .put("createdAtMs", p.createdAtMs)
        .put("lastSeenMs", p.lastSeenMs)

    private fun decodePlace(o: JSONObject): LearnedPlace {
        val id = o.getString("id")
        val kind = runCatching { IdentityKind.valueOf(o.getString("kind")) }.getOrDefault(IdentityKind.Custom)
        val label = IdentityId.sanitizeLabel(o.optString("label", kind.defaultLabel)).ifEmpty { kind.defaultLabel }

        val centroid = LinkedHashMap<String, Double>()
        o.optJSONObject("wifiCentroid")?.let { wc ->
            wc.keys().forEach { k -> centroid[k] = wc.getDouble(k) }
        }

        val exemplars = ArrayList<Map<String, Int>>()
        o.optJSONArray("wifiExemplars")?.let { arr ->
            for (i in 0 until arr.length()) {
                val exObj = arr.getJSONObject(i)
                val map = LinkedHashMap<String, Int>()
                exObj.keys().forEach { k -> map[k] = exObj.getInt(k) }
                if (map.isNotEmpty()) exemplars += map
            }
        }

        val histArr = o.optJSONArray("hourHistogram")
        val hist = if (histArr != null && histArr.length() == 24) {
            List(24) { i -> histArr.optInt(i, 0).coerceAtLeast(0) }
        } else {
            List(24) { 0 }
        }

        return LearnedPlace(
            id = id,
            identityKind = kind,
            label = label,
            confirmed = o.optBoolean("confirmed", false),
            sampleCount = o.optInt("sampleCount", 1).coerceAtLeast(1),
            wifiCentroid = centroid,
            wifiExemplars = exemplars.take(LearnedPlace.MAX_EXEMPLARS),
            connectedWifiHashes = readStringSet(o.optJSONArray("connectedWifiHashes")),
            excludedWifiHashes = readStringSet(o.optJSONArray("excludedWifiHashes")),
            bluetoothHashes = readStringSet(o.optJSONArray("bluetoothHashes")),
            carBluetoothHashes = readStringSet(o.optJSONArray("carBluetoothHashes")),
            coarseCellHashes = readStringSet(o.optJSONArray("coarseCellHashes")),
            lightMeanLog = if (o.has("lightMeanLog") && !o.isNull("lightMeanLog")) o.getDouble("lightMeanLog") else null,
            lightM2Log = o.optDouble("lightM2Log", 0.0).coerceAtLeast(0.0),
            lightCount = o.optInt("lightCount", 0).coerceAtLeast(0),
            hourHistogram = hist,
            weekdayCount = o.optInt("weekdayCount", 0).coerceAtLeast(0),
            weekendCount = o.optInt("weekendCount", 0).coerceAtLeast(0),
            stillFraction = o.optDouble("stillFraction", 0.5).coerceIn(0.0, 1.0),
            createdAtMs = o.optLong("createdAtMs", 0L),
            lastSeenMs = o.optLong("lastSeenMs", 0L),
        )
    }

    private fun encodeExample(e: LabeledExample): JSONObject = JSONObject()
        .put("id", e.id)
        .apply { e.placeId?.let { put("placeId", it) } }
        .put("targetKind", e.targetKind.name)
        .put("targetLabel", e.targetLabel)
        .apply { e.wrongPlaceId?.let { put("wrongPlaceId", it) } }
        .apply { e.connectedWifiHash?.let { put("connectedWifiHash", it) } }
        .put("topWifiHashes", JSONArray(e.topWifiHashes.sorted()))
        .put("bluetoothHashes", JSONArray(e.bluetoothHashes.sorted()))
        .put("motionRegime", e.motionRegime.name)
        .apply { e.lightBucket?.let { put("lightBucket", it) } }
        .put("hourOfDay", e.hourOfDay)
        .apply { e.charging?.let { put("charging", it) } }
        .put("createdAtMs", e.createdAtMs)

    private fun decodeExample(o: JSONObject): LabeledExample {
        val kind = runCatching { IdentityKind.valueOf(o.getString("targetKind")) }.getOrDefault(IdentityKind.Custom)
        val regime = runCatching { MotionRegime.valueOf(o.optString("motionRegime", "Unknown")) }.getOrDefault(MotionRegime.Unknown)
        return LabeledExample(
            id = o.getString("id"),
            placeId = o.optString("placeId", "").takeIf { it.isNotEmpty() },
            targetKind = kind,
            targetLabel = IdentityId.sanitizeLabel(o.optString("targetLabel", kind.defaultLabel)),
            wrongPlaceId = o.optString("wrongPlaceId", "").takeIf { it.isNotEmpty() },
            connectedWifiHash = o.optString("connectedWifiHash", "").takeIf { it.isNotEmpty() },
            topWifiHashes = readStringSet(o.optJSONArray("topWifiHashes")),
            bluetoothHashes = readStringSet(o.optJSONArray("bluetoothHashes")),
            motionRegime = regime,
            lightBucket = if (o.has("lightBucket") && !o.isNull("lightBucket")) o.getInt("lightBucket") else null,
            hourOfDay = o.optInt("hourOfDay", 12).coerceIn(0, 23),
            charging = if (o.has("charging") && !o.isNull("charging")) o.getBoolean("charging") else null,
            createdAtMs = o.optLong("createdAtMs", 0L),
        )
    }

    private fun readStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val out = LinkedHashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "")
            if (s.isNotEmpty()) out += s
        }
        return out
    }
}

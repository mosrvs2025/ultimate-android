package app.ultimate.identities

import java.util.Locale

/**
 * Pure data models for the on-device Identities engine.
 *
 * Zero Android framework imports live here so the scorer, place learner, CSV parser,
 * duty-cycle scheduler and privacy invariants run directly on the JVM in unit tests.
 */

enum class IdentityKind(val defaultLabel: String, val builtInSlug: String?) {
    Home("Home", "home"),
    Work("Work", "work"),
    Car("Car", "car"),
    Gym("Gym", "gym"),
    Sleeping("Sleeping", "sleeping"),
    Walking("Walking", "walking"),
    Unknown("Unknown", "unknown"),
    Custom("Custom place", null);

    val isPlaceBacked: Boolean
        get() = this == Home || this == Work || this == Gym || this == Custom
}

/**
 * Stable identity descriptor published on the senses bus and rendered in the UI.
 * Built-in identities use canonical slugs ("home", "car", ...); custom places derive a slug
 * from the user's chosen name ("kitchen_at_night").
 */
data class IdentityId(
    val kind: IdentityKind,
    val label: String = kind.defaultLabel,
    val placeId: String? = null,
) {
    val slug: String
        get() = kind.builtInSlug ?: slugify(label).ifEmpty { "custom" }.let { raw ->
            if (raw.startsWith("left_") || raw in RESERVED_SLUGS) "place_$raw" else raw
        }

    /** Sensed-bus enter key, e.g. "identity:home", "identity:car", "identity:kitchen_at_night". */
    val enterKey: String get() = "identity:$slug"

    /** Sensed-bus leave key, or null for Unknown (which has no leave event). */
    val leaveKey: String? get() = if (kind == IdentityKind.Unknown) null else "identity:left_$slug"

    companion object {
        val HOME = IdentityId(IdentityKind.Home)
        val WORK = IdentityId(IdentityKind.Work)
        val CAR = IdentityId(IdentityKind.Car)
        val GYM = IdentityId(IdentityKind.Gym)
        val SLEEPING = IdentityId(IdentityKind.Sleeping)
        val WALKING = IdentityId(IdentityKind.Walking)
        val UNKNOWN = IdentityId(IdentityKind.Unknown)

        private val RESERVED_SLUGS = setOf("home", "work", "car", "gym", "sleeping", "walking", "unknown")

        fun custom(label: String, placeId: String? = null): IdentityId {
            val clean = sanitizeLabel(label).ifEmpty { "Custom place" }
            return IdentityId(IdentityKind.Custom, clean, placeId)
        }

        fun builtIn(kind: IdentityKind, placeId: String? = null): IdentityId =
            IdentityId(kind, kind.defaultLabel, placeId)

        fun sanitizeLabel(raw: String): String =
            raw.filter { it >= ' ' }.trim().take(36)

        fun slugify(raw: String): String =
            raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(32)
    }
}

enum class SignalKind(val label: String, val optionalPermission: Boolean) {
    Motion("Motion (IMU)", false),
    Light("Ambient light", false),
    Proximity("Proximity", false),
    Barometer("Barometer", false),
    Steps("Step counter", true),
    Charging("Charging & battery", false),
    Time("Time of day", false),
    Wifi("Wi-Fi fingerprint", true),
    Bluetooth("Bluetooth devices", true),
    Health("Health Connect", true),
    MicBands("Mic spectrum bands", true),
    CoarseGps("Coarse GPS", true),
}

enum class SignalAvailability(val badge: String) {
    Active("ON"),
    Quiet("QUIET"),
    PermissionDenied("DENIED"),
    DisabledByUser("OFF"),
    Unavailable("UNAVAIL"),
}

data class SignalStatus(
    val kind: SignalKind,
    val availability: SignalAvailability,
    val detail: String,
    val lastReadingAtMs: Long? = null,
)

enum class MotionRegime(val label: String) {
    Still("Still"),
    Walking("Walking"),
    VehicleVibration("Vehicle vibration"),
    Rocking("Gentle rocking"),
    ActiveExercise("Active exercise"),
    Unknown("Unknown"),
}

data class MotionFeatures(
    val regime: MotionRegime = MotionRegime.Unknown,
    val sampleCount: Int = 0,
    val accelStdMps2: Double = 0.0,
    val accelPeakMps2: Double = 0.0,
    val dominantFreqHz: Double = 0.0,
    val stepCadenceSpm: Double = 0.0,
    val gyroRmsRadS: Double = 0.0,
    val magStdUt: Double = 0.0,
    val magMeanUt: Double = 0.0,
    val faceDown: Boolean = false,
    val flat: Boolean = false,
    val stillDurationMs: Long = 0L,
) {
    val hasObservation: Boolean get() = sampleCount > 0 || stepCadenceSpm > 0.0 || regime != MotionRegime.Unknown
}

data class LightProximitySnapshot(
    val lux: Double? = null,
    val near: Boolean? = null,
    val faceDown: Boolean = false,
) {
    val darkRoom: Boolean get() = lux != null && lux < 15.0 && near != true
    val veryDark: Boolean get() = lux != null && lux < 5.0
    val brightIndoor: Boolean get() = lux != null && lux in 120.0..1_200.0
    val outdoorDaylight: Boolean get() = lux != null && lux > 1_500.0
    val inPocket: Boolean get() = near == true && (lux == null || lux < 10.0) && !faceDown
    val faceDownOnSurface: Boolean get() = faceDown && near == true
    val hasObservation: Boolean get() = lux != null || near != null
}

data class BarometerSnapshot(
    val pressureHpa: Double? = null,
    val deltaHpaPerMin: Double? = null,
) {
    val hasObservation: Boolean get() = pressureHpa != null
}

enum class PlugKind(val label: String) {
    Unplugged("On battery"),
    Ac("AC charger"),
    Usb("USB"),
    Wireless("Wireless"),
    Unknown("Unknown"),
}

data class PowerSnapshot(
    val charging: Boolean? = null,
    val plugType: PlugKind = PlugKind.Unknown,
    val batteryPct: Int? = null,
) {
    val hasObservation: Boolean get() = charging != null
}

data class TimeSnapshot(
    /** 0..23 local hour of day. */
    val hourOfDay: Int = 12,
    /** 1 = Monday .. 7 = Sunday (ISO-8601). */
    val dayOfWeek: Int = 3,
) {
    val isWeekend: Boolean get() = dayOfWeek == 6 || dayOfWeek == 7
    val isWeekday: Boolean get() = dayOfWeek in 1..5
    val isNightHours: Boolean get() = hourOfDay >= 22 || hourOfDay <= 6
    val isWorkHours: Boolean get() = isWeekday && hourOfDay in 8..18
    val isEveningHomeHours: Boolean get() = hourOfDay >= 19 || hourOfDay <= 7 || isWeekend
}

/** Categorical Bluetooth class hint; never carries raw device names or MAC addresses. */
enum class BtHint {
    CarAudio,
    Wearable,
    Audio,
    Other,
}

/**
 * Privacy-safe radio observation.
 * Every identifier here MUST already be salted-hashed via [RadioHasher] — raw SSIDs and MACs
 * never enter the scorer or storage.
 */
data class RadioSnapshot(
    val connectedWifiHash: String? = null,
    val connectedWifiRssiDbm: Int? = null,
    /** Salted BSSID hash -> RSSI dBm, directly compatible with Spatial's Fingerprints.similarity. */
    val wifiScanHashes: Map<String, Int> = emptyMap(),
    val connectedBluetoothHashes: Set<String> = emptySet(),
    val bluetoothHints: Map<String, BtHint> = emptyMap(),
    val watchNearby: Boolean = false,
    /** Things that come along when you walk (a watch, earbuds, glasses): whatever they call themselves, they aren't the car. */
    val personalBluetoothHashes: Set<String> = emptySet(),
) {
    /** What is connected and could be a car. */
    val carCandidates: Set<String>
        get() = connectedBluetoothHashes.filterTo(HashSet()) { it !in personalBluetoothHashes && bluetoothHints[it] != BtHint.Wearable }
    val carBluetoothConnected: Boolean
        get() = bluetoothHints.any { (k, v) -> v == BtHint.CarAudio && k !in personalBluetoothHashes }

    val hasWifi: Boolean get() = connectedWifiHash != null || wifiScanHashes.isNotEmpty()
    val hasBluetooth: Boolean get() = connectedBluetoothHashes.isNotEmpty() || watchNearby
    val hasObservation: Boolean get() = hasWifi || hasBluetooth
}

/** Health Connect snapshot — read strictly when permissions were already granted elsewhere. */
data class HealthSnapshot(
    val inSleepSession: Boolean? = null,
    val recentHeartRateBpm: Int? = null,
    val restingHeartRateBpm: Int? = null,
    val activeWorkout: Boolean? = null,
) {
    val hasObservation: Boolean
        get() = inSleepSession != null || recentHeartRateBpm != null || activeWorkout != null
}

/**
 * Coarse acoustic spectrum summary ONLY (5 scalars, zero raw PCM buffers ever retained).
 * Only produced when the user explicitly opts into Mic spectrum bands (default OFF).
 */
data class AudioBands(
    val rmsDb: Double,
    val lowBand: Double,
    val speechBand: Double,
    val midHighBand: Double,
    val highBand: Double,
) {
    val looksLikeCabinRumble: Boolean get() = rmsDb > -48.0 && lowBand >= 0.45
    val looksLikeQuietRoom: Boolean get() = rmsDb < -52.0
    val looksLikeGymOrCrowd: Boolean get() = rmsDb > -32.0 && (lowBand + speechBand) >= 0.55
}

/**
 * Optional coarse location observation (default OFF for Identities, never required for Home/Work).
 * Coordinates are quantized to ~550 m grid cells and salted-hashed before reaching this model.
 */
data class CoarseLocationSnapshot(
    val speedMps: Double? = null,
    val cellHash: String? = null,
    val accuracyM: Double? = null,
) {
    val hasObservation: Boolean get() = speedMps != null || cellHash != null
}

/** Complete timestamped snapshot of all available signals fed into [IdentityScorer]. */
data class SignalFrame(
    val timestampMs: Long,
    val screenOn: Boolean = true,
    val motion: MotionFeatures = MotionFeatures(),
    val light: LightProximitySnapshot = LightProximitySnapshot(),
    val barometer: BarometerSnapshot = BarometerSnapshot(),
    val power: PowerSnapshot = PowerSnapshot(),
    val time: TimeSnapshot = TimeSnapshot(),
    val radio: RadioSnapshot = RadioSnapshot(),
    val health: HealthSnapshot = HealthSnapshot(),
    val audioBands: AudioBands? = null,
    val coarseGps: CoarseLocationSnapshot? = null,
    /** Your watch says you are walking or running right now. */
    val onFoot: Boolean = false,
    val statuses: Map<SignalKind, SignalStatus> = emptyMap(),
) {
    /**
     * True when at least one real physical or radio witness was observed.
     * Time-of-day and battery state alone are intentionally excluded so denied/silent sensors
     * never produce a fake confident identity.
     */
    val hasPhysicalOrRadioWitness: Boolean
        get() = motion.hasObservation ||
            light.hasObservation ||
            barometer.hasObservation ||
            radio.hasObservation ||
            health.hasObservation ||
            audioBands != null ||
            coarseGps?.hasObservation == true
}

/** One transparent reason supporting or arguing against a candidate identity. */
data class EvidenceItem(
    val signal: SignalKind,
    val summary: String,
    /** Magnitude in 0..1 indicating strength of this witness or contradiction. */
    val weight: Double,
    val supports: Boolean = true,
)

/** Score breakdown for a single candidate identity. */
data class CandidateScore(
    val identity: IdentityId,
    val confidence: Double,
    val evidence: List<EvidenceItem>,
    val matchedPlaceId: String? = null,
    val hasActiveWitness: Boolean = false,
)

/** Complete output of one scorer evaluation. */
data class IdentityDecision(
    val identity: IdentityId,
    val confidence: Double,
    val explanation: String,
    val evidence: List<EvidenceItem>,
    val candidates: List<CandidateScore>,
    val ambiguous: Boolean = false,
    val thinEvidence: Boolean = false,
    val evaluatedAtMs: Long = 0L,
)

/** Emitted ONLY when the hysteresis-stabilized identity changes. */
data class IdentityTransition(
    val previous: IdentityId,
    val current: IdentityId,
    val decision: IdentityDecision,
    val atMs: Long,
)

/** User-controlled opt-in configuration. Identities, mic bands and coarse GPS all default OFF. */
data class IdentityConfig(
    val enabled: Boolean = false,
    val micBandsEnabled: Boolean = false,
    val coarseGpsEnabled: Boolean = false,
    /** Keep the names of what is heard at each place, and where it is, on this phone, so the place can be opened and looked at. */
    val keepDetails: Boolean = false,
) {
    companion object {
        val DEFAULT = IdentityConfig(
            enabled = false,
            micBandsEnabled = false,
            coarseGpsEnabled = false,
        )
    }
}

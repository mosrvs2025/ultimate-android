package app.ultimate.mesh.home

/** How sharp and how busy the picture is. Every step down saves battery and heat, which matters for a phone left running for days. */
enum class CameraQuality(val label: String, val width: Int, val height: Int, val fps: Int) {
    LOW("Low (saves battery)", 320, 240, 10),
    STANDARD("Standard", 640, 480, 20),
    HIGH("High", 1280, 720, 24);
    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: STANDARD }
}

/** What the camera is actually asked to capture at the moment (the thermal governor may lower it below the chosen [CameraQuality]). */
data class CaptureProfile(val width: Int, val height: Int, val fps: Int) {
    companion object { fun of(q: CameraQuality) = CaptureProfile(q.width, q.height, q.fps) }
}

/**
 * The owner's camera settings. They survive a restart of the app or the phone; **being armed does not**: nothing here records that the
 * camera should come back on, and [CameraConfig] has no "auto start" field by design. Audio is off unless the owner turns it on, and
 * the network policy is [NetworkPolicy.LOCAL_ONLY] unless changed.
 */
data class CameraConfig(
    val name: String = "",
    val quality: CameraQuality = CameraQuality.STANDARD,
    val audio: Boolean = false,
    val policy: NetworkPolicy = NetworkPolicy.DEFAULT,
) {
    fun displayName(fallback: String) = name.trim().ifEmpty { fallback }

    fun encode(): Map<String, String> = mapOf("name" to name.take(MAX_NAME), "quality" to quality.name, "audio" to if (audio) "1" else "0", "policy" to policy.name)

    companion object {
        const val MAX_NAME = 40
        fun decode(m: Map<String, String?>) = CameraConfig(
            name = (m["name"] ?: "").filterNot { it.isISOControl() }.take(MAX_NAME),
            quality = CameraQuality.of(m["quality"]),
            audio = m["audio"] == "1",
            policy = NetworkPolicy.of(m["policy"]),
        )
    }
}

/**
 * The only thing remembered about whether the camera was running: that it was, as far as this phone knows, armed when the app last
 * ran, so the screen can say "Camera was stopped" after a crash or a restart. It is **only ever read to show that notice**; no code
 * path arms the camera from it (a test enforces this).
 */
data class ArmMarker(val armed: Boolean = false, val sinceMs: Long = 0)

interface CameraConfigStore {
    fun load(): CameraConfig
    fun save(config: CameraConfig)
    fun loadMarker(): ArmMarker
    fun saveMarker(marker: ArmMarker)
}

class MemoryCameraConfigStore(private var config: CameraConfig = CameraConfig(), private var marker: ArmMarker = ArmMarker()) : CameraConfigStore {
    override fun load() = config
    override fun save(config: CameraConfig) { this.config = config }
    override fun loadMarker() = marker
    override fun saveMarker(marker: ArmMarker) { this.marker = marker }
}

/** What to tell the owner when the camera screen opens and the camera is not running. */
sealed interface RestoreNotice {
    /** Never armed, or stopped on purpose: nothing to say. */
    data object None : RestoreNotice
    /** The camera was armed and then the app's process or the phone went away. It stays off until the owner taps to re-arm. */
    data class Interrupted(val sinceMs: Long) : RestoreNotice
}

object CameraRestore {
    fun notice(marker: ArmMarker, armedNow: Boolean): RestoreNotice = if (marker.armed && !armedNow) RestoreNotice.Interrupted(marker.sinceMs) else RestoreNotice.None
}

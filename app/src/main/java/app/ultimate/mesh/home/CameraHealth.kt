package app.ultimate.mesh.home

/** How good the camera's link to its viewers looks. A heuristic from how often it had to reconnect, not a measurement of Wi-Fi. */
enum class LinkQuality(val label: String) { NONE("No connection"), POOR("Poor"), FAIR("Fair"), GOOD("Good");
    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: NONE } }

/** How hot the phone says it is (Android's PowerManager thermal status, which maps 0..6 onto these). */
enum class ThermalLevel(val label: String) { NORMAL("Normal"), WARM("Warm"), HOT("Hot"), CRITICAL("Critical");
    companion object {
        fun ofStatus(status: Int) = when { status >= 4 -> CRITICAL; status == 3 -> HOT; status in 1..2 -> WARM; else -> NORMAL }
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

/**
 * Everything the camera knows about itself, shown on its own screen and sent to viewers. Unknown values are null, never 0
 * (a phone that does not report a temperature must not look cool).
 */
data class CameraHealth(
    val batteryPct: Int? = null,
    val charging: Boolean? = null,
    val tempC: Double? = null,
    val thermal: ThermalLevel = ThermalLevel.NORMAL,
    val link: LinkQuality = LinkQuality.NONE,
    val uptimeMs: Long = 0,
    val lastError: String? = null,
    /** What the camera is capturing right now, after any thermal throttling. */
    val profile: CaptureProfile? = null,
    val throttled: Boolean = false,
) {
    /** Short key=value pairs for the mesh heartbeat; every value is bounded so a hostile or buggy sender cannot bloat a frame. */
    fun toPayload(): Map<String, String> = buildMap {
        batteryPct?.let { put("h.bat", it.coerceIn(0, 100).toString()) }
        charging?.let { put("h.chg", if (it) "1" else "0") }
        tempC?.let { put("h.tmp", "%.1f".format(java.util.Locale.ROOT, it)) }
        put("h.th", thermal.name); put("h.lq", link.name); put("h.up", (uptimeMs / 1000).coerceAtLeast(0).toString())
        lastError?.let { put("h.err", it.filterNot(Char::isISOControl).take(MAX_ERROR)) }
        profile?.let { put("h.prof", "${it.width}x${it.height}@${it.fps}") }
        if (throttled) put("h.thr", "1")
    }

    companion object {
        const val MAX_ERROR = 80
        fun fromPayload(p: Map<String, String>): CameraHealth? {
            if (p["h.th"] == null) return null
            return CameraHealth(
                batteryPct = p["h.bat"]?.toIntOrNull()?.takeIf { it in 0..100 },
                charging = p["h.chg"]?.let { it == "1" },
                tempC = p["h.tmp"]?.toDoubleOrNull()?.takeIf { it in -40.0..120.0 },
                thermal = ThermalLevel.of(p["h.th"]), link = LinkQuality.of(p["h.lq"]),
                uptimeMs = (p["h.up"]?.toLongOrNull() ?: 0).coerceIn(0, 10L * 365 * 86_400) * 1000,
                lastError = p["h.err"]?.take(MAX_ERROR),
                profile = p["h.prof"]?.let { Regex("^(\\d{1,5})x(\\d{1,5})@(\\d{1,3})$").find(it) }?.destructured?.let { (w, h, f) -> CaptureProfile(w.toInt(), h.toInt(), f.toInt()) },
                throttled = p["h.thr"] == "1",
            )
        }

        /** "3 h 12 min", "42 min", "just now". */
        fun uptimeText(ms: Long): String {
            val m = ms / 60_000
            return when { m < 1 -> "just now"; m < 60 -> "$m min"; else -> "${m / 60} h ${m % 60} min" }
        }
    }
}

/**
 * Lowers what the camera captures when the phone gets hot, and raises it again only after it has cooled and stayed cool, so a phone
 * on the edge does not flap. Level 0 is the owner's chosen quality; level 1 steps the picture down and caps it at 10 fps; level 2 is
 * the minimum (320x240 at 5 fps). Inputs: Android's thermal status (0 none .. 6 shutdown) and the battery temperature, when known.
 */
class ThermalGovernor(private val holdMs: Long = 60_000) {
    var level = 0; private set
    private var changedAt = Long.MIN_VALUE / 2

    /** Returns the level after taking this reading in. [now] is any monotonic millisecond clock. */
    fun update(thermalStatus: Int, batteryTempC: Double?, now: Long): Int {
        val target = when {
            thermalStatus >= 4 || (batteryTempC != null && batteryTempC >= HOT_CRITICAL_C) -> 2
            thermalStatus >= 3 || (batteryTempC != null && batteryTempC >= HOT_C) -> 1
            else -> 0
        }
        if (target > level) { level = target; changedAt = now }
        else if (target < level && now - changedAt >= holdMs) {
            // Cool again only when clearly below the line that caused the step, not merely under it.
            val cooled = thermalStatus <= 2 && (batteryTempC == null || batteryTempC < HOT_C - COOL_MARGIN_C)
            if (cooled) { level -= 1; changedAt = now }
        }
        return level
    }

    fun profile(base: CameraQuality) = degrade(base, level)

    companion object {
        const val HOT_C = 42.0
        const val HOT_CRITICAL_C = 46.0
        const val COOL_MARGIN_C = 3.0

        fun degrade(base: CameraQuality, level: Int): CaptureProfile = when {
            level <= 0 -> CaptureProfile.of(base)
            level == 1 -> when (base) {
                CameraQuality.HIGH -> CaptureProfile(640, 480, 10)
                CameraQuality.STANDARD -> CaptureProfile(320, 240, 8)
                CameraQuality.LOW -> CaptureProfile(320, 240, 5)
            }
            else -> CaptureProfile(320, 240, 5)
        }
    }
}

/** Counts reconnects over the last [windowMs] to give a [LinkQuality]. */
class LinkQualityTracker(private val windowMs: Long = 10 * 60_000) {
    private val drops = ArrayDeque<Long>()
    @Synchronized fun noteDrop(now: Long) { drops.addLast(now); prune(now) }
    @Synchronized fun reset() { drops.clear() }
    private fun prune(now: Long) { while (drops.isNotEmpty() && now - drops.first() > windowMs) drops.removeFirst() }

    @Synchronized fun quality(state: CameraState, now: Long): LinkQuality {
        prune(now)
        return when {
            state is CameraState.Live -> when { drops.size >= 3 -> LinkQuality.POOR; drops.isNotEmpty() -> LinkQuality.FAIR; else -> LinkQuality.GOOD }
            state is CameraState.Reconnecting -> LinkQuality.POOR
            else -> LinkQuality.NONE
        }
    }
}

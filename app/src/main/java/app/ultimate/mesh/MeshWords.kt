package app.ultimate.mesh

/**
 * Short, plain messages for things that went wrong on another device, instead of whatever the system said ("CAMERA_IN_USE (4):
 * setTorchMode:3714: …"). Each says what didn't happen and, where there is one, the one thing to do about it.
 */
object MeshWords {
    const val MAX = 110

    /** "Couldn't ring Galaxy Z Flip6: it needs the newest Ultimate+. Update it there." [action] reads after "Couldn't" ("ring Galaxy Z Flip6"). */
    fun error(action: String, raw: String?, device: String): String {
        val m = raw.orEmpty()
        val why = when {
            "unknown command" in m -> "it needs the newest Ultimate+. Update it on $device."
            "not lending" in m -> "$device hasn't allowed it. On $device: Octopus Mesh → Lend this phone."
            "CAMERA_IN_USE" in m || "existing camera user" in m || "flashlight is busy" in m -> "its camera is busy. Try again in a moment."
            "already recording" in m -> "$device is already recording."
            "already measuring" in m -> "$device is busy measuring. Try again when it's done."
            "no flashlight" in m -> "$device has no flashlight."
            "back camera" in m -> "flip $device to its back camera first."
            "timed out" in m.lowercase() || "timeout" in m.lowercase() -> "$device didn't answer. Is it on and on the same Wi-Fi?"
            "Octopus Mesh is off" in m -> "Octopus Mesh is off on this phone."
            "not signed in" in m || "approval" in m -> "this phone isn't approved on $device yet. Approve it there."
            m.isBlank() -> "no reason given. Try again."
            looksTechnical(m) -> "something went wrong on $device. Try again."
            else -> m.trim().removeSuffix(".").let { it.replaceFirstChar { c -> c.lowercase() } + "." }
        }
        return "Couldn't $action: $why".let { if (it.length <= MAX) it else it.take(MAX - 1).trimEnd() + "…" }
    }

    /** Stack-trace-like text: error codes, method names with line numbers, exception class names. Never shown as is. */
    fun looksTechnical(m: String): Boolean =
        Regex("[A-Z_]{6,}|\\w+:\\d{2,}|Exception|\\(\\d+\\)|\\bat [a-z]+\\.").containsMatchIn(m) || m.length > 90
}

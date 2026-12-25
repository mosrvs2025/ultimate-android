package app.ultimate.mesh.home

/** Why the camera cannot be armed right now. The screen shows each in plain words; arming happens only when the list is empty. */
enum class ArmProblem(val message: String) {
    CAMERA_PERMISSION("Camera permission was denied. Allow it in Settings to arm this camera."),
    MIC_PERMISSION("Microphone permission was denied. Allow it in Settings, or turn sound off, to arm this camera."),
    NOTIFICATIONS_BLOCKED("Notifications are blocked. The camera never runs without its notification (it shows who is watching and has Stop), so allow notifications to arm it."),
    NO_PAIRING_CODE("No pairing code yet. Start Octopus Mesh once with your code, so viewers can find this camera."),
}

/** What must be true before the camera is armed. Pure, so denial paths are tested without a phone. */
object ArmPrecheck {
    fun check(cameraGranted: Boolean, audioWanted: Boolean, micGranted: Boolean, notificationsEnabled: Boolean, meshRunningOrCodeSaved: Boolean): List<ArmProblem> = buildList {
        if (!cameraGranted) add(ArmProblem.CAMERA_PERMISSION)
        if (audioWanted && !micGranted) add(ArmProblem.MIC_PERMISSION)
        if (!notificationsEnabled) add(ArmProblem.NOTIFICATIONS_BLOCKED)
        if (!meshRunningOrCodeSaved) add(ArmProblem.NO_PAIRING_CODE)
    }
}

/** What the camera service does with each status it sees, given the [CameraController.arm] session it started. Pure, so the "Arm again after an error" path is tested. */
object CameraServiceLogic {
    enum class Reaction { IGNORE, SHOW, ALERT_AND_FINISH, FINISH }

    fun react(st: CameraStatus, session: Int): Reaction = when {
        st.session < session -> Reaction.IGNORE          // left over from before this Arm (an Error or Stopped from the last run): the camera has not got to our request yet
        st.state is CameraState.Error -> Reaction.ALERT_AND_FINISH
        st.state is CameraState.Stopped -> Reaction.FINISH
        else -> Reaction.SHOW
    }
}

/** Who looked through the camera recently, by key, so the notification and the screen can name them. Entries lapse after [ttlMs] of silence. */
class ViewerActivity(private val ttlMs: Long = 8_000, private val clock: () -> Long = System::currentTimeMillis) {
    private class Seen(val name: String, var at: Long)
    private val seen = LinkedHashMap<String, Seen>()
    @Synchronized fun note(key: String, name: String) { seen.remove(key); seen[key] = Seen(name.ifBlank { "A device" }, clock()) }
    @Synchronized fun drop(key: String) { seen.remove(key) }
    @Synchronized fun clear() { seen.clear() }
    /** Names of devices seen within the time limit, oldest first, without repeats. */
    @Synchronized fun names(): List<String> { val now = clock(); seen.entries.removeAll { now - it.value.at > ttlMs }; return seen.values.map { it.name }.distinct() }
    @Synchronized fun recent(key: String): Boolean = seen[key]?.let { clock() - it.at <= ttlMs } == true
}

/** The words of the ongoing notification, which is the camera's visible promise: it is shown whenever the camera is on, and names whoever is watching. */
object CameraNotificationText {
    fun title(s: CameraStatus): String = when (val st = s.state) {
        is CameraState.Live -> when (val v = st.viewers) {
            emptyList<String>() -> "Camera is on · nobody is watching"
            else -> names(v) + (if (v.size == 1) " is" else " are") + " watching this camera"
        }
        CameraState.Starting -> "Camera is starting"
        is CameraState.Reconnecting -> "Camera is on · reconnecting (try ${st.attempt})"
        is CameraState.Offline -> "Camera is on · no Wi-Fi, waiting for it"
        is CameraState.Error -> "Camera stopped: ${st.message}"
        CameraState.Stopped -> "Camera is off"
    }

    fun body(s: CameraStatus, pendingApprovals: Int = 0, fallbackName: String = "This phone"): String = buildString {
        append(s.config.displayName(fallbackName)).append(" · ").append(s.config.quality.label.substringBefore(" (")).append(" · sound ").append(if (s.config.audio) "on" else "off")
        append(" · ").append(if (s.config.policy == NetworkPolicy.LOCAL_ONLY) "local network only" else "also over your Tailscale")
        if (pendingApprovals > 0) append(" · $pendingApprovals device(s) waiting for your approval")
        append(". Tap Stop to turn it off.")
    }

    private fun names(v: List<String>) = when (v.size) { 1 -> v[0]; 2 -> "${v[0]} and ${v[1]}"; else -> v.take(2).joinToString(", ") + " and ${v.size - 2} more" }
}

package app.ultimate.moments

/** What kind of moment it is. [finishes] ones are over once you act on them; a drive lasts until you stop driving. */
enum class MomentKind(val label: String, val finishes: Boolean) {
    Driving("Driving", false), Recording("New recording", true), SmallVideo("Smaller video", true), BigVideo("Big video", true)
}

/** Everything a moment's buttons can do. */
enum class MomentDo { OpenDrive, StartDashCam, OpenMaps, OpenMusic, OtherCamera, NameIt, Transcript, ShareRecording, Shrink, FitDiscord, ShareDiscord, ShareVideo }

/** One button. [arg] is what it acts on: a package, a device, a file or a recording. */
data class MomentAction(val what: MomentDo, val label: String, val arg: String = "")

/**
 * What the home screen offers right now: [title] says what is going on and [because] how the phone knows. [key] is this one occasion
 * (this drive, this file), so putting it away never hides the next one.
 */
data class Moment(val kind: MomentKind, val key: String, val title: String, val because: String, val actions: List<MomentAction>, val urgent: Boolean = false)

data class AppRef(val pkg: String, val label: String)

/** A drive as the home screen knows it. [since] is when it was noticed. */
data class DriveFacts(
    val since: Long, val driving: Boolean, val carName: String? = null,
    val dashOn: Boolean = false, val interruptedSince: Long? = null, val offerCam: Boolean = true,
    val maps: AppRef? = null, val music: AppRef? = null, val alsoMusic: AppRef? = null,
    /** Another of your phones on the mesh, for a rear view: its id and name, and whether its camera is already on. */
    val otherPhone: Triple<String, String, Boolean>? = null,
)

data class VideoFacts(val uri: String, val bytes: Long, val at: Long, val screenRecording: Boolean = false)
data class SmallVideoFacts(val id: String, val uri: String, val before: Long, val after: Long, val at: Long)
data class RecordingFacts(val id: String, val uri: String, val name: String, val ms: Long, val endedAt: Long, val named: Boolean)

data class MomentFacts(
    val now: Long, val drive: DriveFacts? = null, val recording: RecordingFacts? = null,
    val bigVideo: VideoFacts? = null, val smallVideo: SmallVideoFacts? = null, val discord: Boolean = false,
)

/**
 * What you did with earlier moments. One put away stays away. Putting away [STREAK] of a kind in a row, without using one in between,
 * rests that kind for [REST_MS]. Using one starts the count again. Resting never hides an interrupted dash cam.
 */
data class MomentMemory(val done: List<String> = emptyList(), val streak: Map<MomentKind, Int> = emptyMap(), val restUntil: Map<MomentKind, Long> = emptyMap()) {
    fun resting(kind: MomentKind, now: Long) = (restUntil[kind] ?: 0L) > now
    fun hides(m: Moment, now: Long) = m.key in done || (!m.urgent && resting(m.kind, now))

    fun dismissed(m: Moment, now: Long): MomentMemory {
        val n = (streak[m.kind] ?: 0) + 1
        val rests = !m.urgent && n >= STREAK
        return copy(done = remember(m.key), streak = streak + (m.kind to if (rests) 0 else n), restUntil = if (rests) restUntil + (m.kind to now + REST_MS) else restUntil)
    }

    /** [finish] puts this one away as well: the thing it offered has been done. */
    fun used(m: Moment, finish: Boolean) = copy(done = if (finish) remember(m.key) else done, streak = streak - m.kind)

    fun awake() = copy(streak = emptyMap(), restUntil = emptyMap())

    private fun remember(key: String) = (done.filterNot { it == key } + key).takeLast(KEEP)

    companion object { const val STREAK = 3; const val REST_MS = 14L * 86_400_000L; const val KEEP = 60 }
}

/** Picks the one moment worth showing, or none. Plain rules, no guessing, and every moment says why it is there. */
object Moments {
    /** How long after a file was made it still counts as "just". */
    const val JUST_MS = 45L * 60_000L
    /** Videos smaller than this are easy enough to send as they are. */
    const val BIG_BYTES = 50_000_000L
    const val MIN_RECORDING_MS = 10_000L

    fun pick(f: MomentFacts, memory: MomentMemory = MomentMemory()): Moment? {
        fun ok(m: Moment?) = m?.takeUnless { memory.hides(it, f.now) }
        // A drive comes before anything else: it's the one with the least time to look.
        f.drive?.let { d -> ok(drive(d))?.let { return it } }
        // Then whichever thing you made last.
        return listOfNotNull(
            f.recording?.takeIf { just(it.endedAt, f.now) && it.ms >= MIN_RECORDING_MS }?.let { it.endedAt to recording(it) },
            f.smallVideo?.takeIf { just(it.at, f.now) }?.let { it.at to small(it, f.discord) },
            // Once something was squeezed after this video was made, the video has been dealt with.
            f.bigVideo?.takeIf { just(it.at, f.now) && it.bytes >= BIG_BYTES && (f.smallVideo?.at ?: 0L) < it.at }?.let { it.at to big(it, f.discord) },
        ).sortedByDescending { it.first }.firstNotNullOfOrNull { ok(it.second) }
    }

    private fun just(at: Long, now: Long) = now - at in 0..JUST_MS

    private fun drive(d: DriveFacts): Moment? {
        val stopped = d.interruptedSince?.takeIf { !d.dashOn && d.offerCam }
        if (stopped == null && !d.driving && !d.dashOn) return null
        val actions = buildList {
            if (stopped != null) { add(MomentAction(MomentDo.StartDashCam, "Resume")); add(MomentAction(MomentDo.OpenDrive, "Drive mode")) }
            else {
                add(MomentAction(MomentDo.OpenDrive, if (d.dashOn) "Back to Drive" else "Drive mode"))
                if (!d.dashOn && d.offerCam) add(MomentAction(MomentDo.StartDashCam, "+ Dash cam"))
            }
            d.maps?.let { add(MomentAction(MomentDo.OpenMaps, it.label, it.pkg)) }
            d.music?.let { add(MomentAction(MomentDo.OpenMusic, it.label, it.pkg)) }
            // Only where it fills the row, so the card never gets taller for it.
            d.alsoMusic?.takeIf { size % 2 == 1 }?.let { add(MomentAction(MomentDo.OpenMusic, it.label, it.pkg)) }
            d.otherPhone?.let { (id, name, _) -> add(MomentAction(MomentDo.OtherCamera, "$name camera", id)) }
        }
        return when {
            stopped != null -> Moment(MomentKind.Driving, "stopped:$stopped", "Dash cam stopped", "It ended without Stop. Check saved clips for gaps.", actions, urgent = true)
            d.dashOn -> Moment(MomentKind.Driving, "drive:${d.since}", "Dash cam is on", d.carName?.let { "Connected to $it" } ?: "It keeps going while you're here", actions)
            else -> Moment(MomentKind.Driving, "drive:${d.since}", "You're driving", d.carName?.let { "Connected to $it" } ?: "You're moving at driving speed", actions)
        }
    }

    private fun recording(r: RecordingFacts) = Moment(MomentKind.Recording, "recording:${r.id}", r.name, "You just recorded ${length(r.ms)}", buildList {
        add(MomentAction(MomentDo.Transcript, "Transcript", r.id))
        if (!r.named) add(MomentAction(MomentDo.NameIt, "Name it", r.id))
        add(MomentAction(MomentDo.ShareRecording, "Share", r.uri))
    })

    private fun big(v: VideoFacts, discord: Boolean) = Moment(MomentKind.BigVideo, "video:${v.uri}", if (v.screenRecording) "Big screen recording" else "Big video", "You just made it: ${size(v.bytes)}", buildList {
        add(MomentAction(MomentDo.Shrink, "Make it smaller", v.uri))
        if (discord) add(MomentAction(MomentDo.FitDiscord, "Fit for Discord", v.uri))
    })

    private fun small(v: SmallVideoFacts, discord: Boolean) = Moment(MomentKind.SmallVideo, "squeezed:${v.id}", "Smaller video ready", "${size(v.before)} is now ${size(v.after)}", buildList {
        // Discord turns away files over its limit, so it's only offered for one that fits.
        if (discord && v.after <= DISCORD_LIMIT) add(MomentAction(MomentDo.ShareDiscord, "Send in Discord", v.uri))
        add(MomentAction(MomentDo.ShareVideo, "Share", v.uri))
    })

    const val DISCORD_LIMIT = 10L * 1024 * 1024

    fun size(b: Long): String = when {
        b >= 1_000_000_000 -> "%.1f GB".format(java.util.Locale.US, b / 1e9)
        b >= 10_000_000 -> "${b / 1_000_000} MB"
        else -> "%.1f MB".format(java.util.Locale.US, b / 1e6)
    }

    fun length(ms: Long): String {
        val s = ms / 1000
        return when { s < 60 -> "$s seconds"; s < 120 -> "a minute"; s < 3600 -> "${s / 60} minutes"; else -> "${s / 3600} h ${s / 60 % 60} min" }
    }
}

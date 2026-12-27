package app.ultimate.air

import kotlin.math.abs
import kotlin.math.hypot

/** One frame from the camera: 21 hand points (0-1 across the image, as the camera sees them), and the sign the model read. */
data class HandPose(val points: List<Pair<Float, Float>>, val sign: String?, val signScore: Float, val at: Long) {
    /** The middle of the palm: wrist and the four knuckles. */
    val palm: Pair<Float, Float> get() = listOf(0, 5, 9, 13, 17).map { points[it] }.let { p -> p.sumOf { it.first.toDouble() }.toFloat() / 5 to p.sumOf { it.second.toDouble() }.toFloat() / 5 }
    /** Knuckle-to-knuckle width: how big the hand looks, so how near it is. */
    val size: Float get() = dist(points[5], points[17])
    /** Thumb tip to index tip, relative to the hand's size: under ~0.3 is a pinch. */
    val pinch: Float get() = dist(points[4], points[8]) / size.coerceAtLeast(1e-4f)

    private fun dist(a: Pair<Float, Float>, b: Pair<Float, Float>) = hypot(a.first - b.first, a.second - b.second)
}

/**
 * Turns a stream of hand poses into gestures, deliberate enough that ordinary hand movement doesn't set them off:
 * - swipe_left / swipe_right / swipe_up / swipe_down: the palm crosses a quarter of the picture in under 0.4 s;
 * - push / pull: the hand grows or shrinks by a third in under 0.5 s (towards or away from the camera);
 * - pinch: thumb and index finger meet;
 * - hold: the palm stays put for 1.2 s;
 * - thumb_up, thumb_down, open_palm, fist, victory, pointing_up, i_love_you: hand signs from the model, held for 0.3 s.
 * [mirrored] is true for the front camera, so "left" is your left. Pure: feed it poses and a clock.
 */
class AirGestures(private val mirrored: Boolean = true, private val refractoryMs: Long = 700) {
    data class Gesture(val kind: String, val label: String)

    private val track = ArrayDeque<HandPose>()
    private var lastFired = Long.MIN_VALUE / 2
    private var pinched = false
    private var heldSign: String? = null
    private var signSince = 0L
    private var signFired = false
    private var holdFired = false
    /** The one gesture being taught, when it is known which one is coming: only that one counts, and it may be a bit smaller or slower. */
    var wanting: String? = null

    fun feed(p: HandPose?, now: Long): Gesture? {
        if (p == null || p.points.size < 21) { if (track.isNotEmpty() && now - track.last().at > 300) reset(); return null }
        track.addLast(p)
        while (track.isNotEmpty() && now - track.first().at > 1_400) track.removeFirst()
        if (now - lastFired < refractoryMs) return null

        wanting?.let { return wanted(it, p, now) }
        // Pinch: thumb and index meet after being apart.
        if (!pinched && p.pinch < 0.3f && track.any { it.pinch > 0.55f }) { pinched = true; return fire("pinch", "Pinch", now) }
        if (p.pinch > 0.5f) pinched = false

        // Swipes, from the palm's travel over the last 0.4 s.
        val recent = track.filter { now - it.at <= 400 }
        if (recent.size >= 3) {
            val (x0, y0) = recent.first().palm; val (x1, y1) = p.palm
            val dx = (x1 - x0) * (if (mirrored) -1 else 1); val dy = y1 - y0
            if (abs(dx) > 0.25f && abs(dx) > 2 * abs(dy)) return fire(if (dx < 0) "swipe_left" else "swipe_right", if (dx < 0) "Swipe left" else "Swipe right", now)
            if (abs(dy) > 0.25f && abs(dy) > 2 * abs(dx)) return fire(if (dy < 0) "swipe_up" else "swipe_down", if (dy < 0) "Swipe up" else "Swipe down", now)
        }

        // Push and pull, from how fast the hand grows or shrinks.
        val half = track.filter { now - it.at <= 500 }
        if (half.size >= 3) {
            val g = p.size / half.first().size.coerceAtLeast(1e-4f)
            if (g > 1.35f) return fire("push", "Push", now)
            if (g < 1 / 1.35f) return fire("pull", "Pull", now)
        }

        // Hand signs, held briefly so a passing shape doesn't count.
        val sign = p.sign?.takeIf { p.signScore >= 0.7f && it != "None" }
        if (sign != heldSign) { heldSign = sign; signSince = now; signFired = false }
        if (sign != null && !signFired && now - signSince >= 300) { signFired = true; return fire(signKind(sign), signLabel(sign), now) }

        // Hold: the palm stays within a small circle for 1.2 s.
        val hold = track.filter { now - it.at <= 1_200 }
        if (!holdFired && hold.size >= 8 && now - hold.first().at >= 1_100) {
            val xs = hold.map { it.palm.first }; val ys = hold.map { it.palm.second }
            if ((xs.max() - xs.min()) < 0.04f && (ys.max() - ys.min()) < 0.04f) { holdFired = true; return fire("hold", "Hold", now) }
        }
        if (holdFired && hold.isNotEmpty() && (hold.maxOf { it.palm.first } - hold.minOf { it.palm.first }) > 0.08f) holdFired = false
        return null
    }

    private fun wanted(kind: String, p: HandPose, now: Long): Gesture? {
        val label = ALL.firstOrNull { it.first == kind }?.second ?: kind
        if (kind == "hold") { val h = track.filter { now - it.at <= 1_200 }; val xs = h.map { it.palm.first }; val ys = h.map { it.palm.second }
            return if (h.size >= 6 && now - h.first().at >= 1_000 && xs.max() - xs.min() < 0.06f && ys.max() - ys.min() < 0.06f) fire(kind, label, now) else null }
        val recent = track.filter { now - it.at <= 550 }; if (recent.size < 3) return null
        val first = recent.first(); val dx = (p.palm.first - first.palm.first) * (if (mirrored) -1 else 1); val dy = p.palm.second - first.palm.second; val grew = p.size / first.size.coerceAtLeast(1e-4f)
        val did = when (kind) {
            "swipe_left" -> dx < -0.18f && -dx > 1.4f * abs(dy); "swipe_right" -> dx > 0.18f && dx > 1.4f * abs(dy)
            "swipe_up" -> dy < -0.18f && -dy > 1.4f * abs(dx); "swipe_down" -> dy > 0.18f && dy > 1.4f * abs(dx)
            "push" -> grew > 1.25f && abs(dx) < 0.2f; "pull" -> grew < 1 / 1.25f && abs(dx) < 0.2f; else -> false
        }
        return if (did) fire(kind, label, now) else null
    }

    private fun fire(kind: String, label: String, now: Long): Gesture { lastFired = now; track.clear(); return Gesture(kind, label) }
    fun reset() { track.clear(); pinched = false; heldSign = null; signFired = false; holdFired = false }

    companion object {
        fun signKind(s: String) = when (s) {
            "Thumb_Up" -> "thumb_up"; "Thumb_Down" -> "thumb_down"; "Open_Palm" -> "open_palm"; "Closed_Fist" -> "fist"
            "Victory" -> "victory"; "Pointing_Up" -> "pointing_up"; "ILoveYou" -> "i_love_you"; else -> s.lowercase()
        }
        fun signLabel(s: String) = when (s) {
            "Thumb_Up" -> "Thumbs up"; "Thumb_Down" -> "Thumbs down"; "Open_Palm" -> "Open palm"; "Closed_Fist" -> "Fist"
            "Victory" -> "Peace sign"; "Pointing_Up" -> "Pointing up"; "ILoveYou" -> "I love you"; else -> s
        }

        /** Every gesture, for rule triggers and the action picker. */
        val ALL = listOf(
            "swipe_left" to "Swipe left", "swipe_right" to "Swipe right", "swipe_up" to "Swipe up", "swipe_down" to "Swipe down",
            "push" to "Push", "pull" to "Pull", "pinch" to "Pinch", "hold" to "Hold",
            "thumb_up" to "Thumbs up", "thumb_down" to "Thumbs down", "open_palm" to "Open palm", "fist" to "Fist",
            "victory" to "Peace sign", "pointing_up" to "Pointing up", "i_love_you" to "I love you",
            "middle_finger" to "Middle finger", "rock_on" to "Rock on", "call_me" to "Call me", "three" to "Three fingers", "four" to "Four fingers",
        )
    }
}

/** What a gesture does, by default; the person can change each one. */
object AirActions {
    val CHOICES = listOf(
        "none" to "Nothing", "next" to "Next track", "previous" to "Previous track", "playpause" to "Play / pause",
        "volume_up" to "Volume up", "volume_down" to "Volume down", "torch" to "Flashlight on / off", "home" to "Go to Ultimate",
        "call" to "Hands-free call",
    ) + if (app.ultimate.BuildConfig.HAS_ORB) listOf("keep" to "Save this moment", "alfie" to "Open ${app.ultimate.orb.Called.now}") else emptyList()
    val DEFAULTS = mapOf(
        "swipe_left" to "previous", "swipe_right" to "next", "thumb_up" to "volume_up", "thumb_down" to "volume_down",
        "open_palm" to "playpause", "pinch" to "torch", "call_me" to "call",
    )
}

/** Carries out one of [AirActions.CHOICES] on the phone. Shared by Air control and the watch, so both do exactly the same thing. */
object PhoneActions {
    /** Media keys reach whatever is playing, in any app; [goHome] is how "Go to Ultimate" is done by the caller. */
    fun perform(c: android.content.Context, action: String, goHome: () -> Unit = {}) {
        val am = c.getSystemService(android.media.AudioManager::class.java)
        fun key(code: Int) { am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code)) }
        when (action) {
            "next" -> key(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            "previous" -> key(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "playpause" -> key(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "volume_up" -> am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, android.media.AudioManager.FLAG_SHOW_UI)
            "volume_down" -> am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI)
            "torch" -> app.ultimate.home.QuickActions.toggleTorch(c)
            "home" -> goHome()
            "alfie" -> if (app.ultimate.BuildConfig.HAS_ORB) app.ultimate.orb.OrbService.open(c)
            "keep" -> if (app.ultimate.BuildConfig.HAS_ORB) app.ultimate.keeps.Keeps.get(c).saveSeen()
        }
    }
}

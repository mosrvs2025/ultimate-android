package app.ultimate.drive

/**
 * Whether the driver's eyes stay open, from what the face tracker says about each look. Pure. It knows three things: eyes shut for too long, a face
 * that dropped out of view with its eyes shut, and the slow signs, eyes shut more and more of the time and yawn after yawn. And it knows when it can't tell.
 */
class Awake {
    enum class State(val words: String) { Waiting("Watches your eyes once you're driving"), Watching("Watching that you stay awake"), NoFace("Can't see your face"), NoEyes("Can't see your eyes. Sunglasses?"), Shut("Eyes shut") }
    enum class Tell { Wake, Tired }
    /** One look. [left] and [right]: how shut each eye is, [jaw]: how open the mouth, all 0 to 1. */
    data class Look(val left: Float, val right: Float, val jaw: Float)

    var state = State.Waiting; private set
    private var last = -1L; private var shutSince = -1L; private var toldWake = -1L; private var toldTired = -1L; private var moved = -1L; private var lostShut = -1L
    /** How shut your eyes look when they're open: some people's always do a little. */ private var rest = 0.12f
    private val minute = ArrayDeque<Triple<Long, Long, Boolean>>(); private var yawnSince = -1L; private var yawned = false; private val yawns = ArrayDeque<Long>(); private var faceSince = -1L; private var blinked = -1L

    /** [mps] is null when the speed isn't known, as in a tunnel; then what was true a moment ago still is. [trying]: you're testing it while parked. */
    fun feed(at: Long, look: Look?, mps: Float?, trying: Boolean = false): Tell? {
        if (mps != null) moved = if (mps >= DRIVING) at else if (mps < STOPPED) -1 else moved
        val on = trying || (moved >= 0 && at - moved < 120_000); val gap = if (last < 0) Long.MAX_VALUE else at - last; last = at
        if (!on) { rested(); state = State.Waiting; return null }
        if (gap > 1_000) { shutSince = -1; lostShut = -1; yawnSince = -1; faceSince = -1 }
        if (look == null) {
            // A head that falls forward takes the face out of the picture with the eyes already shut.
            if (shutSince >= 0) { lostShut = shutSince; shutSince = -1 }
            state = if (lostShut >= 0) State.Shut else State.NoFace; faceSince = -1; yawnSince = -1
            return if (lostShut >= 0 && at - lostShut >= DROPPED) { if (at - lostShut > 6_000) { lostShut = -1; null } else wake(at) } else null
        }
        lostShut = -1; if (faceSince < 0) { faceSince = at; blinked = at }
        val eyes = minOf(look.left, look.right); val shut = eyes > (rest + 0.42f).coerceIn(0.5f, 0.75f)
        // Learned only from open eyes, and slowly.
        if (eyes < 0.4f) rest += (eyes - rest) * 0.02f
        if (gap <= 1_000) { minute.addLast(Triple(at, gap, shut)); while (minute.isNotEmpty() && at - minute.first().first > 60_000) minute.removeFirst() }
        if (shut) { blinked = at; if (shutSince < 0) shutSince = at } else shutSince = -1
        // Everyone blinks. A face that doesn't for a minute and a half has something over its eyes.
        state = if (shut && at - shutSince >= 600) State.Shut else if (at - blinked > 90_000) State.NoEyes else State.Watching
        if (shut && at - shutSince >= SHUT) return wake(at)
        if (look.jaw > 0.55f) { if (yawnSince < 0) { yawnSince = at; yawned = false }; if (!yawned && at - yawnSince >= 1_800) { yawned = true; yawns.addLast(at) } } else yawnSince = -1
        while (yawns.isNotEmpty() && at - yawns.first() > 10 * 60_000) yawns.removeFirst()
        val seen = minute.sumOf { it.second }; val dark = minute.sumOf { if (it.third) it.second else 0L }
        if (((seen >= 40_000 && dark >= seen * 0.15) || yawns.size >= 3) && (toldTired < 0 || at - toldTired > 15 * 60_000)) { toldTired = at; yawns.clear(); return Tell.Tired }
        return null
    }
    private fun wake(at: Long): Tell? = if (toldWake < 0 || at - toldWake >= AGAIN) { toldWake = at; Tell.Wake } else null
    private fun rested() { shutSince = -1; lostShut = -1; yawnSince = -1; faceSince = -1; minute.clear(); yawns.clear() }

    companion object {
        /** About 11 km/h, and walking pace: a traffic jam in between stays what it was. */ const val DRIVING = 3f; const val STOPPED = 0.8f
        /** At 100 km/h that is 40 meters. A blink takes a third of a second. */ const val SHUT = 1_500L
        const val DROPPED = 1_800L; /** Between two alarms while they stay shut. */ const val AGAIN = 2_500L
    }
}

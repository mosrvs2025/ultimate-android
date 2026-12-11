package app.ultimate.holo

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Ink's body language: what the little octopus does with what the phone senses. Pure, so every reaction is tested.
 *
 * - A hand hovering near the phone (heard by Echo's sonar, no camera) makes Ink lean toward it, and purr when close.
 * - Bright light (the light sensor, e.g. a flashlight) makes it squint.
 * - Closing the fold makes it duck down out of sight.
 * - It breathes at a pace set by your heart rate from the watch; when that runs high it breathes slowly, and the
 *   Breathe guide paces you at six breaths a minute.
 * - Pumping the squeeze-box makes it dance.
 */
class InkMind {
    /** What the senses report this moment; anything unknown is null. */
    data class Senses(
        /** Distance to a moving hand in metres (Echo), and how sure Echo is (its own confidence; under ~5 is noise). */
        val handM: Double? = null,
        val handConfidence: Double = 0.0,
        /** -1 the hand is to the left, +1 to the right, 0 straight ahead or unknown. */
        val handSide: Float = 0f,
        val lux: Float? = null,
        val hingeDeg: Float = 90f,
        /** Beats per minute and how old the reading is, from the watch. */
        val heartBpm: Int? = null,
        val heartAgeMs: Long = Long.MAX_VALUE,
        /** 0..1, how hard the squeeze-box is being pumped. */
        val bellows: Float = 0f,
        val breatheGuide: Boolean = false,
    )

    /** Where Ink is, as numbers the renderer draws. All 0..1 unless noted. */
    data class Pose(
        /** -1..1 sideways lean, toward the hand. */
        val lean: Float = 0f,
        /** How far it reaches in toward the hand. */
        val reach: Float = 0f,
        /** Haptic purr strength; 0 = silent. */
        val purr: Float = 0f,
        val squint: Float = 0f,
        /** 1 = fully ducked out of sight. */
        val duck: Float = 0f,
        /** Breaths per second, and the breath itself (-1 out .. +1 in). */
        val breathHz: Float = BREATH_REST_HZ,
        val breath: Float = 0f,
        val dance: Float = 0f,
        val mood: Mood = Mood.CALM,
    )

    enum class Mood { CALM, CURIOUS, PURRING, DAZZLED, HIDING, DANCING, BREATHING, SOOTHING }

    var pose = Pose(); private set
    /** Where in the current breath Ink is, 0..1. */
    var breathPhase = 0.0; private set
    private var lux = Float.NaN
    private var luxBaseline = Float.NaN

    /** Moves Ink on by [dtMs] milliseconds given what the senses say now, and returns the new pose. */
    fun step(s: Senses, dtMs: Long): Pose {
        val dt = dtMs.coerceIn(1, 500) / 1000.0
        val p = pose

        // Hand: only a confident reading within reach counts.
        val hand = s.handM?.takeIf { !it.isNaN() && it in 0.02..HAND_FAR_M && s.handConfidence >= HAND_MIN_CONFIDENCE }
        val near = hand?.let { (1.0 - (it - HAND_TOUCH_M) / (HAND_FAR_M - HAND_TOUCH_M)).coerceIn(0.0, 1.0).toFloat() } ?: 0f
        val reach = approach(p.reach, near, dt, if (near > p.reach) 0.15 else 0.6)
        val lean = approach(p.lean, if (hand != null) s.handSide.coerceIn(-1f, 1f) * 0.8f else 0f, dt, 0.3)
        val purr = if (hand != null && hand <= PURR_M) approach(p.purr, 1f, dt, 0.4) else approach(p.purr, 0f, dt, 0.2)

        // Light: squint at bright light, or at a sudden jump to four times the room's usual level.
        s.lux?.let { l ->
            lux = l
            // The room's usual level follows slowly, and very slowly during a flash, so Ink gets used to a brighter
            // room after a minute or so but still squints at a torch.
            val tau = if (!luxBaseline.isNaN() && l > luxBaseline * 4f) 30.0 else 8.0
            luxBaseline = if (luxBaseline.isNaN()) l else luxBaseline + (l - luxBaseline) * (1 - exp(-dt / tau)).toFloat()
        }
        val dazzled = !lux.isNaN() && (lux >= BRIGHT_LUX || (luxBaseline > 5f && lux >= luxBaseline * 4f))
        val squint = approach(p.squint, if (dazzled) 1f else 0f, dt, if (dazzled) 0.12 else 0.8)

        // Fold: hide as the phone closes.
        val duckTarget = ((DUCK_START_DEG - s.hingeDeg) / (DUCK_START_DEG - DUCK_FULL_DEG)).coerceIn(0f, 1f)
        val duck = approach(p.duck, duckTarget, dt, 0.15)

        // Breath: a resting octopus breathes about 15 times a minute; a racing heart makes it breathe slowly and
        // visibly, an invitation to follow; the guide paces at six a minute.
        val heart = s.heartBpm?.takeIf { s.heartAgeMs <= HEART_FRESH_MS && it in 30..230 }
        val racing = heart != null && heart >= HEART_HIGH_BPM
        val targetHz = when {
            s.breatheGuide || racing -> GUIDE_HZ
            heart != null -> (heart / 4f / 60f).coerceIn(0.18f, 0.35f)
            else -> BREATH_REST_HZ
        }
        val breathHz = approach(p.breathHz, targetHz, dt, 2.0)
        breathPhase = (breathPhase + dt * breathHz) % 1.0
        val breath = guideBreath(breathPhase)

        val dance = approach(p.dance, s.bellows.coerceIn(0f, 1f), dt, if (s.bellows > p.dance) 0.05 else 0.5)

        val mood = when {
            duck > 0.6f -> Mood.HIDING
            dance > 0.25f -> Mood.DANCING
            squint > 0.5f -> Mood.DAZZLED
            purr > 0.3f -> Mood.PURRING
            reach > 0.2f -> Mood.CURIOUS
            s.breatheGuide -> Mood.BREATHING
            racing -> Mood.SOOTHING
            else -> Mood.CALM
        }
        pose = Pose(lean, reach, purr, squint, duck, breathHz, breath, dance, mood)
        return pose
    }

    companion object {
        const val HAND_FAR_M = 0.45
        const val HAND_TOUCH_M = 0.06
        const val PURR_M = 0.15
        const val HAND_MIN_CONFIDENCE = 5.0
        const val BRIGHT_LUX = 4000f
        const val DUCK_START_DEG = 60f
        const val DUCK_FULL_DEG = 25f
        const val HEART_FRESH_MS = 180_000L
        const val HEART_HIGH_BPM = 100
        const val BREATH_REST_HZ = 0.25f
        /** Six breaths a minute: in for 4 s, out for 6 s. */
        const val GUIDE_HZ = 0.1f
        const val INHALE_SHARE = 0.4

        /**
         * The breath at [phase] (0..1 of one breath): rises smoothly over the first 40% (in), falls over the rest
         * (out), from -1 (empty) to +1 (full).
         */
        fun guideBreath(phase: Double): Float {
            val ph = ((phase % 1.0) + 1.0) % 1.0
            val x = if (ph < INHALE_SHARE) ph / INHALE_SHARE else 1 - (ph - INHALE_SHARE) / (1 - INHALE_SHARE)
            return (-cosEase(x)).toFloat()
        }

        /** True while breathing in, so the phone can tap at the start of each breath. */
        fun inhaling(phase: Double) = ((phase % 1.0) + 1.0) % 1.0 < INHALE_SHARE

        private fun cosEase(x: Double) = kotlin.math.cos(PI * x)

        /** Moves [from] toward [to] with time constant [tau] seconds. */
        fun approach(from: Float, to: Float, dt: Double, tau: Double): Float = from + (to - from) * (1 - exp(-dt / tau)).toFloat()

        /** What Ink is doing, in a few words for the screen. */
        fun caption(m: Mood): String = when (m) {
            Mood.CALM -> "Ink is relaxing"
            Mood.CURIOUS -> "Ink noticed your hand"
            Mood.PURRING -> "Ink is purring"
            Mood.DAZZLED -> "Too bright! Ink is squinting"
            Mood.HIDING -> "Ink is hiding"
            Mood.DANCING -> "Ink is dancing"
            Mood.BREATHING -> "Breathe with Ink: in as it grows, out as it shrinks"
            Mood.SOOTHING -> "Your heart is racing. Ink is breathing slowly"
        }

        /** A small sideways wobble so a still Ink never looks frozen. */
        fun idleSway(t: Float) = sin(t * 0.7f) * 0.08f + sin(t * 1.9f) * 0.03f

    }
}

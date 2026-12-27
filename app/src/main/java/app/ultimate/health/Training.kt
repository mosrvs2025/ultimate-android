package app.ultimate.health

import app.ultimate.air.BodyPose

internal object Training {
    fun total(sets: List<WorkoutSet>, day: Long, ex: Exercise): Int =
        sets.filter { it.day == day && it.exercise == ex.name }
            .sumOf { if (ex.timed) it.seconds else it.reps }

    fun units(ex: Exercise) = if (ex.timed) "sec" else "reps"

    fun crossed(previous: Int, current: Int, goal: Int) =
        goal > 0 && previous < goal && current >= goal

    fun prompt(set: WorkoutSet, prior: Int, today: Int, goal: Int): String {
        val ex = requireNotNull(set.kind)
        val amount = if (ex.timed) set.seconds else set.reps
        return "Summarize this workout log in two encouraging sentences. Only compare the recorded numbers. " +
            "No advice, health claims, form assessment or invented observations. You did not see video. " +
            "${ex.label} in ${units(ex)}. Set $amount. Today $today." +
            (if (prior > 0) " Previous best set $prior." else "") +
            (if (goal > 0) " Daily goal $goal." else "")
    }
}

/** Approx. 6 fps, at most two minutes. No face points, pictures, sound or timestamps. */
internal class MotionStrip {
    private val frames = StringBuilder()
    private var last = -1L
    fun sample(now: Long, pose: BodyPose?, front: Boolean) {
        if (frames.length >= WIDTH * LIMIT || last >= 0 && now - last < 160) return
        last = now
        val line = CharArray(WIDTH) { '!' }
        for (i in BodyPose.L_SHOULDER..BodyPose.R_ANKLE) {
            val point = pose?.at(i, front) ?: continue
            val n = (i - BodyPose.L_SHOULDER) * 2
            line[n] = encode(point.first.toFloat())
            line[n + 1] = encode(point.second.toFloat())
        }
        frames.append(String(line))
    }
    fun data() = frames.toString().takeIf { value -> value.any { it != '!' } }.orEmpty()
    companion object {
        const val LIMIT = 750
        val WIDTH = (BodyPose.R_ANKLE - BodyPose.L_SHOULDER + 1) * 2
        fun encode(v: Float): Char = if (v.isFinite()) (64 + (v.coerceIn(0f, 1f) * 255).toInt()).toChar() else '!'
        fun decode(v: Char): Float? = (v.code - 64).takeIf { it in 0..255 }?.div(255f)
    }
}

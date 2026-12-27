package app.ultimate.air

import app.ultimate.echo.GestureModel

/** Where a lesson is, for the screen. */
data class TapCourseView(val stage: TapCourse.Stage, val next: Finger?, val counts: Map<Finger, Int>, val idle: Int, val left: Set<Finger>, val result: Map<Finger, Pair<Int, Int>>? = null)

/**
 * The lesson from the first tap to the result: ten taps a finger, in any order, then a while of ordinary moving about, so it also learns what isn't a tap.
 * Then it tries every tap on what the others taught it, and only the fingers it gets right are kept. Pure; everything on one thread.
 */
class TapCourse(known: List<GestureModel.Sample> = emptyList()) {
    enum class Stage { Taps, Moving, Done }
    private val old = known.filter { it.x.isNotEmpty() }; private var lesson = TapLesson(old.takeIf { it.isNotEmpty() }?.let { GestureModel(it) })
    var stage = Stage.Taps; private set
    private val left = HashSet<Finger>(); private var movingSince = 0L; private var heardAt = 0L; private var done: TapModel? = null
    fun count(f: Finger) = lesson.takes.count { it.finger == f }
    /** The finger to tap now: the one with the fewest. */
    val next get() = Finger.entries.filter { it !in left && count(it) < EACH }.minByOrNull { count(it) }

    fun saw(t: TapEye.Tap) { if (stage == Stage.Taps) { lesson.saw(t); turn() } }
    fun felt(at: Long, x: FloatArray) { heardAt = maxOf(heardAt, at); if (stage != Stage.Done) lesson.felt(Knocks.Knock(at, 1f), x); if (stage == Stage.Moving) lesson.settle(at, movingSince); turn() }
    /** This one is left out: it hurts, it is taped, or the camera can't see it. */
    fun skip(f: Finger) { left += f; turn() }
    fun enough() { if (stage == Stage.Moving) finish() }
    private fun turn() {
        // The few knocks still on their way belong to the taps.
        if (stage == Stage.Taps && next == null) { if (Finger.entries.count { count(it) >= EACH } < 2) return; stage = Stage.Moving; movingSince = heardAt + 600 }
        if (stage == Stage.Moving && lesson.idle >= IDLE) finish()
    }
    private fun finish() { lesson.settle(Long.MAX_VALUE / 2, movingSince); stage = Stage.Done
        val all = (old + lesson.samples).groupBy { it.label }.flatMap { it.value.takeLast(KEEP) }.map { it.label to it.x }; val m = TapModel(all); done = m.only(m.tried().filter { (_, s) -> s.first * 10 >= s.second * 7 }.keys) .takeIf { it.fingers.isNotEmpty() }; tried = m.tried() }
    private var tried: Map<Finger, Pair<Int, Int>>? = null
    /** Too many were left out to tell anything apart. */
    val tooFew get() = stage == Stage.Taps && next == null
    /** What to give the watch, or null when no finger could be told from the others. */
    val model get() = done
    fun view() = TapCourseView(stage, next, Finger.entries.associateWith { count(it) }, lesson.idle, left.toSet(), tried)
    companion object { const val EACH = 10; const val IDLE = 10; const val KEEP = 30; init { check(GestureModel.NONE == TapModel.NONE) } }
}

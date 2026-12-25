package app.ultimate.orb

/** A tap of the phone against something: sharp, out of nothing, and over at once. Pure: metres a second squared, and ms. */
class Knock {
    private var top = 0f; private var from = 0L; private var loud = 0L
    /** How hard it was, once it is over; null otherwise. */
    fun step(a: Float, at: Long): Float? {
        if (from == 0L) { if (a > HARD && at - loud > QUIET) { from = at; top = a } else if (a > SOFT) loud = at; return null }
        top = maxOf(top, a)
        if (at - from > LONG) { from = 0L; loud = at; return null }
        if (a > SOFT) return null
        from = 0L; loud = at; return top
    }
    fun forget() { from = 0L; loud = 0L }
    companion object { const val HARD = 7f; const val SOFT = 3f; /** Still for this long before. */ const val QUIET = 250L; /** Longer than this is a shake. */ const val LONG = 130L }
}

/**
 * Two phones tapped together feel it at the same moment, and each tells the other how hard. The one that was moved felt it most, so from that one
 * he jumps over. Pure: ms on this phone's own clock.
 */
class HighFive {
    data class Match(val id: String, val name: String, /** He goes from here to there. */ val go: Boolean)
    private data class Theirs(val at: Long, val id: String, val name: String, val hard: Float)
    private var at = 0L; private var hard = 0f; private var theirs: Theirs? = null
    fun felt(now: Long, a: Float): Match? { at = now; hard = a; val t = theirs ?: return null; return if (now - t.at <= EARLY) match(t) else { theirs = null; null } }
    fun heard(now: Long, id: String, name: String, a: Float): Match? { val t = Theirs(now, id, name, a); if (at > 0L && now - at <= LATE) return match(t); theirs = t; return null }
    private fun match(t: Theirs): Match { val m = Match(t.id, t.name, hard > t.hard); at = 0L; theirs = null; return m }
    companion object { /** The way between two phones takes a moment. */ const val LATE = 1_000L; const val EARLY = 300L }
}

/** How he takes it that you were away. Pure. */
object Missed {
    /** [gone]: how long the phone wasn't used, in ms. */
    fun of(gone: Long, hour: Int): Play? = when { gone < 150 * 60_000L -> null; hour in 4..10 && gone >= 4 * 3_600_000L -> Play.Morning; else -> Play.Missed }
}

package app.ultimate.ask

/** How one day's steps compare with the days before it. Says nothing with too few of those, and nothing false about a day that isn't over. */
object Usual {
    fun steps(day: Long, before: List<Long>, going: Boolean): String? {
        val l = before.filter { it > 0 }.sorted(); if (l.size < 5) return null
        val usual = l[l.size / 2]; val gap = day - usual; val many = "%,d".format(kotlin.math.abs(gap) / 100 * 100)
        return when { gap > usual / 10 && gap >= 100 -> if (going) "Already $many more than on a usual whole day" else if (day > l.last()) "$many more than usual, the most in two weeks" else "$many more than usual"
            going -> "A usual whole day is around ${"%,d".format(usual / 100 * 100)}"
            gap < -usual / 10 && gap <= -100 -> "$many fewer than usual"
            else -> "About as many as usual" }
    }
}

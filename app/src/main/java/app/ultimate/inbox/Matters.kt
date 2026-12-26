package app.ultimate.inbox

/** Who and what you open, learned from the notifications you tapped and the ones you swept away. */
class Taste(private val people: Map<String, Float>, private val apps: Map<String, Float>) {
    fun person(name: String) = people[name.trim().lowercase()]
    fun app(pkg: String) = apps[pkg]

    companion object {
        /** Only what you did yourself counts: a notification its own app took back says nothing about you. */
        fun of(recs: List<Rec>): Taste {
            fun rate(l: List<Rec>, min: Int): Float? { val d = l.count { it.fate == Fate.Tapped || it.fate == Fate.Swiped || it.fate == Fate.ClearedAll }; return if (d < min) null else l.count { it.fate == Fate.Tapped }.toFloat() / d }
            return Taste(
                recs.filter { !it.who.isNullOrBlank() }.groupBy { it.who!!.trim().lowercase() }.mapNotNull { (k, l) -> rate(l, 3)?.let { k to it } }.toMap(),
                recs.groupBy { it.pkg }.mapNotNull { (k, l) -> rate(l, 5)?.let { k to it } }.toMap())
        }
    }
}

/** What is waiting, split in two. [rest] is never hidden or held back; it is only not named. */
data class Sorted(val matter: List<Waiting>, val rest: List<Waiting>)

/**
 * Which waiting notifications a person would want to hear about first. Pure. Calls, alarms and calendar events always; people and apps by
 * what you do with them; someone new writing to you counts until you show otherwise. Adverts and old sign-in codes never.
 */
object Matters {
    private val always = setOf("call", "missed_call", "alarm", "reminder", "event")
    private const val OPENS = 0.3f; private const val IGNORES = 0.08f

    fun matters(w: Waiting, taste: Taste, now: Long): Boolean {
        if (NotifyMath.isPromo(w.title, w.text, w.category)) return false
        if (NotifyMath.hasCode(w.title, w.text)) return now - w.at < 10 * 60_000L
        if (w.category in always) return true
        taste.person(w.title)?.let { return it >= OPENS || it >= IGNORES && w.category == "msg" }
        val app = taste.app(w.pkg)
        return if (w.category == "msg") app == null || app >= IGNORES else app != null && app >= OPENS
    }

    fun sort(all: Collection<Waiting>, taste: Taste, now: Long): Sorted = all.sortedByDescending { it.at }.partition { matters(it, taste, now) }.let { (a, b) -> Sorted(a, b) }

    /** Each person once, or the app when it isn't a person, newest first, with how many. */
    fun names(matter: List<Waiting>): List<Pair<String, Int>> = matter.groupBy { name(it) }.map { (n, l) -> n to l.size }
    private fun name(w: Waiting) = (if (w.category == "msg" || w.category == "call" || w.category == "missed_call") w.title.trim().ifBlank { w.app } else w.app).take(28)

    /** One line for coming back to the phone, or null when there is nothing worth saying. */
    fun line(s: Sorted): String? {
        val n = names(s.matter); val more = s.rest.size
        if (n.isEmpty()) return if (more >= 5) "$more came in while you were away. Nothing that looks like it needs you." else null
        val said = n.take(3).map { (who, c) -> if (c > 1) "$who ($c)" else who } + listOfNotNull((n.size - 3).takeIf { it > 0 }?.let { "$it more" })
        val who = if (said.size == 1) said[0] else said.dropLast(1).joinToString(", ") + " and " + said.last()
        return "While you were away: $who." + when { more == 0 -> ""; more == 1 -> " One other can wait."; else -> " The other $more can wait." }
    }
}

/** Speaking up when you come back. Pure. */
object BackAgain {
    const val AWAY = 20 * 60_000L
    const val GAP = 45 * 60_000L
    fun may(gone: Long, now: Long, saidAt: Long) = gone >= AWAY && now - saidAt >= GAP
}

/** Reads the above from the notifications kept on the phone. Off the main thread. */
object MattersReader {
    private const val MONTH = 30 * 86_400_000L
    fun read(app: app.ultimate.UltimateApp, since: Long = 0L, now: Long = System.currentTimeMillis()): Sorted {
        val taste = runCatching { Taste.of(app.notificationLog.since(now - MONTH)) }.getOrDefault(Taste(emptyMap(), emptyMap()))
        return Matters.sort(LiveNotifications.waiting.value.values.filter { it.at > since }, taste, now)
    }
}

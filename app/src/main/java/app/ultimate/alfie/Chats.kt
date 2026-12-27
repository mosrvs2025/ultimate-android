package app.ultimate.alfie

import java.util.Locale

/** One line of a chat. [from]: the kinds of notes his answer rests on. */
data class Said(val mine: Boolean, val text: String, val from: List<NoteKind> = emptyList())
/** One chat you had. [star] keeps it when old ones make room. */
data class Chat(val id: Long, val last: Long, val lines: List<Said>, val star: Boolean = false) {
    /** Your first real question names it. */
    val title get() = lines.firstOrNull { it.mine && it.text.trim().length > 3 }?.text?.trim()?.lineSequence()?.first()?.let { if (it.length > 60) it.take(57).trimEnd() + "\u2026" else it } ?: "A chat"
}
data class Hit(val chat: Chat, val line: Said)

/** The chats you had with him, to look back at. Pure; [ChatStore] keeps them, on the phone only. */
object Chats {
    const val MOST = 300; const val LINES = 200
    /** With [c] in, newest first. Old ones go to make room, never one with a star. */
    fun keep(all: List<Chat>, c: Chat): List<Chat> {
        if (c.lines.none { it.mine }) return all
        val l = (all.filter { it.id != c.id } + c.copy(lines = c.lines.takeLast(LINES))).sortedByDescending { it.last }; var room = MOST - l.count { it.star }
        return l.filter { it.star || room-- > 0 }
    }
    /** Every word you typed has to be in the chat; the line that has most of them is shown. */
    fun find(all: List<Chat>, words: String): List<Hit> {
        val w = words.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }; if (w.isEmpty()) return emptyList()
        return all.filter { c -> val t = c.lines.joinToString("\n") { it.text }.lowercase(Locale.ROOT); w.all { it in t } }.map { c -> Hit(c, c.lines.maxBy { l -> l.text.lowercase(Locale.ROOT).let { t -> w.count { it in t } } }) }
    }
    /** The chat you are still in: the last one, when it was a little while ago at most. */
    fun going(all: List<Chat>, now: Long): Chat? = all.maxByOrNull { it.last }?.takeIf { now - it.last in 0..STILL }
    const val STILL = 30 * 60_000L
    /** Headings for the list, in order. */
    fun shelves(all: List<Chat>, today: java.time.LocalDate, zone: java.time.ZoneId): List<Pair<String, List<Chat>>> = all.groupBy { c -> if (c.star) "Starred" else { val d = java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(c.last).atZone(zone).toLocalDate(), today)
        when { d <= 0 -> "Today"; d == 1L -> "Yesterday"; d < 7 -> "This week"; d < 31 -> "This month"; else -> "Earlier" } } }.toList().sortedBy { ORDER.indexOf(it.first) }
    private val ORDER = listOf("Starred", "Today", "Yesterday", "This week", "This month", "Earlier")
}

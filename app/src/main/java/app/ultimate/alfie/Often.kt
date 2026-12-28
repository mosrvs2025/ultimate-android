package app.ultimate.alfie

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/** What you ask him again and again around this time of day, so it is there before you type it. Only from the chats you keep. Pure. */
object Often {
    /** On so many different days, near this hour. */ const val DAYS = 3
    private const val NEAR = 90
    private val ASKS = Regex("^(?:what|when|where|who|how|why|which|do|does|did|am|is|are|can|could|will|should|was|were|show|tell|start|play|open|read)\\b", RegexOption.IGNORE_CASE)
    private fun key(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), "").replace(Regex("\\s+"), " ").trim().removePrefix("hey ").removePrefix("alfie ")

    fun now(all: List<Chat>, now: Long, z: ZoneId, most: Int = 2): List<String> {
        fun minute(t: Long) = Instant.ofEpochMilli(t).atZone(z).let { it.hour * 60 + it.minute }
        val here = minute(now); val seen = HashMap<String, MutableList<Triple<LocalDate, Boolean, String>>>()
        for (c in all) { if (now - c.last !in 0..60 * 86_400_000L) continue; val near = abs(minute(c.last) - here).let { minOf(it, 1440 - it) } <= NEAR; val day = Instant.ofEpochMilli(c.last).atZone(z).toLocalDate()
            for (l in c.lines) if (l.mine) { val s = l.text.trim(); val k = key(s); if (s.length in 6..60 && '\n' !in s && ASKS.containsMatchIn(k)) seen.getOrPut(k) { ArrayList() } += Triple(day, near, s) } }
        return seen.values.mapNotNull { l -> val near = l.filter { it.second }.map { it.first }.distinct().size; val days = l.map { it.first }.distinct().size
            // Mostly at this hour, not something you ask all day long.
            if (near >= DAYS && near * 5 >= days * 3) near to l.maxBy { it.first }.third else null }.sortedByDescending { it.first }.take(most).map { it.second.replaceFirstChar { c -> c.uppercase() } }
    }
}

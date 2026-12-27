package app.ultimate.alfie

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** A plan someone wrote to you about. [time] is null when they didn't say. */
data class Plan(val what: String, val day: LocalDate, val time: LocalTime? = null, val place: String = "", val bring: String = "", val who: String = "", val key: String = "") {
    /** As he says it. */
    fun line(today: LocalDate): String {
        val d = when (day) { today -> "today"; today.plusDays(1) -> "tomorrow"; else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US).let { if (day.isBefore(today.plusDays(7))) it else "$it, ${day.month.getDisplayName(TextStyle.SHORT, Locale.US)} ${day.dayOfMonth}" } }
        val t = time?.let { " at ${(it.hour + 11) % 12 + 1}${if (it.minute == 0) "" else ":%02d".format(it.minute)} ${if (it.hour < 12) "am" else "pm"}" }.orEmpty()
        return "${if (who.isBlank()) "I saw a plan" else "$who wrote about a plan"}: $what, $d$t." + (if (bring.isBlank()) "" else " Bring: $bring.") + " Put it on your calendar?"
    }
}

/**
 * Finds plans in messages. A quick look first, so the model is only woken for a message that names a day; then the model copies the plan out, and what it
 * says is checked against the message: a time or a place that isn't written there is dropped. Pure. Tried with scripts/brain/know.py.
 */
object PlanTalk {
    const val ASK = "Copy a plan out of a message as: what | day | time | where | bring. Use ? when it isn't said. If there is no plan, say NONE."
    val TURNS = listOf("dinner at moms sunday 5pm dont be late", "Dinner | sunday | 5pm | moms | ?", "lol did you see that video on friday", "NONE", "can we move the call to thurs? bring the numbers", "Call | thurs | ? | ? | the numbers",
        "your haircut with Sam is confirmed for 03/14 at 2:30 PM", "Haircut with Sam | 03/14 | 2:30 PM | ? | ?", "are you around tomorrow", "NONE")
    private val DAYS = mapOf("mon" to 1, "tue" to 2, "wed" to 3, "thu" to 4, "fri" to 5, "sat" to 6, "sun" to 7)
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val DAY = "(?:mon|tues?|wed(?:nes)?|thu(?:rs?)?|fri|sat(?:ur)?|sun)(?:day)?"
    private const val MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val NAMES = Regex("\\b(?:today|tonight|tonite|tomorrow|tmrw|tmr|$DAY|\\d{1,2}/\\d{1,2}|$MONTH\\.? \\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val CODE = Regex("\\b(?:code|otp|verification|passcode|% off|sale|unsubscribe|delivered|shipped|tracking)\\b", RegexOption.IGNORE_CASE)

    /** Whether it is worth waking the model for. */
    fun maybe(said: String): Boolean = said.length in 10..600 && NAMES.containsMatchIn(said) && !CODE.containsMatchIn(said)

    fun read(line: String, said: String, today: LocalDate, who: String = "", key: String = ""): Plan? {
        val p = line.trim().lines().first().split('|').map { it.trim().trim('"', '.').let { s -> if (s == "?" || s == "-" || s.equals("none", true)) "" else s } }; if (p.size < 3 || p[0].length !in 2..80) return null
        val day = day(p[1], today) ?: return null; if (NAMES.findAll(said).none { day(it.value, today) == day || day(it.value, today)?.plusDays(7) == day }) return null
        // Only what is really in the message.
        fun there(s: String) = Regex("[\\p{L}\\p{N}]{3,}").findAll(s).map { it.value.lowercase() }.toList().let { w -> w.isNotEmpty() && w.count { said.contains(it, true) } * 2 >= w.size }
        if (!there(p[0])) return null
        val t = p.getOrElse(2) { "" }; val evening = Regex("\\b(?:tonight|tonite|dinner|evening|drinks|party|movie)\\b", RegexOption.IGNORE_CASE).containsMatchIn(said)
        val time = Regex("\\d{1,2}").find(t)?.value?.takeIf { Regex("(?<!\\d)$it(?!\\d)").containsMatchIn(said) }?.let { time(t, evening) } ?: if (t.equals("noon", true) && said.contains("noon", true)) LocalTime.NOON else null
        return Plan(p[0].replaceFirstChar { it.uppercase() }, day, time, p.getOrElse(3) { "" }.takeIf(::there).orEmpty().take(80), p.getOrElse(4) { "" }.takeIf(::there).orEmpty().take(80), who.take(30), key)
    }

    /** "friday" is the next one, "next friday" said on a Saturday too. Nothing in the past. */
    fun day(s: String, today: LocalDate): LocalDate? {
        val t = s.lowercase(Locale.ROOT)
        if (Regex("\\b(?:today|tonight|tonite)\\b").containsMatchIn(t)) return today
        if (Regex("\\b(?:tomorrow|tmrw|tmr)\\b").containsMatchIn(t)) return today.plusDays(1)
        fun date(m: Int, d: Int) = runCatching { LocalDate.of(today.year, m, d).let { if (it.isBefore(today)) it.plusYears(1) else it } }.getOrNull()?.takeIf { it.isBefore(today.plusDays(300)) }
        Regex("(\\d{1,2})/(\\d{1,2})").find(t)?.let { return date(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        Regex("($MONTH)\\.? (\\d{1,2})").find(t)?.let { return date(MONTHS.indexOf(it.groupValues[1].take(3)) + 1, it.groupValues[2].toInt()) }
        val w = Regex("\\b$DAY\\b").find(t)?.value?.take(3)?.let { DAYS[it] } ?: return null
        val next = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.of(w)))
        // "Next Friday" said early in the week means the one after this week's, to most people; close to it or past it, simply the next.
        return if ("next" in t && next.with(DayOfWeek.MONDAY) == today.with(DayOfWeek.MONDAY)) next.plusDays(7) else next
    }
    /** "7ish" is seven in the evening: few plans are for before eight in the morning. */
    fun time(s: String, evening: Boolean = false): LocalTime? {
        val m = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a|p)?", RegexOption.IGNORE_CASE).find(s) ?: return null
        var h = m.groupValues[1].toInt(); val min = m.groupValues[2].toIntOrNull() ?: 0; val half = m.groupValues[3].lowercase(); if (h > 23 || min > 59) return null
        when { half == "p" -> if (h < 12) h += 12; half == "a" -> if (h == 12) h = 0; h in 1..7 || evening && h in 8..11 -> h += 12 }
        return LocalTime.of(h, min)
    }
}

package app.ultimate.lens

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Something you can do with what the camera read. Nothing happens until you tap it. */
sealed interface Offer {
    val label: String
    /** Joining is Android's own question, with the name shown. [pass] is null for an open network. */
    data class Wifi(val name: String, val pass: String?) : Offer { override val label get() = "Join $name" }
    /** The label shows where it really goes, as a code on a wall can go anywhere. */
    data class Link(val url: String) : Offer { override val label get() = "Open ${host(url)}" }
    data class Call(val number: String) : Offer { override val label get() = "Call $number" }
    data class Mail(val to: String) : Offer { override val label get() = "Email $to" }
    /** A day, with a time if it said one. */
    data class Date(val day: LocalDate, val time: LocalTime?, val title: String) : Offer { override val label get() = "Add to calendar" }
    data class Copy(val text: String) : Offer { override val label get() = "Copy the text" }

    companion object { fun host(url: String) = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').lowercase() }
}

/** Reads offers out of a code or out of plain text. Pure. */
object Offers {
    const val MOST = 4
    private val URL = Regex("(?:https?://|www\\.)[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val MAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")
    private val PHONE = Regex("(?<![\\d.$€£-])(?:\\+?1[ .-]?)?(?:\\(\\d{3}\\) ?|\\d{3}[ .-])\\d{3}[ .-]\\d{4}(?![\\d-])|(?<![\\d+])\\+\\d{1,3}(?:[ .-]?\\d{2,4}){2,5}(?!\\d)")
    private const val MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
    private val NAMED = Regex("\\b($MONTHS)\\.? (\\d{1,2})(?:st|nd|rd|th)?\\b(?:,? (\\d{4}))?|\\b(\\d{1,2})(?:st|nd|rd|th)? (?:of )?($MONTHS)\\b\\.?(?:,? (\\d{4}))?", RegexOption.IGNORE_CASE)
    private val SLASHED = Regex("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?(?![\\d/])")
    private val WEEKDAY = Regex("\\b(?:this |next |on )(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", RegexOption.IGNORE_CASE)
    private val TIME = Regex("(?<![\\d:/$])(\\d{1,2})(?::(\\d{2}))? ?([ap])\\.?m\\b|(?<![\\d:/$])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])|\\b(noon|midnight)\\b", RegexOption.IGNORE_CASE)
    private val NAMES = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** What a QR code or bar code holds. */
    fun code(raw: String): List<Offer> {
        val t = raw.trim(); if (t.isEmpty()) return emptyList()
        return when {
            t.startsWith("WIFI:", true) -> listOfNotNull(wifi(t))
            t.startsWith("tel:", true) -> t.substring(4).filter { it.isDigit() || it in "+ -()" }.takeIf { n -> n.count { it.isDigit() } >= 3 }?.let { listOf(Offer.Call(it)) }.orEmpty()
            t.startsWith("mailto:", true) -> MAIL.find(t)?.let { listOf(Offer.Mail(it.value)) }.orEmpty()
            t.startsWith("http://", true) || t.startsWith("https://", true) -> if (Offer.host(t).isEmpty() || t.any { it.isWhitespace() }) listOf(Offer.Copy(t)) else listOf(Offer.Link(t))
            // Any other kind of address could start another app: it is only shown and copied.
            else -> listOf(Offer.Copy(t))
        }
    }

    /** What plain text on a sign, card or flyer holds, the most useful first. A date must still be to come. */
    fun text(raw: String, now: LocalDateTime): List<Offer> {
        val out = mutableListOf<Offer>()
        date(raw, now)?.let(out::add)
        URL.findAll(raw.replace(MAIL, " ")).map { it.value.trimEnd('.', ',', ')', ';', ':', '!', '?') }.distinct().take(2).forEach { out += Offer.Link(if (it.startsWith("www.", true)) "https://$it" else it) }
        PHONE.findAll(raw).map { it.value.trim() }.distinct().take(2).forEach { out += Offer.Call(it) }
        MAIL.findAll(raw).map { it.value }.distinct().take(2).forEach { out += Offer.Mail(it) }
        return out.take(MOST - 1) + listOfNotNull(raw.trim().takeIf { it.length >= 3 }?.let { Offer.Copy(it) })
    }

    private fun wifi(t: String): Offer.Wifi? {
        val f = HashMap<String, String>(); var i = 5
        while (i < t.length) { val colon = t.indexOf(':', i); if (colon < 0) break
            val key = t.substring(i, colon).uppercase(); val v = StringBuilder(); var j = colon + 1
            while (j < t.length && t[j] != ';') { if (t[j] == '\\' && j + 1 < t.length) j++; v.append(t[j]); j++ }
            if (key !in f) f[key] = v.toString(); i = j + 1; if (i < t.length && t[i] == ';') break }
        val name = f["S"]?.takeIf { it.isNotEmpty() && it.toByteArray().size <= 32 } ?: return null
        val open = f["T"].let { it.isNullOrEmpty() || it.equals("nopass", true) } && f["P"].isNullOrEmpty()
        if (open) return Offer.Wifi(name, null)
        // Android can't be offered the old WEP networks, nor a password of the wrong length.
        if (f["T"]?.uppercase() !in setOf("WPA", "WPA2", "WPA3", "SAE")) return null
        return f["P"]?.takeIf { it.length in 8..63 }?.let { Offer.Wifi(name, it) }
    }

    internal fun date(raw: String, now: LocalDateTime): Offer.Date? {
        val today = now.toLocalDate()
        fun make(y: String?, m: Int, d: Int): LocalDate? = try {
            val year = y?.takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            if (year != null) LocalDate.of(year, m, d) else LocalDate.of(today.year, m, d).let { if (it.isBefore(today)) it.plusYears(1) else it }
        } catch (_: DateTimeException) { null }
        val named = NAMED.findAll(raw).mapNotNull { r -> val g = r.groupValues; val first = g[1].isNotEmpty(); val m = NAMES.indexOf((if (first) g[1] else g[5]).lowercase().take(3)) + 1; make(if (first) g[3] else g[6], m, (if (first) g[2] else g[4]).toInt())?.let { it to r.range } }
        val slashed = SLASHED.findAll(raw).mapNotNull { r -> val g = r.groupValues; make(g[3], g[1].toInt(), g[2].toInt())?.let { it to r.range } }
        val week = WEEKDAY.findAll(raw).map { r -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.valueOf(r.groupValues[1].uppercase()))) to r.range }
        val (day, at) = (named + slashed + week).firstOrNull { (d, _) -> !d.isBefore(today) && d.isBefore(today.plusYears(2)) } ?: return null
        // The time said nearest after the day belongs to it; else the first one anywhere.
        val times = TIME.findAll(raw).mapNotNull { r -> time(r)?.let { it to r.range.first } }.toList()
        val time = (times.firstOrNull { it.second > at.last } ?: times.firstOrNull())?.first
        if (day == today && time != null && time.isBefore(now.toLocalTime())) return null
        // The first line that isn't only the date is what it is about.
        val title = raw.lines().map { it.trim() }.firstOrNull { l -> l.length >= 3 && l.any { it.isLetter() } && NAMED.find(l) == null && WEEKDAY.find(l) == null && !TIME.replace(l, "").trim(' ', '-', '–').isEmpty() }?.take(80) ?: "Event"
        return Offer.Date(day, time, title)
    }
    private fun time(r: MatchResult): LocalTime? { val g = r.groupValues; return when {
        g[6].equals("noon", true) -> LocalTime.NOON
        g[6].equals("midnight", true) -> LocalTime.MIDNIGHT
        g[3].isNotEmpty() -> { val h = g[1].toInt(); val m = g[2].ifEmpty { "0" }.toInt(); if (h !in 1..12 || m > 59) null else LocalTime.of(h % 12 + if (g[3].equals("p", true)) 12 else 0, m) }
        else -> LocalTime.of(g[4].toInt(), g[5].toInt())
    } }
}

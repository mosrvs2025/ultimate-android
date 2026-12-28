package app.ultimate.alfie

import app.ultimate.ask.AskTime
import app.ultimate.ask.AskWhen
import app.ultimate.weather.Weather
import app.ultimate.weather.WeatherTalk
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * What to look up before he answers, worked out by the phone in no time: which days the question is about, back or ahead, whether the sky matters to it,
 * and how your numbers of those days compare. His brain is bad at comparing numbers, so the comparing is done here and he only says it. Pure.
 */
object Lookup {
    private val AHEAD = Regex("\\b(?:will|should|can|could|need to|have to|going to|gonna|next|coming|good (?:day|time)|leave|free|busy|make it|got anything|anything)\\b", RegexOption.IGNORE_CASE)
    private val BACK = Regex("\\b(?:did|was|were|had|slept|walked|went|than|been|last)\\b", RegexOption.IGNORE_CASE)
    private val SKY = Regex("\\b(?:weather|rain\\w*|snow\\w*|storm\\w*|umbrella|cold|hot|warm|wear|dress|jacket|coat|hoodie|boots|outside|outdoors|leave|bike|ride|run|jog|hike|walk|drive|picnic|car wash|carts)\\b", RegexOption.IGNORE_CASE)

    /** The days and stretches a question names, at most three. "Friday" is the next one when it is about what is to come. */
    fun windows(question: String, now: Long, zone: ZoneId): List<AskWhen> {
        val ahead = AHEAD.containsMatchIn(question) && !BACK.containsMatchIn(question); var t = question.lowercase(Locale.ROOT).replace('\u2019', '\''); val out = ArrayList<AskWhen>()
        while (out.size < 3) { val (at, w) = AskTime.find(t, now, zone, ahead) ?: break; if (out.none { it.from == w.from && it.to == w.to }) out += w; t = t.replaceRange(at, "|") }
        return out
    }
    fun sky(question: String) = SKY.containsMatchIn(question)

    /** The finished days in [w]. A night belongs to the day you woke up on. */
    private fun dates(w: AskWhen, zone: ZoneId): ClosedRange<LocalDate> { fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return if (w.label == "last night") d(w.to).let { it..it } else d(w.from)..d(w.to - 1) }
    private fun many(w: AskWhen, zone: ZoneId) = dates(w, zone).let { it.start != it.endInclusive }
    /** What is measured in [w]: the day's own number, or the average of a stretch with at least three days in it. */
    private fun value(m: Measure, w: AskWhen, days: List<DayRow>, zone: ZoneId): Double? { val r = dates(w, zone); val l = days.filter { it.day in r }.mapNotNull { it.values[m] }; return if (many(w, zone)) l.takeIf { it.size >= 3 }?.average() else l.singleOrNull() }
    private fun about(question: String): List<Measure> = Measure.entries.filter { m -> Regex("\\b(?:${m.words}${if (m == Measure.Sleep) "|tired|sleeping" else ""}${if (m == Measure.Steps) "|walked|walking|lazy" else ""})\\b", RegexOption.IGNORE_CASE).containsMatchIn(question) }

    /** Your numbers for the days asked about, against your usual or against each other. */
    fun numbers(question: String, windows: List<AskWhen>, days: List<DayRow>, zone: ZoneId, sees: (NoteKind) -> Boolean): List<Note> {
        val asked = about(question); val out = ArrayList<Note>()
        for (m in asked.ifEmpty { Measure.entries.toList() }) {
            if (!sees(m.kind)) continue; val l = windows.mapNotNull { w -> value(m, w, days, zone)?.let { w to it } }; if (l.isEmpty()) continue
            fun said(w: AskWhen, v: Double) = "${m.say(v)} ${if (many(w, zone)) "a day ${w.label}" else w.label}"
            val name = m.label.replaceFirstChar { it.uppercase() }
            if (l.size > 1) { val (a, b) = l[0] to l[1]; val far = abs(a.second - b.second) >= maxOf(a.second, b.second) * 0.03
                out += Note(m.kind, "$name: ${l.joinToString(", ") { (w, v) -> said(w, v) }}. " + if (far) "That is ${if (a.second > b.second) "more" else "less"} ${a.first.label} than ${b.first.label}" else "That is about the same") }
            else { val (w, v) = l[0]; val r = dates(w, zone); val rest = days.filter { it.day !in r }.mapNotNull { it.values[m] }.sorted(); val usual = rest.takeIf { it.size >= 7 }?.let { it[it.size / 2] }
                out += Note(m.kind, "$name: ${said(w, v)}" + (usual?.let { u -> if (abs(v - u) < u * 0.1) ", about your usual" else ", ${if (v > u) "more" else "less"} than your usual ${m.say(u)}" } ?: "")) }
        }
        return out.take(if (asked.isEmpty()) 5 else 4)
    }

    /** The sky in [w], from the last forecast: how warm, and from when to when it is wet. Null when the forecast doesn't reach that far. */
    fun weather(w: Weather, at: AskWhen, now: Long, zone: ZoneId, f: Boolean, h24: Boolean): Note? {
        val l = w.hours.filter { it.at >= maxOf(at.from, now - Weather.HOUR) && it.at < at.to }.sortedBy { it.at }; if (l.isEmpty() || at.to - at.from > 3 * 86_400_000L) return null
        val clock = { t: Long -> WeatherTalk.clock(t, zone, h24) }; val wet = l.filter { it.air.wet && (it.chance ?: 100) >= 40 }; val spells = ArrayList<MutableList<app.ultimate.weather.Hour>>()
        wet.forEach { h -> if (spells.lastOrNull()?.last()?.let { h.at - it.at <= 2 * Weather.HOUR } == true) spells.last() += h else spells += mutableListOf(h) }
        val low = WeatherTalk.deg(l.minOf { it.c }, f); val high = WeatherTalk.deg(l.maxOf { it.c }, f)
        return Note(NoteKind.Sky, "${at.label.replaceFirstChar { it.uppercase() }}: ${if (low == high) low else "$low to $high"}, " + if (spells.isEmpty()) "dry" else spells.take(3).joinToString(" and ") { s -> "${s.maxBy { it.air.ordinal }.air.word.lowercase()} from ${clock(s.first().at)} to ${clock(s.last().at + Weather.HOUR)}" })
    }
}

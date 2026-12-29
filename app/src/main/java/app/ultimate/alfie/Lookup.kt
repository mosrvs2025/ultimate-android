package app.ultimate.alfie

import app.ultimate.ask.AskTime
import app.ultimate.ask.AskWhen
import app.ultimate.schedule.CalEvent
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

    private val PLAIN = Regex("so|and|ok|okay|hey|then|tell|me|how|what|much|many|long|far|did|do|does|have|had|has|was|were|been|is|are|i|my|the|a|an|of|to|for|on|in|at|with|than|or|vs|and|more|less|fewer|better|worse|longer|time|total|average|number|count|get|got|take|took|taken|make|spend|spent|use|used|using|go|went|many|hours?|minutes?|day|night|per|each|s|" + Measure.entries.joinToString("|") { it.words } + "|sleeping|walked|walking|scrolled|scrolling|listened|listening|watched|watching|focused|played|playing|play")
    private fun long(m: Measure, v: Double): String { val min = if (m.unit == "h") Math.round(v * 60) else if (m.unit == "min") Math.round(v) else return m.say(v); val h = min / 60; val r = min % 60
        return listOfNotNull(if (h > 0) "$h hour${if (h == 1L) "" else "s"}" else null, if (r > 0 || h == 0L) "$r minute${if (r == 1L) "" else "s"}" else null).joinToString(" ") }
    private fun did(m: Measure, v: String) = when (m) { Measure.Sleep -> "slept $v"; Measure.Steps, Measure.Photos -> "took $v"; Measure.Screen -> "were on your phone for $v"; Measure.Pings -> "got $v"; Measure.Music -> "played music and videos for $v"; Measure.Focus -> "focused for $v"; Measure.Driving -> "drove for $v" }

    /** Whether nothing but a number is asked for: one measure, one or two stretches of time, and no word that could mean more, like a name or "why". */
    fun asksNumber(question: String, now: Long, zone: ZoneId): Pair<Measure, List<AskWhen>>? {
        var t = question.lowercase(Locale.ROOT).replace('\u2019', '\''); if (!Regex("\\bhow (?:much|many|long|far|did i sleep)\\b|\\bdid i \\w+ (?:\\w+ )?(?:more|less|fewer|better|worse|longer)\\b").containsMatchIn(t)) return null
        val times = windows(question, now, zone).filter { it.from < now }.take(2); if (times.isEmpty()) return null
        while (true) { val (at, _) = AskTime.find(t, now, zone) ?: break; t = t.replaceRange(at, " ") }
        if (!Regex("[a-z']+|\\d+").findAll(t).all { PLAIN.matches(it.value.replace("'", "")) }) return null
        // "How long did I sleep" is about sleep; "walk in the car" is about two things.
        return about(question).singleOrNull()?.let { it to times }
    }
    /** The answer to a plain question for a number, in the phone's own words: his brain gets numbers wrong, or talks around them. */
    fun lead(question: String, days: List<DayRow>, now: Long, zone: ZoneId, sees: (NoteKind) -> Boolean): Pair<String, Note>? {
        val (m, times) = asksNumber(question, now, zone) ?: return null; if (!sees(m.kind)) return null
        val l = times.map { w -> w to (value(m, w, days, zone) ?: return null) }; val note = numbers(question, times, days, zone, sees).firstOrNull() ?: return null
        fun each(w: AskWhen) = if (many(w, zone)) (if (m == Measure.Sleep) " a night " else " a day ") + w.label else " " + w.label
        // Today isn't over: no comparing with whole days.
        val open = m != Measure.Sleep && l.any { (w, _) -> dates(w, zone).let { it.endInclusive >= Instant.ofEpochMilli(now).atZone(zone).toLocalDate() } && !many(w, zone) }
        val (w, v) = l[0]; val first = "You ${did(m, long(m, v))}${each(w)}"
        if (l.size > 1) { val (x, y) = l[1]; val same = abs(v - y) < maxOf(v, y) * 0.03
            return "$first and ${long(m, y)}${each(x)}" + (if (open) ", and today isn't over" else if (same) ", so about the same" else ", so ${if (v > y) "more" else "less"} ${w.label}") + "." to note }
        if (open) return "$first so far." to note.copy(text = note.text.substringBefore(", "+"more than").substringBefore(", less than").substringBefore(", about your"))
        val r = dates(w, zone); val rest = days.filter { it.day !in r }.mapNotNull { it.values[m] }.sorted(); val usual = rest.takeIf { it.size >= 7 }?.let { it[it.size / 2] }
        return first + (usual?.let { u -> if (abs(v - u) < u * 0.1) ", about your usual" else ", ${if (v > u) "more" else "less"} than your usual ${long(m, u)}" } ?: "") + "." to note
    }

    /** What is on in [at], when you are free around it, and whether it is wet as each thing starts: he puts two facts together badly, so they come joined. [l] is what the calendar has there. */
    fun plans(l: List<CalEvent>, at: AskWhen, sky: Weather?, now: Long, zone: ZoneId, h24: Boolean): Note {
        val head = at.label.replaceFirstChar { it.uppercase() }; if (l.isEmpty()) return Note(NoteKind.Plans, "$head: nothing on the calendar"); val one = at.to - at.from <= 25 * Weather.HOUR
        val clock = { t: Long -> (if (one) "" else Instant.ofEpochMilli(t).atZone(zone).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.US) + " ") + WeatherTalk.clock(t, zone, h24) }; val name = { e: CalEvent -> e.title.ifBlank { "Busy" }.take(60) }
        val all = l.sortedBy { it.startMs }.take(6); val timed = all.filter { !it.allDay }; val out = StringBuilder("$head: " + all.joinToString("; ") { if (it.allDay) name(it) + ", all day" else "${name(it)}, ${clock(it.startMs)} to ${WeatherTalk.clock(it.endMs, zone, h24)}" })
        // Free hours between eight in the morning and ten at night, of an hour or more.
        if (one && timed.isNotEmpty() && l.size <= 6) { val d = Instant.ofEpochMilli(at.from).atZone(zone).toLocalDate(); fun hour(h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
            var t = maxOf(at.from, hour(8), now); val end = minOf(at.to, hour(22)); val free = ArrayList<String>()
            for (e in timed) { if (minOf(e.startMs, end) - t >= Weather.HOUR) free += if (free.isEmpty() && e === timed.first()) "before ${clock(e.startMs)}" else "${clock(t)} to ${clock(e.startMs)}"; t = maxOf(t, e.endMs) }
            if (end - t >= Weather.HOUR) free += "after ${clock(t)}"; if (free.isNotEmpty()) out.append(". Free ${free.joinToString(", ")}") }
        val wet = sky?.let { w -> timed.filter { it.startMs > now }.take(3).mapNotNull { e -> w.hours.minByOrNull { abs(it.at - e.startMs) }?.takeIf { abs(it.at - e.startMs) <= Weather.HOUR }?.let { h -> name(e) to (h.air.wet && (h.chance ?: 100) >= 40) } } }.orEmpty()
        if (wet.isNotEmpty()) out.append(". " + wet.joinToString(", ") { (n, y) -> if (y) "it is wet when $n starts" else "it is dry when $n starts" }.replaceFirstChar { it.uppercase() })
        return Note(NoteKind.Plans, out.toString())
    }

    /** Goes behind the notes when they are about a day still to come. Tried with scripts/brain/looks.py: without it he says he doesn't know, with the answer in front of him. */
    const val COMING = "\nThis is about a day to come. Start with what the notes say is on that day and the weather, with the times, then say what that means for the question. Never say you don't know when the calendar or the weather note is about that day."

    /** The sky in [w], from the last forecast: how warm, and from when to when it is wet. Null when the forecast doesn't reach that far. */
    fun weather(w: Weather, at: AskWhen, now: Long, zone: ZoneId, f: Boolean, h24: Boolean): Note? {
        val l = w.hours.filter { it.at >= maxOf(at.from, now - Weather.HOUR) && it.at < at.to }.sortedBy { it.at }; if (l.isEmpty() || at.to - at.from > 3 * 86_400_000L) return null
        val clock = { t: Long -> WeatherTalk.clock(t, zone, h24) }; val wet = l.filter { it.air.wet && (it.chance ?: 100) >= 40 }; val spells = ArrayList<MutableList<app.ultimate.weather.Hour>>()
        wet.forEach { h -> if (spells.lastOrNull()?.last()?.let { h.at - it.at <= 2 * Weather.HOUR } == true) spells.last() += h else spells += mutableListOf(h) }
        val low = WeatherTalk.deg(l.minOf { it.c }, f); val high = WeatherTalk.deg(l.maxOf { it.c }, f)
        return Note(NoteKind.Sky, "${at.label.replaceFirstChar { it.uppercase() }}: ${if (low == high) low else "$low to $high"}, " + if (spells.isEmpty()) "dry" else spells.take(3).joinToString(" and ") { s -> "${s.maxBy { it.air.ordinal }.air.word.lowercase()} from ${clock(s.first().at)} to ${clock(s.last().at + Weather.HOUR)}" })
    }
}

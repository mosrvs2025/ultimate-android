package app.ultimate.timeline

import app.ultimate.drive.Trip
import app.ultimate.drive.TripLog
import app.ultimate.drive.TripText
import app.ultimate.health.HealthDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import java.util.TimeZone
import kotlin.math.abs

/** Which part of the report a finding belongs in. */
enum class Theme(val title: String) {
    Links("What goes together"), Changes("What's changing"), Nights("Your nights"), Attention("Your attention"), Making("What you make"), Road("On the road"), Body("Your body")
}

/** A finding that took more than counting: [finding] says it, [theme] is where it goes; [health] and [drives] mark what came from those, so they can be left out. */
data class Deep(val theme: Theme, val finding: Finding, val health: Boolean = false, val drives: Boolean = false)

/**
 * Reads the records across each other and over time: what goes with what, what changed, what a night looks like, what stood out. Pure.
 *
 * Rules it keeps: nothing is said without enough days behind it; a link between two things is only said when shuffling the days at random
 * almost never makes one as strong; and it says they went together, never that one caused the other.
 */
object DeepFindings {
    private const val H = 3_600_000L; private const val D = 24 * H
    /** A night belongs to the day it started: 2 am is still yesterday. */
    private const val TURN = 5 * H

    /** Links need this many days on each side, this rare a coincidence, and a difference worth knowing. */
    private const val SIDE = 7; private const val CHANCE = 0.01
    /** Stricter for links: a dozen pairs are tried, so each must be rarer still for a fluke to be unlikely among all of them. */
    private const val LINK = 0.004; private const val WORTH = 0.12

    fun find(all: List<Moment>, health: List<HealthDay>, trips: List<Trip>, now: Long, days: Int = 30, mph: Boolean = true, zone: TimeZone = TimeZone.getDefault()): List<Deep> {
        val from = now - days * D
        val m = all.filter { it.at in from..now }; val t = trips.filter { it.startMs in from..now }
        val today = TimelineMath.dayOf(now, zone); val h = health.filter { it.day in today - days..today }
        return buildList {
            addAll(links(m, h, t, now, zone)); addAll(changes(m, now, days, zone)); standout(m, now, zone)?.let(::add)
            addAll(nights(m, h, zone)); addAll(attention(m, zone)); addAll(making(m)); addAll(road(m, t, mph, zone)); addAll(body(h, zone))
        }
    }

    private fun night(at: Long, zone: TimeZone) = TimelineMath.dayOf(at - TURN, zone)
    private fun mins(ms: Long) = if (ms >= H) "${ms / H}h ${ms / 60_000 % 60}m" else "${ms / 60_000} min"
    private fun day(d: Long, zone: TimeZone) = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).apply { timeZone = zone }.format(Date(TimelineMath.startOf(d, zone) + 12 * H))
    /** 0 is midnight; a night runs past 24. */
    fun clock(minutes: Int): String { val x = Math.floorMod(minutes, 1440); return "%d:%02d%s".format(Locale.US, (x / 60 % 12).let { if (it == 0) 12 else it }, x % 60, if (x < 720) "am" else "pm") }
    private fun minuteOf(at: Long, zone: TimeZone) = (Math.floorMod(at + zone.getOffset(at), D) / 60_000).toInt()
    private fun median(v: List<Double>) = v.sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
    private fun played(m: List<Moment>) = m.filter { it.source == Source.Watched && it.end > it.at }
    /** Your own camera's pictures, not ones apps saved. */
    fun camera(m: Moment) = m.source == Source.Photo && (m.app.equals("Camera", true) || m.app.isBlank() && m.title.equals("Camera", true))

    // ---- what goes with what

    private class Measure(val name: String, val of: Map<Long, Double>, val show: (Double) -> String)

    /** The chance that days in random order show a gap at least as big as the real one. The same data always gives the same answer. */
    fun chance(low: List<Double>, high: List<Double>, rounds: Int = 4_000): Double {
        val gap = abs(high.average() - low.average()); val pool = (low + high).toDoubleArray(); val r = Random(7); var hits = 0
        repeat(rounds) {
            for (i in pool.size - 1 downTo 1) { val j = r.nextInt(i + 1); val x = pool[i]; pool[i] = pool[j]; pool[j] = x }
            var a = 0.0; for (i in low.indices) a += pool[i]; var b = 0.0; for (i in low.size until pool.size) b += pool[i]
            if (abs(b / high.size - a / low.size) >= gap - 1e-9) hits++
        }
        return (hits + 1.0) / (rounds + 1)
    }

    private fun links(m: List<Moment>, h: List<HealthDay>, trips: List<Trip>, now: Long, zone: TimeZone): List<Deep> {
        val today = TimelineMath.dayOf(now, zone)
        // Today isn't over, so it can't be compared with whole days.
        val per = m.groupBy { TimelineMath.dayOf(it.at, zone) }.filterKeys { it < today }
        fun count(f: (Moment) -> Boolean): Map<Long, Double> = per.mapValues { (_, l) -> l.count(f).toDouble() }.takeIf { x -> x.values.any { it > 0 } }.orEmpty()
        val whole = h.filter { it.day < today }
        val n = { v: Double -> "%,d".format(Locale.getDefault(), Math.round(v)) }; val time = { v: Double -> mins((v * 60_000).toLong()) }
        val steps = Measure("steps", whole.mapNotNull { d -> d.steps?.takeIf { it > 0 }?.let { d.day to it.toDouble() } }.toMap()) { "${n(it)} steps" }
        val sleep = Measure("sleep", h.mapNotNull { d -> d.sleepMin?.takeIf { it > 0 }?.let { d.day to it.toDouble() } }.toMap(), time)
        val rest = Measure("resting heart rate", h.mapNotNull { d -> d.restingHr?.takeIf { it > 0 }?.let { d.day to it.toDouble() } }.toMap()) { "${n(it)} bpm" }
        val watch = Measure("watching and listening", per.mapValues { (_, l) -> played(l).sumOf { it.end - it.at } / 60_000.0 }.takeIf { x -> x.values.any { it > 0 } }.orEmpty(), time)
        val notes = Measure("notifications", count { it.source == Source.Notification }) { "${n(it)} notifications" }
        val shots = Measure("screenshots", count { it.source == Source.Screenshot }) { "${n(it)} screenshots" }
        val copies = Measure("copies", count { it.source == Source.Clip }) { "${n(it)} copies" }
        val photos = Measure("photos", count(::camera)) { "${n(it)} photos" }
        val smooth = Measure("smoothness", trips.groupBy { TimelineMath.dayOf(it.startMs, zone) }.mapValues { (_, t) -> t.map { it.smoothness }.average() }) { "${n(it)} out of 100" }
        // When the night before ended, as minutes after 9 pm, keyed by the day that followed.
        val late = Measure("late", played(m).filter { night(it.end, zone) < night(now, zone) }.groupBy { night(it.end, zone) + 1 }.mapNotNull { (d, l) ->
            l.maxOf { it.end }.let { e -> (minuteOf(e, zone) - 21 * 60).let { if (it < -16 * 60) it + 1440 else it } }.takeIf { it in 0..8 * 60 }?.let { d to it.toDouble() } }.toMap()) { clock(21 * 60 + it.toInt()) }

        class Ask(val x: Measure, val y: Measure, val high: (String) -> String, val healthy: Boolean = true, val drive: Boolean = false, val verb: (Boolean) -> String)
        fun more(a: String, b: String) = { up: Boolean -> if (up) a else b }
        val asks = listOf(
            Ask(late, sleep, { "On nights you were still playing something past $it" }, verb = more("you slept longer", "you slept less")),
            Ask(sleep, steps, { "After more than $it of sleep" }, verb = more("you walked more", "you walked less")),
            Ask(late, steps, { "The day after you were still playing something past $it" }, verb = more("you walked more", "you walked less")),
            Ask(late, rest, { "The day after you were still playing something past $it" }, verb = more("your resting heart rate was higher", "your resting heart rate was lower")),
            Ask(sleep, watch, { "After more than $it of sleep" }, verb = more("you watched and listened more", "you watched and listened less")),
            Ask(sleep, shots, { "After more than $it of sleep" }, verb = more("you took more screenshots", "you took fewer screenshots")),
            Ask(sleep, smooth, { "After more than $it of sleep" }, drive = true, verb = more("you drove more smoothly", "you drove less smoothly")),
            Ask(watch, steps, { "On days with more than $it of watching and listening" }, verb = more("you walked more", "you walked less")),
            Ask(photos, steps, { "On days with more than $it" }, verb = more("you walked more", "you walked less")),
            Ask(notes, steps, { "On days with more than $it" }, verb = more("you walked more", "you walked less")),
            Ask(shots, copies, { "On days with more than $it" }, healthy = false, verb = more("you copied more", "you copied less")),
            Ask(shots, watch, { "On days with more than $it" }, healthy = false, verb = more("you watched and listened more", "you watched and listened less")),
        )
        return asks.mapNotNull { a ->
            val days = a.x.of.keys.intersect(a.y.of.keys); if (days.size < 2 * SIDE) return@mapNotNull null
            val mid = median(days.map { a.x.of[it]!! }); val (hi, lo) = days.partition { a.x.of[it]!! > mid }
            if (hi.size < SIDE || lo.size < SIDE) return@mapNotNull null
            val up = hi.map { a.y.of[it]!! }; val down = lo.map { a.y.of[it]!! }; val u = up.average(); val v = down.average()
            // A resting pulse moves little, so two beats count; anything else needs a clear share.
            if (if (a.y === rest) abs(u - v) < 2 else abs(u - v) < WORTH * maxOf(u, v)) return@mapNotNull null
            val p = chance(down, up); if (p > LINK) return@mapNotNull null
            Triple(p, a, Deep(Theme.Links, Finding("${a.high(a.x.show(mid))}, ${a.verb(u > v)}: ${a.y.show(u)} against ${a.y.show(v)}, over ${days.size} days."), health = a.healthy, drives = a.drive))
        }.sortedBy { it.first }.let { found ->
            // Late nights, short sleep, few steps: one story, not six. Each thing starts one sentence and ends one at most.
            val from = HashSet<Measure>(); val to = HashSet<Measure>()
            found.filter { (_, a, _) -> if (a.x in from || a.y in to) false else { from += a.x; to += a.y; true } }.map { it.third }.take(4)
        }
    }

    // ---- what is changing

    private fun changes(m: List<Moment>, now: Long, days: Int, zone: TimeZone): List<Deep> = buildList {
        val today = TimelineMath.dayOf(now, zone); val half = days / 2
        val recent = today - half until today; val earlier = today - 2 * half until today - half
        fun compare(source: Source, what: String, list: List<Moment>, value: (List<Moment>) -> Double, show: (Double) -> String) {
            val by = list.groupBy { TimelineMath.dayOf(it.at, zone) }
            // The records must reach back over both halves, or a late start would read as a rise.
            val first = by.keys.minOrNull() ?: return; if (first > earlier.first + 2) return
            val a = earlier.map { value(by[it].orEmpty()) }; val b = recent.map { value(by[it].orEmpty()) }; val x = a.average(); val y = b.average()
            if (maxOf(x, y) < 1 || minOf(x, y) <= 0 || abs(y - x) / x < 0.25 || chance(a, b) > CHANCE) return
            add(Deep(Theme.Changes, Finding("$what ${if (y > x) "up" else "down"} ${Math.round(abs(y - x) / x * 100)}% in the last $half days: ${show(y)} a day, against ${show(x)} before.", source)))
        }
        val n = { v: Double -> if (v < 10) "%.1f".format(Locale.US, v) else "${Math.round(v)}" }
        compare(Source.Notification, "Notifications are", m.filter { it.source == Source.Notification }, { it.size.toDouble() }, n)
        compare(Source.Watched, "Watching and listening is", played(m), { l -> l.sumOf { it.end - it.at } / 60_000.0 }) { mins((it * 60_000).toLong()) }
        compare(Source.Screenshot, "Screenshots are", m.filter { it.source == Source.Screenshot }, { it.size.toDouble() }, n)
        compare(Source.Photo, "Photos are", m.filter(::camera), { it.size.toDouble() }, n)
        compare(Source.Clip, "Copying things is", m.filter { it.source == Source.Clip }, { it.size.toDouble() }, n)

        // Channels that arrived or went.
        val by = played(m).filter { it.detail.isNotBlank() }.groupBy { it.detail }
        if ((played(m).minOfOrNull { TimelineMath.dayOf(it.at, zone) } ?: today) <= earlier.first + 2) {
            fun ms(l: List<Moment>, r: LongRange) = l.filter { TimelineMath.dayOf(it.at, zone) in r }.sumOf { it.end - it.at }
            val fresh = by.filter { (_, l) -> ms(l, earlier) == 0L && l.map { TimelineMath.dayOf(it.at, zone) }.distinct().size >= 3 && ms(l, recent) >= H }.maxByOrNull { ms(it.value, recent) }
            val gone = by.filter { (_, l) -> ms(l, recent) == 0L && l.map { TimelineMath.dayOf(it.at, zone) }.distinct().size >= 3 && ms(l, earlier) >= H }.maxByOrNull { ms(it.value, earlier) }
            fresh?.let { add(Deep(Theme.Changes, Finding("New for you: ${it.key}. Nothing before ${day(TimelineMath.dayOf(it.value.minOf { x -> x.at }, zone), zone)}, and ${mins(ms(it.value, recent))} since.", Source.Watched, it.key))) }
            gone?.let { add(Deep(Theme.Changes, Finding("You've dropped ${it.key}: ${mins(ms(it.value, earlier))} earlier, nothing in the last $half days.", Source.Watched, it.key))) }
        }
    }

    /** The day least like the others, by the one thing that made it so. */
    private fun standout(m: List<Moment>, now: Long, zone: TimeZone): Deep? {
        val today = TimelineMath.dayOf(now, zone)
        class Odd(val day: Long, val score: Double, val text: String, val source: Source)
        fun look(source: Source, list: List<Moment>, least: Double, value: (List<Moment>) -> Double, show: (Double) -> String): Odd? {
            val by = list.groupBy { TimelineMath.dayOf(it.at, zone) }.filterKeys { it < today }.mapValues { value(it.value) }; if (by.size < 10) return null
            val mid = median(by.values.toList()); val spread = median(by.values.map { abs(it - mid) }).coerceAtLeast(mid * 0.15).coerceAtLeast(1.0)
            val (d, v) = by.maxByOrNull { it.value }!!; val score = (v - mid) / spread
            return if (v >= least && score >= 5 && v >= mid * 2) Odd(d, score, "${show(v)}, against ${show(mid)} on a usual day", source) else null
        }
        val top = listOfNotNull(
            look(Source.Notification, m.filter { it.source == Source.Notification }, 100.0, { it.size.toDouble() }) { "${Math.round(it)} notifications" },
            look(Source.Screenshot, m.filter { it.source == Source.Screenshot }, 15.0, { it.size.toDouble() }) { "${Math.round(it)} screenshots" },
            look(Source.Photo, m.filter(::camera), 20.0, { it.size.toDouble() }) { "${Math.round(it)} photos" },
            look(Source.Clip, m.filter { it.source == Source.Clip }, 15.0, { it.size.toDouble() }) { "${Math.round(it)} copies" },
            look(Source.Watched, played(m), 180.0, { l -> l.sumOf { it.end - it.at } / 60_000.0 }) { mins((it * 60_000).toLong()) + " of watching and listening" },
        ).maxByOrNull { it.score } ?: return null
        return Deep(Theme.Changes, Finding("Your most unusual day was ${day(top.day, zone)}: ${top.text}.", top.source, day = top.day))
    }

    // ---- nights

    private fun nights(m: List<Moment>, h: List<HealthDay>, zone: TimeZone): List<Deep> = buildList {
        val p = played(m)
        fun late(at: Long) = minuteOf(at, zone).let { it >= 22 * 60 || it < 5 * 60 }
        // The last thing playing each night.
        val last = p.filter { late(it.end) }.groupBy { night(it.end, zone) }.mapValues { (_, l) -> l.maxBy { it.end } }.values
        if (last.size >= 7) {
            val at = median(last.map { (minuteOf(it.end, zone) - 21 * 60).let { x -> if (x < 0) x + 1440 else x }.toDouble() }).toInt() + 21 * 60
            val app = last.groupingBy { it.app }.eachCount().maxByOrNull { it.value }!!
            val who = last.filter { it.app == app.key && it.detail.isNotBlank() }.groupingBy { it.detail }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 3 }
            add(Deep(Theme.Nights, Finding("The last thing you play at night is usually on ${app.key} (${app.value} of ${last.size} nights)${who?.let { ", most often ${it.key}" }.orEmpty()}. It stops at about ${clock(at)}.", Source.Watched, app.key)))
        }
        // Who belongs to the small hours.
        fun small(x: Moment) = minuteOf(x.at, zone) < 5 * 60
        val all = p.sumOf { it.end - it.at }; val nightShare = if (all > 0) p.filter(::small).sumOf { it.end - it.at }.toDouble() / all else 0.0
        p.filter { it.detail.isNotBlank() }.groupBy { it.detail }.mapNotNull { (who, l) ->
            val total = l.sumOf { it.end - it.at }; val share = l.filter(::small).sumOf { it.end - it.at }.toDouble() / total
            if (l.filter(::small).map { night(it.at, zone) }.distinct().size >= 4 && total >= H && share >= 0.6 && share >= nightShare * 1.5) Triple(who, share, total) else null
        }.maxByOrNull { it.third }?.let { (who, share, _) -> add(Deep(Theme.Nights, Finding("$who is a night thing: ${Math.round(share * 100)}% of it plays between midnight and 5am.", Source.Watched, who))) }
        // What reaches the phone while most people sleep.
        val notes = m.filter { it.source == Source.Notification }; val wee = notes.filter { minuteOf(it.at, zone) in 0 until 5 * 60 }; val nights = wee.map { TimelineMath.dayOf(it.at, zone) }.distinct().size
        if (nights >= 7 && wee.size >= nights * 5) wee.groupingBy { it.app }.eachCount().maxByOrNull { it.value }!!.let { top ->
            add(Deep(Theme.Nights, Finding("About ${wee.size / nights} notifications a night arrive between midnight and 5am. ${top.key} sends the most (${Math.round(top.value * 100.0 / wee.size)}%).", Source.Notification, top.key, lateNight = true, behind = TimelineMath.behind(wee.filter { it.app == top.key }, zone)))) }
        val slept = h.mapNotNull { it.sleepMin?.takeIf { x -> x > 0 } }
        if (slept.size >= 7) { val short = slept.count { it < 6 * 60 }
            add(Deep(Theme.Nights, Finding("Your watch or phone recorded ${mins((slept.average() * 60_000).toLong())} of sleep a night" + (if (short > 0) ", and less than 6 hours on $short of ${slept.size} nights." else ".")), health = true)) }
    }

    // ---- attention

    private fun attention(m: List<Moment>, zone: TimeZone): List<Deep> = buildList {
        val notes = m.filter { it.source == Source.Notification }
        if (notes.size >= 200) {
            val by = notes.groupingBy { it.app }.eachCount().entries.sortedByDescending { it.value }; val three = by.take(3); val share = three.sumOf { it.value } * 100 / notes.size
            if (by.size >= 6 && share >= 40) add(Deep(Theme.Attention, Finding("${three.joinToString(", ") { it.key }.replaceAfterLast(", ", "and " + three.last().key).replace(", and", " and")} send $share% of your notifications. ${by.size - 3} other apps share the rest.", Source.Notification, three[0].key,
                behind = three.mapNotNull { a -> TimelineMath.behind(notes.filter { it.app == a.key }, zone)?.let { "${a.key}: ${it.replaceFirstChar(Char::lowercase)}" } }.joinToString("\n").ifEmpty { null })))
            // One notice that keeps coming back is usually a setting away from quiet.
            notes.filter { it.title.isNotBlank() }.groupingBy { it.app to it.title }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 60 }?.let { (k, n) ->
                add(Deep(Theme.Attention, Finding("One ${k.first} notification has come back $n times with the same title. Switching off that one kind would quiet the most.", Source.Notification, k.first, behind = "It says \u201c${k.second.take(80)}\u201d"))) }
        }
        // Long stretches: things playing with no more than ten minutes between them.
        val runs = ArrayList<MutableList<Moment>>()
        played(m).sortedBy { it.at }.forEach { x -> val r = runs.lastOrNull(); if (r != null && x.at - r.maxOf { it.end } <= 10 * 60_000L) r += x else runs += mutableListOf(x) }
        fun span(r: List<Moment>) = r.maxOf { it.end } - r.first().at
        val long = runs.filter { span(it) >= 2 * H }
        runs.maxByOrNull(::span)?.takeIf { span(it) >= 2 * H }?.let { r ->
            val app = r.groupBy { it.app }.maxByOrNull { (_, l) -> l.sumOf { it.end - it.at } }!!.key; val d = TimelineMath.dayOf(r.first().at, zone)
            add(Deep(Theme.Attention, Finding("Your longest run was ${mins(span(r))} on ${day(d, zone)}, from ${clock(minuteOf(r.first().at, zone))}, mostly $app." + if (long.size >= 3) " You had ${long.size} runs over two hours." else "", Source.Watched, day = d))) }
        // Something that belongs to one day of the week.
        played(m).filter { it.detail.isNotBlank() }.groupBy { it.detail }.mapNotNull { (who, l) ->
            val days = l.map { TimelineMath.dayOf(it.at, zone) }.distinct(); if (days.size < 4) return@mapNotNull null
            val top = days.groupingBy { Math.floorMod(it + 4, 7L).toInt() }.eachCount().maxByOrNull { it.value }!!
            if (top.value >= 3 && top.value * 10 >= days.size * 6) Triple(who, top, days.size) else null
        }.maxByOrNull { it.second.value }?.let { (who, top, n) -> add(Deep(Theme.Attention, Finding("$who is mostly a ${java.text.DateFormatSymbols.getInstance().weekdays[top.key + 1]} habit: ${top.value} of the $n days you played it.", Source.Watched, who))) }
    }

    // ---- making

    private fun making(m: List<Moment>): List<Deep> = buildList {
        val p = played(m); val shots = m.filter { it.source == Source.Screenshot }
        val during = shots.mapNotNull { s -> p.firstOrNull { s.at in it.at..it.end }?.app }
        during.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 8 && it.value * 5 >= shots.size }?.let { add(Deep(Theme.Making, Finding("${it.value} of your ${shots.size} screenshots were taken while ${it.key} was playing.", Source.Screenshot))) }
        val saved = m.filter { it.source == Source.Photo && !camera(it) }; val taken = m.count(::camera)
        if (saved.size >= 10) saved.groupingBy { it.app.ifBlank { it.title } }.eachCount().maxByOrNull { it.value }!!.let { top ->
            add(Deep(Theme.Making, Finding("${saved.size} pictures were saved by apps, most in ${top.key} (${top.value})" + if (taken > 0) ". Your own camera took $taken." else ".", Source.Photo, top.key))) }
        // Copies come in bursts when you are working on something.
        val clips = m.filter { it.source == Source.Clip }.sortedBy { it.at }
        val bursts = ArrayList<MutableList<Moment>>(); clips.forEach { c -> val b = bursts.lastOrNull(); if (b != null && c.at - b.last().at <= 15 * 60_000L) b += c else bursts += mutableListOf(c) }
        val big = bursts.filter { it.size >= 5 }
        if (big.size >= 3) add(Deep(Theme.Making, Finding("You copy in bursts: ${big.sumOf { it.size } * 100 / clips.size}% of what you copied came in ${big.size} sessions, the biggest with ${big.maxOf { it.size }} in ${mins((big.maxBy { it.size }).let { it.last().at - it.first().at }.coerceAtLeast(60_000))}.", Source.Clip)))
    }

    // ---- the road

    private fun road(m: List<Moment>, t: List<Trip>, mph: Boolean, zone: TimeZone): List<Deep> = buildList {
        if (t.size < 3) return@buildList
        fun say(text: String) = add(Deep(Theme.Road, Finding(text), drives = true))
        say("${t.size} recorded drives: ${TripText.distance(t.sumOf { it.distanceM }, mph)} in ${TripText.duration(t.sumOf { it.durationMs })}, ${t.sumOf { it.stoppedMs }.let { s -> (s * 100 / t.sumOf { it.durationMs }.coerceAtLeast(1)).toInt() }}% of it standing still.")
        val hours = t.groupingBy { minuteOf(it.startMs, zone) / 60 }.eachCount().maxByOrNull { it.value }!!
        if (t.size >= 5 && hours.value * 3 >= t.size) say("You set off most often between ${clock(hours.key * 60)} and ${clock(hours.key * 60 + 60)} (${hours.value} of ${t.size} drives).")
        // The same place, without saying where.
        val ends = ArrayList<MutableList<Pair<Double, Double>>>()
        t.mapNotNull { it.route.lastOrNull() }.forEach { e -> (ends.firstOrNull { TripLog.metres(it[0].first, it[0].second, e.first, e.second) <= 250 })?.add(e) ?: ends.add(mutableListOf(e)) }
        if (t.size >= 5) ends.maxBy { it.size }.takeIf { it.size >= 3 }?.let { say(if (ends.size == 1) "All ${t.size} drives ended at the same place." else "${it.size} of ${t.size} drives ended at the same place, out of ${ends.size} places in all.") }
        val heard = HashMap<String, Long>()
        played(m).forEach { p -> t.forEach { d -> (minOf(p.end, d.endMs) - maxOf(p.at, d.startMs)).takeIf { it > 0 }?.let { heard.merge(p.detail.ifBlank { p.app }, it, Long::plus) } } }
        heard.maxByOrNull { it.value }?.takeIf { it.value >= 20 * 60_000L }?.let { say("On the road you mostly play ${it.key} (${mins(it.value)}).") }
        val a = t.sortedBy { it.startMs }; if (a.size >= 8) { val x = a.take(a.size / 2).map { it.smoothness.toDouble() }; val y = a.takeLast(a.size / 2).map { it.smoothness.toDouble() }
            if (abs(y.average() - x.average()) >= 8 && chance(x, y) <= 0.05) say("Your driving has got ${if (y.average() > x.average()) "smoother" else "rougher"}: ${Math.round(y.average())} out of 100 lately, against ${Math.round(x.average())} before.") }
    }

    // ---- the body

    private fun body(h: List<HealthDay>, zone: TimeZone): List<Deep> = buildList {
        val steps = h.dropLast(1).filter { (it.steps ?: 0) > 0 }
        if (steps.size >= 7) {
            val best = steps.maxBy { it.steps!! }
            add(Deep(Theme.Body, Finding("You walk about ${"%,d".format(Locale.getDefault(), Math.round(steps.map { it.steps!! }.average()))} steps a day. Your best was ${day(best.day, zone)}, with ${"%,d".format(Locale.getDefault(), best.steps)}.", day = best.day), health = true))
            val by = steps.groupBy { Math.floorMod(it.day + 4, 7L).toInt() }.filter { it.value.size >= 2 }.mapValues { (_, l) -> l.map { it.steps!! }.average() }
            if (by.size == 7) { val top = by.maxBy { it.value }; val low = by.minBy { it.value }; val names = java.text.DateFormatSymbols.getInstance().weekdays
                if (top.value >= low.value * 1.5) add(Deep(Theme.Body, Finding("${names[top.key + 1]} is your most active day and ${names[low.key + 1]} the least (${"%,d".format(Locale.getDefault(), Math.round(top.value))} steps against ${"%,d".format(Locale.getDefault(), Math.round(low.value))})."), health = true)) }
        }
        val rest = h.mapNotNull { it.restingHr?.takeIf { x -> x > 0 } }
        if (rest.size >= 7) add(Deep(Theme.Body, Finding("Your resting heart rate was between ${rest.min()} and ${rest.max()} bpm, ${Math.round(rest.average())} on average."), health = true))
    }
}

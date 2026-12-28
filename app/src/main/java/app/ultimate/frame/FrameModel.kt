package app.ultimate.frame

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** One picture on the frame. [taken] is when it was taken, 0 when it doesn't say; [from] is the device that sent it. */
data class FramePic(val name: String, val added: Long, val taken: Long = 0, val from: String? = null)

/** What the frame shows next: a picture, or the sky outside, or your month in stars. */
sealed interface Slide { data class Pic(val pic: FramePic) : Slide; data object Sky : Slide; data object Stars : Slide }

/** What the frame may show besides pictures. Your stars are only ever dots: a frame is for everyone in the room. */
data class FrameLook(val seconds: Int = 20, val sky: Boolean = true, val stars: Boolean = false, val clock: Boolean = true)

/** Which picture comes when, and what it says. Pure. */
object FramePlan {
    val PACES = listOf(10, 20, 60, 300)
    const val MOST = 300
    /** For this long a picture that was just sent goes first. */
    const val FRESH = 60 * 60_000L

    /** Years since that day, when today is its day. The 29th of February has its day on the 28th in other years. */
    fun yearsAgo(p: FramePic, today: LocalDate, zone: ZoneId): Int? { if (p.taken <= 0) return null; val d = Instant.ofEpochMilli(p.taken).atZone(zone).toLocalDate(); val n = today.year - d.year; return n.takeIf { it > 0 && d.plusYears(n.toLong()) == today } }

    /**
     * One round over everything: what was just sent first, then the pictures of this day in other years, then the rest in a new order each round.
     * The sky comes after every fifth picture and the stars once a round, so neither gets in the way.
     */
    fun round(pics: List<FramePic>, look: FrameLook, now: Long, zone: ZoneId, seed: Long, last: String? = null, starry: Boolean = false): List<Slide> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); val r = Random(seed)
        val fresh = pics.filter { it.from != null && now - it.added in 0..FRESH }.sortedByDescending { it.added }; val that = (pics - fresh.toSet()).filter { yearsAgo(it, today, zone) != null }.shuffled(r)
        val rest = (pics - fresh.toSet() - that.toSet()).shuffled(r).toMutableList(); if (fresh.isEmpty() && that.isEmpty() && rest.size > 1 && rest.first().name == last) rest.add(rest.removeAt(0))
        val all = fresh + that + rest; val out = ArrayList<Slide>()
        all.forEachIndexed { i, p -> out += Slide.Pic(p); if (look.sky && (i + 1) % 5 == 0) out += Slide.Sky }
        if (look.sky && Slide.Sky !in out) out += Slide.Sky
        if (look.stars && starry) out.add((out.size + 1) / 2, Slide.Stars)
        return out.ifEmpty { listOf(Slide.Sky) }
    }

    /** The words under a picture, or none. Who sent it only for the first hours; after that it is simply yours. */
    fun words(p: FramePic, now: Long, zone: ZoneId, l: Locale = Locale.getDefault()): String? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); val n = yearsAgo(p, today, zone)
        if (n != null) return if (n == 1) "A year ago today" else "$n years ago today"
        if (p.from != null && now - p.added in 0..FRESH * 6) return "From ${p.from}"
        if (p.taken <= 0) return null; val d = Instant.ofEpochMilli(p.taken).atZone(zone).toLocalDate(); val days = ChronoUnit.DAYS.between(d, today)
        return when { days < 0 -> null; days == 0L -> "Today"; days == 1L -> "Yesterday"; days < 7 -> d.format(DateTimeFormatter.ofPattern("EEEE", l)); d.year == today.year -> d.format(DateTimeFormatter.ofPattern("MMMM d", l)); else -> d.format(DateTimeFormatter.ofPattern("MMMM yyyy", l)) }
    }

    /** Whether the picture may fill the screen. When more than a third of it would be cut off, all of it is shown over a soft copy of itself instead. */
    fun fills(w: Int, h: Int, sw: Float, sh: Float): Boolean { if (w <= 0 || h <= 0 || sw <= 0 || sh <= 0) return true; val a = w / h.toFloat(); val b = sw / sh; return min(a, b) / max(a, b) >= 0.66f }

    /** Where the clock stands during slide [i], as shares of the screen: it moves each time so nothing burns into the screen. */
    fun spot(i: Int): Pair<Boolean, Boolean> = when (abs(i) % 4) { 0 -> false to false; 1 -> true to true; 2 -> true to false; else -> false to true }

    /** Whether the frame rests: once the room has been dark for a while. It wakes a little later than it gets light, so a passing car doesn't do it. */
    class Room(private val dark: Float = 3f, private val light: Float = 8f, private val wait: Long = 20_000, private val wake: Long = 3_000) {
        var resting = false; private set
        private var since: Long? = null
        fun lux(v: Float, at: Long): Boolean { val turn = if (resting) v > light else v < dark; if (!turn) { since = null; return resting }; val s = since ?: at.also { since = it }; if (at - s >= if (resting) wake else wait) { resting = !resting; since = null }; return resting }
    }
}

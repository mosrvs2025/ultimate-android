package app.ultimate.episode

import app.ultimate.journal.Journal
import app.ultimate.journal.JournalPage
import app.ultimate.keeps.Keepsake
import app.ultimate.shift.Shift
import app.ultimate.shift.ShiftMath
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A photo or video you took that day. [ms] is a video's length, 0 for a photo. */
data class Shot(val uri: String, val at: Long, val ms: Long = 0) { val video get() = ms > 0 }

/** The way a shift was walked, as it was felt: where, when and doing what. [runs] is what was counted, most first. */
data class Walked(val dots: List<Dot>, val runs: List<Pair<String, Int>>) { data class Dot(val at: Long, val x: Float, val y: Float, /** Which colour, -1 for not sure. */ val ink: Int) }

/** All that is known about a day. Anything missing is simply not in the episode. */
data class DayFacts(val day: LocalDate, val shifts: List<Pair<Shift, Walked?>> = emptyList(), val keeps: List<Keepsake> = emptyList(), val shots: List<Shot> = emptyList(), val pages: List<JournalPage> = emptyList(), /** The month's pages, for its stars. */ val month: List<JournalPage> = emptyList())

/** One scene: when it happened, what is said over it, and how long it lasts at least. */
sealed interface Scene { val id: String; val at: Long; val say: String; val least: Float; val label: String
    data class Open(override val at: Long, val title: String, val sub: String, override val say: String) : Scene { override val id get() = "open"; override val least get() = 4.2f; override val label get() = "Opening" }
    data class Way(override val at: Long, val walked: Walked, val number: Int, val what: String, override val say: String) : Scene { override val id get() = "way$at"; override val least get() = 7f; override val label get() = "Your shift" }
    data class Steps(override val at: Long, val minutes: List<Int>, val number: Int, val what: String, override val say: String) : Scene { override val id get() = "steps$at"; override val least get() = 6f; override val label get() = "Your shift" }
    data class Kept(val k: Keepsake, override val say: String) : Scene { override val at get() = k.at; override val id get() = "kept$at"; override val least get() = 4.5f; override val label get() = "A moment you kept" }
    data class Picture(val shot: Shot, override val say: String) : Scene { override val at get() = shot.at; override val id get() = shot.uri; override val least get() = if (shot.video) minOf(5f, shot.ms / 1000f) else 2.8f; override val label get() = if (shot.video) "Your video" else "Your photo" }
    data class Written(val page: JournalPage, val words: String, override val say: String) : Scene { override val at get() = page.at; override val id get() = "page${page.id}"; override val least get() = (2.2f + words.length / 17f).coerceIn(4f, 10f); override val label get() = "Your words" }
    data class End(override val at: Long, val month: List<JournalPage>, val day: LocalDate, val title: String, override val say: String) : Scene { override val id get() = "end"; override val least get() = 4.5f; override val label get() = "Ending" }
}

/**
 * Turns a day into a short film's scenes. Everything said is true and was counted by the app: no feelings are guessed and nothing is made up. The same day
 * always tells the same story. Pure.
 */
object Episode {
    const val PICTURES = 5; const val VIDEOS = 2; const val KEEPS = 3
    private fun <T> List<T>.by(day: LocalDate, salt: Int): T = this[Math.floorMod(day.toEpochDay().toInt() * 31 + salt * 17, size)]
    private fun weekday(d: LocalDate) = DateTimeFormatter.ofPattern("EEEE", Locale.US).format(d)

    /** Spread over the day, first and last always in. */
    internal fun <T> spread(l: List<T>, most: Int): List<T> = if (l.size <= most) l else if (most <= 1) l.take(most) else (0 until most).map { l[Math.round(it * (l.size - 1) / (most - 1).toFloat())] }.distinct()

    /** Enough of a day to tell? Only an opening and an ending is no story. */
    fun of(f: DayFacts, zone: ZoneId): List<Scene> {
        val d = f.day; val mid = ArrayList<Scene>()
        f.shifts.filter { (it.first.end ?: it.first.start) - it.first.start >= 5 * ShiftMath.MIN }.take(2).forEach { (s, w) -> mid += shift(d, s, w) }
        spread(f.keeps.sortedBy { it.at }, KEEPS).forEachIndexed { i, k -> mid += Scene.Kept(k, kept(k, i, d)) }
        val (videos, photos) = f.shots.sortedBy { it.at }.partition { it.video }
        (spread(photos, PICTURES) + spread(videos, VIDEOS)).sortedBy { it.at }.forEachIndexed { i, s -> mid += Scene.Picture(s, if (i == 0 && !s.video) listOf("Meanwhile.", "And there was more to see.", "Some of it was worth a picture.").by(d, 3) else "") }
        // The longest page is the one with something to say.
        f.pages.filter { it.text.isNotBlank() }.maxByOrNull { it.text.length }?.let { p -> mid += Scene.Written(p, quote(p), listOf("And in your own words.", "You wrote this down.", "Here is how you told it.").by(d, 5)) }
        if (mid.isEmpty()) return emptyList()
        // Words written at night about the morning still belong near the end; everything else goes by the clock.
        val order = mid.sortedBy { it.at }; val first = order.first().at
        val stars = Journal.month(f.month, java.time.YearMonth.from(d), zone).size
        val open = Scene.Open(first, "Episode ${d.dayOfYear}", DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US).format(d), listOf("Previously, in your life.", "This is the story of ${weekday(d)}.", "One day. One phone. One hero.", "It was a ${weekday(d)}, and it went like this.").by(d, 1))
        val last = maxOf(order.last().at, d.atTime(21, 30).atZone(zone).toInstant().toEpochMilli())
        val end = Scene.End(last, f.month, d, "To be continued", (if (stars >= 2) "That makes $stars stars in ${DateTimeFormatter.ofPattern("MMMM", Locale.US).format(d)}. " else "") + listOf("To be continued.", "And tomorrow, a new episode.", "Until next time.").by(d, 7))
        return listOf(open) + order + end
    }

    private fun shift(d: LocalDate, s: Shift, w: Walked?): Scene { val end = s.end ?: s.start; val time = ShiftMath.time(s.lasted(end)); val best = w?.runs?.firstOrNull()
        val tail = listOf("Your legs know it.", "Not one of them walked itself.", "Nobody saw all of it. Your phone did.").by(d, 2)
        if (w != null && w.dots.size > 5 && best != null) return Scene.Way(s.start, w, best.second, "${best.first.lowercase()}${if (best.second == 1) ", once" else ""}", "$time at work. About ${best.second} ${if (best.second == 1) "run" else "runs"} of ${best.first.lowercase()}. $tail")
        return Scene.Steps(s.start, s.minutes, s.steps, "steps in $time", if (s.steps > 0) "$time at work, and ${ShiftMath.num(s.steps)} steps. $tail" else "$time at work.") }
    private fun kept(k: Keepsake, i: Int, d: LocalDate): String { val head = if (i == 0) listOf("Then came a moment you wanted to keep.", "You stopped to keep this one.", "One moment you didn't want to lose.").by(d, 4) else ""
        return listOf(head, k.bpm?.let { "Your heart was at $it." }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" ") }

    /** The first sentences that fit on a screen, without its marks. */
    internal fun quote(p: JournalPage, most: Int = 170): String { val t = Journal.blocks(p.text).filterNot { it is app.ultimate.journal.Block.Todo }.joinToString(" ") { b -> Journal.bare(b.text).trim().let { if (it.isEmpty() || it.last() in ".!?\u2026:,") it else "$it." } }.replace(Regex("(^| )#[\\w-]+\\.?"), " ").replace(Regex("\\s+"), " ").trim()
        if (t.length <= most) return t; val cut = t.take(most); val stop = cut.indexOfLast { it in ".!?" }; return if (stop > 40) cut.take(stop + 1) else cut.substringBeforeLast(' ').trimEnd(',', ' ') + "\u2026" }

    /** How long a scene is on: long enough for what is said, with a breath after it. [voice] is how long the voice takes, or null before it is made. */
    fun seconds(s: Scene, voice: Float? = null): Float { val v = voice ?: (s.say.split(' ').count { it.isNotBlank() } / 2.5f); return maxOf(s.least, if (v > 0.05f) v + 1.1f else 0f) }

    fun file(d: LocalDate) = "Episode ${d.dayOfYear}, ${DateTimeFormatter.ofPattern("MMM d", Locale.US).format(d)}"
}

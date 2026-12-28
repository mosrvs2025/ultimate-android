package app.ultimate.journal

import app.ultimate.health.ChakraCenter
import app.ultimate.health.ChakraEngine
import app.ultimate.health.CheckInMode
import app.ultimate.health.CheckInPresets
import app.ultimate.health.JournalEntry
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** A day as it felt: what your pages and your check-ins in You say together. [centers] only holds the ones you gave something about, 1 to 5. */
internal data class Felt(val day: LocalDate, val mood: Double?, val centers: Map<ChakraCenter, Double> = emptyMap(), val checks: List<JournalEntry> = emptyList()) { val level: Int get() = mood?.let { Math.round(it).toInt().coerceIn(1, 5) } ?: 0 }

/** Something that goes together with better or lower days. Only counted, never explained. */
internal data class Lift(val what: String, val with: Double, val without: Double, val days: Int, val of: Int) { val up get() = with > without
    val text: String get() = "${if (up) "Better" else "Lower"} on days with $what: ${say(with)}, other days ${say(without)} ($days of $of days)"
    private fun say(v: Double) = String.format(Locale.US, "%.1f", v) }

/**
 * One mood for the whole app. A mood on a page is also a check-in in You, and a check-in in You is also a star in the journal.
 * Pages keep their words to themselves: only the mood goes across. Pure.
 */
internal object Inner {
    private const val PAGE = "page-"
    fun idOf(page: Long) = "$PAGE$page"
    /** The page's mood as a check-in, or null when it has none. */
    fun check(p: JournalPage, zone: ZoneId): JournalEntry? = p.mood?.let { JournalEntry(idOf(p.id), p.day(zone).toEpochDay(), p.at, CheckInMode.Journal, emotional = it) }

    /** Every day with a mood or a center. A page's mood and its own check-in count once, and the page is right. */
    fun days(pages: List<JournalPage>, checks: List<JournalEntry>, zone: ZoneId): Map<LocalDate, Felt> {
        val mine = pages.mapTo(HashSet()) { idOf(it.id) }; val said = pages.groupBy { it.day(zone) }; val told = checks.groupBy { LocalDate.ofEpochDay(it.day) }
        return (said.keys + told.keys).mapNotNull { d -> val t = told[d].orEmpty(); val moods = said[d].orEmpty().mapNotNull { it.mood } + t.filter { it.id !in mine }.mapNotNull { it.emotional }
            val c = ChakraEngine.computeDay(t, d.toEpochDay()).mapNotNull { r -> r.level?.let { r.center to it } }.toMap()
            if (moods.isEmpty() && c.isEmpty()) null else d to Felt(d, moods.takeIf { it.isNotEmpty() }?.average(), c, t.sortedBy { it.atMs }) }.toMap()
    }
    /** The month's average of each center, for the days that have one. */
    fun month(days: Map<LocalDate, Felt>, m: YearMonth): Map<ChakraCenter, Double> { val l = days.values.filter { YearMonth.from(it.day) == m }; return ChakraCenter.entries.mapNotNull { c -> l.mapNotNull { it.centers[c] }.takeIf { it.isNotEmpty() }?.let { c to it.average() } }.toMap() }

    const val DAYS = 10; const val SIDE = 3; const val GAP = 0.5
    /** Tags, places and practices whose days felt clearly different. Needs ten days, three on each side, and half a step between them. */
    fun lifts(pages: List<JournalPage>, days: Map<LocalDate, Felt>, zone: ZoneId, today: LocalDate, most: Int = 3): List<Lift> {
        val from = today.minusDays(90); val felt = days.values.filter { it.mood != null && it.day > from && it.day <= today }; if (felt.size < DAYS) return emptyList()
        val had = HashMap<String, HashSet<LocalDate>>(); fun add(w: String, d: LocalDate) { had.getOrPut(w) { HashSet() } += d }
        pages.forEach { p -> val d = p.day(zone); p.tags.forEach { add("#$it", d) }; if (p.place.isNotBlank()) add(p.place, d) }; felt.forEach { f -> f.checks.forEach { e -> e.practice?.takeIf { it.isNotBlank() }?.let { add(it.lowercase(Locale.US), f.day) } } }
        return had.mapNotNull { (w, d) -> val (a, b) = felt.partition { it.day in d }; if (a.size < SIDE || b.size < SIDE) null else Lift(w, a.mapNotNull { it.mood }.average(), b.mapNotNull { it.mood }.average(), a.size, felt.size).takeIf { abs(it.with - it.without) >= GAP } }
            .sortedWith(compareByDescending<Lift> { abs(it.with - it.without) }.thenBy { it.what }).take(most)
    }

    /** What a check-in said, in words. */
    fun told(e: JournalEntry): String = listOfNotNull(e.emotional?.let(CheckInPresets::emotionalWord), e.feeling, e.mental?.let(CheckInPresets::mentalWord), e.physical?.let(CheckInPresets::physicalWord), e.spiritual?.let(CheckInPresets::spiritualWord), e.soreness?.let { "body: ${it.lowercase()}" }, e.practice).distinct().joinToString(" \u00b7 ")

    /** From the ground up, the way they are gone through. */
    val RISING: List<ChakraCenter> = ChakraCenter.entries.reversed()
    fun find(id: String?): ChakraCenter? = id?.removePrefix("center:")?.let(ChakraCenter::fromId)
    /** Something to write about, for each center. */
    fun question(c: ChakraCenter, day: LocalDate, turn: Int = 0): String = ASK.getValue(c).let { it[Math.floorMod(day.toEpochDay() + turn, it.size.toLong()).toInt()] }
    private val ASK = mapOf(
        ChakraCenter.Root to listOf("What made you feel safe today?", "What are you standing on right now that holds?", "Where in your day did you feel at home?"),
        ChakraCenter.Sacral to listOf("What did you enjoy today, just because?", "What did you feel most strongly today?", "What do you want to make?"),
        ChakraCenter.SolarPlexus to listOf("What did you do today that took courage?", "Where did your energy go, and was it worth it?", "What did you decide for yourself?"),
        ChakraCenter.Heart to listOf("Who did you feel close to today?", "What could you forgive, even a little?", "Who would love to hear from you?"),
        ChakraCenter.Throat to listOf("What did you want to say and didn't?", "When were you really heard?", "What is true that you haven't said out loud?"),
        ChakraCenter.ThirdEye to listOf("What did you suddenly understand?", "What has your gut been telling you?", "What do you see now that you didn't a year ago?"),
        ChakraCenter.Crown to listOf("What felt bigger than you today?", "What are you thankful for that you didn't earn?", "What is all of this for?"))
}

/** Two slow breaths for each center, from the ground up: 4 seconds in, 6 out. Where it is at any moment. Pure. */
internal object Rise {
    const val IN = 4f; const val OUT = 6f; const val EACH = 2; const val LONG = (IN + OUT) * EACH * 7
    /** [step] 0 to 6; [breath] from empty 0 to full 1; [left] whole seconds of this in or out. */
    data class At(val step: Int, val breath: Float, val inward: Boolean, val left: Int, val round: Int)
    fun at(s: Float): At { val t = s.coerceIn(0f, LONG - 0.001f); val one = IN + OUT; val r = (t / one).toInt(); val x = t - r * one; val inward = x < IN; val p = if (inward) x / IN else 1 - (x - IN) / OUT
        return At(r / EACH, (0.5f - 0.5f * cos(p * PI.toFloat())), inward, kotlin.math.ceil((if (inward) IN - x else one - x).toDouble()).toInt().coerceAtLeast(1), r) }
    /** One note of a scale for each, low and soft. */
    val NOTES = floatArrayOf(130.81f, 146.83f, 164.81f, 174.61f, 196f, 220f, 246.94f)
    /** The sound at a moment: a chord that swells and fades with the breath, and is silent where one note hands over to the next. */
    fun sound(s: Double): Float { if (s < 0 || s >= LONG) return 0f; val a = at(s.toFloat()); val f = NOTES[a.step].toDouble(); val w = 2 * PI * s
        return ((kotlin.math.sin(w * f) * 0.5 + kotlin.math.sin(w * f * 1.5) * 0.2 + kotlin.math.sin(w * f * 2.003) * 0.2 + kotlin.math.sin(w * f * 3) * 0.06) * a.breath * 0.42).toFloat() }
}

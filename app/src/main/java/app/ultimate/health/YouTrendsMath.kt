package app.ultimate.health

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * You Trends: pure Kotlin math (no Android) for the Trends view and the JSON export.
 *
 * Alignment rules (documented so tests and the export agree):
 * - Journal values are averaged per local epoch day ([JournalEntry.day]); several check-ins a day give one daily mean.
 * - For chakra series, direct chakra ratings on a day are averaged if present; otherwise contributing dial check-ins on
 *   that day are mapped through [ChakraEngine.mapDialsToCenter] and averaged.
 * - A day with no value for a series is a gap (null), never zero.
 * - A passive signal is paired with the journal value of the SAME epoch day. Health Connect sleep is attributed to the
 *   day you woke up ([HealthReader.days]), so "same day" for sleep means "the night before that day's check-in".
 * - Only signals the caller marks as shared (permission already granted) are ever considered.
 */
enum class TrendRange(val days: Int, val label: String, val shortLabel: String) {
    Week(7, "7 days", "7d"),
    Month(30, "30 days", "30d"),
    Quarter(90, "90 days", "90d"),
}

/** One line on a Trends chart: the four dials and the seven chakra centers (Crown -> Root). */
enum class TrendSeries(
    val id: String,
    val label: String,
    val isDial: Boolean,
    /** The matching chakra center for chakra series, null for dials. */
    val chakra: ChakraCenter? = null,
) {
    Mental("mental", "Mental", true),
    Emotional("emotional", "Emotional", true),
    Physical("physical", "Physical", true),
    Spiritual("spiritual", "Spiritual", true),
    Crown("chakra_crown", "Crown", false, ChakraCenter.Crown),
    ThirdEye("chakra_third_eye", "Third eye", false, ChakraCenter.ThirdEye),
    Throat("chakra_throat", "Throat", false, ChakraCenter.Throat),
    Heart("chakra_heart", "Heart", false, ChakraCenter.Heart),
    SolarPlexus("chakra_solar_plexus", "Solar plexus", false, ChakraCenter.SolarPlexus),
    Sacral("chakra_sacral", "Sacral", false, ChakraCenter.Sacral),
    Root("chakra_root", "Root", false, ChakraCenter.Root);

    /** Direct value recorded on [e] for this series (1..5), or null when not present on that entry. */
    fun valueOf(e: JournalEntry): Int? = when (this) {
        Mental -> e.mental
        Emotional -> e.emotional
        Physical -> e.physical
        Spiritual -> e.spiritual
        else -> chakra?.let { e.chakraRatings[it] }
    }?.coerceIn(1, 5)

    companion object {
        val DIALS: List<TrendSeries> = entries.filter { it.isDial }
        val CHAKRAS: List<TrendSeries> = entries.filter { !it.isDial }
    }
}

/** Passive Health Connect signals Trends can overlay, read from [HealthDay]. */
enum class PassiveSignal(
    val id: String,
    val label: String,
    val shortLabel: String,
    val unit: String,
    val kind: HealthKind,
    /** Standard Android Health Connect read permission string (pure Kotlin constant, no Android dependency). */
    val readPermission: String,
) {
    Sleep("sleep", "sleep", "Sleep", "min", HealthKind.Sleep, "android.permission.health.READ_SLEEP"),
    Steps("steps", "steps", "Steps", "steps", HealthKind.Activity, "android.permission.health.READ_STEPS"),
    RestingHr("resting_hr", "resting heart rate", "Resting HR", "bpm", HealthKind.Heart, "android.permission.health.READ_RESTING_HEART_RATE"),
    Hrv("hrv", "heart rate variability", "HRV", "ms", HealthKind.Heart, "android.permission.health.READ_HEART_RATE_VARIABILITY");

    fun valueOf(d: HealthDay): Double? = when (this) {
        Sleep -> d.sleepMin?.toDouble()
        Steps -> d.steps?.toDouble()
        RestingHr -> d.restingHr?.toDouble()
        Hrv -> d.hrvMs
    }?.takeIf { it.isFinite() && (it > 0.0 || (this == Steps && it == 0.0)) }

    /** Phrase for the "more" side, e.g. "after nights with more sleep". */
    val moreSide: String get() = when (this) {
        Sleep -> "after nights with more sleep"
        Steps -> "on days with more steps"
        RestingHr -> "on days with a higher resting heart rate"
        Hrv -> "on days with higher heart rate variability"
    }
}

enum class TrendDirection(val word: String, val badge: String) {
    Rising("rising", "Rising"),
    Falling("easing down", "Easing down"),
    Steady("steady", "Steady"),
    Unknown("not enough days yet", "Few days yet"),
}

data class TrendPoint(val day: Long, val value: Double?)

data class TrendSummary(
    val series: TrendSeries,
    val range: TrendRange,
    /** One point per day in the range, oldest first; null = no check-in for this series that day (a gap). */
    val points: List<TrendPoint>,
    val average: Double?,
    val loggedDays: Int,
    val direction: TrendDirection,
)

/** Daily passive signal series aligned to a [TrendRange], with missing days preserved as null gaps. */
data class PassiveSeries(
    val signal: PassiveSignal,
    val range: TrendRange,
    val points: List<TrendPoint>,
    val average: Double?,
    val min: Double?,
    val max: Double?,
    val loggedDays: Int,
)

enum class InsightKind { Correlation, PracticeSplit, TagSplit }

/** A gentle, plain-language observation. Correlation, never cause. */
data class TrendInsight(
    val kind: InsightKind,
    val series: TrendSeries,
    val text: String,
    /** What went into it, e.g. ["Physical", "sleep"] or ["Spiritual", "practice: Swim"]. */
    val factors: List<String>,
    val pairedDays: Int,
    /** Pearson r for correlations, mean difference (with minus without) for splits. */
    val strength: Double,
)

data class TrendCorrelation(val series: TrendSeries, val signal: PassiveSignal, val r: Double, val pairedDays: Int)

object YouTrendsMath {
    /** Fewest paired days before any insight is shown. */
    const val MIN_PAIRED_DAYS = 10
    /** Fewest days on each side of a practice/tag split. */
    const val MIN_SPLIT_SIDE = 3
    /** |r| needed for a correlation insight. */
    const val MIN_ABS_R = 0.3
    /** Mean gap (on the 1..5 scale) needed for a split insight. */
    const val MIN_SPLIT_GAP = 0.5
    /** Fewest logged days for a direction. */
    const val MIN_DIRECTION_DAYS = 4
    const val DIRECTION_DELTA = 0.3

    /**
     * Daily mean per epoch day for [series]; days with no value are absent.
     * For chakra series, direct ratings on a day take precedence (averaged if multiple); otherwise
     * dial check-ins on that day that contribute to the center are mapped via [ChakraEngine.mapDialsToCenter]
     * and averaged.
     */
    fun dailyMeans(entries: List<JournalEntry>, series: TrendSeries): Map<Long, Double> {
        if (series.isDial) {
            return entries.mapNotNull { e -> series.valueOf(e)?.let { e.day to it.toDouble() } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, v) -> v.average() }
        }
        val center = series.chakra ?: return emptyMap()
        val byDay = entries.groupBy { it.day }
        val out = LinkedHashMap<Long, Double>()
        for ((day, dayEntries) in byDay) {
            val direct = dayEntries.mapNotNull { it.chakraRatings[center]?.coerceIn(1, 5)?.toDouble() }
            if (direct.isNotEmpty()) {
                out[day] = direct.average()
            } else {
                val mapped = dayEntries.mapNotNull { e ->
                    ChakraEngine.mapDialsToCenter(center, e.mental, e.emotional, e.physical, e.spiritual)
                }
                if (mapped.isNotEmpty()) {
                    out[day] = mapped.average()
                }
            }
        }
        return out
    }

    fun summarize(entries: List<JournalEntry>, series: TrendSeries, range: TrendRange, today: Long): TrendSummary {
        val means = dailyMeans(entries, series)
        val start = today - range.days + 1
        val points = (start..today).map { d -> TrendPoint(d, means[d]) }
        val values = points.mapNotNull { it.value }
        return TrendSummary(series, range, points, values.takeIf { it.isNotEmpty() }?.average(), values.size, direction(values))
    }

    /** Aligned daily series for a shared passive Health Connect signal; missing days are null gaps, never zero. */
    fun passiveSeries(health: List<HealthDay>, signal: PassiveSignal, range: TrendRange, today: Long): PassiveSeries {
        val start = today - range.days + 1
        val byDay = health.filter { it.day in start..today }.associateBy { it.day }
        val points = (start..today).map { d -> TrendPoint(d, byDay[d]?.let { signal.valueOf(it) }) }
        val values = points.mapNotNull { it.value }
        return PassiveSeries(
            signal = signal,
            range = range,
            points = points,
            average = values.takeIf { it.isNotEmpty() }?.average(),
            min = values.minOrNull(),
            max = values.maxOrNull(),
            loggedDays = values.size,
        )
    }

    /** Compares the first and second half of the logged days (in order). Gaps are skipped, not counted as zero. */
    fun direction(valuesInOrder: List<Double>): TrendDirection {
        if (valuesInOrder.size < MIN_DIRECTION_DAYS) return TrendDirection.Unknown
        val half = valuesInOrder.size / 2
        val first = valuesInOrder.take(half).average()
        val second = valuesInOrder.takeLast(valuesInOrder.size - half).average()
        val delta = second - first
        return when {
            delta >= DIRECTION_DELTA -> TrendDirection.Rising
            delta <= -DIRECTION_DELTA -> TrendDirection.Falling
            else -> TrendDirection.Steady
        }
    }

    /** Pearson correlation, or null when fewer than 3 pairs or either side has no variance. */
    fun pearson(xs: List<Double>, ys: List<Double>): Double? {
        val n = minOf(xs.size, ys.size)
        if (n < 3) return null
        val mx = xs.take(n).average(); val my = ys.take(n).average()
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in 0 until n) {
            val dx = xs[i] - mx; val dy = ys[i] - my
            sxy += dx * dy; sxx += dx * dx; syy += dy * dy
        }
        if (sxx == 0.0 || syy == 0.0) return null
        return (sxy / sqrt(sxx * syy)).coerceIn(-1.0, 1.0)
    }

    /** Same-day pairs (journal daily mean, signal value) within the range. */
    fun pairs(entries: List<JournalEntry>, health: List<HealthDay>, series: TrendSeries, signal: PassiveSignal, range: TrendRange, today: Long): List<Pair<Double, Double>> {
        val start = today - range.days + 1
        val means = dailyMeans(entries, series)
        return health.filter { it.day in start..today }.associateBy { it.day }.values.sortedBy { it.day }.mapNotNull { h ->
            val j = means[h.day] ?: return@mapNotNull null
            val s = signal.valueOf(h) ?: return@mapNotNull null
            j to s
        }
    }

    fun correlations(entries: List<JournalEntry>, health: List<HealthDay>, shared: Set<PassiveSignal>, range: TrendRange, today: Long, series: List<TrendSeries> = TrendSeries.DIALS): List<TrendCorrelation> =
        series.flatMap { s ->
            PassiveSignal.entries.filter { it in shared }.mapNotNull { sig ->
                val p = pairs(entries, health, s, sig, range, today)
                if (p.size < MIN_PAIRED_DAYS) return@mapNotNull null
                val r = pearson(p.map { it.first }, p.map { it.second }) ?: return@mapNotNull null
                TrendCorrelation(s, sig, r, p.size)
            }
        }

    /** All insights for a range, strongest first. Only shared signals are used; nothing is shown below [MIN_PAIRED_DAYS]. */
    fun insights(entries: List<JournalEntry>, health: List<HealthDay>, shared: Set<PassiveSignal>, range: TrendRange, today: Long): List<TrendInsight> {
        val out = ArrayList<TrendInsight>()
        correlations(entries, health, shared, range, today).filter { abs(it.r) >= MIN_ABS_R }.forEach { c ->
            out += TrendInsight(
                InsightKind.Correlation, c.series, correlationText(c),
                listOf(c.series.label, c.signal.label), c.pairedDays, c.r,
            )
        }
        val start = today - range.days + 1
        val inRange = entries.filter { it.day in start..today }
        out += splitInsights(inRange, InsightKind.PracticeSplit) { it.practice }
        out += splitInsights(inRange, InsightKind.TagSplit) { it.soreness }
        return out.sortedByDescending { if (it.kind == InsightKind.Correlation) abs(it.strength) else abs(it.strength) / 2.0 }
    }

    fun correlationText(c: TrendCorrelation): String {
        val way = if (c.r >= 0) "higher" else "lower"
        return "${c.series.label} tends to be $way ${c.signal.moreSide} (${c.pairedDays} paired days)."
    }

    /**
     * Day-split comparison: for each tag value (e.g. practice "Swim"), compare each dial's daily mean on days with the tag
     * against logged days without it. A day "has" the tag if any check-in that day carries it.
     */
    internal fun splitInsights(entries: List<JournalEntry>, kind: InsightKind, tagOf: (JournalEntry) -> String?): List<TrendInsight> {
        val tagsByDay = entries.groupBy { it.day }.mapValues { (_, es) ->
            es.mapNotNull { tagOf(it)?.trim()?.takeIf { t -> t.isNotEmpty() } }.toSet()
        }
        val tags = tagsByDay.values.flatten().toSet().sorted()
        if (tags.isEmpty()) return emptyList()
        val meansBySeries = TrendSeries.DIALS.associateWith { dailyMeans(entries, it) }
        val out = ArrayList<TrendInsight>()
        for (tag in tags) for (series in TrendSeries.DIALS) {
            val means = meansBySeries.getValue(series)
            val with = means.filterKeys { tag in tagsByDay[it].orEmpty() }.values
            val without = means.filterKeys { tag !in tagsByDay[it].orEmpty() }.values
            if (with.size < MIN_SPLIT_SIDE || without.size < MIN_SPLIT_SIDE || with.size + without.size < MIN_PAIRED_DAYS) continue
            val gap = with.average() - without.average()
            if (abs(gap) < MIN_SPLIT_GAP) continue
            val way = if (gap > 0) "higher" else "lower"
            val tagWord = tag.lowercase(Locale.US)
            val text = when (kind) {
                InsightKind.PracticeSplit -> {
                    val dayPhrase = if (' ' in tagWord) "on days with $tagWord" else "on $tagWord days"
                    val countPhrase = if (' ' in tagWord) "${with.size} with $tagWord, ${without.size} other days" else "${with.size} $tagWord days, ${without.size} other days"
                    "${series.label} is $way $dayPhrase (${fmt(with.average())} vs ${fmt(without.average())} · $countPhrase)."
                }
                else -> "${series.label} is $way on days you noted \"$tag\" (${fmt(with.average())} vs ${fmt(without.average())} · ${with.size} of ${with.size + without.size} days)."
            }
            val factor = if (kind == InsightKind.PracticeSplit) "practice: $tag" else "soreness: $tag"
            out += TrendInsight(kind, series, text, listOf(series.label, factor), with.size + without.size, gap)
        }
        return out
    }

    fun fmt(v: Double): String = String.format(Locale.US, "%.1f", (v * 10.0).roundToInt() / 10.0)

    /** Formats a passive signal value for chart legends and scrub callouts. */
    fun formatPassiveValue(signal: PassiveSignal, value: Double): String = when (signal) {
        PassiveSignal.Sleep -> HealthInsights.hm(value.roundToInt())
        PassiveSignal.Steps -> String.format(Locale.US, "%,d", value.roundToInt())
        PassiveSignal.RestingHr -> "${value.roundToInt()} bpm"
        PassiveSignal.Hrv -> "${value.roundToInt()} ms"
    }

    /** TalkBack summary for a chart: range, average and direction. */
    fun contentDescription(summary: TrendSummary): String {
        val avg = summary.average?.let { "average ${fmt(it)} out of 5" } ?: "no check-ins yet"
        return "${summary.series.label} over the last ${summary.range.label}: $avg, ${summary.loggedDays} of ${summary.range.days} days logged, ${summary.direction.word}."
    }

    /** TalkBack summary including an active Health Connect overlay when shown. */
    fun overlayContentDescription(summary: TrendSummary, overlay: PassiveSeries?): String {
        val base = contentDescription(summary)
        if (overlay == null) return base
        val ovAvg = overlay.average?.let { formatPassiveValue(overlay.signal, it) } ?: "no readings in this range"
        return "$base Overlaid with ${overlay.signal.label}: $ovAvg (${overlay.loggedDays} days)."
    }

    /** Signals Trends may offer: strictly those whose read permission is already granted; never requests permissions. */
    fun sharedSignals(healthAvailable: Boolean, grantedPermissions: Set<String>?): Set<PassiveSignal> {
        if (!healthAvailable || grantedPermissions == null) return emptySet()
        return PassiveSignal.entries.filter { it.readPermission in grantedPermissions }.toSet()
    }

    /** Signals Trends may offer (kind + optional fine-grained permission check). */
    fun sharedSignals(readable: Set<HealthKind>, granted: Set<String>?, permissionOf: (PassiveSignal) -> String?): Set<PassiveSignal> =
        PassiveSignal.entries.filter { s ->
            s.kind in readable && (granted != null && permissionOf(s)?.let { it in granted } == true)
        }.toSet()

    /** Short line for an unshared signal: "not shared", never 0. */
    fun notSharedLabel(signal: PassiveSignal): String =
        "${signal.label.replaceFirstChar { it.uppercaseChar() }}: not shared"
}

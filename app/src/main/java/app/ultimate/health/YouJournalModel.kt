package app.ultimate.health

import app.ultimate.core.Signal
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** How a journal entry was recorded. */
enum class CheckInMode {
    QuickMood,
    FullCheckIn,
    ChakraDirect,
    MigratedMood,
    /** From a page of the journal, on its own five steps. */
    Journal,
}

/**
 * One private health-journal check-in stored on-device (encrypted).
 * Multiple entries per day are allowed (e.g. morning and evening).
 *
 * Dimensions use a 1..5 reflective scale and are nullable when only a subset was logged
 * (such as one-tap "Just mood" or a direct chakra rating).
 */
data class JournalEntry(
    val id: String,
    /** Local epoch day ([java.time.LocalDate.toEpochDay]), matching [HealthDay.day] and [MoodLog]. */
    val day: Long,
    /** Epoch millis when logged. */
    val atMs: Long,
    val mode: CheckInMode,
    /** Original 0..3 mood index when logged via one-tap mood or migrated from legacy MoodLog. */
    val legacyMoodIndex: Int? = null,
    /** 1 (foggy / stressed) .. 5 (clear). */
    val mental: Int? = null,
    /** 1 (low) .. 5 (great). */
    val emotional: Int? = null,
    /** Optional short feeling word (e.g. "Calm", "Grateful", "Heavy"). */
    val feeling: String? = null,
    /** 1 (drained / sore) .. 5 (strong / energized). */
    val physical: Int? = null,
    /** Optional quick soreness tag (e.g. "Fresh", "Mild", "Sore"). */
    val soreness: String? = null,
    /** 1 (disconnected) .. 5 (connected). */
    val spiritual: Int? = null,
    /** Optional grounding / spiritual practice (e.g. "Swim", "Meditation", "Prayer", "Time outside", "Gratitude"). */
    val practice: String? = null,
    /** Optional short personal note. */
    val note: String? = null,
    /** Optional direct chakra center ratings (1..5), keyed by [ChakraCenter]. */
    val chakraRatings: Map<ChakraCenter, Int> = emptyMap(),
) {
    /** Best 0..3 mood index for MindCheck and BodyPulse compatibility, or null if no emotional signal was logged. */
    val effectiveMoodIndex: Int?
        get() = legacyMoodIndex?.coerceIn(0, 3) ?: emotional?.let { YouJournalMath.emotionalToMoodIndex(it) }

    /**
     * Reflective composite score (1.0..5.0) across logged dials on this entry, falling back to direct chakra ratings
     * when no dials are present. Never uses clinical Health Connect numbers.
     */
    val reflectiveAverage: Double?
        get() {
            val dials = listOfNotNull(mental, emotional, physical, spiritual).map { it.coerceIn(1, 5).toDouble() }
            if (dials.isNotEmpty()) return dials.average()
            val chakras = chakraRatings.values.map { it.coerceIn(1, 5).toDouble() }
            return if (chakras.isNotEmpty()) chakras.average() else null
        }

    /** True when the entry carries at least one dimension, direct chakra rating, or note. */
    val hasContent: Boolean
        get() = mental != null || emotional != null || physical != null || spiritual != null ||
            chakraRatings.isNotEmpty() || !note.isNullOrBlank()
}

/** Quick-pick words and scale labels for the four check-in dials. */
object CheckInPresets {
    val FEELINGS = listOf("Calm", "Grateful", "Hopeful", "Joyful", "Tender", "Anxious", "Restless", "Heavy")
    val SORENESS = listOf("Fresh", "Mild", "Sore")
    val PRACTICES = listOf("Swim", "Meditation", "Prayer", "Time outside", "Gratitude")

    const val MAX_NOTE_LENGTH = 500
    const val MAX_TAG_LENGTH = 40

    fun mentalWord(level: Int): String = when (level.coerceIn(1, 5)) {
        1 -> "Foggy / stressed"
        2 -> "Scattered"
        3 -> "Steady"
        4 -> "Focused"
        else -> "Clear"
    }

    fun emotionalWord(level: Int): String = when (level.coerceIn(1, 5)) {
        1 -> "Low"
        2 -> "Meh"
        3 -> "Okay"
        4 -> "Good"
        else -> "Great"
    }

    fun physicalWord(level: Int): String = when (level.coerceIn(1, 5)) {
        1 -> "Drained"
        2 -> "Tired"
        3 -> "Okay"
        4 -> "Energized"
        else -> "Strong"
    }

    fun spiritualWord(level: Int): String = when (level.coerceIn(1, 5)) {
        1 -> "Disconnected"
        2 -> "Distant"
        3 -> "Present"
        4 -> "Grounded"
        else -> "Connected"
    }
}

/** Pure ordering, conversion, and signal helpers for the health journal. */
object YouJournalMath {
    /** Maps legacy 4-level mood (0=Low, 1=Meh, 2=Good, 3=Great) onto the 1..5 emotional dial. */
    fun moodIndexToEmotional(moodIndex: Int): Int = when (moodIndex.coerceIn(0, 3)) {
        0 -> 1
        1 -> 2
        2 -> 4
        else -> 5
    }

    /**
     * Maps the 1..5 emotional dial to the 0..3 MindCheck / Rules mood index.
     * 1 -> 0 (Low), 2 -> 1 (Meh), 3 -> 2 (Steady/Good), 4 -> 2 (Good), 5 -> 3 (Great).
     */
    fun emotionalToMoodIndex(emotional: Int): Int = when (emotional.coerceIn(1, 5)) {
        1 -> 0
        2 -> 1
        3, 4 -> 2
        else -> 3
    }

    /**
     * Builds the exact `Signal("body", "mood_*", ...)` expected by existing Rules so both Today and BodyPulse
     * keep triggering Rules identically to 2.62.0.
     */
    fun moodSignal(moodIndex: Int): Signal {
        val i = moodIndex.coerceIn(0, 3)
        val name = MindCheck.MOODS[i].second
        val kind = when {
            i <= 0 -> "mood_low"
            i >= 2 -> "mood_good"
            else -> "mood_meh"
        }
        return Signal("body", kind, "You feel ${name.lowercase()}")
    }

    /** Entries for [day], ordered newest first (deterministic tie-break by id descending). */
    fun forDayNewestFirst(entries: List<JournalEntry>, day: Long): List<JournalEntry> =
        entries.filter { it.day == day }.sortedWith(compareByDescending<JournalEntry> { it.atMs }.thenByDescending { it.id })

    /** Entries for [day], ordered chronologically oldest first (deterministic tie-break by id ascending). */
    fun forDayChronological(entries: List<JournalEntry>, day: Long): List<JournalEntry> =
        entries.filter { it.day == day }.sortedWith(compareBy<JournalEntry> { it.atMs }.thenBy { it.id })

    /** All entries ordered newest first across all days. */
    fun allNewestFirst(entries: List<JournalEntry>): List<JournalEntry> =
        entries.sortedWith(compareByDescending<JournalEntry> { it.atMs }.thenByDescending { it.id })

    /** Latest mood index (0..3) logged on [day], or null if none today. */
    fun latestMoodForDay(entries: List<JournalEntry>, day: Long): Int? =
        forDayNewestFirst(entries, day).firstNotNullOfOrNull { it.effectiveMoodIndex }

    /** Count of distinct days with at least one journal entry. */
    fun loggedDayCount(entries: List<JournalEntry>): Int = entries.map { it.day }.toSet().size

    /** Deterministic ID for a direct chakra rating so re-rating the same center on the same day updates it in place. */
    fun chakraDirectId(day: Long, center: ChakraCenter): String = "chakra-direct-d$day-${center.id}"

    /** Builds the per-center, per-day direct chakra rating entry with updated timestamp so the newest rating wins. */
    fun chakraDirectEntry(day: Long, center: ChakraCenter, level: Int, atMs: Long): JournalEntry = JournalEntry(
        id = chakraDirectId(day, center),
        day = day,
        atMs = atMs,
        mode = CheckInMode.ChakraDirect,
        chakraRatings = mapOf(center to level.coerceIn(1, 5)),
    )

    /** Compact one-line summary of a single entry for today's check-in list inside You. */
    fun entrySummary(entry: JournalEntry): String {
        if (entry.mode == CheckInMode.Journal && entry.emotional != null) return CheckInPresets.emotionalWord(entry.emotional)
        if (entry.mode == CheckInMode.QuickMood || entry.mode == CheckInMode.MigratedMood) {
            val idx = entry.effectiveMoodIndex
            if (idx != null) {
                val (emoji, label) = MindCheck.MOODS[idx]
                return "$emoji $label"
            }
        }
        val parts = buildList {
            entry.mental?.let { add("Mental $it") }
            entry.emotional?.let { add("Emotional $it") }
            entry.physical?.let { add("Physical $it") }
            entry.spiritual?.let { add("Spiritual $it") }
            if (isEmpty() && entry.chakraRatings.isNotEmpty()) {
                entry.chakraRatings.entries.forEach { (center, level) -> add("${center.shortLabel} $level") }
            }
        }
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else "Check-in"
    }

    /** Average of logged reflective values across all entries on [day], or null if no reflective scores on that day. */
    fun dayReflectiveScore(entries: List<JournalEntry>, day: Long): Double? {
        val scores = entries.filter { it.day == day }.mapNotNull { it.reflectiveAverage }
        return if (scores.isNotEmpty()) scores.average() else null
    }

    /** Formats a 1.0..5.0 score cleanly for display (e.g. "4" or "3.5"). */
    fun formatScore(score: Double): String {
        val rounded = (score * 2.0).roundToInt() / 2.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else String.format(java.util.Locale.US, "%.1f", rounded)
    }
}

/**
 * Honest baseline for daily notification counts from existing [app.ultimate.inbox.NotificationLog] timestamps,
 * closing the `notificationsNormal = null` gap in `YouToday`'s [MindCheck.read] call.
 *
 * Uses only complete prior days in `(todayEpochDay - lookbackDays) until todayEpochDay` and requires at least
 * [minDays] distinct prior days with logged notifications; returns null rather than guessing or inventing 0.
 */
object NotificationBaseline {
    fun dailyNormal(
        timestampsMs: List<Long>,
        todayEpochDay: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        lookbackDays: Int = 14,
        minDays: Int = 3,
    ): Double? {
        if (timestampsMs.isEmpty() || lookbackDays <= 0 || minDays <= 0) return null
        val fromDay = todayEpochDay - lookbackDays
        val countsByDay = HashMap<Long, Int>()
        for (ts in timestampsMs) {
            val d = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().toEpochDay()
            if (d in fromDay until todayEpochDay) {
                countsByDay[d] = (countsByDay[d] ?: 0) + 1
            }
        }
        if (countsByDay.size < minDays) return null
        return countsByDay.values.average()
    }
}

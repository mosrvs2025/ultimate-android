package app.ultimate.recorder

import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** How the list of recordings is ordered. */
enum class RecSort(val label: String) { Newest("Newest"), Oldest("Oldest"), Longest("Longest"), Name("A–Z") }

/** What can be done with a finished recording, from the list. Pure helpers so the choices on screen are tested. */
object RecordingListMath {
    fun sort(list: List<Recording>, by: RecSort): List<Recording> = when (by) {
        RecSort.Newest -> list.sortedByDescending { it.createdAt }
        RecSort.Oldest -> list.sortedBy { it.createdAt }
        RecSort.Longest -> list.sortedWith(compareByDescending<Recording> { it.durationMs }.thenByDescending { it.createdAt })
        RecSort.Name -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /**
     * Groups a date-ordered list under "Today", "Yesterday", "This week" and then month names, keeping the order it was given.
     * Lists in another order come back as one untitled group, since dates would repeat out of order.
     */
    fun groups(list: List<Recording>, by: RecSort, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, List<Recording>>> {
        if (by != RecSort.Newest && by != RecSort.Oldest) return if (list.isEmpty()) emptyList() else listOf("" to list)
        val out = ArrayList<Pair<String, MutableList<Recording>>>()
        list.forEach { r ->
            val label = dayLabel(r.createdAt, now, zone)
            if (out.lastOrNull()?.first == label) out.last().second += r else out += label to mutableListOf(r)
        }
        return out
    }

    fun dayLabel(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val ago = today.toEpochDay() - day.toEpochDay()
        return when {
            ago == 0L -> "Today"
            ago == 1L -> "Yesterday"
            ago in 2..6 -> "This week"
            day.year == today.year -> day.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
            else -> day.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + day.year
        }
    }

    /** A file name other apps accept: no path or reserved characters, never empty, with [ext]. */
    fun fileName(name: String, ext: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.').take(120)
        return (clean.ifEmpty { "Recording" }) + "." + ext
    }

    fun toggle(selected: Set<String>, id: String): Set<String> = if (id in selected) selected - id else selected + id

    /** Recordings still shown: everything but those waiting to be deleted (so Undo can bring them straight back). */
    fun visible(all: List<Recording>, pending: Set<String>): List<Recording> = if (pending.isEmpty()) all else all.filter { it.id !in pending }

    /** "3 selected · 12:04 · 4.1 MB". */
    fun summary(chosen: List<Recording>): String =
        "${chosen.size} selected · ${formatDuration(chosen.sumOf { it.durationMs })} · ${formatBytes(chosen.sumOf { it.bytes })}"

    /** Several recordings joined into one play in the order they were made. */
    fun joinOrder(chosen: List<Recording>): List<Recording> = chosen.sortedBy { it.createdAt }

    fun joinedName(chosen: List<Recording>): String {
        val o = joinOrder(chosen)
        return if (o.size <= 1) o.firstOrNull()?.name.orEmpty() else "${o.first().name} + ${o.size - 1} more"
    }

    /** Where playback is, as a 0..1 share of the recording, for the progress drawn over a row's waveform. */
    fun played(positionMs: Long, durationMs: Long): Float = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** What a swipe of [dx] (a share of the row's width; right is positive) does once let go, or null if it was too short. */
    fun swipe(dx: Float, threshold: Float = 0.35f): Swipe? = when {
        dx >= threshold -> Swipe.Favourite
        dx <= -threshold -> Swipe.Delete
        else -> null
    }

    enum class Swipe { Favourite, Delete }
}

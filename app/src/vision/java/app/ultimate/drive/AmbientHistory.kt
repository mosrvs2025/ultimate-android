package app.ultimate.drive

import java.io.File
import java.util.UUID
import org.json.JSONObject

/** Archive only completed logs. Renaming in place preserves ciphertext and modification time. */
internal object SessionFiles {
    private val pattern = Regex("ambient-history-[0-9a-f-]{36}[.]enc")
    fun list(dir: File) = dir.listFiles().orEmpty().filter {
        it.isFile && pattern.matches(it.name)
    }.sortedByDescending { it.lastModified() }

    fun keep(current: File): File? {
        if (!current.isFile || current.name != "ambient-v1.enc") return null
        val target = File(current.parentFile,"ambient-history-${UUID.randomUUID()}.enc")
        return target.takeIf { !it.exists() && current.renameTo(it) }
    }
}

internal data class SessionReview(
    val state: AmbientState, val signals: List<Signal>, val activities: String,
    val firstMs: Long, val incomplete: Boolean
)

internal class SessionReader {
    private val atlas = Atlas()
    private val events = ArrayDeque<String>()
    private val durations = linkedMapOf<String,Long>()
    private var first = 0L
    private var duration = 0L
    private var stops = 0
    private var repeats = 0

    fun accept(row: JSONObject) {
        val window = row.getLong("windowMs").coerceAtLeast(0L)
        if (first == 0L) first = row.getLong("utcMs") - window
        duration += window
        stops = row.getInt("stops")
        repeats = row.getInt("repeatStops")
        val label = row.optString("activity","Unknown")
        if (window in 4000L..6500L && row.has("accelStdMps2")) {
            durations[label] = (durations[label] ?: 0L) + window
        }
        val items = row.optJSONArray("events")
        if (items != null) for (i in 0 until items.length()) {
            events.addFirst("%d:%02d  ·  %s".format(duration/60000,duration/1000%60,items.getString(i)))
        }
        row.optJSONArray("signals")?.let { atlas.read(it) }
    }

    fun finish(incomplete: Boolean): SessionReview {
        val summary = durations.entries.sortedByDescending { it.value }.joinToString("  ·  ") {
            "${it.key} %d:%02d".format(it.value/60000,it.value/1000%60)
        }
        return SessionReview(AmbientState(stops=stops,repeats=repeats,seconds=duration/1000,
            history=events.toList()),atlas.entries.values.toList(),summary,first,incomplete)
    }
}

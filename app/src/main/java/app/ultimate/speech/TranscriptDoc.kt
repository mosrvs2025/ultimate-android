package app.ultimate.speech

/**
 * A transcript as timed pieces you can correct: what was said, when, by which speaker (as you labelled them), how sure the recogniser
 * was (when it says), and whether you changed the words. Speakers are only ever labels you give; nothing guesses who a person is.
 * Everything here is plain arithmetic and text, so it is tested without a phone.
 */
data class Line(
    val startMs: Long, val endMs: Long, val text: String,
    /** Index into [TranscriptDoc.speakers], or null when no one has been assigned. */
    val speaker: Int? = null,
    /** 0..1 from the recogniser when it reports one; null when it doesn't. */
    val confidence: Float? = null,
    /** True once you have changed the words, so it is clear they are yours and not the recogniser's. */
    val edited: Boolean = false,
)

data class TranscriptDoc(
    val uri: String,
    val lines: List<Line>,
    val speakers: List<String> = emptyList(),
    /** Which recogniser made it, e.g. "Android on-device". */
    val engine: String = "",
    val language: String = "",
    val createdAt: Long = 0,
    /** How much of the file was transcribed, and how long the file is; [complete] is false when it was stopped part way. */
    val coveredMs: Long = 0,
    val durationMs: Long = 0,
    val complete: Boolean = true,
) {
    val text: String get() = Captions.transcript(lines.map { Segment(it.startMs, it.endMs, it.text) })
}

/** How a long file is decoded: a bounded window at a time, so a three-hour recording uses as little memory as a five-minute one. */
object TranscribePlan {
    /** Window length. 5 minutes of 16 kHz mono is about 10 MB of samples. */
    const val WINDOW_MS = 5 * 60_000L
    /** Extra audio decoded past each window so the last sentence can end at a quiet moment instead of being cut mid-word. */
    const val OVERLAP_MS = 20_000L

    /**
     * Given the chunks found in one decoded window (in [Chunker.WINDOW_MS] steps from the window's start), which to keep and where the
     * next window starts. Chunks that begin inside the window are kept whole, even if they run into the overlap; the next window starts
     * where the last kept one ended, so nothing is transcribed twice and nothing is skipped. The last window keeps everything.
     */
    fun keep(chunks: List<IntRange>, windowSteps: Int, decodedSteps: Int, last: Boolean): Pair<List<IntRange>, Int> {
        if (last) return chunks to decodedSteps
        val kept = chunks.filter { it.first < windowSteps }
        val next = kept.lastOrNull()?.let { it.last + 1 } ?: windowSteps
        // Never go backwards or stall: at least the window itself is consumed.
        return kept to maxOf(next, windowSteps.coerceAtMost(decodedSteps)).coerceAtMost(decodedSteps)
    }

    /** Overall progress for a cursor at [cursorMs] in [startMs]..[endMs], with [inWindow] of the current window done. */
    fun progress(startMs: Long, endMs: Long, cursorMs: Long, windowMs: Long, inWindow: Float): Float {
        val total = (endMs - startMs).coerceAtLeast(1)
        return (((cursorMs - startMs) + windowMs * inWindow.coerceIn(0f, 1f)) / total).toFloat().coerceIn(0f, 1f)
    }
}

/** Corrections to a transcript. Each returns a new document; the recording itself is never touched. */
object TranscriptEdit {
    fun setText(d: TranscriptDoc, i: Int, text: String): TranscriptDoc =
        if (i !in d.lines.indices || d.lines[i].text == text) d else d.copy(lines = d.lines.mapIndexed { k, l -> if (k == i) l.copy(text = text.trim(), edited = true) else l })

    fun setSpeaker(d: TranscriptDoc, i: Int, speaker: Int?): TranscriptDoc =
        if (i !in d.lines.indices || (speaker != null && speaker !in d.speakers.indices)) d else d.copy(lines = d.lines.mapIndexed { k, l -> if (k == i) l.copy(speaker = speaker) else l })

    /** Adds a speaker label ("Speaker 3" unless named) and returns the document and its index. */
    fun addSpeaker(d: TranscriptDoc, name: String? = null): Pair<TranscriptDoc, Int> {
        val label = name?.trim()?.takeIf { it.isNotEmpty() }?.take(40) ?: "Speaker ${d.speakers.size + 1}"
        return d.copy(speakers = d.speakers + label) to d.speakers.size
    }

    fun renameSpeaker(d: TranscriptDoc, speaker: Int, name: String): TranscriptDoc =
        if (speaker !in d.speakers.indices || name.isBlank()) d else d.copy(speakers = d.speakers.mapIndexed { k, s -> if (k == speaker) name.trim().take(40) else s })

    /**
     * Splits line [i] at character [at] into two, dividing its time in proportion to the text (the recogniser gives no word times),
     * so each half can have its own speaker.
     */
    fun split(d: TranscriptDoc, i: Int, at: Int): TranscriptDoc {
        val l = d.lines.getOrNull(i) ?: return d
        val a = l.text.take(at).trim(); val b = l.text.drop(at).trim()
        if (a.isEmpty() || b.isEmpty()) return d
        val cut = l.startMs + ((l.endMs - l.startMs) * (at.toDouble() / l.text.length)).toLong()
        val first = l.copy(endMs = cut, text = a, edited = true); val second = l.copy(startMs = cut, text = b, edited = true)
        return d.copy(lines = d.lines.take(i) + first + second + d.lines.drop(i + 1))
    }

    /** Joins line [i] with the one after it; the first one's speaker is kept. */
    fun mergeNext(d: TranscriptDoc, i: Int): TranscriptDoc {
        val a = d.lines.getOrNull(i) ?: return d; val b = d.lines.getOrNull(i + 1) ?: return d
        val m = a.copy(endMs = b.endMs, text = (a.text + " " + b.text).trim(), edited = true, confidence = listOfNotNull(a.confidence, b.confidence).minOrNull())
        return d.copy(lines = d.lines.take(i) + m + d.lines.drop(i + 2))
    }

    /** How long each labelled speaker talks, in ms, by the lines assigned to them. */
    fun speakingTime(d: TranscriptDoc): Map<Int, Long> = d.lines.filter { it.speaker != null }.groupBy { it.speaker!! }.mapValues { (_, ls) -> ls.sumOf { it.endMs - it.startMs } }

    /** The line playing at [ms], for highlighting during playback; null between lines. */
    fun lineAt(lines: List<Line>, ms: Long): Int? {
        var lo = 0; var hi = lines.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) / 2; val l = lines[mid]
            when { ms < l.startMs -> hi = mid - 1; ms >= l.endMs -> lo = mid + 1; else -> return mid }
        }
        return null
    }

    /** Lines whose words contain every word of [query], ignoring case. */
    fun search(d: TranscriptDoc, query: String): List<Int> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return d.lines.indices.filter { i -> val t = d.lines[i].text.lowercase(); words.all { it in t } }
    }

    /** The lines inside [startMs]..[endMs], cut to it and shifted so the clip starts at 0, for a clip saved as [uri]. */
    fun slice(d: TranscriptDoc, startMs: Long, endMs: Long, uri: String): TranscriptDoc {
        val lines = d.lines.filter { it.endMs > startMs && it.startMs < endMs }.map { l ->
            l.copy(startMs = maxOf(l.startMs, startMs) - startMs, endMs = minOf(l.endMs, endMs) - startMs)
        }
        return d.copy(uri = uri, lines = lines, coveredMs = endMs - startMs, durationMs = endMs - startMs, complete = d.complete || d.coveredMs >= endMs)
    }

    /** True when the recogniser said it was unsure (below [threshold]). */
    fun uncertain(l: Line, threshold: Float = 0.5f) = l.confidence != null && l.confidence < threshold
}

/** A transcript written out in the forms other apps read. */
enum class TranscriptFormat(val label: String, val ext: String, val mime: String) {
    Txt("Text", "txt", "text/plain"), Markdown("Markdown", "md", "text/markdown"), Json("JSON", "json", "application/json"),
    Srt("SubRip (SRT)", "srt", "application/x-subrip"), Vtt("WebVTT", "vtt", "text/vtt"), Csv("CSV", "csv", "text/csv"),
}

object TranscriptExport {
    private fun speaker(d: TranscriptDoc, l: Line) = l.speaker?.let { d.speakers.getOrNull(it) }

    /** h:mm:ss for text, or the caption formats' hh:mm:ss,mmm / hh:mm:ss.mmm. */
    fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
    fun stamp(ms: Long, sep: Char): String { val t = ms.coerceAtLeast(0); return "%02d:%02d:%02d%c%03d".format(t / 3_600_000, t / 60_000 % 60, t / 1000 % 60, sep, t % 1000) }

    fun write(d: TranscriptDoc, f: TranscriptFormat, title: String = ""): String = when (f) {
        TranscriptFormat.Txt -> d.lines.joinToString("\n") { l -> "[${clock(l.startMs)}] " + (speaker(d, l)?.let { "$it: " } ?: "") + l.text }
        TranscriptFormat.Markdown -> buildString {
            append("# ").append(title.ifBlank { "Transcript" }).append("\n\n")
            append("_Transcribed on the phone by ").append(d.engine.ifBlank { "the on-device recogniser" }).append(". Lines marked ✎ were corrected by hand._\n\n")
            if (!d.complete) append("> Only the first ").append(clock(d.coveredMs)).append(" of ").append(clock(d.durationMs)).append(" was transcribed.\n\n")
            d.lines.forEach { l -> append("**").append(clock(l.startMs)).append("**"); speaker(d, l)?.let { append(" · ").append(it) }; append(" — ").append(l.text); if (l.edited) append(" ✎"); append("\n\n") }
        }.trimEnd() + "\n"
        TranscriptFormat.Srt -> d.lines.mapIndexed { i, l -> "${i + 1}\n${stamp(l.startMs, ',')} --> ${stamp(l.endMs, ',')}\n" + (speaker(d, l)?.let { "$it: " } ?: "") + l.text }.joinToString("\n\n") + "\n"
        TranscriptFormat.Vtt -> "WEBVTT\n\n" + d.lines.joinToString("\n\n") { l -> "${stamp(l.startMs, '.')} --> ${stamp(l.endMs, '.')}\n" + (speaker(d, l)?.let { "<v ${it.replace(">", "")}>" } ?: "") + l.text } + "\n"
        TranscriptFormat.Csv -> "start_ms,end_ms,speaker,text,confidence,edited\n" + d.lines.joinToString("\n") { l ->
            listOf(l.startMs.toString(), l.endMs.toString(), csv(speaker(d, l).orEmpty()), csv(l.text), l.confidence?.let { "%.3f".format(java.util.Locale.US, it) }.orEmpty(), l.edited.toString()).joinToString(",")
        } + "\n"
        TranscriptFormat.Json -> json(d, title)
    }

    private fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** A JSON string literal, escaped by hand so this works without Android's JSON classes. */
    fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c == '\n' -> append("\\n"); c == '\r' -> append("\\r"); c == '\t' -> append("\\t")
            c < ' ' -> append("\\u%04x".format(c.code)); else -> append(c)
        }
        append('"')
    }

    fun json(d: TranscriptDoc, title: String = ""): String = buildString {
        append("{\"title\":").append(quote(title)).append(",\"uri\":").append(quote(d.uri)).append(",\"engine\":").append(quote(d.engine))
        append(",\"language\":").append(quote(d.language)).append(",\"createdAt\":").append(d.createdAt).append(",\"coveredMs\":").append(d.coveredMs)
        append(",\"durationMs\":").append(d.durationMs).append(",\"complete\":").append(d.complete)
        append(",\"speakers\":[").append(d.speakers.joinToString(",") { quote(it) }).append("]")
        append(",\"lines\":[")
        d.lines.forEachIndexed { i, l ->
            if (i > 0) append(',')
            append("{\"startMs\":").append(l.startMs).append(",\"endMs\":").append(l.endMs).append(",\"text\":").append(quote(l.text))
            append(",\"speaker\":").append(l.speaker?.toString() ?: "null")
            append(",\"confidence\":").append(l.confidence?.let { "%.3f".format(java.util.Locale.US, it) } ?: "null")
            append(",\"edited\":").append(l.edited).append('}')
        }
        append("]}")
    }
}

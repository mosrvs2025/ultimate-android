package app.ultimate.audio.edit

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/*
 * The audio editor's model: an edit is a list of clips, each a stretch of the original sound (in sample frames) with a volume
 * that runs in a straight line from [Clip.g0] at its start to [Clip.g1] at its end. Every change (trim, delete, fade, louder,
 * silence, remove pauses) makes a new list, so undo is just going back to the previous one, and the original file is never
 * touched: the sound is only worked out when it is played or saved. Positions passed to the operations are on the edited
 * timeline ("output frames"), the one the person sees.
 */

/** One stretch of the original, [start] inclusive to [end] exclusive, in frames, with its volume at each end (1 = as recorded). */
data class Clip(val start: Long, val end: Long, val g0: Float = 1f, val g1: Float = 1f) {
    val frames: Long get() = end - start
    /** The volume [at] frames into the clip. */
    fun gainAt(at: Long): Float = if (frames <= 0) g0 else g0 + (g1 - g0) * (at.toFloat() / frames)
    val loudest: Float get() = max(abs(g0), abs(g1))
}

data class Edit(val clips: List<Clip>) {
    val length: Long = clips.sumOf { it.frames }

    /** Where each clip starts on the edited timeline. */
    val starts: LongArray = LongArray(clips.size).also { var at = 0L; clips.forEachIndexed { i, c -> it[i] = at; at += c.frames } }

    /** The clip holding output frame [f], and how far into it; null past the end. */
    fun locate(f: Long): Pair<Int, Long>? {
        if (f < 0 || f >= length) return null
        var lo = 0; var hi = clips.size - 1
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (starts[mid] <= f) lo = mid else hi = mid - 1 }
        return lo to (f - starts[lo])
    }

    /** The edited timeline cut at [f] (no change if a clip already starts there). */
    fun splitAt(f: Long): Edit {
        val (i, off) = locate(f) ?: return this
        if (off == 0L) return this
        val c = clips[i]
        val g = c.gainAt(off)
        return Edit(clips.subList(0, i) + listOf(Clip(c.start, c.start + off, c.g0, g), Clip(c.start + off, c.end, g, c.g1)) + clips.subList(i + 1, clips.size))
    }

    /** Output frames where the sound jumps (a cut was made), for drawing markers. */
    fun cuts(): List<Long> = (1 until clips.size).filter { clips[it - 1].end != clips[it].start }.map { starts[it] }

    companion object {
        fun whole(frames: Long) = Edit(listOf(Clip(0, frames)))
    }
}

/** A part of the edited timeline, [start] inclusive to [end] exclusive, in frames. */
data class Span(val start: Long, val end: Long) {
    val frames: Long get() = end - start
    fun clamp(length: Long) = Span(start.coerceIn(0, length), end.coerceIn(0, length)).let { if (it.end < it.start) Span(it.end, it.start) else it }
}

object EditOps {
    /** Cut at both ends of [s]; returns the edit and the index range of the clips inside it. */
    private fun isolate(e: Edit, s: Span): Pair<Edit, IntRange> {
        val cut = e.splitAt(s.start).splitAt(s.end)
        val first = cut.starts.indexOfFirst { it >= s.start }.let { if (it < 0) cut.clips.size else it }
        var last = first - 1
        while (last + 1 < cut.clips.size && cut.starts[last + 1] < s.end) last++
        return cut to (first..last)
    }

    /** Keep only [s]. */
    fun trim(e: Edit, s: Span): Edit {
        val sp = s.clamp(e.length); if (sp.frames <= 0) return e
        val (cut, r) = isolate(e, sp)
        return Edit(cut.clips.slice(r))
    }

    /** Take [s] out; what follows moves up. */
    fun delete(e: Edit, s: Span): Edit {
        val sp = s.clamp(e.length); if (sp.frames <= 0 || sp.frames >= e.length) return e
        val (cut, r) = isolate(e, sp)
        return Edit(cut.clips.filterIndexed { i, _ -> i !in r })
    }

    /** Volume of [s] times [factor] (2 is about +6 dB, 0 is silence). */
    fun gain(e: Edit, s: Span, factor: Float): Edit = shape(e, s) { _, _ -> factor }

    /** Silence [s] (it keeps its length). */
    fun silence(e: Edit, s: Span): Edit = gain(e, s, 0f)

    /** Rises from silence at the start of [s] to full at its end. */
    fun fadeIn(e: Edit, s: Span): Edit = shape(e, s) { at, len -> curve(at.toFloat() / len) }

    /** Falls from full at the start of [s] to silence at its end. */
    fun fadeOut(e: Edit, s: Span): Edit = shape(e, s) { at, len -> curve(1f - at.toFloat() / len) }

    /**
     * Fades follow a gentle curve rather than a straight line, so they sound even (ears hear loudness on a log scale). Clips hold
     * straight-line volumes, so a fade over a long span is made of a few clips, each a straight piece of the curve.
     */
    private fun curve(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x }

    private const val FADE_PIECES = 8

    /** Multiplies the volume across [s] by [f] (position in the span, span length), keeping the clips' own shapes. */
    private fun shape(e: Edit, s: Span, f: (Long, Long) -> Float): Edit {
        val sp = s.clamp(e.length); if (sp.frames <= 0) return e
        // Fades are cut into pieces so each piece's straight line follows the curve closely.
        var cutEdit = e
        val pieces = if (f(0, 2) == f(1, 2)) 1 else FADE_PIECES
        for (k in 1 until pieces) cutEdit = cutEdit.splitAt(sp.start + sp.frames * k / pieces)
        val (cut, r) = isolate(cutEdit, sp)
        val clips = cut.clips.mapIndexed { i, c ->
            if (i !in r) c else {
                val a = cut.starts[i] - sp.start; val b = a + c.frames
                c.copy(g0 = c.g0 * f(a, sp.frames), g1 = c.g1 * f(b, sp.frames))
            }
        }
        return Edit(clips)
    }

    /** Duplicate [s] right after itself. */
    fun duplicate(e: Edit, s: Span): Edit {
        val sp = s.clamp(e.length); if (sp.frames <= 0) return e
        val (cut, r) = isolate(e, sp)
        val copy = cut.clips.slice(r)
        return Edit(cut.clips.subList(0, r.last + 1) + copy + cut.clips.subList(r.last + 1, cut.clips.size))
    }

    /**
     * Raises (or lowers) everything so the loudest moment sits at [target] of full scale, from [peaks] (the loudest sample in each
     * block of [block] frames of the original, 0..1).
     */
    fun normalize(e: Edit, peaks: FloatArray, block: Int, target: Float = 0.95f): Edit {
        var top = 0f
        e.clips.forEach { c -> if (c.loudest > 0f) top = max(top, c.loudest * peakIn(peaks, block, c.start, c.end)) }
        if (top <= 0.0005f) return e
        val k = (target / top).coerceIn(0.05f, 16f)
        return Edit(e.clips.map { it.copy(g0 = it.g0 * k, g1 = it.g1 * k) })
    }

    /** The loudest sample between [start] and [end] of the original, from the block peaks. */
    fun peakIn(peaks: FloatArray, block: Int, start: Long, end: Long): Float {
        if (peaks.isEmpty() || end <= start) return 0f
        val a = (start / block).toInt().coerceIn(0, peaks.size - 1)
        val b = ((end - 1) / block).toInt().coerceIn(a, peaks.size - 1)
        var m = 0f
        for (i in a..b) if (peaks[i] > m) m = peaks[i]
        return m
    }

    /**
     * Takes out pauses: any stretch quieter than [quiet] lasting over [minMs] is shortened to [keepMs] (half kept at each side, so
     * words don't run into each other). Works on the edit as it is, in output frames.
     */
    fun removePauses(e: Edit, peaks: FloatArray, block: Int, rate: Int, quiet: Float, minMs: Long = 700, keepMs: Long = 300): Edit {
        val minFrames = minMs * rate / 1000; val keep = keepMs * rate / 1000
        val gaps = ArrayList<Span>()
        var runStart = -1L
        fun close(at: Long) { if (runStart >= 0 && at - runStart > minFrames) gaps += Span(runStart + keep / 2, at - keep / 2); runStart = -1 }
        e.clips.forEachIndexed { i, c ->
            var src = c.start
            while (src < c.end) {
                val blockEnd = min(c.end, (src / block + 1) * block)
                val out = e.starts[i] + (src - c.start)
                val level = peakIn(peaks, block, src, blockEnd) * max(abs(c.gainAt(src - c.start)), abs(c.gainAt(blockEnd - c.start)))
                if (level < quiet) { if (runStart < 0) runStart = out } else close(out)
                src = blockEnd
            }
        }
        close(e.length)
        var out = e
        gaps.asReversed().forEach { g -> if (g.frames > 0) out = delete(out, g) }
        return out
    }

    /** A sensible "quiet" level for [peaks]: a little above the quietest tenth of the sound, kept within sane limits. */
    fun quietLevel(peaks: FloatArray): Float {
        val nz = peaks.filter { it > 0f }.sorted()
        if (nz.isEmpty()) return 0.01f
        return (nz[nz.size / 10] * 2.5f).coerceIn(0.006f, 0.06f)
    }
}

/** Undo and redo: every edit made, and where we are among them. */
class EditHistory(first: Edit, private val limit: Int = 100) {
    private val list = ArrayList<Pair<Edit, String>>().apply { add(first to "") }
    private var at = 0

    val current: Edit get() = list[at].first
    val canUndo get() = at > 0
    val canRedo get() = at < list.size - 1
    /** What undo would take back ("Fade in"), for its label. */
    val undoLabel: String? get() = if (canUndo) list[at].second else null
    val redoLabel: String? get() = if (canRedo) list[at + 1].second else null

    fun push(e: Edit, label: String) {
        if (e == current) return
        while (list.size > at + 1) list.removeAt(list.size - 1)
        list += e to label; at++
        if (list.size > limit) { list.removeAt(0); at-- }
    }

    fun undo(): Edit { if (canUndo) at--; return current }
    fun redo(): Edit { if (canRedo) at++; return current }
}

/** Turns the edit into sound: reads the original through [read] and applies every clip's volume. */
object EditRender {
    /** Frames over which every cut is faded, so a cut never clicks (about 3 ms). */
    const val EDGE = 128

    /**
     * Fills [out] with [frames] frames of the edited sound starting at output frame [from] ([channels] interleaved). [read] puts
     * [n] frames of the original starting at a source frame into a buffer at an offset. Returns how many frames were written
     * (fewer at the end).
     */
    fun render(e: Edit, from: Long, frames: Int, channels: Int, out: ShortArray, scratch: ShortArray, read: (src: Long, n: Int, into: ShortArray) -> Unit): Int {
        var written = 0
        var pos = from
        while (written < frames) {
            val (i, off) = e.locate(pos) ?: break
            val c = e.clips[i]
            val n = min((frames - written).toLong(), c.frames - off).toInt()
            read(c.start + off, n, scratch)
            // A cut edge (where this clip does not carry straight on from the one before, or into the one after) is faded.
            val cutIn = i == 0 && c.start > 0 || i > 0 && e.clips[i - 1].end != c.start
            val cutOut = i == e.clips.size - 1 || e.clips[i + 1].start != c.end
            for (k in 0 until n) {
                val at = off + k
                var g = c.gainAt(at)
                if (cutIn && at < EDGE) g *= at.toFloat() / EDGE
                if (cutOut && c.frames - at <= EDGE) g *= ((c.frames - at - 1).coerceAtLeast(0)).toFloat() / EDGE
                for (ch in 0 until channels) {
                    val v = (scratch[k * channels + ch] * g).roundToLong().coerceIn(-32768, 32767)
                    out[(written + k) * channels + ch] = v.toInt().toShort()
                }
            }
            written += n; pos += n
        }
        return written
    }
}

/** What the waveform shows: how loud each column of the view is, worked out from the block peaks through the edit. */
object EditWave {
    /** [n] column heights (0..1) for output frames [viewStart] to [viewEnd]. */
    fun columns(e: Edit, peaks: FloatArray, block: Int, viewStart: Long, viewEnd: Long, n: Int): FloatArray {
        val out = FloatArray(n)
        if (n <= 0 || viewEnd <= viewStart || e.clips.isEmpty()) return out
        val per = (viewEnd - viewStart).toDouble() / n
        var ci = e.locate(viewStart.coerceIn(0, max(0, e.length - 1)))?.first ?: 0
        for (col in 0 until n) {
            val a = viewStart + (col * per).toLong(); val b = max(a + 1, viewStart + ((col + 1) * per).toLong())
            if (a >= e.length) break
            while (ci < e.clips.size - 1 && e.starts[ci + 1] <= a) ci++
            var m = 0f; var j = ci
            while (j < e.clips.size && e.starts[j] < b) {
                val c = e.clips[j]
                val s0 = max(a, e.starts[j]) - e.starts[j]; val s1 = min(b, e.starts[j] + c.frames) - e.starts[j]
                if (s1 > s0) {
                    val g = max(abs(c.gainAt(s0)), abs(c.gainAt(s1)))
                    m = max(m, peakIn(peaks, block, c.start + s0, c.start + s1) * g)
                }
                j++
            }
            out[col] = m.coerceIn(0f, 1f)
        }
        return out
    }

    private fun peakIn(p: FloatArray, block: Int, a: Long, b: Long) = EditOps.peakIn(p, block, a, b)
}

/** Times as the editor shows them: "1:05.3" (tenths) or "1:05:03" past an hour. */
object EditTime {
    fun of(frames: Long, rate: Int, tenths: Boolean = true): String {
        val ms = if (rate <= 0) 0 else frames * 1000 / rate
        val h = ms / 3_600_000; val m = ms / 60_000 % 60; val s = ms / 1000 % 60; val t = ms / 100 % 10
        return when {
            h > 0 -> "%d:%02d:%02d".format(h, m, s)
            tenths -> "%d:%02d.%d".format(m, s, t)
            else -> "%d:%02d".format(m, s)
        }
    }
}

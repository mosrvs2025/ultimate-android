package app.ultimate.studio

import java.util.UUID
import kotlin.math.roundToLong

enum class CanvasShape(val label: String, val ratio: Float) { Portrait("9:16", 9f / 16), Landscape("16:9", 16f / 9), Square("1:1", 1f) }
/** How a clip's caption is drawn. */
enum class CaptionStyle(val label: String) { Box("Box"), Bold("Bold"), Subtitle("Subtitle"), Pop("Pop") }
/** Caption colours as 0xRRGGBB. */
val CAPTION_COLORS = listOf(0xFFFFFF, 0xFFE14D, 0x7CF0A0, 0x6EC8FF, 0xFF6E9E)

/** One-tap output settings for where the film is going. */
enum class ExportPreset(val label: String, val blurb: String, val shape: CanvasShape, val shortSide: Int, val fill: Boolean) {
    Vertical("TikTok · Reels · Shorts", "9:16, 1080p, fills the screen", CanvasShape.Portrait, 1080, true),
    YouTube("YouTube", "16:9, 1080p", CanvasShape.Landscape, 1080, false),
    Square("Instagram post", "1:1, 1080p, fills the square", CanvasShape.Square, 1080, true),
    Message("For messaging", "720p, small file", CanvasShape.Portrait, 720, false);
    fun matches(p: StudioProject) = p.shape == shape && p.shortSide == shortSide && p.fillCanvas == fill
    fun applyTo(p: StudioProject) = p.copy(shape = shape, shortSide = shortSide, fillCanvas = fill)
}

/** A filter, as the numbers it changes: [contrast] and [lift] are added, the rest multiply. */
enum class Look(val label: String, val contrast: Float = 0f, val saturation: Float = 1f, val red: Float = 1f, val green: Float = 1f, val blue: Float = 1f, val lift: Float = 0f) {
    Natural("Natural"), Cinema("Cinema", contrast = 0.18f, red = 1.04f, blue = 0.94f), Warm("Warm", red = 1.12f, green = 1.02f, blue = 0.88f),
    Noir("Noir", contrast = 0.25f, saturation = 0f), Vivid("Vivid", contrast = 0.1f, saturation = 1.45f), Cool("Cool", red = 0.9f, blue = 1.14f),
    Golden("Golden", contrast = 0.06f, saturation = 1.15f, red = 1.16f, green = 1.05f, blue = 0.76f), Teal("Teal", contrast = 0.14f, saturation = 0.9f, red = 0.88f, green = 1.03f, blue = 1.1f),
    Vintage("Vintage", contrast = -0.12f, saturation = 0.6f, red = 1.1f, green = 1f, blue = 0.8f, lift = 0.05f),
    Dream("Dream", contrast = -0.15f, saturation = 1.1f, red = 1.08f, green = 0.98f, blue = 1.06f, lift = 0.06f),
    Faded("Faded", contrast = -0.1f, saturation = 0.45f, lift = 0.07f), Silver("Silver", contrast = 0.08f, saturation = 0f, red = 0.97f, blue = 1.05f),
}
data class StudioClip(
    val id: String = UUID.randomUUID().toString(), val uri: String, val name: String,
    val sourceMs: Long, val startMs: Long = 0, val endMs: Long = sourceMs,
    val speed: Float = 1f, val volume: Float = 1f, val look: Look = Look.Natural,
    val brightness: Float = 0f, val rotation: Int = 0, val title: String = "", val titlePosition: Int = 0,
    val captionStyle: CaptionStyle = CaptionStyle.Box, val captionColor: Int = 0xFFFFFF,
    /** Timed captions from speech, in the source file's milliseconds; shown with the clip's caption style. */
    val captions: List<app.ultimate.speech.Segment> = emptyList(),
    /** How strong [look] is, 0 to 1. */
    val lookAmount: Float = 1f,
    /** The person's own colour changes, each -1 to 1 (contrast -0.5 to 0.5) with 0 for none. */
    val contrast: Float = 0f, val saturation: Float = 0f, val warmth: Float = 0f,
    val motion: Motion = Motion.None,
    /** How the clip before gives way to this one. */
    val join: Join = Join.Cut,
    /** A photo or a frozen frame: no sound, and speed means nothing. */
    val still: Boolean = false,
    /** Wind, hum and rattle taken out of the clip's sound, so voices stand out. */
    val clean: Boolean = false,
) { val durationMs: Long get() = ((endMs - startMs) / speed.toDouble()).roundToLong() }
/** What a layer shows: text you type, one emoji sticker, or a picture of yours (its text is then the file in this app's own folder). */
enum class LayerKind { Text, Sticker, Picture }

/** How a text layer is drawn. */
enum class LayerStyle(val label: String) { Outline("Outline"), Box("Box"), Label("Label"), Glow("Glow"), Clean("Clean") }

/**
 * Something that floats over the film on its own track, for a stretch of time, whatever the clips underneath are doing: a title,
 * a caption, a sticker. [fx] and [fy] are where its centre is in the frame (0..1 across and down); [size] scales it (1 is a normal
 * title); [color] is 0xRRGGBB and is ignored for stickers; [angle] turns it, in degrees.
 */
data class StudioLayer(
    val id: String = UUID.randomUUID().toString(), val kind: LayerKind, val text: String, val startMs: Long, val endMs: Long,
    val fx: Float = 0.5f, val fy: Float = 0.5f, val size: Float = 1f, val color: Int = 0xFFFFFF,
    val angle: Float = 0f, val style: LayerStyle = LayerStyle.Outline, val anim: LayerAnim = LayerAnim.None,
) {
    val durationMs get() = endMs - startMs
    /** What it is called on the timeline and in lists. */
    val label get() = if (kind == LayerKind.Picture) "Picture" else text.lineSequence().first()
}

data class StudioMusic(val uri: String, val name: String, val durationMs: Long, val startMs: Long = 0, val volume: Float = 0.5f)
data class StudioProject(
    val id: String = UUID.randomUUID().toString(), val name: String = "Untitled film",
    val updatedAt: Long = System.currentTimeMillis(), val clips: List<StudioClip> = emptyList(),
    val shape: CanvasShape = CanvasShape.Portrait, val fillCanvas: Boolean = false,
    val music: StudioMusic? = null, val bpm: Int = 120, val beatOffsetMs: Long = 0,
    val shortSide: Int = 720,
    /** Fades the whole film's sound in at the start and out at the end. */
    val fadeInMs: Long = 0, val fadeOutMs: Long = 0,
    /** Overlay layers (text and stickers) over the whole film. */
    val layers: List<StudioLayer> = emptyList(),
) {
    val durationMs get() = clips.sumOf { it.durationMs }
    val width get() = if (shape == CanvasShape.Landscape) even(shortSide * 16 / 9) else shortSide
    val height get() = if (shape == CanvasShape.Portrait) even(shortSide * 16 / 9) else shortSide
    private fun even(n: Int) = n / 2 * 2
}
data class StudioExport(val id: String, val name: String, val uri: String, val createdAt: Long, val durationMs: Long, val bytes: Long, val width: Int, val height: Int)

object Layers {
    const val MIN_MS = 300L
    val STICKERS = listOf("🔥", "😂", "❤️", "⭐", "👑", "🎉", "💯", "✅", "😎", "👀", "🚀", "💥", "✨", "🥳", "😍", "😭", "💀", "🤯", "👇", "👉", "🎵", "🐶", "☀️", "🍕")

    /** A new layer at [at]: three seconds long (shorter if the film ends sooner), near the lower third for text and centred for stickers. */
    fun create(p: StudioProject, kind: LayerKind, text: String, at: Long): StudioLayer {
        val total = p.durationMs.coerceAtLeast(MIN_MS)
        val len = minOf(3000L, total)
        val start = at.coerceIn(0, (total - len).coerceAtLeast(0))
        return StudioLayer(kind = kind, text = text, startMs = start, endMs = start + len, fy = if (kind == LayerKind.Text) 0.78f else 0.5f, size = if (kind == LayerKind.Sticker) 1.6f else 1f)
    }

    /** Which row each layer's bar goes on, so bars that share time never cover each other: the first row that is free. */
    fun rows(p: StudioProject): Map<String, Int> {
        val ends = ArrayList<Long>(); val out = HashMap<String, Int>()
        p.layers.sortedBy { it.startMs }.forEach { l ->
            val row = ends.indexOfFirst { it <= l.startMs }.let { if (it >= 0) it else { ends += 0L; ends.lastIndex } }
            ends[row] = l.endMs; out[l.id] = row
        }
        return out
    }

    /** Moves a whole layer to [startMs] without changing how long it is. */
    fun moveTo(l: StudioLayer, startMs: Long, total: Long): StudioLayer { val s = startMs.coerceIn(0, (total - l.durationMs).coerceAtLeast(0)); return l.copy(startMs = s, endMs = s + l.durationMs) }

    /** Layers showing at [ms], in the order they were added (later ones on top). */
    fun activeAt(p: StudioProject, ms: Long) = p.layers.filter { ms >= it.startMs && ms < it.endMs }

    /** Keeps a layer inside the film, at least [MIN_MS] long, with its position and size in range. */
    fun clamp(l: StudioLayer, total: Long): StudioLayer {
        val t = total.coerceAtLeast(MIN_MS)
        val s = l.startMs.coerceIn(0, t - MIN_MS)
        val e = l.endMs.coerceIn(s + MIN_MS, t)
        return l.copy(startMs = s, endMs = e, fx = l.fx.coerceIn(0f, 1f), fy = l.fy.coerceIn(0f, 1f), size = l.size.coerceIn(0.4f, 4f), angle = ((l.angle % 360f) + 540f) % 360f - 180f)
    }

    /** After the film gets shorter or longer, layers that no longer fit are pulled back inside it; layers entirely beyond the end are dropped. */
    fun refit(p: StudioProject): List<StudioLayer> = p.layers.filter { it.startMs < p.durationMs - MIN_MS || p.durationMs <= MIN_MS }.map { clamp(it, p.durationMs) }
}

object Timeline {
    const val MIN_CLIP_MS = 100L
    fun validate(project: StudioProject) {
        require(project.clips.isNotEmpty()) { "Add at least one video" }
        require(project.shortSide in listOf(720, 1080)) { "Choose a supported export size" }
        project.clips.forEach { c ->
            require(c.uri.isNotBlank() && c.startMs >= 0 && c.endMs <= c.sourceMs && c.endMs - c.startMs >= MIN_CLIP_MS) { "Invalid trim in ${c.name}" }
            require(c.speed in 0.25f..4f && c.speed.isFinite()) { "Invalid playback speed" }
            require(c.volume in 0f..1f && c.volume.isFinite()) { "Invalid clip volume" }
            require(c.brightness in -0.5f..0.5f && c.rotation % 90 == 0) { "Invalid picture adjustment" }
        }
        project.music?.let { require(it.startMs >= 0 && it.durationMs - it.startMs >= MIN_CLIP_MS && it.volume in 0f..1f) { "Invalid music trim or volume" } }
    }
    fun offset(project: StudioProject, id: String): Long = project.clips.takeWhile { it.id != id }.sumOf { it.durationMs }

    /** The clip under [globalMs] on the output clock, and how far into it (output ms). The very end belongs to the last clip. */
    fun locate(project: StudioProject, globalMs: Long): Pair<StudioClip, Long>? {
        if (project.clips.isEmpty()) return null
        var start = 0L
        project.clips.forEachIndexed { i, c ->
            val end = start + c.durationMs
            if (globalMs < end || i == project.clips.lastIndex) return c to (globalMs - start).coerceIn(0, c.durationMs)
            start = end
        }
        return null
    }

    /** Moves the clip at [from] to [to], shifting the others. */
    fun <T> reorder(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices) return list
        val target = to.coerceIn(0, list.lastIndex)
        return list.toMutableList().apply { add(target, removeAt(from)) }
    }

    /** Where a lifted clip would land after moving [offsetPx] from slot [start], with slots [slotPx] wide. */
    fun reorderSlot(start: Int, offsetPx: Float, slotPx: Float, count: Int): Int =
        (start + kotlin.math.round(offsetPx / slotPx).toInt()).coerceIn(0, (count - 1).coerceAtLeast(0))

    /** Which cut new clips go into when added at [ms]: the nearest one, counted from 0 for before the first clip. */
    fun insertIndex(project: StudioProject, ms: Long): Int = boundaries(project).withIndex().minByOrNull { kotlin.math.abs(it.value - ms) }?.index ?: 0

    /** Clip edges on the output clock, for snapping the playhead. */
    fun boundaries(project: StudioProject): List<Long> = project.clips.runningFold(0L) { at, c -> at + c.durationMs }

    /** Moves the in-point, keeping at least [MIN_CLIP_MS] and staying inside the source. */
    fun trimStart(c: StudioClip, startMs: Long): StudioClip = c.copy(startMs = startMs.coerceIn(0, (c.endMs - MIN_CLIP_MS).coerceAtLeast(0)))

    /** Moves the out-point, keeping at least [MIN_CLIP_MS] and staying inside the source. */
    fun trimEnd(c: StudioClip, endMs: Long): StudioClip = c.copy(endMs = endMs.coerceIn(c.startMs + MIN_CLIP_MS, maxOf(c.sourceMs, c.startMs + MIN_CLIP_MS)))
    fun split(clip: StudioClip, outputPositionMs: Long): List<StudioClip> {
        val sourceAt = clip.startMs + (outputPositionMs * clip.speed).roundToLong()
        require(sourceAt - clip.startMs >= MIN_CLIP_MS && clip.endMs - sourceAt >= MIN_CLIP_MS) { "Move the playhead away from the clip edges" }
        return listOf(clip.copy(endMs = sourceAt), clip.copy(id = UUID.randomUUID().toString(), startMs = sourceAt, join = Join.Cut))
    }

    /**
     * Takes the stretches in [removeMs] (milliseconds from the clip's in-point in the SOURCE, before speed) out of [clip], leaving the
     * pieces between them as separate clips with the clip's settings. Pieces under [MIN_CLIP_MS] are dropped. A clip with nothing
     * to remove comes back unchanged.
     */
    fun removeRanges(clip: StudioClip, removeMs: List<LongRange>): List<StudioClip> {
        val cuts = removeMs.map { (clip.startMs + it.first).coerceAtLeast(clip.startMs)..(clip.startMs + it.last + 1).coerceAtMost(clip.endMs) }.filter { it.last - it.first > 0 }.sortedBy { it.first }
        if (cuts.isEmpty()) return listOf(clip)
        val pieces = ArrayList<LongRange>(); var at = clip.startMs
        for (c in cuts) { if (c.first > at) pieces += at..c.first; at = maxOf(at, c.last) }
        if (clip.endMs > at) pieces += at..clip.endMs
        val kept = pieces.filter { it.last - it.first >= MIN_CLIP_MS }
        return kept.mapIndexed { i, r -> clip.copy(id = if (i == 0) clip.id else UUID.randomUUID().toString(), startMs = r.first, endMs = r.last, join = if (i == 0) clip.join else Join.Cut) }
    }

    fun beatMs(index: Int, bpm: Int, offsetMs: Long = 0): Long {
        require(bpm in 30..300 && index >= 0)
        return offsetMs + (index * 60000.0 / bpm).roundToLong()
    }
    fun nearestBeat(timeMs: Long, bpm: Int, offsetMs: Long): Long {
        require(bpm in 30..300)
        val index = ((timeMs - offsetMs) * bpm / 60000.0).roundToLong().coerceAtLeast(0)
        return offsetMs + (index * 60000.0 / bpm).roundToLong()
    }
    /** Cuts at an explicit BPM grid. This is not audio beat detection. */
    fun cutToBeats(project: StudioProject, beatsPerClip: Int): StudioProject {
        require(beatsPerClip in 1..32 && project.bpm in 30..300)
        var cursor = 0L
        val clips = project.clips.mapIndexed { i, c ->
            val target = beatMs((i + 1) * beatsPerClip, project.bpm, project.beatOffsetMs)
            val length = target - cursor
            val sourceLength = (length * c.speed).roundToLong()
            require(length >= MIN_CLIP_MS && c.endMs - c.startMs >= sourceLength) { "${c.name} is too short for $beatsPerClip beats. Trim or slow it down first." }
            cursor = target
            c.copy(endMs = c.startMs + sourceLength)
        }
        return project.copy(clips = clips)
    }
}

/** Pure timeline history: edits are undoable, selection/playback aren't edits. */
class StudioHistory {
    private val past = ArrayDeque<StudioProject>()
    private val future = ArrayDeque<StudioProject>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    fun record(before: StudioProject) { past.addLast(before); if (past.size > 80) past.removeFirst(); future.clear() }
    fun undo(current: StudioProject): StudioProject? = if (past.isEmpty()) null else { future.addLast(current); past.removeLast() }
    fun redo(current: StudioProject): StudioProject? = if (future.isEmpty()) null else { past.addLast(current); future.removeLast() }
    fun clear() { past.clear(); future.clear() }
}

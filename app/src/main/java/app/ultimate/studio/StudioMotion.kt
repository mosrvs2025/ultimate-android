package app.ultimate.studio

import android.graphics.Matrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import kotlin.math.roundToLong

/** How one clip gives way to the next. Kept on the clip that comes in. Each is drawn on both sides of the cut; nothing overlaps, so the film keeps its length. */
enum class Join(val label: String) { Cut("Cut"), Fade("Fade"), Flash("Flash"), Zoom("Zoom"), Slide("Slide"), Spin("Spin") }

/** A slow camera move over a whole clip. */
enum class Motion(val label: String) { None("Still"), ZoomIn("Zoom in"), ZoomOut("Zoom out"), PanLeft("Drift left"), PanRight("Drift right") }

/** What a clip's picture is doing at one moment. [dx] is in half-frames; [black] and [white] go from 0 (picture) to 1 (all black or white). */
data class Shot(val scale: Float = 1f, val dx: Float = 0f, val degrees: Float = 0f, val black: Float = 0f, val white: Float = 0f)

object Moves {
    /** A join takes this long in all, half on each side of the cut. */
    const val JOIN_MS = 500L
    private const val REACH = 0.18f

    /** The joins at the two ends of [c]: into it (never for the first clip) and out of it. */
    fun joins(p: StudioProject, c: StudioClip): Pair<Join, Join> {
        val i = p.clips.indexOfFirst { it.id == c.id }
        return (if (i > 0) p.clips[i].join else Join.Cut) to (p.clips.getOrNull(i + 1)?.join?.takeIf { i >= 0 } ?: Join.Cut)
    }

    fun moves(p: StudioProject, c: StudioClip) = c.motion != Motion.None || joins(p, c).let { it.first != Join.Cut || it.second != Join.Cut }

    /** The picture of [c] when it is showing [sourceMs] of its file. */
    fun at(c: StudioClip, into: Join, out: Join, sourceMs: Long): Shot {
        val length = c.durationMs.toFloat().coerceAtLeast(1f)
        val t = ((sourceMs - c.startMs) / c.speed).coerceIn(0f, length)
        val along = t / length
        val half = minOf(JOIN_MS / 2f, length / 2f)
        val e = if (into == Join.Cut) 0f else (1f - t / half).coerceIn(0f, 1f)
        val x = if (out == Join.Cut) 0f else (1f - (length - t) / half).coerceIn(0f, 1f)
        var scale = when (c.motion) { Motion.None -> 1f; Motion.ZoomIn -> 1f + REACH * along; Motion.ZoomOut -> 1f + REACH * (1f - along); else -> 1f + REACH }
        var dx = when (c.motion) { Motion.PanLeft -> REACH * (1f - 2f * along); Motion.PanRight -> REACH * (2f * along - 1f); else -> 0f }
        var degrees = 0f; var black = 0f; var white = 0f
        // The way in slows to a stop and the way out speeds up, so the two halves read as one movement through the cut.
        fun side(j: Join, k: Float, coming: Boolean) {
            if (k <= 0f) return
            val q = k * k; val sign = if (coming) 1f else -1f
            when (j) {
                Join.Cut -> Unit
                Join.Fade -> black = maxOf(black, k)
                Join.Flash -> white = maxOf(white, k)
                Join.Zoom -> scale *= 1f + 1.2f * q
                Join.Slide -> dx += sign * 2f * q
                Join.Spin -> { degrees += -sign * 70f * q; scale *= 1f + 1.2f * q }
            }
        }
        side(into, e, true); side(out, x, false)
        return Shot(scale, dx, degrees, black, white)
    }
}

/**
 * Tells an effect which moment of the clip's file a frame shows. The two pipelines stamp frames differently (the export counts from the
 * start of the film, the player from its own clock), so neither stamp is trusted for more than it is worth.
 */
interface ClipClock { fun sourceMs(presentationTimeUs: Long): Long }

/** For export: every frame passes in order from the clip's first, so time is counted from the first one seen. */
class ExportClock(private val startMs: Long) : ClipClock {
    private var first: Long? = null
    override fun sourceMs(presentationTimeUs: Long): Long = startMs + (presentationTimeUs - (first ?: presentationTimeUs.also { first = it })) / 1000
}

/** For the preview: the player says where it is, which stays right after any jump. */
class LiveClock : ClipClock {
    @Volatile var nowMs = 0L
    override fun sourceMs(presentationTimeUs: Long) = nowMs
}

/** Camera moves and the moving half of joins. Works in the frame's own -1..1 square, with turns corrected for its shape. */
@androidx.annotation.OptIn(UnstableApi::class)
class ShotTransform(private val aspect: Float, private val shot: (Long) -> Shot) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix = shot(presentationTimeUs).let { s ->
        Matrix().apply {
            postScale(s.scale, s.scale)
            if (s.degrees != 0f) { postScale(aspect, 1f); postRotate(s.degrees); postScale(1f / aspect, 1f) }
            postTranslate(s.dx, 0f)
        }
    }
}

/** The dark or bright half of a join. */
@androidx.annotation.OptIn(UnstableApi::class)
class ShotLight(private val shot: (Long) -> Shot) : RgbMatrix {
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val s = shot(presentationTimeUs); val k = (1f - s.black) * (1f - s.white)
        return floatArrayOf(k, 0f, 0f, 0f, 0f, k, 0f, 0f, 0f, 0f, k, 0f, s.white, s.white, s.white, 1f)
    }
}

/** A clip's colours: the look (at its strength) and the person's own adjustments, as one set of numbers used by preview, export and thumbnails. */
data class Grade(val contrast: Float, val saturation: Float, val red: Float, val green: Float, val blue: Float, val lift: Float) {
    val plain get() = saturation == 1f && red == 1f && green == 1f && blue == 1f && lift == 0f

    /** Row by row: what goes into each of red, green and blue, then what is added. */
    fun rows(): List<FloatArray> {
        val w = floatArrayOf(0.2126f, 0.7152f, 0.0722f); val gain = floatArrayOf(red, green, blue)
        return List(3) { i -> FloatArray(4) { j -> if (j == 3) lift else gain[i] * ((1f - saturation) * w[j] + if (i == j) saturation else 0f) } }
    }

    companion object {
        fun of(c: StudioClip): Grade {
            val l = c.look; val k = c.lookAmount
            fun mix(full: Float, none: Float = 1f) = none + (full - none) * k
            return Grade(
                contrast = (mix(l.contrast, 0f) + c.contrast).coerceIn(-0.9f, 0.9f),
                saturation = (mix(l.saturation) * (1f + c.saturation)).coerceIn(0f, 2.5f),
                red = mix(l.red) * (1f + 0.2f * c.warmth), green = mix(l.green), blue = mix(l.blue) * (1f - 0.2f * c.warmth),
                lift = mix(l.lift, 0f),
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class GradeMatrix(g: Grade) : RgbMatrix {
    private val m = g.rows().let { r -> FloatArray(16) { k -> val col = k / 4; val row = k % 4; if (row == 3) (if (col == 3) 1f else 0f) else r[row][col] } }
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean) = m
}

/** How a text or sticker comes and goes. */
enum class LayerAnim(val label: String) { None("Still"), Fade("Fade"), Pop("Pop"), Rise("Rise") }

/** How a layer looks at one moment of its life. [dy] is a share of the frame's height, downwards. */
data class LayerPose(val alpha: Float = 1f, val scale: Float = 1f, val dy: Float = 0f)

object LayerMoves {
    const val MS = 280f
    fun at(l: StudioLayer, ms: Long): LayerPose {
        if (l.anim == LayerAnim.None) return LayerPose()
        val span = minOf(MS, l.durationMs / 2f).coerceAtLeast(1f)
        val inK = ((ms - l.startMs) / span).coerceIn(0f, 1f); val outK = ((l.endMs - ms) / span).coerceIn(0f, 1f)
        val k = minOf(inK, outK)
        return when (l.anim) {
            LayerAnim.None -> LayerPose()
            LayerAnim.Fade -> LayerPose(alpha = k)
            // A touch past full size on the way in, then back.
            LayerAnim.Pop -> LayerPose(alpha = (k * 3f).coerceAtMost(1f), scale = if (inK < 1f) back(inK) else outK.coerceAtLeast(0.05f))
            LayerAnim.Rise -> LayerPose(alpha = k, dy = 0.06f * (1f - inK) * (1f - inK))
        }
    }
    private fun back(k: Float): Float { val u = k - 1f; return (1f + 2.7f * u * u * u + 1.7f * u * u).coerceAtLeast(0.05f) }
}

/** Keeps text and stickers with the footage they were put on when clips before or under them change. */
object Follow {
    fun layers(before: StudioProject, after: StudioProject): List<StudioLayer> {
        val was = before.durationMs; val now = after.durationMs
        return after.layers.map { l ->
            when {
                before.clips.isEmpty() || l !in before.layers -> l                                  // added or moved in this same edit
                l.startMs <= 0 && l.endMs >= was -> l.copy(startMs = 0, endMs = now)                // over the whole film stays over the whole film
                else -> {
                    val start = map(before, after, l.startMs) ?: return@map l
                    val end = map(before, after, l.endMs - 1, end = true) ?: (start + l.durationMs)
                    // Clips that swapped places can leave the end before the start: then only the start is followed.
                    l.copy(startMs = start, endMs = if (end - start >= Layers.MIN_MS) end else start + l.durationMs)
                }
            }
        }
    }

    /** Where the frame that was at [ms] is now; the nearest one left if it was trimmed away ([end]: the moment that frame is over); null if its clip is gone. */
    private fun map(before: StudioProject, after: StudioProject, ms: Long, end: Boolean = false): Long? {
        val (clip, into) = Timeline.locate(before, ms) ?: return null
        val src = clip.startMs + (into * clip.speed).roundToLong()
        val known = before.clips.mapTo(HashSet()) { it.id }
        fun has(c: StudioClip) = src >= c.startMs && src < c.endMs
        val same = after.clips.firstOrNull { it.id == clip.id }
        val home = same?.takeIf(::has) ?: after.clips.firstOrNull { it.id !in known && it.uri == clip.uri && has(it) } ?: same ?: return null
        return Timeline.offset(after, home.id) + (((src + if (end) clip.speed else 0f).coerceIn(home.startMs.toFloat(), home.endMs.toFloat()) - home.startMs) / home.speed).roundToLong()
    }
}

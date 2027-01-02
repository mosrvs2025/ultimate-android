package app.ultimate.retouch

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One way a picture can be developed. Every dial is -1..1 (0 leaves the picture alone); [mono] is 0..1. */
data class Look(
    val light: Float = 0f, val contrast: Float = 0f, val highlights: Float = 0f, val shadows: Float = 0f,
    val color: Float = 0f, val warmth: Float = 0f, val tint: Float = 0f, val fade: Float = 0f,
    val sharp: Float = 0f, val vignette: Float = 0f, val grain: Float = 0f, val mono: Float = 0f,
) {
    fun values() = floatArrayOf(light, contrast, highlights, shadows, color, warmth, tint, fade, sharp, vignette, grain, mono)
    val plain get() = values().all { abs(it) < 0.005f }

    /** This look with [other] laid on top of it, [much] of the way. */
    fun plus(other: Look, much: Float): Look {
        val a = values(); val b = other.values()
        return of(FloatArray(a.size) { (a[it] + b[it] * much).coerceIn(if (it == 11) 0f else -1f, 1f) })
    }

    fun text() = values().joinToString(",") { ((it * 1000).roundToInt() / 1000f).toString() }

    companion object {
        fun of(v: FloatArray) = Look(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11])
        fun read(s: String): Look? = s.split(",").mapNotNull { it.toFloatOrNull()?.takeIf { f -> f.isFinite() }?.coerceIn(-1f, 1f) }.takeIf { it.size == 12 }?.let { of(it.toFloatArray()) }
    }
}

/** The ready-made looks, by name. */
val FILTERS: List<Pair<String, Look>> = listOf(
    "Clean" to Look(light = 0.08f, contrast = 0.1f, color = 0.08f, sharp = 0.25f),
    "Golden" to Look(light = 0.05f, warmth = 0.45f, color = 0.12f, highlights = -0.15f, vignette = 0.15f),
    "Cool" to Look(warmth = -0.4f, contrast = 0.1f, color = -0.05f, shadows = 0.1f),
    "Film" to Look(contrast = -0.08f, fade = 0.35f, warmth = 0.15f, color = -0.12f, grain = 0.3f),
    "Punch" to Look(contrast = 0.35f, color = 0.35f, sharp = 0.35f, shadows = -0.1f),
    "Soft" to Look(light = 0.12f, contrast = -0.2f, highlights = 0.1f, fade = 0.2f, color = -0.08f),
    "Cream" to Look(light = 0.15f, warmth = 0.2f, tint = 0.08f, contrast = -0.12f, color = -0.2f, fade = 0.15f),
    "Teal night" to Look(warmth = -0.25f, tint = -0.2f, contrast = 0.25f, shadows = -0.2f, vignette = 0.35f),
    "Sunset" to Look(warmth = 0.5f, tint = 0.3f, color = 0.25f, light = -0.05f, vignette = 0.2f),
    "Noir" to Look(mono = 1f, contrast = 0.4f, shadows = -0.2f, vignette = 0.4f, grain = 0.25f),
    "Silver" to Look(mono = 1f, light = 0.08f, fade = 0.15f, contrast = 0.1f),
    "Bright day" to Look(light = 0.22f, shadows = 0.3f, highlights = -0.2f, color = 0.18f),
)

/** The picture math. Colors are 0xAARRGGBB; alpha is kept. */
object Develop {
    private fun luma(r: Int, g: Int, b: Int) = (r * 299 + g * 587 + b * 114) / 1000

    /** Light, contrast, highlights, shadows and fade move brightness only, so they fit in one table. */
    private fun tone(l: Look): IntArray = IntArray(256) { i ->
        var v = i / 255f
        if (l.light != 0f) v = v.pow(2f.pow(-l.light * 1.1f))
        if (l.shadows != 0f) v += l.shadows * 0.35f * (1 - v).pow(3) * v * 3f
        if (l.highlights != 0f) v += l.highlights * 0.35f * v.pow(3) * (1 - v) * 3f
        if (l.contrast != 0f) { val s = v * v * (3 - 2 * v); v += (s - v) * l.contrast * 1.2f }
        if (l.fade > 0f) v = l.fade * 0.18f + v * (1 - l.fade * 0.24f)
        (v * 255).roundToInt().coerceIn(0, 255)
    }

    /**
     * [src] developed with [l] into a new array. [w] and [h] are needed for the vignette, grain and sharpening.
     * [from] and [to] are rows, so a big picture can be done in pieces.
     */
    fun apply(src: IntArray, w: Int, h: Int, l: Look, out: IntArray = IntArray(src.size), from: Int = 0, to: Int = h): IntArray {
        if (l.plain) { src.copyInto(out, from * w, from * w, to * w); return out }
        val t = tone(l); val sat = 1f + l.color; val warm = l.warmth * 28f; val tint = l.tint * 22f
        val cx = w / 2f; val cy = h / 2f; val far = cx * cx + cy * cy
        // The sharpening looks a step away that grows with the picture, so the preview and the saved copy match.
        val step = max(1, min(w, h) / 900); val speck = max(1, min(w, h) / 700)
        for (y in from until to) for (x in 0 until w) {
            val p = y * w + x; val c = src[p]
            var r = c shr 16 and 255; var g = c shr 8 and 255; var b = c and 255
            if (l.sharp != 0f && x >= step && y >= step && x < w - step && y < h - step) {
                val a = src[p - step]; val d = src[p + step]; val e = src[p - w * step]; val f = src[p + w * step]
                val here = luma(r, g, b)
                val around = (luma(a shr 16 and 255, a shr 8 and 255, a and 255) + luma(d shr 16 and 255, d shr 8 and 255, d and 255) +
                    luma(e shr 16 and 255, e shr 8 and 255, e and 255) + luma(f shr 16 and 255, f shr 8 and 255, f and 255)) / 4
                val more = ((here - around) * l.sharp * 1.2f).toInt()
                r = (r + more).coerceIn(0, 255); g = (g + more).coerceIn(0, 255); b = (b + more).coerceIn(0, 255)
            }
            r = t[r]; g = t[g]; b = t[b]
            var fr = r.toFloat(); var fg = g.toFloat(); var fb = b.toFloat()
            fr += warm + tint * 0.5f; fg -= tint; fb += -warm + tint * 0.5f
            val grey = 0.299f * fr + 0.587f * fg + 0.114f * fb
            if (sat != 1f) { fr = grey + (fr - grey) * sat; fg = grey + (fg - grey) * sat; fb = grey + (fb - grey) * sat }
            if (l.mono > 0f) { fr += (grey - fr) * l.mono; fg += (grey - fg) * l.mono; fb += (grey - fb) * l.mono }
            if (l.vignette != 0f) {
                val d = ((x - cx) * (x - cx) + (y - cy) * (y - cy)) / far
                val k = 1f - l.vignette * 0.75f * d * d
                fr *= k; fg *= k; fb *= k
            }
            if (l.grain > 0f) {
                var n = (x / speck) * 374761393 + (y / speck) * 668265263; n = (n xor (n shr 13)) * 1274126177
                val g2 = (((n ushr 24) - 128) / 128f) * l.grain * 22f
                fr += g2; fg += g2; fb += g2
            }
            out[p] = (c and -0x1000000) or (fr.toInt().coerceIn(0, 255) shl 16) or (fg.toInt().coerceIn(0, 255) shl 8) or fb.toInt().coerceIn(0, 255)
        }
        return out
    }

    /** What one tap on Enhance would dial in, read from the picture itself. A picture that is already fine gets very little. */
    fun enhance(src: IntArray): Look {
        if (src.isEmpty()) return Look()
        val hist = IntArray(256); var sum = 0L; var chroma = 0L; var n = 0; var rs = 0L; var bs = 0L
        var i = 0; val stride = max(1, src.size / 40000)
        while (i < src.size) {
            val c = src[i]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            val y = luma(r, g, b); hist[y]++; sum += y; chroma += max(r, max(g, b)) - min(r, min(g, b)); rs += r; bs += b; n++; i += stride
        }
        fun at(q: Double): Int { var seen = 0; for (v in 0..255) { seen += hist[v]; if (seen >= q * n) return v }; return 255 }
        val low = at(0.01); val high = at(0.99); val mean = sum.toFloat() / n
        val light = ((118f - mean) / 160f).coerceIn(-0.25f, 0.45f)
        val contrast = ((200 - (high - low)) / 260f).coerceIn(0f, 0.4f)
        val shadows = if (at(0.1) < 40) ((40 - at(0.1)) / 80f).coerceIn(0f, 0.4f) else 0f
        val highlights = if (at(0.9) > 230) -((at(0.9) - 230) / 60f).coerceIn(0f, 0.35f) else 0f
        val color = ((60f - chroma.toFloat() / n) / 250f).coerceIn(0f, 0.2f)
        // Only a strong cast is corrected, and only part of the way: a sunset is meant to be orange.
        val cast = (rs - bs).toFloat() / n
        val warmth = if (abs(cast) > 35f) (-(cast - 35f * kotlin.math.sign(cast)) / 150f).coerceIn(-0.25f, 0.25f) else 0f
        return Look(light = light, contrast = contrast, highlights = highlights, shadows = shadows, color = color, warmth = warmth, sharp = 0.2f)
    }

    /**
     * Gentle skin smoothing: where [mask] says skin, each spot is averaged with its neighbours that are nearly its own colour,
     * so pores and blotches soften while edges stay. [amount] is 0..1; part of the texture is always kept.
     */
    fun smooth(src: IntArray, w: Int, h: Int, mask: ByteArray, amount: Float): IntArray {
        val out = src.copyOf(); if (amount <= 0f) return out
        val r = max(2, min(w, h) / 160); val hop = max(1, r / 3)
        for (y in 0 until h) for (x in 0 until w) {
            val p = y * w + x; val m = mask[p].toInt() and 255; if (m == 0) continue
            val c = src[p]; val cr = c shr 16 and 255; val cg = c shr 8 and 255; val cb = c and 255
            var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
            var dy = -r; while (dy <= r) { var dx = -r; while (dx <= r) {
                val qx = x + dx; val qy = y + dy
                if (qx in 0 until w && qy in 0 until h) {
                    val q = src[qy * w + qx]; val qr = q shr 16 and 255; val qg = q shr 8 and 255; val qb = q and 255
                    val d = sqrt(((qr - cr) * (qr - cr) + (qg - cg) * (qg - cg) + (qb - cb) * (qb - cb)).toFloat())
                    val wt = max(0f, 1f - d / 48f); sr += qr * wt; sg += qg * wt; sb += qb * wt; sw += wt
                }
                dx += hop }; dy += hop }
            val k = min(0.85f, amount) * (m / 255f)
            val nr = (cr + (sr / sw - cr) * k).roundToInt(); val ng = (cg + (sg / sw - cg) * k).roundToInt(); val nb = (cb + (sb / sw - cb) * k).roundToInt()
            out[p] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
        }
        return out
    }

    /** Colours what [mask] covers (lips, cheeks) with [tone], keeping its light and shade. */
    fun paint(px: IntArray, mask: ByteArray, tone: Int, amount: Float) {
        if (amount <= 0f) return
        val tr = tone shr 16 and 255; val tg = tone shr 8 and 255; val tb = tone and 255; val tl = max(1, luma(tr, tg, tb))
        for (p in px.indices) {
            val m = mask[p].toInt() and 255; if (m == 0) continue
            val c = px[p]; val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            val y = luma(r, g, b).toFloat() / tl; val k = amount.coerceAtMost(1f) * m / 255f
            val nr = (r + (min(255f, tr * y) - r) * k).roundToInt(); val ng = (g + (min(255f, tg * y) - g) * k).roundToInt(); val nb = (b + (min(255f, tb * y) - b) * k).roundToInt()
            px[p] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /** The largest piece of a [w] by [h] picture with the shape [across]:[down], from its middle: left, top, width, height. */
    fun crop(w: Int, h: Int, across: Int, down: Int): IntArray {
        var cw = w; var ch = (w.toLong() * down / across).toInt()
        if (ch > h) { ch = h; cw = (h.toLong() * across / down).toInt() }
        cw = cw.coerceIn(1, w); ch = ch.coerceIn(1, h)
        return intArrayOf((w - cw) / 2, (h - ch) / 2, cw, ch)
    }
}

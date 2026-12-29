package app.ultimate.cutout

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What is picked in a picture: how much of each spot, 0 to 255. It is smaller than the picture and laid over it. */
internal class Veil(val w: Int, val h: Int, val a: ByteArray = ByteArray(w * h)) {
    operator fun get(p: Int) = a[p].toInt() and 255
    val empty get() = a.all { it.toInt() == 0 }
    fun copy() = Veil(w, h, a.copyOf())

    /** Adds what [o] has, or takes it away. */
    fun with(o: Veil, add: Boolean) = Veil(w, h, ByteArray(a.size) { p -> val y = p / w * o.h / h; val x = p % w * o.w / w; val v = o[y * o.w + x]; (if (add) max(this[p], v) else min(this[p], 255 - v)).toByte() })

    /** A rub from one place to another. All in parts of the picture, 0 to 1; [thick] is part of its width. */
    fun rub(x0: Float, y0: Float, x1: Float, y1: Float, thick: Float, add: Boolean) {
        val ax = x0 * w; val ay = y0 * h; val bx = x1 * w; val by = y1 * h; val r = max(1.5f, thick * w); val long = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
        for (y in max(0, (min(ay, by) - r).toInt())..min(h - 1, ceil(max(ay, by) + r).toInt())) for (x in max(0, (min(ax, bx) - r).toInt())..min(w - 1, ceil(max(ax, bx) + r).toInt())) {
            val t = if (long < 1e-6f) 0f else (((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / long).coerceIn(0f, 1f); val d = hypot(x - ax - t * (bx - ax), y - ay - t * (by - ay))
            val v = ((r - d + 0.5f).coerceIn(0f, 1f) * 255).toInt(); if (v > 0) { val p = y * w + x; a[p] = (if (add) max(this[p], v) else min(this[p], 255 - v)).toByte() } }
    }

    /** The part of the picture it covers, 0 to 1 each way; null when nothing is picked. */
    fun box(): RectF? { var l = w; var t = h; var r = -1; var b = -1; for (p in a.indices) if (this[p] > 24) { val x = p % w; val y = p / w; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        return if (r < 0) null else RectF(l.toFloat() / w, t.toFloat() / h, (r + 1f) / w, (b + 1f) / h) }

    fun bitmap(color: Int = Color.WHITE): Bitmap { val c = color and 0xFFFFFF; return Bitmap.createBitmap(IntArray(a.size) { (this[it] shl 24) or c }, w, h, Bitmap.Config.ARGB_8888) }

    companion object {
        const val SIDE = 768
        fun over(w: Int, h: Int): Veil { val s = min(1f, SIDE.toFloat() / max(w, h)); return Veil(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt())) }

        /**
         * From what the model thinks of each spot (0 to 1) to a clean piece: only what hangs together with the spot that was touched,
         * without the faint smears it leaves elsewhere. Null when it saw nothing there.
         */
        fun of(p: FloatArray, w: Int, h: Int, x: Float, y: Float): Veil? {
            var at = (y * h).toInt().coerceIn(0, h - 1) * w + (x * w).toInt().coerceIn(0, w - 1)
            if (p[at] < 0.5f) { val cx = at % w; val cy = at / w; var best = Float.MAX_VALUE; var to = -1; val r = w / 25 + 1
                for (b in max(0, cy - r)..min(h - 1, cy + r)) for (a in max(0, cx - r)..min(w - 1, cx + r)) if (p[b * w + a] >= 0.5f) { val d = hypot((a - cx).toFloat(), (b - cy).toFloat()); if (d < best) { best = d; to = b * w + a } }
                if (to < 0) return null; at = to }
            val on = BooleanArray(w * h); val line = IntArray(w * h); var head = 0; var tail = 0; line[tail++] = at; on[at] = true
            while (head < tail) { val q = line[head++]; val qx = q % w
                if (qx > 0 && !on[q - 1] && p[q - 1] > 0.4f) { on[q - 1] = true; line[tail++] = q - 1 }; if (qx < w - 1 && !on[q + 1] && p[q + 1] > 0.4f) { on[q + 1] = true; line[tail++] = q + 1 }
                if (q >= w && !on[q - w] && p[q - w] > 0.4f) { on[q - w] = true; line[tail++] = q - w }; if (q < w * (h - 1) && !on[q + w] && p[q + w] > 0.4f) { on[q + w] = true; line[tail++] = q + w } }
            return if (tail < 12) null else Veil(w, h, ByteArray(w * h) { if (!on[it]) 0 else (((p[it] - 0.4f) / 0.35f).coerceIn(0f, 1f) * 255).toInt().toByte() })
        }
    }
}

/** What goes behind a piece that was cut out. */
internal enum class Behind(val label: String) { Nothing("Nothing"), White("White"), Black("Black"), Blur("Blurred"), Photo("Another photo") }

internal object Cuts {
    private fun soft() = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** The whole picture with everything that isn't picked see-through. */
    private fun lifted(b: Bitmap, v: Veil, at: Rect): Bitmap { val o = Bitmap.createBitmap(at.width(), at.height(), Bitmap.Config.ARGB_8888); val c = Canvas(o); c.translate(-at.left.toFloat(), -at.top.toFloat()); c.drawBitmap(b, 0f, 0f, null)
        val m = v.bitmap(); c.drawBitmap(m, null, Rect(0, 0, b.width, b.height), soft().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); m.recycle(); return o }

    private fun spot(b: Bitmap, box: RectF, more: Int = 0) = Rect((box.left * b.width).toInt() - more, (box.top * b.height).toInt() - more, ceil(box.right * b.width).toInt() + more, ceil(box.bottom * b.height).toInt() + more)

    /** The piece by itself, or on something else. With nothing behind it, it is only as large as it needs to be. */
    fun piece(b: Bitmap, v: Veil, behind: Behind, edge: Boolean, photo: Bitmap? = null): Bitmap? {
        val box = v.box() ?: return null; val line = if (edge) max(4, (max(box.width() * b.width, box.height() * b.height) * 0.018f).roundToInt()) else 0
        val at = spot(b, box); at.intersect(0, 0, b.width, b.height); val cut = lifted(b, v, at)
        fun put(c: Canvas, x: Float, y: Float) { if (line > 0) { val rim = soft().apply { colorFilter = android.graphics.PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN) }; for (i in 0 until 32) { val t = Math.PI * 2 * i / 32; c.drawBitmap(cut, x + (Math.cos(t) * line).toFloat(), y + (Math.sin(t) * line).toFloat(), rim) } }; c.drawBitmap(cut, x, y, soft()) }
        val o = if (behind == Behind.Nothing || behind == Behind.Photo && photo == null) Bitmap.createBitmap(cut.width + 2 * line, cut.height + 2 * line, Bitmap.Config.ARGB_8888).also { put(Canvas(it), line.toFloat(), line.toFloat()) }
        else Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { val c = Canvas(it)
            when (behind) { Behind.Black -> c.drawColor(Color.BLACK); Behind.Blur -> { val s = blurred(b); c.drawBitmap(s, null, Rect(0, 0, b.width, b.height), soft()); s.recycle() }
                Behind.Photo -> photo!!.let { p -> val s = max(b.width.toFloat() / p.width, b.height.toFloat() / p.height); val pw = p.width * s; val ph = p.height * s; c.drawBitmap(p, null, RectF((b.width - pw) / 2, (b.height - ph) / 2, (b.width + pw) / 2, (b.height + ph) / 2), soft()) }
                else -> c.drawColor(Color.WHITE) }
            put(c, at.left.toFloat(), at.top.toFloat()) }
        cut.recycle(); return o
    }

    private fun blurred(b: Bitmap): Bitmap { val s = 40f / max(b.width, b.height); val w = max(2, (b.width * s).roundToInt()); val h = max(2, (b.height * s).roundToInt()); var x = Bitmap.createScaledBitmap(b, max(2, b.width / 4), max(2, b.height / 4), true)
        while (x.width > w * 2) { val n = Bitmap.createScaledBitmap(x, max(w, x.width / 2), max(h, x.height / 2), true); if (n !== x) x.recycle(); x = n }
        val p = IntArray(x.width * x.height); x.getPixels(p, 0, x.width, 0, 0, x.width, x.height); val r = Bitmap.createBitmap(x.width, x.height, Bitmap.Config.ARGB_8888)
        val o = IntArray(p.size) { i -> val cx = i % x.width; val cy = i / x.width; var n = 0; val t = IntArray(3); for (dy in -2..2) for (dx in -2..2) { val a = cx + dx; val d = cy + dy; if (a in 0 until x.width && d in 0 until x.height) { val q = p[d * x.width + a]; t[0] += q shr 16 and 255; t[1] += q shr 8 and 255; t[2] += q and 255; n++ } }; Color.rgb(t[0] / n, t[1] / n, t[2] / n) }
        r.setPixels(o, 0, x.width, 0, 0, x.width, x.height); x.recycle(); return r }

    /** The part of the picture that erasing looks at: the hole and enough around it to know what belongs there. */
    fun around(b: Bitmap, box: RectF, view: Float = 1.8f): Rect { val r = spot(b, box); val want = max((max(r.width(), r.height()) * view).toInt(), 384); val w = min(want, b.width); val h = min(want, b.height)
        val l = (r.centerX() - w / 2).coerceIn(0, b.width - w); val t = (r.centerY() - h / 2).coerceIn(0, b.height - h); return Rect(l, t, l + w, t + h) }

    /** Takes what is picked out of [b] itself. Gives back what that part looked like before, to undo it. */
    fun erase(b: Bitmap, v: Veil, by: Filler): Pair<Rect, Bitmap>? {
        val box = v.box() ?: return null; val at = around(b, box, by.view); val old = Bitmap.createBitmap(b, at.left, at.top, at.width(), at.height()).let { if (it === b) b.copy(Bitmap.Config.ARGB_8888, false) else it }
        val s = if (by.side > 0) 0f else min(1f, by.most.toFloat() / max(at.width(), at.height())); val w = if (by.side > 0) by.side else max(8, (at.width() * s).roundToInt()); val h = if (by.side > 0) by.side else max(8, (at.height() * s).roundToInt())
        // A little more than was picked, since the edge of a thing colors what is next to it.
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val m = v.bitmap(); val sx = w.toFloat() / at.width(); val sy = h.toFloat() / at.height()
        Canvas(mask).drawBitmap(m, null, RectF(-at.left * sx, -at.top * sy, (b.width - at.left) * sx, (b.height - at.top) * sy), soft()); m.recycle()
        val mp = IntArray(w * h); mask.getPixels(mp, 0, w, 0, 0, w, h); val hole = wider(BooleanArray(w * h) { mp[it] ushr 24 > 24 }, w, h, max(2, max(w, h) / 100))
        val small = Bitmap.createScaledBitmap(old, w, h, true); val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); if (small !== old) small.recycle()
        val new = by.fill(IntArray(px.size) { px[it] and 0xFFFFFF }, hole, w, h)
        // Only the hole is laid over the picture, with a soft edge, so everything else keeps every pixel it had.
        val fade = max(1, max(w, h) / 200); val cover = feather(hole, w, h, fade); val patch = Bitmap.createBitmap(IntArray(new.size) { (0xFF shl 24) or new[it] }, w, h, Bitmap.Config.ARGB_8888); val veil = Bitmap.createBitmap(IntArray(new.size) { cover[it] shl 24 }, w, h, Bitmap.Config.ARGB_8888)
        val big = Bitmap.createBitmap(at.width(), at.height(), Bitmap.Config.ARGB_8888); val whole = Rect(0, 0, at.width(), at.height()); Canvas(big).run { drawBitmap(patch, null, whole, soft()); drawBitmap(veil, null, whole, soft().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }) }
        Canvas(b).drawBitmap(big, at.left.toFloat(), at.top.toFloat(), null); listOf(mask, patch, veil, big).forEach { it.recycle() }; return at to old
    }

    fun wider(on: BooleanArray, w: Int, h: Int, by: Int): BooleanArray { val a = BooleanArray(on.size)
        for (y in 0 until h) { var last = -1000000; for (x in 0 until w) { if (on[y * w + x]) last = x; if (x - last <= by) a[y * w + x] = true }; last = 1000000; for (x in w - 1 downTo 0) { if (on[y * w + x]) last = x; if (last - x <= by) a[y * w + x] = true } }
        val o = BooleanArray(on.size); for (x in 0 until w) { var last = -1000000; for (y in 0 until h) { if (a[y * w + x]) last = y; if (y - last <= by) o[y * w + x] = true }; last = 1000000; for (y in h - 1 downTo 0) { if (a[y * w + x]) last = y; if (last - y <= by) o[y * w + x] = true } }
        return o }

    /** Full inside the hole, falling off just inside its edge: what was changed never shows a hard line. */
    private fun feather(hole: BooleanArray, w: Int, h: Int, r: Int): IntArray { val n = (2 * r + 1) * (2 * r + 1)
        return IntArray(hole.size) { p -> if (!hole[p]) 0 else { val x = p % w; val y = p / w; var s = 0; for (dy in -r..r) for (dx in -r..r) { val a = x + dx; val b = y + dy; if (a < 0 || b < 0 || a >= w || b >= h || hole[b * w + a]) s++ }; (s * 510 / n - 255).coerceIn(0, 255) } } }
}

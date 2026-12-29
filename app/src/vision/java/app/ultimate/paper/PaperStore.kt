package app.ultimate.paper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One stroke of a pen on a page, in shares of the page as you see it. */
data class Stroke(val points: List<Spot>, val width: Float, val color: Int)

/** One page: a photo with its corners, or page [index] of a PDF. The file itself is never changed; what you do to it is kept beside it. */
data class Sheet(val id: String, val file: String, val index: Int = -1, val quad: Quad = Quad.WHOLE, val look: Look = Look.Clean, /** Quarter turns, clockwise. */ val turn: Int = 0, val ink: List<Stroke> = emptyList()) {
    val pdf get() = index >= 0
    /** A quarter turn clockwise. Ink sits on the page as you see it, so it turns along. */
    fun turned() = copy(turn = (turn + 1) % 4, ink = ink.map { k -> k.copy(points = k.points.map { Spot(1 - it.y, it.x) }) })
}

/** A stack of pages, from the camera, photos and PDFs alike. */
data class Paper(val id: String, val title: String, val at: Long, val sheets: List<Sheet>)

/** Papers, in the app's own folder. Nothing leaves it until you share or save one. */
class PaperStore(private val c: Context) {
    private val dir = File(c.filesDir, "paper").apply { mkdirs() }
    val all = MutableStateFlow(load())
    fun find(id: String) = all.value.firstOrNull { it.id == id }
    fun file(s: Sheet) = File(dir, s.file)
    private fun load() = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f -> runCatching { PaperJson.read(f.readText()) }.getOrNull() }.sortedByDescending { it.at }

    @Synchronized fun put(p: Paper): Paper {
        val old = find(p.id); val to = File(dir, "${p.id}.json"); val tmp = File(dir, "${p.id}.tmp"); tmp.writeText(PaperJson.write(p)); check(tmp.renameTo(to)) { "It couldn't be saved" }
        all.value = (all.value.filter { it.id != p.id } + p).sortedByDescending { it.at }; if (old != null) sweep(old.sheets); return p
    }
    @Synchronized fun remove(id: String) { val p = find(id) ?: return; File(dir, "$id.json").delete(); all.value = all.value.filter { it.id != id }; sweep(p.sheets) }
    /** Files no page uses any more. Two papers may share one, after a split. */
    private fun sweep(was: List<Sheet>) { val used = all.value.flatMap { it.sheets }.mapTo(HashSet()) { it.file }; was.map { it.file }.distinct().filter { it !in used }.forEach { File(dir, it).delete() } }

    fun fresh(ext: String) = File(dir, "${UUID.randomUUID()}.$ext")
    /** A photo, upright and at most [SIDE] long, with the sheet found in it. */
    fun photo(b: Bitmap): Sheet { val f = fresh("jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 93, it) }; return Sheet(f.nameWithoutExtension, f.name, quad = find(b) ?: Quad.WHOLE) }
    fun photo(u: Uri): Sheet { val b = open(u) ?: error("That picture couldn't be opened"); return try { photo(b) } finally { b.recycle() } }
    private fun open(u: Uri): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; c.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }; if (o.outWidth <= 0) return null
        val b = c.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample(max(o.outWidth, o.outHeight), SIDE) }) } ?: return null
        val deg = runCatching { c.contentResolver.openInputStream(u)?.use { ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
        return fit(b, SIDE, deg)
    }
    /** Every page of a PDF. The copy kept here has no password any more; throws [Pdfs.Locked] while one is needed. */
    fun pdf(u: Uri, password: String = ""): List<Sheet> {
        val f = fresh("pdf")
        try { val n = c.contentResolver.openInputStream(u)!!.use { Pdfs.take(c, it, f, password) }; return List(n) { Sheet(UUID.randomUUID().toString(), f.name, it) } } catch (t: Throwable) { f.delete(); throw t }
    }

    /** The page as it will be, at most [side] long. Slow. */
    fun draw(s: Sheet, side: Int, ink: Boolean = true): Bitmap? {
        val flat = if (s.pdf) pdfPage(s, side) else photoPage(s, side); flat ?: return null
        val b = if (s.turn % 4 == 0) flat else Bitmap.createBitmap(flat, 0, 0, flat.width, flat.height, Matrix().apply { postRotate(90f * s.turn) }, true).also { if (it !== flat) flat.recycle() }
        if (!ink || s.ink.isEmpty()) return b
        val m = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true).also { b.recycle() }; Canvas(m).let { cv -> s.ink.forEach { Pen.draw(cv, it, m.width, m.height) } }; return m
    }
    private fun photoPage(s: Sheet, side: Int): Bitmap? {
        val f = file(s); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return null
        val (fw, fh) = s.quad.flat(o.outWidth, o.outHeight); val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample(max(fw, fh), side) }) ?: return null
        return try { flatten(b, s.quad, s.look, side) } finally { b.recycle() }
    }
    private fun pdfPage(s: Sheet, side: Int): Bitmap? = runCatching { ParcelFileDescriptor.open(file(s), ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r -> r.openPage(s.index).use { p ->
        val k = side.toFloat() / max(p.width, p.height); Bitmap.createBitmap((p.width * k).roundToInt().coerceAtLeast(1), (p.height * k).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } } }.getOrNull()

    companion object {
        /** Enough for small print on a whole sheet: about 290 dots an inch. */
        const val SIDE = 3400
        fun sample(have: Int, want: Int): Int { var s = 1; while (have / (s * 2) >= want) s *= 2; return s }
        fun fit(b: Bitmap, side: Int, deg: Int): Bitmap { val k = (side.toFloat() / max(b.width, b.height)).coerceAtMost(1f); if (k == 1f && deg == 0) return b; return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(deg.toFloat()) }, true).also { if (it !== b) b.recycle() } }
        fun find(b: Bitmap): Quad? { val (g, w, h) = grey(b, 320); val q = PageFinder.find(g, w, h) ?: return null; val (big, bw, bh) = grey(b, 1200); return PageFinder.sharpen(q, big, bw, bh) }
        private fun grey(b: Bitmap, side: Int): Triple<ByteArray, Int, Int> { val k = (side.toFloat() / max(b.width, b.height)).coerceAtMost(1f); val w = (b.width * k).roundToInt().coerceAtLeast(1); val h = (b.height * k).roundToInt().coerceAtLeast(1)
            val s = Bitmap.createScaledBitmap(b, w, h, true).let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }; val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h)
            return Triple(ByteArray(w * h) { i -> val p = px[i]; (((p shr 16 and 255) * 77 + (p shr 8 and 255) * 151 + (p and 255) * 28) shr 8).toByte() }, w, h) }
        fun flatten(b: Bitmap, q: Quad, look: Look, side: Int): Bitmap {
            val (fw, fh) = q.flat(b.width, b.height); val k = (side.toFloat() / max(fw, fh)).coerceAtMost(1f); val w = (fw * k).roundToInt().coerceAtLeast(1); val h = (fh * k).roundToInt().coerceAtLeast(1)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val m = Matrix(); val from = q.corners.flatMap { listOf(it.x * b.width, it.y * b.height) }.toFloatArray()
            m.setPolyToPoly(from, 0, floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0, 4)
            Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
            if (look != Look.Photo) { val px = IntArray(w * h); out.getPixels(px, 0, w, 0, 0, w, h); PageCleaner.clean(px, w, h, look); out.setPixels(px, 0, w, 0, 0, w, h) }
            return out
        }
    }
}

object Pen {
    fun draw(cv: Canvas, s: Stroke, w: Int, h: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = s.color; style = Paint.Style.STROKE; strokeWidth = s.width * w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val path = android.graphics.Path(); s.points.forEachIndexed { i, q -> val x = q.x * w; val y = q.y * h; if (i == 0) { path.moveTo(x, y); if (s.points.size == 1) path.lineTo(x + 0.1f, y) } else path.lineTo(x, y) }; cv.drawPath(path, p)
    }
}

object PaperJson {
    private fun spots(l: List<Spot>) = JSONArray().apply { l.forEach { put((it.x * 10_000).roundToInt()); put((it.y * 10_000).roundToInt()) } }
    private fun spots(a: JSONArray) = List(a.length() / 2) { Spot(a.getInt(it * 2) / 10_000f, a.getInt(it * 2 + 1) / 10_000f) }
    fun write(p: Paper): String = JSONObject().put("v", 1).put("id", p.id).put("title", p.title).put("at", p.at).put("sheets", JSONArray().apply { p.sheets.forEach { s -> put(JSONObject().put("id", s.id).put("file", s.file).put("page", s.index).put("quad", spots(s.quad.corners)).put("look", s.look.name).put("turn", s.turn)
        .put("ink", JSONArray().apply { s.ink.forEach { k -> put(JSONObject().put("w", k.width.toDouble()).put("c", k.color).put("p", spots(k.points))) } })) } }).toString()
    fun read(t: String): Paper { val o = JSONObject(t); val a = o.getJSONArray("sheets"); return Paper(o.getString("id"), o.getString("title"), o.getLong("at"), List(a.length()) { i -> val s = a.getJSONObject(i); val q = spots(s.getJSONArray("quad")); val f = s.getString("file"); require('/' !in f)
        val k = s.getJSONArray("ink"); Sheet(s.getString("id"), f, s.getInt("page"), Quad(q[0], q[1], q[2], q[3]), Look.entries.firstOrNull { it.name == s.getString("look") } ?: Look.Clean, s.getInt("turn"), List(k.length()) { j -> k.getJSONObject(j).let { Stroke(spots(it.getJSONArray("p")), it.getDouble("w").toFloat(), it.getInt("c")) } }) }) }
}

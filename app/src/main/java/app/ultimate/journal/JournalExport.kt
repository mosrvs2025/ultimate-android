package app.ultimate.journal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import java.io.InputStream
import java.io.OutputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The ways to take your journal with you. */
enum class JournalAs(val label: String, val sub: String, val end: String, val mime: String) {
    Book("Book", "A PDF with your photos, to read or print", "pdf", "application/pdf"),
    Notes("Notes for other apps", "Markdown files and photos in a zip. Obsidian and others open them, and so does this", "zip", "application/zip"),
    Web("Web page", "One file that opens in any browser, photos inside", "html", "text/html"),
    Text("Plain text", "Just the words. Good for giving to an AI", "txt", "text/plain"),
}

object JournalExport {
    fun name(a: JournalAs, day: java.time.LocalDate) = "Journal $day.${a.end}"

    fun write(a: JournalAs, all: List<JournalPage>, store: JournalStore, zone: ZoneId, out: OutputStream) { when (a) {
        JournalAs.Text -> out.write(Journal.plain(all, zone).toByteArray())
        JournalAs.Web -> out.bufferedWriter().let { w -> Journal.html(all, zone, w) { n -> store.photo(n).takeIf { it.exists() }?.let { "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(it.readBytes()) } }; w.flush() }
        JournalAs.Notes -> zip(all, store, zone, out)
        JournalAs.Book -> { val d = PdfDocument(); try { var n = 0; var open: PdfDocument.Page? = null
            Book.draw(all, store, zone, { open?.let(d::finishPage); d.startPage(PdfDocument.PageInfo.Builder(Book.W, Book.H, ++n).create()).also { open = it }.canvas }); open?.let(d::finishPage); d.writeTo(out) } finally { d.close() } }
    } }

    private fun zip(all: List<JournalPage>, store: JournalStore, zone: ZoneId, out: OutputStream) {
        val z = ZipOutputStream(out); val taken = HashSet<String>()
        all.sortedBy { it.at }.forEach { p -> val base = Journal.fileName(p, zone); var n = base; var i = 2; while (!taken.add(n.lowercase(Locale.ROOT))) n = "$base (${i++})"
            z.putNextEntry(ZipEntry("$n.md")); z.write(Journal.markdown(p, zone).toByteArray()); z.closeEntry() }
        all.flatMap { it.photos }.distinct().map(store::photo).filter { it.exists() }.forEach { f -> z.putNextEntry(ZipEntry("photos/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        all.map { it.voice }.filter { it.isNotEmpty() }.distinct().map(store::voice).filter { it.exists() }.forEach { f -> z.putNextEntry(ZipEntry("voice/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        z.finish()
    }

    /** What came in, and how many were there already. */
    data class Came(val new: Int, val had: Int)
    /** Reads a zip of notes, or one text or Markdown file, into the journal. A page with the same words at the same minute is there already. */
    fun read(name: String, from: InputStream, modified: Long, store: JournalStore, zone: ZoneId): Came {
        val pages = ArrayList<JournalPage>(); val pics = HashMap<String, String>(); var room = MOST
        // A file that unpacks into far more than anyone wrote stops here.
        fun take(i: InputStream): ByteArray { val b = i.readNBytes2(minOf(room, ONE) + 1); check(b.size <= minOf(room, ONE)) { "That file is too big" }; room -= b.size; return b }
        if (name.endsWith(".zip", true)) ZipInputStream(from).let { z -> while (true) { val e = z.nextEntry ?: break; if (e.isDirectory) continue; val n = e.name.substringAfterLast('/')
            if (n.startsWith(".") || e.name.startsWith("__MACOSX")) continue
            if (n.endsWith(".md", true) || n.endsWith(".txt", true)) pages += Journal.page(n, String(take(z)), e.time.takeIf { it > 0 } ?: modified, zone)
            else if (Regex(".*\\.(?:jpe?g|png|webp)", RegexOption.IGNORE_CASE).matches(n)) take(z).let { b -> picture(b)?.let { p -> pics[n] = store.keep { f -> f.outputStream().use { o -> check(p.compress(Bitmap.CompressFormat.JPEG, 86, o)) } } } }
        } } else pages += Journal.page(name, String(take(from)), modified, zone)
        fun key(p: JournalPage) = p.at / 60_000 to p.text.trim()
        val had = store.load().mapTo(HashSet(), ::key); var new = 0; var old = 0
        pages.filter { it.text.isNotBlank() || it.photos.isNotEmpty() }.forEach { p -> if (!had.add(key(p))) old++ else { checkNotNull(store.put(p.copy(photos = p.photos.mapNotNull { pics[it] }))) { "Your phone may be out of space" }; new++ } }
        return Came(new, old)
    }
    private const val MOST = 600_000_000; private const val ONE = 40_000_000
    private fun InputStream.readNBytes2(n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16_384); while (o.size() < n) { val r = read(b, 0, minOf(b.size, n - o.size())); if (r < 0) break; o.write(b, 0, r) }; return o.toByteArray() }
    private fun picture(b: ByteArray): Bitmap? = runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o); var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > JournalStore.SIDE * 1.5) s *= 2
        BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s }) }.getOrNull()
}

/** The journal set as a small book, on whatever [next] gives to draw on. */
internal object Book {
    const val W = 420; const val H = 595; private const val M = 46f
    fun draw(all: List<JournalPage>, store: JournalStore, zone: ZoneId, next: () -> Canvas) {
        val serif = Typeface.create("serif", Typeface.NORMAL); fun paint(size: Float, ink: Int, face: Typeface = serif) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = ink; typeface = face }
        val body = paint(11.5f, 0xFF222222.toInt()); val small = paint(8.5f, 0xFF808080.toInt(), Typeface.SANS_SERIF); val wide = (W - 2 * M).toInt(); var n = 0; var y = 0f; var cv = next()
        fun page() { cv = next(); n++; y = M; val t = "$n"; cv.drawText(t, (W - small.measureText(t)) / 2, H - 22f, small) }
        fun span(s: String, mark: String = "") = SpannableStringBuilder(mark).apply { Journal.runs(s).forEach { r -> val a = length; append(r.text); if (r.bold) setSpan(StyleSpan(Typeface.BOLD), a, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (r.slant) setSpan(StyleSpan(Typeface.ITALIC), a, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (r.tag) setSpan(ForegroundColorSpan(0xFF18776B.toInt()), a, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } }
        fun text(s: CharSequence, p: TextPaint, gap: Float, left: Float = 0f) { val l = StaticLayout.Builder.obtain(s, 0, s.length, p, wide - left.toInt()).setLineSpacing(0f, 1.32f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build(); var i = 0
            // As many lines as fit, then on over the page.
            while (i < l.lineCount) { val top = l.getLineTop(i); var e = i; while (e < l.lineCount && y + l.getLineBottom(e) - top <= H - M) e++; if (e == i) { if (y <= M) e++ else { page(); continue } }
                cv.save(); cv.translate(M + left, y - top); cv.clipRect(-2f, top.toFloat(), wide + 2f, l.getLineBottom(e - 1).toFloat()); l.draw(cv); cv.restore(); y += l.getLineBottom(e - 1) - top; i = e }
            y += gap }
        val big = paint(30f, 0xFF222222.toInt()); cv.drawText("My journal", M, H * 0.42f, big); val s = all.sortedBy { it.at }; val f = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
        if (s.isNotEmpty()) cv.drawText(listOf(s.first(), s.last()).map { f.format(it.day(zone)) }.distinct().joinToString(" to "), M, H * 0.42f + 24f, small.also { it.textSize = 11f }); small.textSize = 8.5f
        page()
        s.forEachIndexed { k, p -> if (k > 0) { y += 26f; if (y > H - M - 90) page() }
            text(Journal.head(p, zone), small, 2f); Journal.line(p).takeIf { it.isNotEmpty() }?.let { text(it, small, 2f) }; y += 5f
            Journal.blocks(p.text).forEach { b -> when (b) {
                is Block.Head -> { if (y > H - M - 60) page(); text(span(b.text), paint(if (b.level == 1) 18f else 14.5f, 0xFF222222.toInt(), Typeface.create("serif", Typeface.BOLD)), 5f) }
                is Block.Dot -> text(span(b.text, "\u2022  "), body, 3f, 10f); is Block.Num -> text(span(b.text, "${b.n}.  "), body, 3f, 10f); is Block.Todo -> text(span(b.text, if (b.done) "\u2611  " else "\u2610  "), body, 3f, 10f); is Block.Words -> text(span(b.text), body, 7f) } }
            if (p.photos.isNotEmpty()) y += 6f
            p.photos.forEach { name -> val b = runCatching { BitmapFactory.decodeFile(store.photo(name).path) }.getOrNull() ?: return@forEach
                val z = minOf(wide.toFloat() / b.width, (H - 2 * M) * 0.62f / b.height); if (y + b.height * z > H - M) page(); cv.drawBitmap(b, null, RectF(M, y, M + b.width * z, y + b.height * z), Paint(Paint.FILTER_BITMAP_FLAG)); y += b.height * z + 9f; b.recycle() }
        }
    }
}

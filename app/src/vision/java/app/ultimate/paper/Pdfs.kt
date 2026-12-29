package app.ultimate.paper

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How large the PDF may be. */
enum class Weight(val label: String, val side: Int, val quality: Int) { Sharp("Sharpest", 3400, 88), Normal("Normal", 2200, 78), Small("Small, for email", 1500, 58) }

/** PDFs, read and written on the phone. Pages that come from a PDF go into the new one as they are, so their text stays text. */
object Pdfs {
    /** It has a password, and [tried] says whether one was given. */
    class Locked(val tried: Boolean) : Exception("This PDF has a password")
    private fun ready(c: Context) { if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(c.applicationContext) }
    private fun memory(c: Context) = MemoryUsageSetting.setupMixed(24_000_000L).setTempDir(c.cacheDir)

    /** Copies a PDF to [to], unlocked. The number of pages. */
    fun take(c: Context, from: InputStream, to: File, password: String): Int {
        ready(c)
        try { PDDocument.load(from, password, memory(c)).use { d -> require(d.numberOfPages > 0) { "This PDF has no pages" }; if (d.isEncrypted) d.isAllSecurityToBeRemoved = true; d.save(to); return d.numberOfPages } }
        catch (e: InvalidPasswordException) { throw Locked(password.isNotEmpty()) }
    }

    /** The text in a page that came from a PDF, "" when it is only a picture. */
    fun text(c: Context, f: File, page: Int): String { ready(c); return runCatching { PDDocument.load(f, memory(c)).use { d -> PDFTextStripper().apply { startPage = page + 1; endPage = page + 1; sortByPosition = true }.getText(d).trim() } }.getOrDefault("") }

    /** Writes [sheets] as one PDF. [progress] from 0 to 1. With [password] it can only be opened with it. */
    fun write(c: Context, store: PaperStore, sheets: List<Sheet>, out: OutputStream, weight: Weight = Weight.Normal, title: String = "", password: String = "", progress: (Float) -> Unit = {}) {
        ready(c); val open = HashMap<String, PDDocument>()
        PDDocument(memory(c)).use { d -> try {
            sheets.forEachIndexed { i, s ->
                if (s.pdf) {
                    val from = open.getOrPut(s.file) { PDDocument.load(store.file(s), memory(c)) }; val was = from.getPage(s.index); val p = d.importPage(was); p.resources = was.resources ?: PDResources(); p.mediaBox = was.mediaBox; p.cropBox = was.cropBox; p.rotation = was.rotation
                    // Ink was drawn on the page as it was seen, so it goes on before the last turn is added.
                    p.rotation = Math.floorMod(was.rotation + 90 * s.turn, 360); if (s.ink.isNotEmpty()) ink(d, p, s.ink)
                } else { val b = store.draw(s, weight.side, ink = false) ?: error("Page ${i + 1} couldn't be read"); val p = photo(d, b, weight); b.recycle(); if (s.ink.isNotEmpty()) ink(d, p, s.ink) }
                progress((i + 1f) / sheets.size * 0.9f)
            }
            if (weight == Weight.Small) shrink(d)
            if (title.isNotBlank()) d.documentInformation.title = title
            if (password.isNotEmpty()) d.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256; isPreferAES = true })
            d.save(out); progress(1f)
        } finally { open.values.forEach { runCatching { it.close() } } } }
    }

    private fun jpeg(b: Bitmap, q: Int) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
    private fun photo(d: PDDocument, b: Bitmap, w: Weight): PDPage {
        // As wide as a letter sheet, or as tall for a page on its side; the other way follows from the picture.
        val k = 612f / min(b.width, b.height); val p = PDPage(PDRectangle(b.width * k, b.height * k)); d.addPage(p)
        PDPageContentStream(d, p).use { it.drawImage(JPEGFactory.createFromStream(d, ByteArrayInputStream(jpeg(b, w.quality))), 0f, 0f, p.mediaBox.width, p.mediaBox.height) }; return p
    }

    /** From a share of the page as it is seen to the page's own points, whichever way it is turned. */
    fun place(s: Spot, box: PDRectangle, rotation: Int): Pair<Float, Float> { val (u, v) = when (Math.floorMod(rotation, 360)) { 90 -> s.y to s.x; 180 -> 1 - s.x to s.y; 270 -> 1 - s.y to 1 - s.x; else -> s.x to 1 - s.y }; return box.lowerLeftX + u * box.width to box.lowerLeftY + v * box.height }
    private fun ink(d: PDDocument, p: PDPage, ink: List<Stroke>) {
        val box = p.cropBox; val seen = if (p.rotation % 180 == 0) box.width else box.height
        PDPageContentStream(d, p, PDPageContentStream.AppendMode.APPEND, true, true).use { s -> ink.forEach { k ->
            s.setStrokingColor((k.color shr 16 and 255) / 255f, (k.color shr 8 and 255) / 255f, (k.color and 255) / 255f); s.setLineWidth(k.width * seen); s.setLineCapStyle(1); s.setLineJoinStyle(1)
            k.points.forEachIndexed { i, q -> val (x, y) = place(q, box, p.rotation); if (i == 0) { s.moveTo(x, y); if (k.points.size == 1) s.lineTo(x + 0.1f, y) } else s.lineTo(x, y) }; s.stroke() } }
    }

    /** Large pictures inside PDF pages, made smaller. Only where that really saves something, and see-through parts stay see-through. */
    private fun shrink(d: PDDocument) {
        val done = HashMap<Any, PDImageXObject>(); val seen = HashSet<Any>()
        fun walk(r: PDResources?) { r ?: return; if (!seen.add(r.cosObject)) return
            for (n: COSName in r.xObjectNames.toList()) { val x = runCatching { r.getXObject(n) }.getOrNull()
                if (x is PDFormXObject) walk(x.resources)
                else if (x is PDImageXObject) { done[x.cosObject]?.let { r.put(n, it) }; if (x.cosObject in done || x.isStencil || max(x.width, x.height) < 700 || x.mask != null || x.softMask?.cosObject?.containsKey(COSName.getPDFName("Matte")) == true || x.bitsPerComponent < 8) continue
                    runCatching { val see = x.cosObject.getItem(COSName.SMASK); val b = if (see != null) x.opaqueImage else x.image; val k = (Weight.Small.side.toFloat() / max(b.width, b.height)).coerceAtMost(1f); val s = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true) else b
                        val bytes = jpeg(s, Weight.Small.quality); if (bytes.size < x.cosObject.length * 0.85) { val y = JPEGFactory.createFromStream(d, ByteArrayInputStream(bytes)); if (see != null) y.cosObject.setItem(COSName.SMASK, see); done[x.cosObject] = y; r.put(n, y) } }.onFailure { android.util.Log.w("Ultimate", "A picture in this PDF stays as it is", it) } } }
        }
        for (p in d.pages) walk(p.resources)
    }
}

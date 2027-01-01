package app.ultimate.retouch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ultimate.cutout.CutWork
import app.ultimate.cutout.Cuts
import app.ultimate.cutout.MagicCutter
import app.ultimate.cutout.PatchFill
import app.ultimate.cutout.SmartFill
import app.ultimate.cutout.Veil
import app.ultimate.orb.Fresh
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class Back(val label: String) { Keep("As it is"), Blur("Blurred"), Grey("Black and white"), White("White"), Black("Black") }

/** Everything that is laid over the picture. None of it touches the picture itself until a copy is saved. */
internal data class Settings(
    val adjust: Look = Look(), val filter: String? = null, val strength: Float = 1f,
    val smooth: Float = 0f, val lip: Int = 0, val lipAmount: Float = 0.6f, val blush: Float = 0f,
    val back: Back = Back.Keep, val subject: Veil? = null,
)

private const val PREVIEW = 1280
private const val BLUSH = 0xE0526B

@Stable
internal class EditWork(private val c: Context, private val scope: CoroutineScope) {
    /** The picture being worked on, full size. Crops and erasing make a new one, so Undo can go back. */
    var base by mutableStateOf<Bitmap?>(null); private set
    var shown by mutableStateOf<Bitmap?>(null); private set
    var now by mutableStateOf(Settings()); private set
    var busy by mutableStateOf<String?>(null); private set
    var said by mutableStateOf<String?>(null)
    var saved by mutableStateOf<Uri?>(null); private set
    var steps by mutableIntStateOf(0); private set
    /** What is being rubbed out, before Erase is tapped. */
    var rubbed by mutableStateOf<Veil?>(null)
    var mine by mutableStateOf(load()); private set

    private class Step(val base: Bitmap, val settings: Settings)
    private val past = ArrayDeque<Step>()
    private var small: Bitmap? = null
    private var faces: List<Face>? = null
    private var drawing = false
    private var again = false

    val filters: List<Pair<String, Look>> get() = FILTERS + mine

    private fun run(what: String, work: suspend () -> Unit) {
        if (busy != null) return; busy = what; said = null
        scope.launch {
            try { work() } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("Ultimate", "Photo editor: $what", e)
                said = if (e is OutOfMemoryError) "That was too much for this phone's memory just now." else "That didn't work. Your photo is as it was."
            } finally { busy = null }
        }
    }

    fun open(u: Uri) = run("Opening your photo…") { start(withContext(Dispatchers.IO) { CutWork.load(c, u) }) }
    fun start(b: Bitmap) { past.clear(); steps = 0; base = b; now = Settings(); saved = null; rubbed = null; fresh() }
    fun close() { past.clear(); steps = 0; base = null; shown = null; small = null; faces = null; now = Settings(); saved = null; rubbed = null; said = null }

    /** The picture under the settings changed, so the small copy and the faces are looked up again. */
    private fun fresh() { small = null; faces = null; draw() }

    private fun keep() {
        past.addLast(Step(base ?: return, now))
        // Only a few different pictures are held on to: each is a full photo in memory.
        while (past.size > 40 || past.map { it.base }.distinct().size > 4) past.removeFirst()
        steps = past.size
    }

    /** Call before a change; sliders call it once, when the finger goes down. */
    fun mark() { keep() }
    fun set(s: Settings) { now = s; saved = null; draw() }
    fun change(s: Settings) { keep(); set(s) }
    fun undo() {
        if (busy != null) return
        val s = past.removeLastOrNull() ?: return
        steps = past.size; saved = null; rubbed = null; now = s.settings
        if (s.base !== base) { base = s.base; fresh() } else draw()
    }

    private fun preview(b: Bitmap): Bitmap = small ?: run {
        val s = min(1f, PREVIEW.toFloat() / max(b.width, b.height))
        (if (s == 1f) b else Bitmap.createScaledBitmap(b, max(1, (b.width * s).roundToInt()), max(1, (b.height * s).roundToInt()), true)).also { small = it }
    }

    /** Draws the preview again; if it is already drawing, once more when that is done, with whatever is newest. */
    private fun draw() {
        if (drawing) { again = true; return }
        drawing = true
        scope.launch {
            try {
                do {
                    again = false; val b = base ?: break; val s = now
                    val out = withContext(Dispatchers.Default) { render(preview(b), s) }
                    if (base === b) shown = out
                } while (again)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("Ultimate", "Photo editor preview", e); said = "I couldn't show that change."
            } finally { drawing = false }
        }
    }

    private fun facesIn(b: Bitmap): List<Face> = faces ?: Faces.find(c, preview(b)).also { faces = it }

    /** [src] with every setting on it, as a new picture of the same size. */
    private suspend fun render(src: Bitmap, s: Settings, people: List<Face>? = null): Bitmap {
        val w = src.width; val h = src.height
        var px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        if (s.smooth > 0f || s.lip != 0 || s.blush > 0f) {
            val who = people ?: base?.let(::facesIn).orEmpty()
            if (who.isNotEmpty()) {
                if (s.smooth > 0f) px = Develop.smooth(px, w, h, Faces.skin(who, w, h), s.smooth)
                if (s.lip != 0) Develop.paint(px, Faces.lips(who, w, h), s.lip, s.lipAmount)
                if (s.blush > 0f) Develop.paint(px, Faces.cheeks(who, w, h), BLUSH, s.blush * 0.6f)
            }
        }
        val subject = s.subject
        if (s.back != Back.Keep && subject != null) px = behind(px, w, h, subject, s.back)
        var look = s.adjust
        s.filter?.let { name -> filters.firstOrNull { it.first == name }?.let { look = look.plus(it.second, s.strength) } }
        val from = px
        val out = if (look.plain) from else IntArray(w * h).also { out ->
            val parts = Runtime.getRuntime().availableProcessors().coerceIn(1, 8); val each = (h + parts - 1) / parts
            coroutineScope { (0 until parts).map { i -> async(Dispatchers.Default) { Develop.apply(from, w, h, look, out, min(h, i * each), min(h, (i + 1) * each)) } }.awaitAll() }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(out, 0, w, 0, 0, w, h) }
    }

    /** Puts something else behind whoever or whatever was picked. */
    private fun behind(px: IntArray, w: Int, h: Int, v: Veil, back: Back): IntArray {
        val src = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val under = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cv = Canvas(under); val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        when (back) {
            Back.White -> cv.drawColor(-1)
            Back.Black -> cv.drawColor(0xFF000000.toInt())
            Back.Grey -> { soft.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }); cv.drawBitmap(src, 0f, 0f, soft); soft.colorFilter = null }
            else -> { // A soft background: shrunk in steps and stretched back.
                var s = src
                for (by in intArrayOf(4, 12, 28)) { val n = Bitmap.createScaledBitmap(s, max(2, w / by), max(2, h / by), true); if (s !== src) s.recycle(); s = n }
                cv.drawBitmap(s, null, Rect(0, 0, w, h), soft); s.recycle()
            }
        }
        val cut = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val cc = Canvas(cut); cc.drawBitmap(src, 0f, 0f, null)
        val m = v.bitmap(); cc.drawBitmap(m, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); m.recycle()
        cv.drawBitmap(cut, 0f, 0f, null)
        val out = IntArray(w * h); under.getPixels(out, 0, w, 0, 0, w, h); src.recycle(); cut.recycle(); under.recycle()
        return out
    }

    fun enhance() = run("Looking at your photo…") {
        val b = base ?: return@run
        val look = withContext(Dispatchers.Default) { val p = preview(b); Develop.enhance(IntArray(p.width * p.height).also { p.getPixels(it, 0, p.width, 0, 0, p.width, p.height) }) }
        change(now.copy(adjust = look))
    }

    /** Touch-ups need a face; this looks for one and says so when there is none. */
    fun needFace(then: () -> Unit) = run("Looking for faces…") {
        val b = base ?: return@run
        if (withContext(Dispatchers.Default) { facesIn(b) }.isEmpty()) said = "I don't see a face in this one, so touch-ups have nothing to work on." else then()
    }

    /** A tap on the person or thing to keep sharp. */
    fun pickSubject(x: Float, y: Float) = run("Looking…") {
        val b = base ?: return@run; val v = Veil.over(b.width, b.height)
        val found = withContext(Dispatchers.Default) { MagicCutter(c).use { it.at(preview(b), x, y, v.w, v.h) } }
        if (found == null) said = "I couldn't tell what that is. Tap the middle of it."
        else change(now.copy(subject = now.subject?.with(found, true) ?: found, back = if (now.back == Back.Keep) Back.Blur else now.back))
    }

    private fun remake(what: String, make: suspend (Bitmap) -> Bitmap?) = run(what) {
        val b = base ?: return@run
        val out = withContext(Dispatchers.Default) { make(b) } ?: return@run
        keep(); base = out; saved = null; rubbed = null
        // The background was picked on the old shape.
        now = now.copy(subject = null, back = Back.Keep); fresh(); Fresh.did(c, "retouch")
    }

    private fun gone(b: Bitmap, v: Veil, smart: Boolean): Bitmap? {
        val copy = b.copy(Bitmap.Config.ARGB_8888, true)
        val best = if (smart) SmartFill.of(c) else null
        val did = (if (best == null) null else try { Cuts.erase(copy, v, best) } catch (e: Exception) { null } catch (e: LinkageError) { null } catch (e: OutOfMemoryError) { null }) ?: Cuts.erase(copy, v, PatchFill)
        did?.second?.recycle()
        return if (did == null) null else copy
    }

    fun erase() { val v = rubbed ?: return; remake("Making it vanish…") { gone(it, v, true) } }

    /** A tap on a spot or blemish: a small round patch is made from the skin around it. */
    fun blemish(x: Float, y: Float, size: Float) = remake("Fixing…") { b ->
        val v = Veil.over(b.width, b.height); v.rub(x, y, x, y, size, true); gone(b, v, false)
    }

    fun crop(across: Int, down: Int) = remake("Cropping…") { b ->
        val r = Develop.crop(b.width, b.height, across, down)
        if (r[2] == b.width && r[3] == b.height) null else Bitmap.createBitmap(b, r[0], r[1], r[2], r[3]).copy(Bitmap.Config.ARGB_8888, true)
    }
    fun turn() = remake("Turning…") { b -> Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true).copy(Bitmap.Config.ARGB_8888, true) }
    fun flip() = remake("Flipping…") { b -> Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(-1f, 1f) }, true).copy(Bitmap.Config.ARGB_8888, true) }

    fun save(then: (Uri) -> Unit = {}) {
        saved?.let { then(it); return }
        run("Saving at full size…") {
            val b = base ?: return@run; val s = now
            val u = withContext(Dispatchers.IO) { val out = render(b, s); CutWork.store(c, out, false).also { out.recycle() } }
            saved = u; Fresh.did(c, "retouch"); then(u)
        }
    }

    /** The same filter, adjustments and touch-ups on other photos, each saved as its own copy. */
    fun batch(us: List<Uri>) = run("Editing ${us.size} photos…") {
        val s = now.copy(subject = null, back = Back.Keep); var done = 0
        for (u in us) {
            busy = "Editing ${done + 1} of ${us.size}…"
            val ok = withContext(Dispatchers.IO) { runCatching {
                val b = CutWork.load(c, u)
                val who = if (s.smooth > 0f || s.lip != 0 || s.blush > 0f) Faces.find(c, scaled(b)) else emptyList()
                val out = render(b, s, who); CutWork.store(c, out, false); out.recycle(); b.recycle()
            }.isSuccess }
            if (ok) done++
        }
        said = if (done == us.size) "Saved $done copies in Pictures, Ultimate." else "Saved $done of ${us.size}. The others couldn't be opened or were too big."
    }

    private fun scaled(b: Bitmap): Bitmap { val s = min(1f, PREVIEW.toFloat() / max(b.width, b.height)); return Bitmap.createScaledBitmap(b, max(1, (b.width * s).roundToInt()), max(1, (b.height * s).roundToInt()), true) }

    // ---- your own looks ----
    private fun prefs() = c.getSharedPreferences("retouch", Context.MODE_PRIVATE)
    private fun load(): List<Pair<String, Look>> = prefs().getString("looks", "").orEmpty().lines().mapNotNull { l -> val (n, v) = l.split("|").takeIf { it.size == 2 } ?: return@mapNotNull null; Look.read(v)?.let { n to it } }
    private fun store(l: List<Pair<String, Look>>) { mine = l; prefs().edit().putString("looks", l.joinToString("\n") { "${it.first}|${it.second.text()}" }).apply() }

    /** Keeps what is dialled in now, filter included, under a new name. */
    fun keepLook() {
        var look = now.adjust
        now.filter?.let { name -> filters.firstOrNull { it.first == name }?.let { look = look.plus(it.second, now.strength) } }
        if (look.plain) { said = "Change something first, then save it as a look."; return }
        val n = (1..99).first { i -> mine.none { it.first == "My look $i" } }
        store(mine + ("My look $n" to look)); change(now.copy(adjust = Look(), filter = "My look $n", strength = 1f))
    }
    fun forget(name: String) { if (now.filter == name) change(now.copy(filter = null)); store(mine.filterNot { it.first == name }) }
}

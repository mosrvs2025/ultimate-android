package app.ultimate.launcher

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lets an app you leave go away with the effect you picked. Android animates other apps' windows itself and shows home nothing of them, so what
 * plays is a card in the app's own colours with its icon. Only when you turned on "The real screen" and went home with your own edge swipe is it
 * a picture of what was there: taken by [app.ultimate.edge.EdgeGestureService] for that one swipe, held in memory for two seconds at most.
 */
internal object AppLeaving {
    /** Something Android noted down: [kind] is one of the constants of [UsageEvents.Event]. */
    data class Note(val pkg: String, val screen: String, val at: Long, val kind: Int)
    /** Longer ago than this and you didn't come here from it. */
    const val JUST = 2_500L
    /** An app and its icon to have come from, in tests: there are no other apps there. */
    var forTests: Pair<String, Bitmap>? = null

    /** The app you came from, or null when you came from home itself, from a card of [ours] over it like the voice card (only [main] is the app), from the lock screen, or from nowhere in particular. */
    fun cameFrom(notes: List<Note>, now: Long, home: String, not: Set<String> = emptySet(), ours: String = "", main: String = ""): String? {
        val near = notes.filter { now - it.at in 0..JUST }.sortedBy { it.at }
        if (near.any { it.kind == UsageEvents.Event.KEYGUARD_HIDDEN || it.kind == UsageEvents.Event.SCREEN_INTERACTIVE || it.kind == UsageEvents.Event.SCREEN_NON_INTERACTIVE }) return null
        return near.lastOrNull { it.kind == UsageEvents.Event.ACTIVITY_PAUSED && it.pkg !in not }?.takeIf { it.screen != home && (it.pkg != ours || it.screen == main) }?.pkg
    }

    /** Home is on the screen: there is no app to leave, and nothing to take a picture of. */
    @Volatile var atHome = false
    /** Home would play a picture if it were given one now. */
    @Volatile var wanted = false
    private var coming: CompletableDeferred<Bitmap?>? = null
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** A picture of the screen is on its way; give it to what this returns, or null when there won't be one. Main thread. */
    fun expect(): CompletableDeferred<Bitmap?> { val d = CompletableDeferred<Bitmap?>(); coming = d; main.postDelayed({ if (coming === d) coming = null; d.complete(null) }, KEEP); return d }
    /** No picture is kept longer than this, whether or not it was used. */
    const val KEEP = 2_000L
    /** The picture taken for this trip home, if there is one that fits a [w] by [h] screen. */
    suspend fun screen(w: Float, h: Float): Bitmap? = coming?.let { withTimeoutOrNull(300) { it.await() } }?.takeIf { fits(it.width, it.height, w, h) }
    fun used() { coming = null }
    /** A sideways video doesn't fit an upright home; stretching it would look wrong. */
    fun fits(pw: Int, ph: Int, w: Float, h: Float) = pw > 0 && ph > 0 && w > 0 && h > 0 && kotlin.math.abs((pw.toFloat() / ph) / (w / h) - 1f) < 0.06f
    /** Apps that don't allow pictures of themselves come out black. */
    fun blank(b: Bitmap): Boolean { for (y in 1..24) for (x in 1..12) { val v = b.getPixel(b.width * x / 13, b.height * y / 25); if ((v shr 16 and 255) + (v shr 8 and 255) + (v and 255) > 24) return false }; return true }

    suspend fun last(c: Context): String? = forTests?.first ?: withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis(); val q = c.getSystemService(UsageStatsManager::class.java).queryEvents(now - JUST, now + 500) ?: return@runCatching null
            val notes = ArrayList<Note>(); while (q.hasNextEvent()) { val e = UsageEvents.Event(); q.getNextEvent(e); notes += Note(e.packageName ?: continue, e.className.orEmpty(), minOf(e.timeStamp, now), e.eventType) }
            // The notification shade and the like are Android's own and never "left".
            cameFrom(notes, now, HomeActivity::class.java.name, setOf("com.android.systemui", "android", "com.android.intentresolver", "com.android.permissioncontroller", "com.google.android.permissioncontroller"), c.packageName, app.ultimate.MainActivity::class.java.name)
        }.getOrNull()
    }

    /** The card: [w] by [h], the icon in the middle of its own colours. */
    suspend fun card(c: Context, pkg: String, w: Int, h: Int): Bitmap? = withContext(Dispatchers.IO) { runCatching { draw(forTests?.second ?: c.packageManager.getApplicationIcon(pkg).toBitmap(192, 192), w, h) }.getOrNull() }

    fun draw(icon: Bitmap, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(out); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val base = colour(icon); val r = w * 0.09f
        p.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), ColorUtils.blendARGB(base, -0x1, 0.16f), ColorUtils.blendARGB(base, -0x1000000, 0.45f), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = w * 0.006f; p.color = 0x55FFFFFF; c.drawRoundRect(RectF(p.strokeWidth, p.strokeWidth, w - p.strokeWidth, h - p.strokeWidth), r, r, p); p.style = Paint.Style.FILL; p.color = -0x1
        val s = w * 0.3f; c.drawBitmap(icon, null, RectF((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2), p)
        return out
    }

    /** The colour an icon is mostly made of, leaving out white, black and grey unless there is nothing else. */
    fun colour(icon: Bitmap): Int {
        val red = FloatArray(24); val green = FloatArray(24); val blue = FloatArray(24); val much = FloatArray(24); val hsl = FloatArray(3); val step = maxOf(1, icon.width / 32)
        for (y in 0 until icon.height step step) for (x in 0 until icon.width step step) {
            val v = icon.getPixel(x, y); if (v ushr 24 < 128) continue
            ColorUtils.colorToHSL(v, hsl); if (hsl[1] < 0.25f || hsl[2] !in 0.12f..0.92f) continue
            val i = (hsl[0] / 15f).toInt().coerceIn(0, 23); val k = hsl[1]; much[i] += k; red[i] += (v shr 16 and 255) * k; green[i] += (v shr 8 and 255) * k; blue[i] += (v and 255) * k
        }
        val i = much.indices.maxBy { much[it] }; if (much[i] < 3f) return 0xFF3A4356.toInt()
        return -0x1000000 or ((red[i] / much[i]).toInt() shl 16) or ((green[i] / much[i]).toInt() shl 8) or (blue[i] / much[i]).toInt()
    }
}

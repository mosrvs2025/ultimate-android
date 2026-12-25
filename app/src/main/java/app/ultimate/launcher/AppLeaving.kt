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
 * plays is the effect alone, or with the app's icon. Only when you turned on "The real screen" and went home with your own edge swipe is it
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

    /** The app's icon as it is, with nothing behind it. */
    suspend fun icon(c: Context, pkg: String): Bitmap? = withContext(Dispatchers.IO) { runCatching { (forTests?.second ?: c.packageManager.getApplicationIcon(pkg).toBitmap(256, 256)).let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) } }.getOrNull() }
    /** An empty picture: what burns is only the fire. */
    val nothing: Bitmap by lazy { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888) }
}

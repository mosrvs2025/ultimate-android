package app.ultimate.vision

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.air.Rider
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.BuddyMove
import app.ultimate.orb.Mood
import app.ultimate.orb.OverlayOwner
import app.ultimate.orb.Turned
import kotlin.math.hypot

/** He is the cursor: the floating one flies to your point and you drive him about. In a window of his own that no touch can reach. Frames run only while he moves. */
internal class AlfieCursor(private val c: Context, private val wm: WindowManager) : Choreographer.FrameCallback {
    private val d = c.resources.displayMetrics.density; private val size = (WIDE * d).toInt()
    private val rider = Rider(6 * d, 25 * d); private val move = BuddyMove(); private val turned = Turned()
    private val moves = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    private var owner: OverlayOwner? = null; private var view: ComposeView? = null; private var mood by mutableStateOf(Mood.Curious)
    private var px = 0f; private var py = 0f; private var last = 0L; private var running = false; private var hitAt = 0L
    private val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
    val riding get() = view != null

    /** The point is at ([x], [y]). [holding]: you pinch or press. */
    fun to(x: Float, y: Float, holding: Boolean) {
        px = x; py = y; if (view == null && !appear()) return
        mood = when { holding -> Mood.Happy; hypot(rider.vx, rider.vy) > 3_200 * d -> Mood.Whoa; else -> Mood.Curious }
        if (!running) { running = true; last = 0L; Choreographer.getInstance().postFrameCallback(this) }
    }
    /** A tap: he presses flat for a moment. */
    fun tap() { if (view == null) return; hitAt = System.nanoTime(); if (!running) { running = true; last = 0L; Choreographer.getInstance().postFrameCallback(this) } }

    private fun appear(): Boolean {
        val o = OverlayOwner().apply { start() }
        val v = ComposeView(c).apply { setViewTreeLifecycleOwner(o); setViewTreeSavedStateRegistryOwner(o); setViewTreeViewModelStoreOwner(o); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setContent { val pep by Buddy.pep.collectAsState(); BuddyFace(Buddy.look(c), mood, Modifier.fillMaxSize().padding(((WIDE - 50) / 2).dp), move = move, pep = pep, turned = turned, follows = false) } }
        Buddy.where?.invoke()?.let { (x, y) -> rider.from(x, y) } ?: rider.gone(); place()
        if (runCatching { wm.addView(v, lp) }.isFailure) { o.stop(); return false }
        owner = o; view = v; Buddy.driven.value = true; app.ultimate.orb.Fresh.did(c, "cursor"); return true
    }
    fun gone() { if (view == null) return; view?.let { runCatching { wm.removeView(it) } }; view = null; owner?.stop(); owner = null; running = false; Choreographer.getInstance().removeFrameCallback(this); rider.gone(); move.still(); Buddy.driven.value = false }

    override fun doFrame(now: Long) {
        val v = view ?: return; val m = c.resources.displayMetrics; val b = if (android.os.Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds else null
        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f); last = now; val w = (b?.width() ?: m.widthPixels).toFloat(); val h = (b?.height() ?: m.heightPixels).toFloat()
        var more = rider.step(px, py, w, h, dt); if (!moves && more) { rider.gone(); rider.step(px, py, w, h, dt); more = false }
        // Leaning into the way he goes, eyes on the point he is taken to.
        move.vx = (rider.vx / (2_600 * d)).coerceIn(-1f, 1f); move.vy = (rider.vy / (2_600 * d)).coerceIn(-1f, 1f)
        val gone = hypot(px - rider.x, py - rider.y).coerceAtLeast(1f); val looks = turned.step((px - rider.x) / gone * 0.8f, (py - rider.y) / gone * 0.8f, dt)
        val hit = 1f - (System.nanoTime() - hitAt) / 2.2e8f; move.side = 0f; move.hit = if (moves) hit.coerceIn(0f, 1f) else 0f
        place(); runCatching { wm.updateViewLayout(v, lp) }
        if (more || looks || hit > 0f) Choreographer.getInstance().postFrameCallback(this) else { running = false; move.still() }
    }
    private fun place() { lp.x = (rider.x - size / 2).toInt(); lp.y = (rider.y - size / 2).toInt() }

    companion object { private const val WIDE = 84
        fun wanted(c: Context) = Buddy.steers(c) && Buddy.look(c) != BuddyLook.Plain }
}

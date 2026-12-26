package app.ultimate.capture

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Shows where you tap in a screen recording. Inside Ultimate it follows the finger itself. Android doesn't tell one app where you touch
 * another, so elsewhere the thing you pressed gets a ring, from the same accessibility service as the edge gestures and only while recording.
 * Never on pages that are private, and never on a keyboard. Nothing is kept.
 */
object Taps {
    /** True while a recording wants taps shown. The edge gesture service listens for presses only then. */
    val watching = MutableStateFlow(false)
    private var app: Application? = null
    private var on: Pair<Activity, Follow>? = null

    /** Android's own "Show taps", in its developer options: a dot under the finger in every app. With that on, these would only be in its way. */
    fun android(c: Context): Boolean = runCatching { Settings.System.getInt(c.contentResolver, "show_touches", 0) == 1 }.getOrDefault(false)

    fun start(c: Context) {
        if (watching.value || android(c)) return
        app = (c.applicationContext as? Application)?.also { it.registerActivityLifecycleCallbacks(life) }; watching.value = true
    }
    fun stop() { watching.value = false; app?.unregisterActivityLifecycleCallbacks(life); app = null; leave() }

    private fun leave(a: Activity? = null) { val (who, f) = on ?: return; if (a != null && a !== who) return; on = null; f.dot.gone(); if (who.window.callback === f) who.window.callback = f.inner }

    private val life = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) {
            leave(); if (a is CaptureActivity || a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) return
            val inner = a.window.callback ?: return; val f = Follow(inner, a); a.window.callback = f; on = a to f
        }
        override fun onActivityPaused(a: Activity) = leave(a)
        override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
        override fun onActivityStarted(a: Activity) = Unit
        override fun onActivityStopped(a: Activity) = Unit
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
        override fun onActivityDestroyed(a: Activity) = Unit
    }

    /** Sees each touch on its way to the page, and passes it on untouched. */
    private class Follow(val inner: Window.Callback, private val a: Activity) : Window.Callback by inner {
        val dot = TouchDot(a.resources.displayMetrics.density) { a.window.decorView }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            // A page can turn private while it is open.
            if (a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) dot.touch(e) else dot.gone()
            return inner.dispatchTouchEvent(e)
        }
        // These have a body of their own in the interface, so they aren't passed on by themselves.
        override fun onPointerCaptureChanged(has: Boolean) = inner.onPointerCaptureChanged(has)
        override fun onProvideKeyboardShortcuts(d: MutableList<KeyboardShortcutGroup>?, m: Menu?, id: Int) = inner.onProvideKeyboardShortcuts(d, m, id)
    }
}

/** A soft dot under the finger that opens into a ring when it lifts. Drawn over the page, so it needs no window of its own. */
internal class TouchDot(private val d: Float, private val page: () -> android.view.View) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private var x = 0f; private var y = 0f; private var up = 0L; private var shown = false
    fun touch(e: MotionEvent) {
        val v = page()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; up = 0L; if (!shown) { shown = true; setBounds(0, 0, v.width, v.height); v.overlay.add(this) } }
            MotionEvent.ACTION_MOVE -> { x = e.x; y = e.y }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> up = SystemClock.uptimeMillis()
            else -> return
        }
        invalidateSelf()
    }
    fun gone() { if (shown) { shown = false; page().overlay.remove(this) } }
    override fun draw(canvas: Canvas) {
        if (!shown) return
        val t = if (up == 0L) 0f else ((SystemClock.uptimeMillis() - up) / LAST).coerceIn(0f, 1f)
        TapLook.dot(canvas, paint, x, y, d, t)
        if (up != 0L) { if (t < 1f) invalidateSelf() else page().post { if (up != 0L) gone() } }
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    private companion object { const val LAST = 320f }
}

object TapLook {
    /** [t] is 0 while the finger is down and runs to 1 as it goes. */
    fun dot(c: Canvas, p: Paint, x: Float, y: Float, d: Float, t: Float) {
        val r = (22 + 16 * t) * d; val k = 1 - t
        p.style = Paint.Style.FILL; p.color = (((0.38f * k) * 255).toInt() shl 24) or 0xFFB199; c.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 4.5f * d; p.color = ((0.3f * k * 255).toInt() shl 24); c.drawCircle(x, y, r, p)
        p.strokeWidth = 2.5f * d; p.color = ((k * 255).toInt() shl 24) or 0xFFFFFF; c.drawCircle(x, y, r, p)
    }
    /** The ring's window round something pressed: a little outside it, inside the screen. Null for something as good as the whole screen, which a ring would say nothing about. */
    fun around(b: Rect, w: Int, h: Int, pad: Int): Rect? {
        val r = Rect(maxOf(0, b.left - pad), maxOf(0, b.top - pad), minOf(w, b.right + pad), minOf(h, b.bottom + pad))
        return r.takeIf { !b.isEmpty && it.width() > 0 && it.height() > 0 && it.width().toLong() * it.height() < w.toLong() * h * 6 / 10 }
    }
}

/** The ring round what was pressed in another app. */
internal class PressRing(c: Context, private val done: () -> Unit) : android.view.View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }; private val from = SystemClock.uptimeMillis(); private val d = resources.displayMetrics.density
    override fun onDraw(canvas: Canvas) {
        val t = ((SystemClock.uptimeMillis() - from) / 520f).coerceIn(0f, 1f); val k = if (t < 0.4f) 1f else 1 - (t - 0.4f) / 0.6f; val m = 4 * d
        val round = minOf(20 * d, height / 2f)
        p.style = Paint.Style.FILL; p.color = ((0.16f * k * 255).toInt() shl 24) or 0xFFB199; canvas.drawRoundRect(m, m, width - m, height - m, round, round, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 5 * d; p.color = ((0.3f * k * 255).toInt() shl 24); canvas.drawRoundRect(m, m, width - m, height - m, round, round, p)
        p.strokeWidth = 3 * d; p.color = ((k * 255).toInt() shl 24) or 0xFFB199; canvas.drawRoundRect(m, m, width - m, height - m, round, round, p)
        if (t < 1f) invalidate() else post(done)
    }
}

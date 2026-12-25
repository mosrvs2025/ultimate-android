package app.ultimate.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlin.math.abs

/** You, in a round window over the screen while it records. Drag it anywhere, tap it for bigger or smaller. Its ring moves with your voice. */
internal class FaceBubble(private val c: Context, private val owner: LifecycleOwner) {
    private val wm = c.getSystemService(WindowManager::class.java)
    private val d = c.resources.displayMetrics.density
    private var view: View? = null
    private var provider: ProcessCameraProvider? = null
    private var big = false
    private val preview = Preview.Builder().build()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        val screen = PreviewView(c).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER; clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setOval(0, 0, v.width, v.height) }
        }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFF6B5E.toInt() }
        var shown = 0f
        val box = object : FrameLayout(c) {
            override fun dispatchDraw(canvas: Canvas) {
                super.dispatchDraw(canvas); shown += (Capture.level.value - shown) * 0.25f
                ring.strokeWidth = (3 + shown * 8) * d; canvas.drawCircle(width / 2f, height / 2f, width / 2f - 6 * d, ring); postInvalidateDelayed(33)
            }
        }
        box.setWillNotDraw(false); box.addView(screen, FrameLayout.LayoutParams(-1, -1).apply { val m = (8 * d).toInt(); setMargins(m, m, m, m) })
        val lp = WindowManager.LayoutParams((SMALL * d).toInt(), (SMALL * d).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = (16 * d).toInt(); y = (96 * d).toInt() }
        var dx = 0f; var dy = 0f; var moved = false
        box.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> { val nx = (e.rawX + dx).toInt(); val ny = (e.rawY + dy).toInt(); if (moved || abs(nx - lp.x) + abs(ny - lp.y) > 12 * d) { moved = true; lp.x = nx; lp.y = ny; runCatching { wm.updateViewLayout(box, lp) } } }
                MotionEvent.ACTION_UP -> if (!moved) { big = !big; lp.width = ((if (big) BIG else SMALL) * d).toInt(); lp.height = lp.width; screen.post { screen.invalidateOutline() }; runCatching { wm.updateViewLayout(box, lp) } }
            }
            true
        }
        if (runCatching { wm.addView(box, lp) }.isFailure) return
        view = box; preview.surfaceProvider = screen.surfaceProvider
        val future = ProcessCameraProvider.getInstance(c)
        future.addListener({ if (view != null) runCatching { future.get().also { provider = it }.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, preview) }.onFailure { hide() } }, ContextCompat.getMainExecutor(c))
    }

    fun hide() { runCatching { provider?.unbind(preview) }; view?.let { runCatching { wm.removeView(it) } }; view = null }

    private companion object { const val SMALL = 128; const val BIG = 208 }
}

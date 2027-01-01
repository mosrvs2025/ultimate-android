package app.ultimate.edge

import app.ultimate.capture.PressRing
import app.ultimate.capture.TapLook
import app.ultimate.capture.Taps
import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.capture.Capture
import app.ultimate.capture.Rewind
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.ShadeHost
import app.ultimate.launcher.ShadeMath
import app.ultimate.launcher.ShadePull
import app.ultimate.launcher.UltimateShade
import app.ultimate.orb.OverlayOwner
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * Edge gestures: thin handles on the left and right edges that turn a swipe (or a swipe and hold) into an action, with an
 * elastic goo that follows your thumb.
 *
 * Built to cost as close to nothing as an always-on helper can:
 * - It is an accessibility service only so it can press Back/Home/Recents, take screenshots and lock, and draw its handles
 *   without the "display over other apps" permission. It hears no screen events, except presses while a screen recording shows your taps ([onAccessibilityEvent]).
 * - At rest it is just a few transparent strip windows a few dp wide. Nothing draws, nothing ticks, no wakelocks.
 * - The goo lives in a separate untouchable window that is added on the first move and removed a moment after you let go.
 * - Hold is one Handler.postDelayed, reset as the finger moves. No loops.
 * - With the screen off the strips are taken down; they return when you unlock.
 */
class EdgeGestureService : AccessibilityService(), EdgeActions.Ui {
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private val density get() = resources.displayMetrics.density
    private var settings = EdgeSettings()
    private val strips = mutableListOf<View>()
    private var goo: GooView? = null
    private var panel: View? = null
    private var panelOwner: OverlayOwner? = null
    private var pill: View? = null
    private var torch: Torch? = null
    private var releaseAnim: ValueAnimator? = null
    private var screenOn = true
    /** The screen's size, read when the handles are laid out (and again on every fold, unfold or rotation), not on every move. */
    private var screenSize = 0 to 0

    // One save from the settings page changes every key at once (and a slider saves on every drag step): fold all of those
    // into a single reload instead of re-adding the windows once per key.
    private val reloadNow = Runnable { reload() }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> main.removeCallbacks(reloadNow); main.post(reloadNow) }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; cancelGesture(); closePanel(); removeStrips() }
                Intent.ACTION_USER_PRESENT -> { screenOn = true; addStrips() }
                Intent.ACTION_SCREEN_ON -> if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) { screenOn = true; addStrips() }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        tornDown = false
        settings = EdgeStore.load(this)
        followTaps()
        Thread { runCatching { EdgeSwap.look(applicationContext) } }.start()
        EdgeStore.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, RECEIVER_NOT_EXPORTED) else registerReceiver(screenReceiver, f)
        torch = Torch(this).also { it.start() }
        running.value = true; live = this
        addStrips()
    }

    /** Hears nothing, except while a screen recording shows taps: then what was pressed gets a ring. Never a keyboard's keys or a password. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !Taps.watching.value || event.packageName == packageName || event.isPassword) return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED && event.eventType != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) return
        val keys = runCatching { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/') }.getOrNull()
        if (event.packageName?.toString() == keys) return
        val at = android.graphics.Rect().also { r -> event.source?.getBoundsInScreen(r) }
        val (w, h) = measureScreen(); val r = TapLook.around(at, w, h, (6 * resources.displayMetrics.density).toInt()) ?: return
        unring(); if (tornDown) return
        val v = PressRing(this) { unring() }
        val p = overlay(r.width(), r.height(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply { x = r.left; y = r.top }
        if (runCatching { wm.addView(v, p) }.isSuccess) ring = v
    }
    private var ring: View? = null
    private fun unring() { ring?.let { runCatching { wm.removeViewImmediate(it) } }; ring = null }
    private var tapJob: kotlinx.coroutines.Job? = null
    private fun followTaps() { tapJob?.cancel(); tapJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
        Taps.watching.collect { on ->
            serviceInfo = serviceInfo?.apply { eventTypes = if (on) AccessibilityEvent.TYPE_VIEW_CLICKED or AccessibilityEvent.TYPE_VIEW_LONG_CLICKED else AccessibilityEvent.TYPE_ANNOUNCEMENT; notificationTimeout = if (on) 0 else 1000 } ?: return@collect
            if (!on) unring()
        }
    } }
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Folding, unfolding and rotating change the screen's size: put the handles where the new edges are.
        cancelGesture(); closePanel()
        if (screenOn) addStrips()
    }

    override fun onUnbind(intent: Intent?): Boolean { tearDown(); return super.onUnbind(intent) }
    override fun onDestroy() { tearDown(); super.onDestroy() }

    /** True until Android connects the service, and again once it is torn down: no windows may be added then (BadToken). */
    private var tornDown = true
    private fun tearDown() { tapJob?.cancel(); unring();
        if (tornDown) return
        tornDown = true
        runCatching { EdgeStore.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener) }
        runCatching { unregisterReceiver(screenReceiver) }
        torch?.stop(); torch = null
        cancelGesture(); closePanel(); removeStrips()
        // The pill's own removal is one of the callbacks cleared below, so take it down here or its window would stay.
        pill?.let { runCatching { wm.removeViewImmediate(it) } }; pill = null
        main.removeCallbacksAndMessages(null)
        running.value = false; handleWindows.value = -1; live = null
    }

    private fun reload() {
        val old = settings
        settings = EdgeStore.load(this)
        val relayout = old.on != settings.on || old.leftOn != settings.leftOn || old.rightOn != settings.rightOn || old.zonesOn != settings.zonesOn ||
            old.split != settings.split || old.handleWidthDp != settings.handleWidthDp || old.top != settings.top
        // Only re-add the windows when where they go changed; a new colour or "Show handles" just redraws them.
        if (relayout) { cancelGesture(); if (screenOn) addStrips() } else strips.forEach { it.invalidate() }
    }

    private fun screen(): Pair<Int, Int> = screenSize

    private fun measureScreen(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.let { it.width() to it.height() } else resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private fun overlay(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        // Window position must equal raw touch position: reach into every cutout (the Fold6 inner camera sits on a long edge
        // in landscape, where SHORT_EDGES would push the window in) and don't let Android inset the window for the bars.
        if (Build.VERSION.SDK_INT >= 30) { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; fitInsetsTypes = 0 }
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    // ---- handles ----

    private fun addStrips() {
        removeStrips()
        if (tornDown) return
        screenSize = measureScreen()
        val (sw, sh) = screenSize
        val w = (settings.handleWidthDp * density).roundToInt()
        val spans = EdgeLayout.spans(settings.zonesOn, settings.split)
        for (edge in Edge.entries) {
            if (!settings.live(edge)) continue
            for ((a, b) in spans) {
                val v = Strip(this, edge)
                val p = overlay(w, ((b - a) * sh).roundToInt(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
                    x = if (edge == Edge.RIGHT) sw - w else 0; y = (a * sh).roundToInt()
                }
                if (runCatching { wm.addView(v, p) }.isSuccess) strips.add(v)
            }
        }
        EdgeLayout.top(settings.liveTop, sw, sh, density)?.let { wide ->
            val v = TopStrip(this)
            if (runCatching { wm.addView(v, overlay(wide, barHeight(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)) }.isSuccess) strips.add(v)
        }
        handleWindows.value = strips.size
    }

    private fun barHeight(): Int = (if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top else 0).coerceIn((24 * density).roundToInt(), (56 * density).roundToInt())

    private fun removeStrips() {
        strips.forEach { v -> runCatching { wm.removeViewImmediate(v) } }
        strips.clear()
        handleWindows.value = 0
    }

    private val colourInt get() = settings.colour.argb.toInt()

    /** One handle: invisible (or a faint line), and where every gesture starts. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class Strip(c: Context, val edge: Edge) : View(c) {
        private val hint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var start = EdgePoint(0f, 0f)
        private var rest = EdgePoint(0f, 0f)
        private var passed = false
        private var held = false
        /** The list is open and the finger that opened it is still down. */
        private var sliding = false
        private var slidFrom = EdgePoint(0f, 0f)
        private var lastDir: Direction? = null
        private val arm = Runnable { armHold() }

        init { contentDescription = "${edge.label} edge gestures handle" }

        // Ask One UI's gesture navigation not to take swipes that start on this handle as system Back (Android 10+; the system
        // honours up to 200 dp per edge, which covers the default middle strip).
        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            if (Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, width, height))
        }

        override fun onDraw(canvas: Canvas) {
            if (!settings.showHandle) return
            hint.color = (colourInt and 0x00FFFFFF) or (0x55 shl 24)
            val lw = 2f * density
            val x = if (edge == Edge.RIGHT) width - lw * 1.5f else lw * 0.5f
            canvas.drawRoundRect(x, height * 0.2f, x + lw, height * 0.8f, lw, lw, hint)
        }

        private fun tick(armed: Boolean) {
            if (!settings.haptics) return
            val c = if (armed) HapticFeedbackConstants.LONG_PRESS else if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CLOCK_TICK
            performHapticFeedback(c)
        }

        private fun armHold() {
            if (held || !passed) return
            held = true; tick(true)
            val action = settings.actionFor(Slot(edge, zoneOf(start), lastDir ?: Direction.STRAIGHT, Variant.HOLD))
            // The list opens while you hold, so the same finger can slide to an app.
            if (action.action == EdgeAction.RecentList) { cancelGesture(); lastPoint = rest; lastEdge = edge; recentList(); sliding = true; slidFrom = rest; return }
            if (goo?.frame == null) return
            val label = action.label(::appLabel)
            releaseAnim?.cancel()
            releaseAnim = ValueAnimator.ofFloat(0f, 1f).setDuration(140).apply {
                addUpdateListener { a -> goo?.frame = goo?.frame?.copy(hold = a.animatedValue as Float, label = label) }
                start()
            }
        }

        private fun zoneOf(p: EdgePoint): Zone = settings.split.sane().zoneAt(p.y / screen().second) ?: Zone.MIDDLE

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val now = EdgePoint(e.rawX, e.rawY)
            val threshold = THRESHOLD_DP * density
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    removeCallbacks(arm) // a gesture that ended without UP/CANCEL must not arm this one early
                    closePanel()
                    start = now; rest = now; passed = false; held = false; lastDir = null; sliding = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (sliding) {
                        if (slide.over == null && EdgeClassifier.stillHolding(slidFrom, now, SLIDE_DP * density)) return true
                        if (slide.move(androidx.compose.ui.geometry.Offset(now.x, now.y)) && settings.haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        return true
                    }
                    val dir = EdgeClassifier.liveDirection(edge, start, now, 8f * density)
                    if (dir != null) lastDir = dir
                    if (!passed && EdgeClassifier.passed(edge, start, now, threshold, settings.sensitivity)) { passed = true; rest = now; tick(false); rearm() }
                    else if (!held && !EdgeClassifier.stillHolding(rest, now, HOLD_SLOP_DP * density)) { rest = now; if (passed) rearm() }
                    if (EdgeClassifier.inward(edge, start, now) > 4f * density) showGoo(edge, start, now, dir, held)
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(arm)
                    // Not on an app: the list stays, to scroll and tap.
                    if (sliding) { sliding = false; slide.over?.let(::openApp); return true }
                    val g = EdgeClassifier.classify(edge, start, now, screen().second.toFloat(), held, threshold, settings.sensitivity, settings.split)
                    val action = g?.let { settings.actionFor(Slot(it.edge, it.zone, it.direction, it.variant)) }
                    if (action?.action == EdgeAction.Home && picturesHome()) { lastPoint = now; cancelGesture(); main.postDelayed({ homeWithPicture() }, 34); return true }
                    releaseGoo(edge, start, now, then = if (action?.action == EdgeAction.Screenshot) ({ run(action) }) else null)
                    if (action != null && action.action != EdgeAction.Screenshot) { lastPoint = now; lastEdge = edge; run(action) }
                }
                MotionEvent.ACTION_CANCEL -> { removeCallbacks(arm); cancelGesture(); if (sliding) { sliding = false; slide.move(null) } }
            }
            return true
        }
        /** Starts the hold timer again from now: one delayed callback, replaced on every real move (no polling). */
        private fun rearm() { removeCallbacks(arm); postDelayed(arm, settings.holdMs.toLong()) }
    }

    /** Lies over the status bar, so a pull from there brings our shade down under the finger instead of Android's. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class TopStrip(c: Context) : View(c) {
        private var from = 0f; private var last = 0f; private var pulling = false; private var speed: android.view.VelocityTracker? = null
        init { contentDescription = "Pull down for Ultimate's shade" }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { closePanel(); from = e.rawY; last = e.rawY; pulling = false; speed?.recycle(); speed = android.view.VelocityTracker.obtain() }
                MotionEvent.ACTION_MOVE -> {
                    speed?.addMovement(e)
                    if (!pulling && e.rawY - from > 8 * density) { pulling = true; if (settings.haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); shadeWindow()?.grab(screen().second.toFloat()) }
                    if (pulling) shadePull?.by(e.rawY - last)
                    last = e.rawY
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    speed?.computeCurrentVelocity(1000); val v = speed?.yVelocity ?: 0f; speed?.recycle(); speed = null
                    if (pulling) { pulling = false; shadePull?.release(if (e.actionMasked == MotionEvent.ACTION_UP) v else -9_999f) }
                }
            }
            return true
        }
    }

    private var lastPoint = EdgePoint(0f, 0f)
    private var lastEdge = Edge.RIGHT
    private var slide = RecentSlide()

    private fun run(a: SlotAction) { runCatching { EdgeActions.run(this, a, torch, this) } }

    /** Only when you turned it on, home is Ultimate's, it would play the picture, and an app is in front of it. */
    private fun picturesHome() = Build.VERSION.SDK_INT >= 30 && settings.realScreen && app.ultimate.launcher.AppLeaving.wanted && !app.ultimate.launcher.AppLeaving.atHome &&
        runCatching { packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName }.getOrDefault(false)

    /** One picture of the screen, handed to home in memory, then Home. Home never waits for it longer than [PICTURE_MS]. */
    @androidx.annotation.RequiresApi(30)
    private fun homeWithPicture() {
        val into = app.ultimate.launcher.AppLeaving.expect(); var gone = false
        fun go() { if (!gone) { gone = true; run(SlotAction(EdgeAction.Home)) } }
        main.postDelayed({ if (!gone) { into.complete(null); go() } }, PICTURE_MS)
        runCatching {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(shot: ScreenshotResult) {
                    go()
                    // Half size is plenty for something on its way out, and reading it back takes a moment: not on this thread.
                    Thread {
                        into.complete(runCatching {
                            shot.hardwareBuffer.use { buffer ->
                                val hard = android.graphics.Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace)!!; val soft = hard.copy(android.graphics.Bitmap.Config.ARGB_8888, false); hard.recycle()
                                android.graphics.Bitmap.createScaledBitmap(soft, soft.width / 2, soft.height / 2, true).also { if (it !== soft) soft.recycle() }
                            }
                        }.getOrNull()?.takeUnless(app.ultimate.launcher.AppLeaving::blank))
                    }.start()
                }
                override fun onFailure(code: Int) { android.util.Log.i("Edge", "No picture for home: $code"); into.complete(null); go() }
            })
        }.onFailure { into.complete(null); go() }
    }

    // ---- goo ----

    private fun showGoo(edge: Edge, start: EdgePoint, now: EdgePoint, dir: Direction?, held: Boolean) {
        if (!held) releaseAnim?.cancel()
        val view = goo ?: GooView(this, colourInt).also { v ->
            val p = overlay(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            if (runCatching { wm.addView(v, p) }.isFailure) return
            goo = v
        }
        view.setColour(colourInt)
        // The goo window covers the whole screen, which starts at the same origin as the raw touch coordinates.
        val prev = view.frame
        view.frame = GooFrame(edge, screen().first.toFloat(), start.y, now, dir, hold = if (held) prev?.hold ?: 1f else 0f, label = if (held) prev?.label else null)
    }

    private fun releaseGoo(edge: Edge, start: EdgePoint, lifted: EdgePoint, then: (() -> Unit)?) {
        val v = goo ?: run { then?.invoke(); return }
        val base = v.frame ?: run { removeGoo(); then?.invoke(); return }
        releaseAnim?.cancel()
        releaseAnim = ValueAnimator.ofFloat(0f, 1f).setDuration(RELEASE_MS).apply {
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val p = a.animatedValue as Float
                goo?.frame = base.copy(finger = GooGeometry.release(edge, base.screenW, start.y, lifted, p), hold = base.hold * (1f - p), direction = null)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { removeGoo(); then?.let { main.postDelayed(it, 60) } }
            })
            start()
        }
    }

    private fun removeGoo() { goo?.let { runCatching { wm.removeViewImmediate(it) } }; goo = null }
    private fun cancelGesture() { releaseAnim?.cancel(); releaseAnim = null; removeGoo() }

    // ---- panels (only exist while open) ----

    private val scrimTouch = MutableInteractionSource()

    private fun openPanel(focusable: Boolean, whole: Boolean = false, onBack: (() -> Unit)? = null, content: @androidx.compose.runtime.Composable (close: () -> Unit) -> Unit) {
        closePanel()
        val owner = OverlayOwner().also { it.start() }
        val compose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
            setContent {
                UltimateTheme {
                    Box(Modifier.fillMaxSize().background(Color(if (onBack != null) 0 else if (whole) 0x33000000 else 0x66000000)).clickable(scrimTouch, null) { closePanel() }.padding(horizontal = if (whole) 0.dp else 18.dp), contentAlignment = Alignment.Center) {
                        content { closePanel() }
                    }
                }
            }
        }
        // Panels take focus while open so Back closes them (instead of going to the app underneath).
        val view = object : android.widget.FrameLayout(this) {
            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) { if (event.action == android.view.KeyEvent.ACTION_UP) (onBack ?: ::closePanel)(); return true }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            onBackGesture(this) { (onBack ?: ::closePanel)() }
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
            addView(compose)
        }
        val p = overlay(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0).apply {
            softInputMode = if (focusable) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        }
        if (runCatching { wm.addView(view, p) }.isSuccess) { panel = view; panelOwner = owner } else owner.stop()
    }

    /** Apps for Android 16 get no Back key, only this. A window of our own has to ask for it once it is on screen. */
    private fun onBackGesture(view: android.view.View, back: () -> Unit) {
        if (Build.VERSION.SDK_INT < 33) return
        view.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {
                v.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, android.window.OnBackInvokedCallback { back() })
            }
            override fun onViewDetachedFromWindow(v: android.view.View) {}
        })
    }

    private var shadePull: ShadePull? = null
    private var shadeScope: kotlinx.coroutines.CoroutineScope? = null

    override fun shade() { shadeWindow()?.let { it.grab(screen().second.toFloat()); it.open() } }

    /** Home's own shade over whatever is open. Its window exists only while it is out. */
    private fun shadeWindow(): ShadePull? {
        closePanel()
        if (tornDown) return null
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + androidx.compose.ui.platform.AndroidUiDispatcher.Main)
        val pull = ShadePull(scope, ValueAnimator.areAnimatorsEnabled()) { closePanel() }
        val repo = LauncherRepo.shared(this); repo.tick()
        val blur = Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        val host = ShadeHost(
            tool = { id -> EdgeControls.open(this, Intent(this, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, id)) },
            android = { later { run(SlotAction(EdgeAction.QuickSettings)) } }, record = { closePanel(); EdgeControls.open(this, app.ultimate.capture.Record.ask(this)) },
            screenshot = { later { run(SlotAction(EdgeAction.Screenshot)) } }, lock = { closePanel(); run(SlotAction(EdgeAction.LockScreen)) }, blurred = blur)
        val owner = OverlayOwner().also { it.start() }
        val view = object : android.widget.FrameLayout(this) {
            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) { if (event.action == android.view.KeyEvent.ACTION_UP) pull.close(); return true }
                return super.dispatchKeyEvent(event)
            }
        }
        val p = overlay(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            if (blur && Build.VERSION.SDK_INT >= 31) { this.flags = this.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND; blurBehindRadius = 0 }
        }
        onBackGesture(view) { pull.close() }
        view.setViewTreeLifecycleOwner(owner); view.setViewTreeSavedStateRegistryOwner(owner); view.setViewTreeViewModelStoreOwner(owner)
        view.addView(ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
            setContent { UltimateTheme { UltimateShade(repo, pull, host) } }
        })
        if (runCatching { wm.addView(view, p) }.isFailure) { owner.stop(); scope.cancel(); return null }
        panel = view; panelOwner = owner; shadePull = pull; shadeScope = scope
        if (blur && Build.VERSION.SDK_INT >= 31) scope.launch {
            snapshotFlow { ShadeMath.blur(pull.at) }.distinctUntilChanged().collect { r -> if (p.blurBehindRadius != r) { p.blurBehindRadius = r; runCatching { wm.updateViewLayout(view, p) } } }
        }
        return pull
    }

    /** After the shade is off the screen, so it isn't in the picture or in the way. */
    private fun later(then: () -> Unit) { closePanel(); main.postDelayed(then, 250) }

    private fun closePanel() {
        shadePull = null; shadeScope?.cancel(); shadeScope = null
        panel?.let { runCatching { wm.removeViewImmediate(it) } }; panel = null
        panelOwner?.stop(); panelOwner = null
        torch?.onChange = null
    }

    override fun appDrawer() {
        val apps = drawerApps()
        val colour = Color(colourInt)
        openPanel(false) { close -> AppDrawerPanel(apps, colour, onOpen = { pkg -> close(); packageManager.getLaunchIntentForPackage(pkg)?.let { EdgeControls.open(this, it) } }) }
    }

    override fun quickTools() {
        val t = torch; val edge = lastEdge; val y = lastPoint.y; val moving = ValueAnimator.areAnimatorsEnabled(); app.ultimate.orb.Fresh.did(this, "quicktools")
        openPanel(false, whole = true) { close ->
            var st by androidx.compose.runtime.remember { mutableStateOf(readTools()) }
            androidx.compose.runtime.DisposableEffect(Unit) { t?.onChange = { st = st.copy(torch = t?.on == true) }; onDispose { t?.onChange = null } }
            // What needs Android's page first closes the panel, so the page isn't behind it.
            fun writes(then: () -> Unit) { if (!EdgeControls.canWriteSettings(this)) close(); then(); st = readTools() }
            QuickToolsPanel(st, Color(colourInt), edge, y, moving,
                onBrightness = { v -> EdgeControls.setBrightness(this, v); st = st.copy(auto = false) },
                onVolume = { v -> EdgeControls.setVolume(this, v) },
                onAuto = { writes { EdgeControls.toggleAuto(this) } },
                onVolumePanel = { close(); run(SlotAction(EdgeAction.VolumePanel)) },
                onAllowBrightness = { close(); EdgeControls.open(this, EdgeControls.writeSettingsIntent(this)) },
                onGear = { close(); openSettings() },
                onMedia = { EdgeControls.media(this, it); if (it == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) st = st.copy(playing = !st.playing) },
                onScroll = { up -> later { run(SlotAction(if (up) EdgeAction.ScrollToTop else EdgeAction.ScrollToBottom)) } },
                onSwap = { old, new -> val l = QuickTool.put(st.tools, old, new); EdgeStore.saveTools(this, l); st = st.copy(tools = l) },
                onTool = { tool ->
                    when (tool) {
                        QuickTool.Wifi -> { close(); EdgeControls.wifiPanel(this) }
                        QuickTool.Bluetooth -> { close(); EdgeControls.bluetooth(this) }
                        QuickTool.Torch -> if (t?.toggle() != true) pill("Flash is busy")
                        QuickTool.Mute -> { EdgeControls.toggleMute(this); st = st.copy(muted = EdgeControls.muted(this)) }
                        QuickTool.Rotation -> writes { EdgeControls.toggleRotation(this) }
                        QuickTool.Quiet -> if (EdgeControls.toggleQuiet(this)) st = st.copy(quiet = !st.quiet) else close()
                        QuickTool.Timeout -> writes { EdgeControls.nextTimeout(this) }
                        QuickTool.Screenshot -> later { run(SlotAction(EdgeAction.Screenshot)) }
                        QuickTool.Lock -> { close(); run(SlotAction(EdgeAction.LockScreen)) }
                        QuickTool.Split -> { close(); run(SlotAction(EdgeAction.SplitScreen)) }
                        QuickTool.Notifications -> { close(); run(SlotAction(EdgeAction.Notifications)) }
                        QuickTool.Record -> record()
                        QuickTool.Settings -> { close(); run(SlotAction(EdgeAction.QuickSettings)) }
                        QuickTool.Power -> { close(); run(SlotAction(EdgeAction.PowerMenu)) }
                        QuickTool.Apps -> appDrawer()
                        QuickTool.Note -> quickNote()
                        QuickTool.Terminal -> terminal()
                        QuickTool.Close -> close()
                    }
                })
        }
    }

    private fun readTools() = QuickToolsState(
        brightness = EdgeControls.brightness(this), volume = EdgeControls.volume(this), canWriteSettings = EdgeControls.canWriteSettings(this), auto = EdgeControls.auto(this), playing = EdgeControls.playing(this),
        torch = torch?.on == true, muted = EdgeControls.muted(this), rotationLocked = EdgeControls.rotationLocked(this), quiet = EdgeControls.quiet(this), timeoutMs = EdgeControls.timeout(this), tools = EdgeStore.tools(this),
    )

    private fun openApp(pkg: String) { closePanel(); packageManager.getLaunchIntentForPackage(pkg)?.let { EdgeControls.open(this, it) } }

    /** Which apps you used is looked up now, off the main thread, and only while the list is open. */
    override fun recentList() {
        val allowed = RecentApps.allowed(this); val now = RecentSlide(); slide = now
        var apps by mutableStateOf<List<DrawerApp>?>(null); var pinned by mutableStateOf(RecentApps.pinned(this))
        val edge = lastEdge; val y = lastPoint.y; val moving = ValueAnimator.areAnimatorsEnabled()
        openPanel(false, whole = true) { close ->
            RecentListPanel(apps, pinned, allowed, edge, y, Color(colourInt), now, moving, onOpen = ::openApp, onPin = { pinned = RecentApps.pin(this@EdgeGestureService, it) },
                onAllow = { close(); EdgeControls.open(this, Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, onAll = { close(); run(SlotAction(EdgeAction.Recents)) })
        }
        if (allowed) { val front = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull(); Thread { val found = drawn(RecentApps.read(this, front)); main.post { apps = found } }.start() }
    }

    override fun record() {
        if (Capture.state.value.busy) { Capture.press(this); pill(if (Capture.state.value.rewind) "Saving the last ${Rewind.says(Capture.state.value.back)}" else "Saving…"); return }
        openPanel(false) { close -> RecordPanel(Capture.look(this), Color(colourInt), onLook = { Capture.keep(this, it) }, onRewind = { close(); EdgeControls.open(this, Capture.rewind(this)) }, onBegin = { m -> close(); EdgeControls.open(this, Capture.begin(m, this)) }) }
    }

    /** The same shells as the terminal's own page, hanging from the top. They go on when it is put away. */
    override fun terminal() {
        var leave by mutableStateOf(false); val moving = ValueAnimator.areAnimatorsEnabled(); val terminals = application as app.ultimate.UltimateApp
        openPanel(true, whole = true, onBack = { leave = true }) { close -> app.ultimate.terminal.DropTerminal(terminals, Color(colourInt), moving, leave, onFull = { close(); EdgeControls.open(this, Intent(this, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, "terminal")) }, onGone = close) }
    }

    override fun quickNote() {
        val colour = Color(colourInt)
        val recent = EdgeStore.notes(this)
        openPanel(true) { close -> QuickNoteCard(recent, colour, onSave = { EdgeStore.addNote(this, it); close(); pill("Saved") }, onClose = close) }
    }

    override fun pill(text: String) {
        pill?.let { runCatching { wm.removeViewImmediate(it) } }
        val owner = OverlayOwner().also { it.start() }
        val colour = Color(colourInt)
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
            setContent { UltimateTheme { EdgePill(text, colour) } }
        }
        val p = overlay(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (lastPoint.y - 90 * density).roundToInt().coerceAtLeast((48 * density).roundToInt())
        }
        if (runCatching { wm.addView(v, p) }.isFailure) { owner.stop(); return }
        pill = v
        main.postDelayed({ if (pill === v) { runCatching { wm.removeViewImmediate(v) }; pill = null }; owner.stop() }, 1_100)
    }

    private fun openSettings() {
        packageManager.getLaunchIntentForPackage(packageName)?.let { EdgeControls.open(this, it.putExtra(EXTRA_OPEN, true)) }
    }

    private fun appLabel(pkg: String): String? = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()

    /** The drawer's apps: the ones picked in settings, or the first 16 launchable apps by name. Icons load only when it opens. */
    private fun drawerApps(): List<DrawerApp> {
        val pkgs = settings.drawerApps.ifEmpty { EdgeApps.launchable(this).map { it.first }.take(16) }
        return drawn(pkgs)
    }

    private fun drawn(pkgs: List<String>): List<DrawerApp> {
        val size = (48 * density).roundToInt()
        return pkgs.mapNotNull { p ->
            runCatching {
                val info = packageManager.getApplicationInfo(p, 0)
                DrawerApp(p, packageManager.getApplicationLabel(info).toString(), packageManager.getApplicationIcon(info).toBitmap(size, size).asImageBitmap())
            }.getOrNull()
        }
    }

    companion object {
        /** How far in (dp) a swipe must go at normal sensitivity. */
        const val THRESHOLD_DP = 36f
        const val HOLD_SLOP_DP = 12f
        /** The finger has to go this far (dp) before the list takes it for picking. */
        const val SLIDE_DP = 22f
        const val RELEASE_MS = 200L
        private const val PICTURE_MS = 220L
        const val EXTRA_OPEN = "app.ultimate.edge.OPEN_SETTINGS"
        internal val running = MutableStateFlow(false)
        @Volatile private var live: EdgeGestureService? = null
        /** Locks the phone, as the power button does. False when Edge gestures are off. */
        fun lock(): Boolean = android.os.Build.VERSION.SDK_INT >= 28 && live?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        /** Brings the terminal down over what is open. False when Edge gestures are off, or a guest has the phone. */
        fun terminal(): Boolean = live?.let { it.run(SlotAction(EdgeAction.Terminal)); true } == true
        internal val handleWindows = MutableStateFlow(-1)
        /** True while Android has the service switched on and connected. */
        val isRunning: StateFlow<Boolean> get() = running
        val windowCount: StateFlow<Int> get() = handleWindows
    }
}

/** Launchable apps (package to label), for the drawer and the app chooser. */
object EdgeApps {
    fun launchable(c: Context): List<Pair<String, String>> = runCatching {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        c.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName to it.loadLabel(c.packageManager).toString() }
            .filter { it.first != c.packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }.getOrDefault(emptyList())
}

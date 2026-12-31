package app.ultimate.glow

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.core.motionOn
import app.ultimate.orb.DayReader
import app.ultimate.orb.OverlayOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** What the battery says of itself: how full, and how long until it is, when Android knows. */
data class PlugFacts(val level: Int, val charging: Boolean, val left: String?) {
    companion object {
        fun read(c: Context): PlugFacts {
            val b = runCatching { c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
            val scale = (b?.getIntExtra("scale", 100) ?: 100).coerceAtLeast(1); val level = ((b?.getIntExtra("level", 0) ?: 0) * 100 / scale).coerceIn(0, 100)
            val left = runCatching { c.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() }.getOrDefault(-1L)
            return PlugFacts(level, (b?.getIntExtra("plugged", 0) ?: 0) != 0, if (level >= 100) "full" else GlowMath.until(left))
        }
    }
}

/**
 * Notices the charger and plays the light. Android only tells apps that are already running, which a home screen nearly always is. Over other
 * apps it needs "Display over other apps"; without that it plays on home and in Ultimate.
 */
object GlowShow {
    /** Counts up each time it should play inside our own screens, because it can't be shown over everything. */
    val inside = MutableStateFlow(0L)
    /** What [inside] is about. */
    var moment: Moment = Moment.Plug(); private set
    /** What the phone goes through, as it happens. */
    val felt = kotlinx.coroutines.flow.MutableSharedFlow<Moment>(extraBufferCapacity = 8)
    val plugged = MutableStateFlow(false)
    private var started: Context? = null
    private var last = 0L
    private var shown: Pair<List<View>, OverlayOwner>? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(c: Context) {
        val app = c.applicationContext
        if (started === app) return
        started = app
        plugged.value = PlugFacts.read(app).charging
        val r = object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { when (i.action) {
            Intent.ACTION_POWER_CONNECTED -> { plugged.value = true; due = null; pluggedIn(app) }
            Intent.ACTION_POWER_DISCONNECTED -> { plugged.value = false; hide(app); unplugged(app) }
            Intent.ACTION_BATTERY_CHANGED -> battery(app, i)
            // Went below a mark in your pocket: shown when you are back.
            Intent.ACTION_USER_PRESENT -> main.postDelayed({ showLow(app) }, 900)
            // Woken while it charges: back to the charging screen, unless a finger is unlocking it right now.
            Intent.ACTION_SCREEN_ON -> main.postDelayed({ woken(app) }, 350)
        } } }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, r, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON) }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
        Surroundings(app) { m -> felt.tryEmit(m); if (m is Moment.Link && GlowChoice.load(app).link && !DayReader.busy(app, wide(app))) play(app, GlowChoice.load(app), m) }.start()
    }

    internal fun woken(c: Context) {
        val g = GlowChoice.load(c); if (!plugged.value || !g.on || !g.locked || !g.hold || GlowActivity.showing || !Settings.canDrawOverlays(c)) return
        if (!c.getSystemService(PowerManager::class.java).isInteractive || !c.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        // Not over a call or an alarm.
        if (c.getSystemService(android.media.AudioManager::class.java).mode != android.media.AudioManager.MODE_NORMAL) return
        open(c, quiet = true)
    }
    private fun open(c: Context, quiet: Boolean) = runCatching { c.startActivity(Intent(c, GlowActivity::class.java).putExtra("quiet", quiet).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }

    private var watch: LowWatch? = null
    /** Gone below, and not shown yet. */
    private var due: Int? = null
    private var full = false; private var hotAt = 0L; private var offAt = 0L
    private fun wide(c: Context) = c.resources.configuration.let { it.screenWidthDp > it.screenHeightDp * 1.25f }

    internal fun battery(c: Context, i: Intent) {
        val level = (i.getIntExtra("level", -1) * 100 / i.getIntExtra("scale", 100).coerceAtLeast(1)).takeIf { it in 0..100 } ?: return; val on = i.getIntExtra("plugged", 0) != 0
        app.ultimate.orb.Buddy.pep.value = app.ultimate.orb.Pep(level, on, GlowChoice.load(c).color.at(level))
        val p = c.getSharedPreferences("glow", Context.MODE_PRIVATE); val w = watch ?: LowWatch(p.getInt("lowest", level)).also { watch = it }; val was = w.low
        w.seen(level, on)?.let { due = it }
        if (w.low != was || !p.contains("lowest")) p.edit().putInt("lowest", w.low).apply()
        if (on) { due = null; if (level == 100 && !full) felt.tryEmit(Moment.Full); full = level == 100 } else { full = false; showLow(c) }
        // In tenths of a degree.
        val t = SystemClock.elapsedRealtime(); if (i.getIntExtra("temperature", 0) >= 430 && (hotAt == 0L || t - hotAt > 2 * 3_600_000L)) { hotAt = t; felt.tryEmit(Moment.Hot) }
    }

    /** Never lights up a dark phone for it: that would cost the very thing it is about. */
    private fun showLow(c: Context) {
        val mark = due ?: return; if (plugged.value || dark(c) || DayReader.busy(c, wide(c))) return
        due = null; val m = Moment.Low(mark); felt.tryEmit(m); val g = GlowChoice.load(c); if (g.low) play(c, g, m)
    }
    private fun unplugged(c: Context) {
        val now = SystemClock.elapsedRealtime(); if (offAt > 0 && now - offAt < 8_000) return
        offAt = now; felt.tryEmit(Moment.Unplug); val g = GlowChoice.load(c); if (g.on) play(c, g, Moment.Unplug)
    }
    private fun dark(c: Context) = !c.getSystemService(PowerManager::class.java).isInteractive || c.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun pluggedIn(c: Context) {
        val g = GlowChoice.load(c); val now = SystemClock.elapsedRealtime()
        // A loose cable connects many times in a row. Once is enough.
        if (last > 0 && now - last < 8_000) return
        last = now; felt.tryEmit(Moment.Plug(runCatching { c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra("plugged", 0) == BatteryManager.BATTERY_PLUGGED_WIRELESS }.getOrDefault(false)))
        if (!g.on) return
        // At once: the light should feel like the plug itself. How full it is gets read again when the pill comes up.
        main.post { if (plugged.value) play(c, g) }
    }

    fun play(c: Context, g: GlowChoice, m: Moment = Moment.Plug()) {
        moment = m
        when {
            dark(c) -> if (m !is Moment.Plug) Unit else if (g.locked && Settings.canDrawOverlays(c)) open(c, quiet = false)
            Settings.canDrawOverlays(c) -> over(c, g, m)
            else -> inside.value++
        }
    }

    /** Lightning is what is shown right now. */
    val showing get() = shown != null && moment is Moment.Plug
    private var zap: Pair<View, OverlayOwner>? = null
    /** Makes sure what [Zaps] holds can be seen, over whatever is open, and is gone when it is over. Touches go through it. */
    fun zapping(c: Context) { if (zap != null || !Settings.canDrawOverlays(c)) return
        val wm = c.getSystemService(WindowManager::class.java); val owner = OverlayOwner().apply { start() }; val g = GlowChoice.load(c); val colors = g.color.at(PlugFacts.read(c).level)
        val v = ComposeView(c).apply { setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner); setContent { ZapLayer(colors, corner(wm, c), Modifier.fillMaxSize()) } }
        if (runCatching { wm.addView(v, whole(c)) }.isFailure) { owner.stop(); return }; zap = v to owner
        main.postDelayed(object : Runnable { override fun run() { if (Zaps.quiet()) { zap?.let { (w, o) -> zap = null; runCatching { wm.removeViewImmediate(w) }; o.stop() }; Zaps.clear() } else main.postDelayed(this, 300) } }, 700) }

    /** Two strips a fingertip wide, for as long as the light is up. A swipe from the edge is still Back: Android takes that first. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun sides(c: Context, wm: WindowManager): List<View> = listOf(0, 1).mapNotNull { id -> val v = View(c); val d = c.resources.displayMetrics; v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        v.setOnTouchListener { _, e -> when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> { zapping(c); if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) tick(c); Zaps.finger(id, androidx.compose.ui.geometry.Offset(if (id == 0) 0f else 1e6f, e.rawY)) }; else -> Zaps.finger(id, null) }; if (Zaps.fingers.size > 1) app.ultimate.orb.Fresh.did(c, "zap-touch"); true }
        val p = WindowManager.LayoutParams((22 * d.density).toInt(), (d.heightPixels * 0.7f).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = android.view.Gravity.CENTER_VERTICAL or if (id == 0) android.view.Gravity.LEFT else android.view.Gravity.RIGHT }
        if (runCatching { wm.addView(v, p) }.isSuccess) v else null }
    internal fun tick(c: Context) { runCatching { val e = android.os.VibrationEffect.createWaveform(longArrayOf(12, 18, 9, 22, 7), intArrayOf(190, 0, 120, 0, 70), -1); val m = c.getSystemService(android.os.Vibrator::class.java); if (Build.VERSION.SDK_INT >= 33) m.vibrate(e, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH)) else if (Settings.System.getInt(c.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0) m.vibrate(e) } }

    /** Where the animation is chosen. */
    fun choose(c: Context) = runCatching { c.startActivity(Intent(c, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, "glow").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** A window as big as the screen that lets every touch through. */
    private fun whole(c: Context): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT)
        // Android only lets touches through a window over other apps when it is a little see-through.
        if (Build.VERSION.SDK_INT >= 31) p.alpha = runCatching { c.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch }.getOrDefault(0.8f)
        if (Build.VERSION.SDK_INT >= 30) { p.setFitInsetsTypes(0); p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS } else p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        return p
    }

    /** Over whatever is open. Touches go straight through to the app underneath, except on the pill, which is a small window of its own. */
    private fun over(c: Context, g: GlowChoice, m: Moment) {
        hide(c); val wm = c.getSystemService(WindowManager::class.java); val owner = OverlayOwner().apply { start() }; val f = PlugFacts.read(c)
        fun view(content: @Composable () -> Unit) = ComposeView(c).apply { setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner); setContent(content) }
        val v = view { GlowScene(g, f, corner(wm, c), pill = false, m = m) { main.post { done(c) } } }
        val tap = if (m is Moment.Plug || m is Moment.Low) view { GlowPill(g, f, m) { hide(c); choose(c) } } else null
        val p = whole(c)
        val small = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply {
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL; y = (48 * c.resources.displayMetrics.density).toInt()
        }
        runCatching { wm.addView(v, p); shown = listOf(v) to owner; if (tap != null) runCatching { wm.addView(tap, small); shown = listOf(v, tap) to owner }
            if (plugged.value && m is Moment.Plug && g.style == GlowStyle.Electric) shown = shown?.let { (all, o) -> all + sides(c, wm) to o } }.onFailure { owner.stop(); inside.value++ }
    }

    /** Over, unless your finger is still in it. */
    private fun done(c: Context) { if (Zaps.fingers.isEmpty()) hide(c) else main.postDelayed({ if (shown != null) done(c) }, 400) }
    private fun hide(c: Context) { Zaps.fingers.clear();  shown?.let { (all, o) -> shown = null; all.forEach { v -> runCatching { c.getSystemService(WindowManager::class.java).removeViewImmediate(v) } }; o.stop(); GlowBuzz.stop(c) } }

    /** How round this screen's own corners are, where Android says. */
    internal fun corner(wm: WindowManager, c: Context): Dp {
        val px = if (Build.VERSION.SDK_INT >= 31) runCatching { wm.maximumWindowMetrics.windowInsets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius }.getOrNull() else null
        return if (px != null) (px / c.resources.displayMetrics.density).dp else 32.dp
    }
}

/** The light, and with [pill] how full it is. With animations off, only that. [onPill] is what a tap on it does. */
@Composable
fun GlowScene(g: GlowChoice, f: PlugFacts, corner: Dp, pill: Boolean = true, onPill: (() -> Unit)? = null, m: Moment = Moment.Plug(), onEnd: () -> Unit) {
    val motion = motionOn(); val c = androidx.compose.ui.platform.LocalContext.current
    val plug = m is Moment.Plug; val low = m is Moment.Low
    LaunchedEffect(Unit) { if (plug || low) GlowBuzz.play(c.applicationContext, g, low) }
    LaunchedEffect(Unit) { if (!motion) { delay(if (plug) g.seconds * 1000L - 1_000 else if (low) 3_000L else 0L); onEnd() } }
    Box(Modifier.fillMaxSize()) {
        if (motion) { if (plug) GlowPlay(g, f.level, Modifier.fillMaxSize(), corner, onEnd = onEnd) else MomentPlay(m, g, f.level, Modifier.fillMaxSize(), corner, onEnd = onEnd) }
        if (pill && (plug || low)) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp)) { GlowPill(g, f, m, onPill) }
    }
}

/** How full, and how long until it is. Pops up just after the light starts and leaves before it ends; there is nothing to touch in between. */
@Composable
internal fun GlowPill(g: GlowChoice, first: PlugFacts, m: Moment, onTap: (() -> Unit)?) {
    val motion = motionOn(); val c = androidx.compose.ui.platform.LocalContext.current
    var up by remember { mutableStateOf(!motion) }; var f by remember { mutableStateOf(first) }
    LaunchedEffect(Unit) {
        if (motion) delay(500)
        up = true; delay(600); if (first.charging) f = PlugFacts.read(c)  // The time until full settles a moment after plugging in.
        delay(if (m is Moment.Low) 1_500 else (g.seconds * 1000L - 2_000).coerceAtLeast(500)); up = false
    }
    val t by animateFloatAsState(if (up) 1f else 0f, spring(0.62f, 260f), label = "pill")
    if (up || t > 0.02f) Box(Modifier.padding(8.dp).graphicsLayer { alpha = t.coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * t; scaleY = 0.6f + 0.4f * t }) { Pill(f, if (m is Moment.Low) DrainMath.colors(m.mark).first() else g.color.at(f.level).first(), counted(f.level, up, m is Moment.Low), onTap) }
}

/** Runs up to how full it is, or down to it. */
@Composable private fun counted(level: Int, go: Boolean, down: Boolean): Int { val n by androidx.compose.animation.core.animateIntAsState(if (go || !motionOn()) level else if (down) minOf(100, level + 15) else 0, androidx.compose.animation.core.tween(850), label = "count"); return n }

@Composable private fun Pill(f: PlugFacts, tint: Color, now: Int, onTap: (() -> Unit)?) = Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xF0141820)).then(if (onTap == null) Modifier else Modifier.clickable(onClickLabel = "Change the animation", onClick = onTap)).padding(start = 14.dp, end = if (onTap == null) 20.dp else 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.Bolt, null, Modifier.size(22.dp), tint = tint)
    Text(" $now%", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    if (f.left != null) Text("  ${f.left}", color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
    if (onTap != null) { Box(Modifier.padding(horizontal = 12.dp).size(1.dp, 20.dp).background(Color.White.copy(alpha = 0.25f))); Icon(Icons.Rounded.Palette, "Change the animation", Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.85f)) }
}

/** Black, the light, how full it is, and the helper with its own word on that. */
@Composable
internal fun LockedGlow(g: GlowChoice, f: PlugFacts, corner: Dp, look: app.ultimate.orb.BuddyLook, said: app.ultimate.orb.VibeTalk.On?, line: String?, leave: () -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = null, indication = null, onClick = leave)) {
    GlowScene(g, f, corner, pill = false, onEnd = leave)
    var up by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { up = true }
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        if (said != null && line != null) {
            app.ultimate.orb.BuddyFace(look, said.mood, Modifier.size(128.dp).padding(10.dp), pep = app.ultimate.orb.Pep(f.level, true, g.color.at(f.level)))
            Text(line, Modifier.padding(horizontal = 32.dp, vertical = 16.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Text("${counted(f.level, up, false)}%", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Thin); Text(f.left ?: "charging", color = Color.White.copy(alpha = 0.65f), fontSize = 17.sp)
    }
}

/** The same over the lock screen: black, the light, how full it is. Any touch closes it, and nothing private is on it. With [GlowChoice.hold] it is a charging screen that stays. */
class GlowActivity : ComponentActivity() {
    private val facts = MutableStateFlow(PlugFacts(0, true, null))
    private val battery = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
        // Unplugged: done. Too hot: let it rest, a lit screen only makes it worse.
        if (i.action == Intent.ACTION_POWER_DISCONNECTED || hold && i.getIntExtra("temperature", 0) >= 450) leave() else facts.value = PlugFacts.read(c) } }
    private var hold = false

    override fun onCreate(b: android.os.Bundle?) {
        super.onCreate(b); showing = true
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        val g = GlowChoice.load(this); val quiet = intent.getBooleanExtra("quiet", false); hold = g.hold; facts.value = PlugFacts.read(this)
        if (hold) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        androidx.core.content.ContextCompat.registerReceiver(this, battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(Intent.ACTION_POWER_DISCONNECTED) }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent {
            val f by facts.collectAsStateWithLifecycle(); val corner = remember { GlowShow.corner(windowManager, this) }; val look = app.ultimate.orb.Buddy.look(this)
            val said = remember { if (app.ultimate.orb.VibeTalk.wanted(this)) app.ultimate.orb.VibeTalk.of(Moment.Plug(), f.level, java.time.LocalTime.now().hour, false) else null }; val line = remember { said?.let { app.ultimate.orb.VibeTalk.line(it, emptyList()) } }
            if (hold) ChargeScreen(g, f, corner, look, if (quiet) null else line, quiet, onDim = ::dim, unlock = ::unlock) { leave() } else LockedGlow(g, f, corner, look, said, line) { leave() }
        }
    }
    private fun dim(on: Boolean) { window.attributes = window.attributes.apply { screenBrightness = if (on) 0.03f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
    private fun unlock() { val k = getSystemService(KeyguardManager::class.java); if (!k.isKeyguardLocked) return leave()
        k.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = leave() }) }
    private fun leave() { if (isFinishing) return; finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out) }
    override fun onStop() { super.onStop(); if (!isFinishing) finish() }
    override fun onDestroy() { showing = false; runCatching { unregisterReceiver(battery) }; super.onDestroy() }
    companion object { /** On screen now. */ var showing = false; internal set }
}

/** What the clock on the charging screen says. */
internal data class LockClock(val time: String, val date: String, val alarm: String?) {
    companion object { fun read(c: Context): LockClock { val now = java.util.Date(); val t = android.text.format.DateFormat.getTimeFormat(c)
        // Only one within a day: that is the one you go to sleep with.
        val alarm = runCatching { c.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()?.takeIf { it - now.time in 0..86_400_000L }
        return LockClock(t.format(now), java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEMMMMd"), java.util.Locale.getDefault()).format(now), alarm?.let { t.format(java.util.Date(it)) }) } }
}

/**
 * The charging screen that stays until the charger comes out: the light once, then a quiet glow, with the clock, how full it is and the helper.
 * After a minute it dims to the clock and the battery alone, and nothing moves. They shift a little every minute, so nothing burns in. A tap
 * brightens it again, or puts it away when it is bright; a swipe up unlocks.
 */
@Composable
internal fun ChargeScreen(g: GlowChoice, f: PlugFacts, corner: Dp, look: app.ultimate.orb.BuddyLook, line: String?, quiet: Boolean, onDim: (Boolean) -> Unit = {}, unlock: () -> Unit = {}, first: LockClock? = null, leave: () -> Unit) {
    val c = androidx.compose.ui.platform.LocalContext.current; val motion = motionOn()
    var played by remember { mutableStateOf(quiet) }; var dim by remember { mutableStateOf(false) }; var woke by remember { mutableStateOf(0) }; var minute by remember { mutableStateOf(0) }; var clock by remember { mutableStateOf(first ?: LockClock.read(c)) }
    LaunchedEffect(woke) { dim = false; onDim(false); delay(DIMS); dim = true; onDim(true) }
    if (first == null) LaunchedEffect(Unit) { while (true) { delay(60_050 - System.currentTimeMillis() % 60_000); clock = LockClock.read(c); minute++ } }
    val soft by animateFloatAsState(if (dim) 0.62f else 1f, androidx.compose.animation.core.tween(900), label = "soft")
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { var far = 0f; detectVerticalDragGestures(onDragStart = { far = 0f }, onDragEnd = { if (far < -80.dp.toPx()) unlock() }) { _, dy -> far += dy } }
        .clickable(interactionSource = null, indication = null, onClickLabel = if (dim) "Brighten" else "Put away") { if (dim) woke++ else leave() }) {
        if (!played) GlowScene(g, f, corner, pill = false) { played = true } else if (motion && !dim) GlowPlay(g, f.level, Modifier.fillMaxSize(), corner, calm = true)
        Column(Modifier.align(Alignment.Center).graphicsLayer { alpha = soft; val (x, y) = drift(minute); translationX = x * density; translationY = y * density }.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(clock.time, color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Light, maxLines = 1); Text(clock.date, color = Color.White.copy(alpha = 0.75f), fontSize = 18.sp)
            // His place is kept when he is gone, so nothing jumps.
            if (look != app.ultimate.orb.BuddyLook.Plain) Box(Modifier.padding(top = 26.dp).size(116.dp)) { if (!dim) app.ultimate.orb.BuddyFace(look, if (f.level >= 100) app.ultimate.orb.Mood.Happy else app.ultimate.orb.Mood.Calm, Modifier.fillMaxSize().padding(8.dp), pep = app.ultimate.orb.Pep(f.level, true, g.color.at(f.level))) }
            if (line != null && !played) Text(line, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Bolt, null, Modifier.size(26.dp), tint = g.color.at(f.level).first()); Text(" ${f.level}%", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium); if (f.left != null) Text("   ${f.left}", color = Color.White.copy(alpha = 0.65f), fontSize = 16.sp) }
            clock.alarm?.let { Text("Alarm $it", Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.65f), fontSize = 15.sp) }
        }
        if (!dim && motion && g.style == GlowStyle.Electric) { ZapLayer(g.color.at(f.level), corner, Modifier.fillMaxSize()); ZapSides(); LaunchedEffect(Unit) { Zaps.touched.collect { woke++; GlowShow.tick(c) } } }
        if (!dim) Text("Swipe up to unlock", Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp), color = Color.White.copy(alpha = 0.5f), fontSize = 14.sp)
    }
}
/** How long it is bright after a touch, in ms. */
internal const val DIMS = 60_000L
/** Where everything is in minute [n], in dp from the middle: round a small circle in half an hour. */
internal fun drift(n: Int): Pair<Float, Float> { val a = (n % 30) / 30f * 6.2832f; return 14f * kotlin.math.sin(a) to -22f * (1f - kotlin.math.cos(a)) / 2 }

/** For our own screens: plays there when it can't be shown over everything, and keeps the quiet glow on home while it charges. */
@Composable
fun GlowInside(calm: Boolean) {
    val c = androidx.compose.ui.platform.LocalContext.current
    val n by GlowShow.inside.collectAsStateCompat(); val on by GlowShow.plugged.collectAsStateCompat()
    val first = remember { n }; var playing by remember { mutableStateOf(0L) }
    LaunchedEffect(n) { if (n != first) playing = n }
    val corner = remember { GlowShow.corner(c.getSystemService(WindowManager::class.java), c) }
    val g = remember(n, on) { GlowChoice.load(c) }; val f = remember(n, on) { PlugFacts.read(c) }
    if (playing != 0L) androidx.compose.runtime.key(playing) { GlowScene(g, f, corner, onPill = { playing = 0L; GlowShow.choose(c) }, m = GlowShow.moment) { playing = 0L } }
    else if (calm && on && g.on && g.stay && motionOn()) GlowPlay(g, f.level, Modifier.fillMaxSize(), corner, calm = true)
}
@Composable private fun <T> MutableStateFlow<T>.collectAsStateCompat() = this.collectAsStateWithLifecycle()

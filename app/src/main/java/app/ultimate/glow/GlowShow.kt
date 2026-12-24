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
        } } }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, r, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_USER_PRESENT) }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
        Surroundings(app) { m -> felt.tryEmit(m); if (m is Moment.Link && GlowChoice.load(app).link && !DayReader.busy(app, wide(app))) play(app, GlowChoice.load(app), m) }.start()
    }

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
            dark(c) -> if (m !is Moment.Plug) Unit else if (g.locked && Settings.canDrawOverlays(c)) runCatching { c.startActivity(Intent(c, GlowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }
            Settings.canDrawOverlays(c) -> over(c, g, m)
            else -> inside.value++
        }
    }

    /** Where the animation is chosen. */
    fun choose(c: Context) = runCatching { c.startActivity(Intent(c, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, "glow").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** Over whatever is open. Touches go straight through to the app underneath, except on the pill, which is a small window of its own. */
    private fun over(c: Context, g: GlowChoice, m: Moment) {
        hide(c); val wm = c.getSystemService(WindowManager::class.java); val owner = OverlayOwner().apply { start() }; val f = PlugFacts.read(c)
        fun view(content: @Composable () -> Unit) = ComposeView(c).apply { setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner); setContent(content) }
        val v = view { GlowScene(g, f, corner(wm, c), pill = false, m = m) { main.post { hide(c) } } }
        val tap = if (m is Moment.Plug || m is Moment.Low) view { GlowPill(g, f, m) { hide(c); choose(c) } } else null
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT)
        // Android only lets touches through a window over other apps when it is a little see-through.
        if (Build.VERSION.SDK_INT >= 31) p.alpha = runCatching { c.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch }.getOrDefault(0.8f)
        if (Build.VERSION.SDK_INT >= 30) { p.setFitInsetsTypes(0); p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS } else p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        val small = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT).apply {
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL; y = (48 * c.resources.displayMetrics.density).toInt()
        }
        runCatching { wm.addView(v, p); shown = listOf(v) to owner; if (tap != null) runCatching { wm.addView(tap, small); shown = listOf(v, tap) to owner } }.onFailure { owner.stop(); inside.value++ }
    }

    private fun hide(c: Context) { shown?.let { (all, o) -> shown = null; all.forEach { v -> runCatching { c.getSystemService(WindowManager::class.java).removeViewImmediate(v) } }; o.stop(); GlowBuzz.stop(c) } }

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

/** The same over the lock screen: black, the light, how full it is. Any touch closes it, and nothing private is on it. */
class GlowActivity : ComponentActivity() {
    override fun onCreate(b: android.os.Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        val g = GlowChoice.load(this); val f = PlugFacts.read(this)
        setContent {
            val said = remember { if (app.ultimate.orb.VibeTalk.wanted(this)) app.ultimate.orb.VibeTalk.of(Moment.Plug(), f.level, java.time.LocalTime.now().hour, false) else null }
            LockedGlow(g, f, remember { GlowShow.corner(windowManager, this) }, app.ultimate.orb.Buddy.look(this), said, remember { said?.let { app.ultimate.orb.VibeTalk.line(it, emptyList()) } }) { leave() }
        }
    }
    private fun leave() { finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out) }
    override fun onStop() { super.onStop(); if (!isFinishing) finish() }
}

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

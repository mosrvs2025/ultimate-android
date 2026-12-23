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
    val plugged = MutableStateFlow(false)
    private var started: Context? = null
    private var last = 0L
    private var shown: Pair<View, OverlayOwner>? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(c: Context) {
        val app = c.applicationContext
        if (started === app) return
        started = app
        plugged.value = PlugFacts.read(app).charging
        val r = object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { val on = i.action == Intent.ACTION_POWER_CONNECTED; plugged.value = on; if (on) pluggedIn(app) else hide(app) } }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, r, IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
    }

    private fun pluggedIn(c: Context) {
        val g = GlowChoice.load(c); val now = SystemClock.elapsedRealtime()
        // A loose cable connects many times in a row. Once is enough.
        if (!g.on || now - last < 8_000) return
        last = now
        // The level and the time until full settle a moment after plugging in.
        main.postDelayed({ if (plugged.value) play(c, g) }, 350)
    }

    fun play(c: Context, g: GlowChoice) {
        val dark = !c.getSystemService(PowerManager::class.java).isInteractive || c.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        when {
            dark -> if (g.locked && Settings.canDrawOverlays(c)) runCatching { c.startActivity(Intent(c, GlowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }
            Settings.canDrawOverlays(c) -> over(c, g)
            else -> inside.value++
        }
    }

    /** Over whatever is open. Touches go straight through to the app underneath. */
    private fun over(c: Context, g: GlowChoice) {
        hide(c); val wm = c.getSystemService(WindowManager::class.java); val owner = OverlayOwner().apply { start() }; val f = PlugFacts.read(c)
        val v = ComposeView(c).apply {
            setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
            setContent { GlowScene(g, f, corner(wm, c)) { main.post { hide(c) } } }
        }
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT)
        // Android only lets touches through a window over other apps when it is a little see-through.
        if (Build.VERSION.SDK_INT >= 31) p.alpha = runCatching { c.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch }.getOrDefault(0.8f)
        if (Build.VERSION.SDK_INT >= 30) { p.setFitInsetsTypes(0); p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS } else p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { wm.addView(v, p); shown = v to owner }.onFailure { owner.stop(); inside.value++ }
    }

    private fun hide(c: Context) { shown?.let { (v, o) -> runCatching { c.getSystemService(WindowManager::class.java).removeViewImmediate(v) }; o.stop() }; shown = null }

    /** How round this screen's own corners are, where Android says. */
    internal fun corner(wm: WindowManager, c: Context): Dp {
        val px = if (Build.VERSION.SDK_INT >= 31) runCatching { wm.maximumWindowMetrics.windowInsets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius }.getOrNull() else null
        return if (px != null) (px / c.resources.displayMetrics.density).dp else 32.dp
    }
}

/** The light, and a small pill at the bottom that says how full it is. With animations off, only the pill. */
@Composable
fun GlowScene(g: GlowChoice, f: PlugFacts, corner: Dp, onEnd: () -> Unit) {
    val motion = motionOn(); var pill by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(if (motion) 500 else 0); pill = true; delay(g.seconds * 1000L - 1_300); pill = false; if (!motion) { delay(300); onEnd() } }
    Box(Modifier.fillMaxSize()) {
        if (motion) GlowPlay(g, f.level, Modifier.fillMaxSize(), corner, onEnd = onEnd)
        val t by animateFloatAsState(if (pill) 1f else 0f, spring(0.62f, 260f), label = "pill")
        Pill(f, g.color.at(f.level).first(), Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).graphicsLayer { alpha = t.coerceIn(0f, 1f); translationY = (1 - t) * 60.dp.toPx(); scaleX = 0.8f + 0.2f * t; scaleY = 0.8f + 0.2f * t })
    }
}

@Composable private fun Pill(f: PlugFacts, tint: Color, m: Modifier) = Row(m.clip(RoundedCornerShape(50)).background(Color(0xF0141820)).padding(start = 14.dp, end = 20.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Rounded.Bolt, null, Modifier.size(22.dp), tint = tint)
    Text(" ${f.level}%", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    if (f.left != null) Text("  ${f.left}", color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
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
            Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = null, indication = null) { leave() }) {
                GlowScene(g, f, remember { GlowShow.corner(windowManager, this@GlowActivity) }) { leave() }
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${f.level}%", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Thin); Text(f.left ?: "charging", color = Color.White.copy(alpha = 0.65f), fontSize = 17.sp)
                }
            }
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
    if (playing != 0L) androidx.compose.runtime.key(playing) { GlowScene(g, f, corner) { playing = 0L } }
    else if (calm && on && g.on && g.stay && motionOn()) GlowPlay(g, f.level, Modifier.fillMaxSize(), corner, calm = true)
}
@Composable private fun <T> MutableStateFlow<T>.collectAsStateCompat() = this.collectAsStateWithLifecycle()

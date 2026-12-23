package app.ultimate.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** How big each dock icon is, the way the old Mac dock did it. Everything is in icon places, so it works at any size. Pure. */
object DockLens {
    /** How much bigger the icon under the finger gets. */
    const val LIFT = 0.28f
    /** How small an icon is as it leaves at an end. */
    const val SMALL = 0.5f
    private const val REACH = 1.9f

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    /** 1 under the finger, falling to 0 two places either side. */
    fun bump(places: Float): Float = if (abs(places) >= REACH) 0f else (1f + cos(PI.toFloat() * places / REACH)) / 2f

    /**
     * An icon [fromStart] places in from the row's start edge and [fromEnd] from its end: it shrinks over the last place on a side that has more beyond it
     * ([moreStart], [moreEnd]: 0 at that end of the row, 1 once an icon is hidden there). At rest at an end, its icons are full size.
     */
    fun edge(fromStart: Float, fromEnd: Float, moreStart: Float, moreEnd: Float): Float {
        fun side(d: Float, more: Float) = 1f - (1f - SMALL) * (1f - smooth(d / 1.25f)) * more.coerceIn(0f, 1f)
        return side(fromStart, moreStart) * side(fromEnd, moreEnd)
    }

    /** [held]: how far the finger's magnifier has swelled, 0 to 1. */
    fun scale(edge: Float, places: Float, held: Float): Float = edge * (1f + LIFT * bump(places) * held)
}

/** With the charging glow off, plugging in sends rings of the look's colours up from the charging port. Once, only while home is showing, and never with animations off. */
@Composable
internal fun PlugRipple(modifier: Modifier = Modifier) {
    if (!motionOn()) return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val th = LocalLauncherTheme.current
    var plugged by remember { mutableIntStateOf(0) }
    val t = remember { Animatable(1f) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (!app.ultimate.glow.GlowChoice.load(context).on) plugged++ } }
            runCatching { androidx.core.content.ContextCompat.registerReceiver(context.applicationContext, r, IntentFilter(Intent.ACTION_POWER_CONNECTED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
            try { kotlinx.coroutines.awaitCancellation() } finally { runCatching { context.applicationContext.unregisterReceiver(r) } }
        }
    }
    LaunchedEffect(plugged) { if (plugged > 0) { t.snapTo(0f); t.animateTo(1f, tween(1_700, easing = FastOutSlowInEasing)) } }
    if (t.value < 1f) Canvas(modifier) {
        for (i in 0..2) {
            val p = ((t.value - i * 0.16f) / 0.68f).coerceIn(0f, 1f)
            if (p <= 0f || p >= 1f) continue
            drawCircle(if (i % 2 == 0) th.a else th.b, radius = size.maxDimension * 0.75f * p, center = Offset(size.width / 2, size.height), alpha = (1f - p) * 0.55f, style = Stroke((14f * (1f - p) + 2f).dp.toPx()))
        }
    }
}

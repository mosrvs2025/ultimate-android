package app.ultimate.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ultimate.core.AliveField
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the drifting sky costs on this very phone: the battery's current with the sky still and with it drifting, taken in turns. */
object SkyCost {
    /** Turns of standing still and drifting, how long each is, and how much of its start is left out while the phone settles, in seconds. */
    const val TURNS = 6; const val EACH = 10; const val SETTLE = 4

    /** In words. Both lists are in whatever unit the phone reports, so only their proportion is told. Pure. */
    fun verdict(still: List<Double>, moving: List<Double>): String {
        if (still.size < 5 || moving.size < 5 || still.average() <= 0) return "This phone doesn't say how much it uses, so it can't be measured."
        fun spread(l: List<Double>): Double { val m = l.average(); return sqrt(l.sumOf { (it - m) * (it - m) } / l.size) }
        val a = still.average(); val more = (moving.average() - a) / a; val doubt = 2 * sqrt((spread(still).let { it * it } / still.size) + (spread(moving).let { it * it } / moving.size)) / a
        return if (abs(more) <= doubt || more <= 0.005) "Too little to tell from standing still." + (if (doubt > 0.1) " This phone's numbers jump about, so it's a rough answer." else "")
        else "While you look at home the phone uses about ${(more * 100).roundToInt().coerceAtLeast(1)}% more than with a still sky. Other apps aren't affected."
    }
    fun plugged(c: Context): Boolean = (c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    fun now(c: Context): Double? = runCatching { c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrNull()?.takeIf { it != 0 && it != Int.MIN_VALUE }?.let { abs(it.toDouble()) }
}

/** The sky, full screen, while it is measured. Tap to stop. */
@Composable
internal fun SkyCostScreen(accent: Palette, onDone: (String?) -> Unit) = Dialog({ onDone(null) }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val c = LocalContext.current; val field = remember { AliveField() }; var moves by remember { mutableStateOf(false) }; var part by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val still = mutableListOf<Double>(); val moving = mutableListOf<Double>()
        // The sky wakes when it appears: let that pass first.
        delay(10_000)
        for (t in 0 until SkyCost.TURNS) { moves = t % 2 == 1
            for (s in 0 until SkyCost.EACH) { delay(1_000); part = (t * SkyCost.EACH + s + 1f) / (SkyCost.TURNS * SkyCost.EACH)
                if (SkyCost.plugged(c)) { onDone("Unplug the phone first, and try again."); return@LaunchedEffect }
                if (s >= SkyCost.SETTLE) SkyCost.now(c)?.let { (if (moves) moving else still) += it } } }
        onDone(SkyCost.verdict(still, moving))
    }
    Box(Modifier.fillMaxSize().clickable { onDone(null) }, Alignment.BottomCenter) {
        GalaxyHome(field, accent, null, 0, moves)
        Column(Modifier.padding(32.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { LinearProgressIndicator({ part }); Text("Measuring for about a minute. Leave the phone alone; tap to stop.", color = Color.White, textAlign = TextAlign.Center) }
    }
}

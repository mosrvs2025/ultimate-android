package app.ultimate.edge

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ultimate.battery.BatterySettings
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.openAppSettings
import app.ultimate.core.orSay
import app.ultimate.core.uninstallApp
import app.ultimate.launcher.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What you can do about One Hand Operation +. */
enum class SwapDo { Remove, SwitchOff, ItIsOff, NotYet, Usage, Again }

/** One Hand Operation +, for as long as it is there, and what changed once it isn't. Nothing at all on a phone that never had it. */
@Composable
fun EdgeSwapCard(colour: Color, same: Boolean, onSame: () -> Unit) {
    val c = LocalContext.current.applicationContext; val ctx = LocalContext.current
    var look by remember { mutableIntStateOf(0) }; var v by remember { mutableStateOf<SwapView?>(null) }
    // Back from Android's uninstall question or from its own page: look again.
    LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    LaunchedEffect(look) { v = withContext(Dispatchers.IO) { runCatching { EdgeSwap.view(c) }.getOrNull() } }
    val now = v ?: return
    SwapCard(now, colour, same, onSame) { d ->
        when (d) {
            SwapDo.Remove -> runCatching { uninstallApp(ctx, EdgeBatteryCheck.ONE_HAND) }.orSay(ctx)
            SwapDo.SwitchOff -> { EdgeSwap.asked(c, true)
                runCatching { val i = ctx.packageManager.getLaunchIntentForPackage(EdgeBatteryCheck.ONE_HAND); if (i != null) ctx.startActivity(i) else openAppSettings(ctx, EdgeBatteryCheck.ONE_HAND) }.orSay(ctx); look++ }
            SwapDo.ItIsOff -> { EdgeSwap.off(c); look++ }
            SwapDo.NotYet -> { EdgeSwap.asked(c, false); look++ }
            SwapDo.Usage -> if (BatterySettings.openBatteryUsage(ctx) == null) Toast.makeText(ctx, "Open Settings, then Battery", Toast.LENGTH_SHORT).show()
            SwapDo.Again -> { EdgeSwap.again(c); look++ }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SwapCard(v: SwapView, colour: Color, same: Boolean, onSame: () -> Unit, onDo: (SwapDo) -> Unit) {
    if (v.stage == SwapStage.Never) return
    val moved = v.stage == SwapStage.Off || v.stage == SwapStage.Gone
    val say = if (moved) SwapMath.verdict(v.was ?: Pace(null, null, null, 0f, 0f), v.now ?: Pace(null, null, null, 0f, 0f)) else null
    GlassCard(title = if (moved) "Without One Hand Operation +" else "Take over from One Hand Operation +", accent = if (say?.verdict == SwapMath.Verdict.Better) Liquid.green else colour) {
        if (say == null) {
            Body("It wants the same edges as Edge gestures, and running both costs more battery. Copy its swipes, then let it go.")
            if (!same) Chip("Use its swipes on the right edge", true, colour, onSame) else Body("✓ Your right edge has its swipes.", Liquid.green)
            if (v.stage == SwapStage.Asked) {
                Body("Did you switch it off?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Yes, it's off", true, colour) { onDo(SwapDo.ItIsOff) }; Chip("Not yet", false, colour) { onDo(SwapDo.NotYet) }; Chip("Uninstall it", false, colour) { onDo(SwapDo.Remove) } }
            } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Chip("Uninstall it", same, colour) { onDo(SwapDo.Remove) }; Chip("Just switch it off", false, colour) { onDo(SwapDo.SwitchOff) } }
            v.was?.let { w -> PaceRows(w, null, colour) }
            Body(if (v.was?.let { it.on != null && it.onH >= SwapMath.ON_H || it.all != null && it.hours >= SwapMath.ALL_H } == true) "That's your phone now. It's kept as the before, and this card shows what changes." else "There isn't much of a before yet. Leave it a day and the comparison gets better.", Liquid.dim)
            Text("See what it used itself, by Samsung's count", color = colour, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onDo(SwapDo.Usage) }.padding(vertical = 8.dp))
        } else {
            Text(say.title, color = if (say.verdict == SwapMath.Verdict.Better) Liquid.green else Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp)
            Body(say.more)
            val was = v.was; if (was != null) PaceRows(was, v.now, colour)
            Body((if (v.stage == SwapStage.Gone) "Uninstalled" else "Switched off") + " ${ago(System.currentTimeMillis() - v.sinceMs)}. This is the whole phone, so a busy day counts too: Android tells no app what another one uses.", Liquid.dim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { if (v.stage == SwapStage.Off) { Chip("Uninstall it", false, colour) { onDo(SwapDo.Remove) }; Chip("It's on again", false, colour) { onDo(SwapDo.Again) } } }
        }
    }
}

private fun ago(ms: Long): String { val h = ms / 3_600_000; return when { h < 1 -> "just now"; h < 24 -> "$h h ago"; h < 48 -> "yesterday"; else -> "${h / 24} days ago" } }

@Composable private fun Body(t: String, c: Color = Color.White.copy(alpha = 0.85f)) = Text(t, color = c, fontSize = 13.sp, lineHeight = 18.sp)

/** Percent an hour as bars on one scale, before above since. Only what was really measured is drawn. */
@Composable
private fun PaceRows(was: Pace, now: Pace?, colour: Color) {
    val rows = if (was.on != null || now?.on != null) listOf(Triple("Screen on", was.on, now?.on), Triple("Screen off", was.off, now?.off)) else listOf(Triple("All day", was.all, now?.all))
    val top = maxOf(0.1f, rows.maxOf { maxOf(it.second ?: 0f, it.third ?: 0f) })
    for ((name, a, b) in rows) {
        if (a == null && b == null) continue
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$name, percent an hour", color = Liquid.dim, fontSize = 12.sp)
            if (a != null) Bar(if (now == null) "Now" else "Before", a, a / top, if (now == null) colour else Color(0xFF8A93A3))
            if (b != null) Bar("Since", b, b / top, colour)
        }
    }
}

@Composable
private fun Bar(name: String, v: Float, part: Float, c: Color) {
    val w by animateFloatAsState(part.coerceIn(0.02f, 1f), tween(700), label = "pace")
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$name ${SwapMath.short(v)} percent an hour" }, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(0.22f), maxLines = 1)
        Box(Modifier.weight(0.6f)) { Box(Modifier.fillMaxWidth(w).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c)) }
        Text(SwapMath.short(v) + "%", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(0.18f), maxLines = 1)
    }
}

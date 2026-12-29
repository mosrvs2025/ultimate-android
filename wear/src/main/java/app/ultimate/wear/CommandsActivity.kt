package app.ultimate.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Text
import app.ultimate.air.CommandWire
import app.ultimate.air.WristCommand
import app.ultimate.air.WristCommands
import app.ultimate.air.WristRan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the phone last said about your commands. [lost]: a command was asked for and nothing came back. */
internal object Commands {
    val all = MutableStateFlow<WristCommands?>(null); val busy = MutableStateFlow<String?>(null); val ran = MutableStateFlow<WristRan?>(null); val lost = MutableStateFlow(false)
    fun fromPhone(t: String): Boolean {
        CommandWire.read(t)?.let { all.value = it; if (busy.value != null && it.all.none { c -> c.id == busy.value }) busy.value = null; return true }
        CommandWire.readBusy(t)?.let { busy.value = it; ran.value = null; lost.value = false; return true }
        CommandWire.readRan(t)?.let { ran.value = it; busy.value = null; lost.value = false; return true }
        return false
    }
    fun fresh() { all.value = null; busy.value = null; ran.value = null; lost.value = false }
}

/** Your saved commands: tap one, your phone or your computer runs it, and what it said comes to your wrist. */
class CommandsActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent {
        val all by Commands.all.collectAsState(); val busy by Commands.busy.collectAsState(); val ran by Commands.ran.collectAsState(); val lost by Commands.lost.collectAsState(); val buzz = remember { getSystemService(android.os.Vibrator::class.java) }
        LaunchedEffect(busy) { if (busy != null) { delay(75_000); Commands.busy.value = null; Commands.lost.value = true } }
        LaunchedEffect(ran) { ran?.let { buzz?.vibrate(if (it.code == 0) android.os.VibrationEffect.createOneShot(40, 180) else android.os.VibrationEffect.createWaveform(longArrayOf(0, 60, 90, 60), -1)) } }
        BackHandler(busy != null || ran != null || lost) { Commands.busy.value = null; Commands.ran.value = null; Commands.lost.value = false }
        WatchPage(0.75f) { CommandsFace(all, busy, ran, lost, { Commands.ran.value = null; Commands.lost.value = false }) { Commands.busy.value = it; Commands.ran.value = null; Commands.lost.value = false; link.send(CommandWire.run(it)) } }
    } }
    override fun onStart() { super.onStart(); if (Commands.ran.value == null) { Commands.fresh(); link.send(CommandWire.ASK) } }
}

private val Good = Color(0xFF6FE3A1); private val Bad = Color(0xFFFF8A80); private val Quiet = Color(0xFFB8C4E0)

@Composable
internal fun CommandsFace(all: WristCommands?, busy: String?, ran: WristRan?, lost: Boolean, onBack: () -> Unit, onRun: (String) -> Unit) {
    val list = all?.all.orEmpty(); val name = { id: String -> list.firstOrNull { it.id == id }?.name ?: "Your command" }
    when {
        busy != null -> Working(name(busy))
        ran != null -> Said(name(ran.id), ran, onBack) { onRun(ran.id) }
        lost -> Middle("Nothing came back.\nIs your phone near?", onBack)
        all == null -> Middle("Asking your phone…", null)
        !all.may -> Middle("On your phone, turn on Watch controls the phone.", null)
        list.isEmpty() -> Middle("On your phone, open Terminal, hold one of your commands and turn on Also from my watch.", null)
        else -> Pick(list, onRun)
    }
}

@Composable
private fun Middle(words: String, onTap: (() -> Unit)?) = Box(Modifier.fillMaxSize().then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier), Alignment.Center) { Text(words, Modifier.padding(30.dp), fontSize = 15.sp, textAlign = TextAlign.Center, color = Color.White) }

@Composable
private fun Pick(list: List<WristCommand>, onRun: (String) -> Unit) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0); val crown = remember { FocusRequester() }; val scope = rememberCoroutineScope(); LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    ScalingLazyColumn(Modifier.fillMaxSize().onRotaryScrollEvent { e -> scope.launch { state.scrollBy(e.verticalScrollPixels) }; true }.focusRequester(crown).focusable(), state, contentPadding = PaddingValues(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        items(list, key = { it.id }) { c -> val shape = RoundedCornerShape(26.dp)
            Column(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(shape).background(Good.copy(alpha = 0.13f)).border(1.dp, Good.copy(alpha = 0.35f), shape).clickable(role = Role.Button) { onRun(c.id) }.padding(horizontal = 20.dp, vertical = 9.dp), Arrangement.Center) {
                Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1); if (c.where.isNotEmpty()) Text(c.where, fontSize = 12.sp, color = Quiet, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Working(name: String) { val turn by rememberInfiniteTransition(label = "work").animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(7.dp)) { drawArc(Good.copy(alpha = 0.18f), 0f, 360f, false, style = Stroke(5.dp.toPx())); drawArc(Good, turn, 70f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)) }
        Column(Modifier.padding(30.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Text(name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center); Text("Running…", fontSize = 13.sp, color = Quiet) }
    } }

@Composable
private fun Said(name: String, r: WristRan, onBack: () -> Unit, onAgain: () -> Unit) {
    val scroll = rememberScrollState(); val crown = remember { FocusRequester() }; val scope = rememberCoroutineScope(); LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }; val hue = if (r.code == 0) Good else Bad
    Column(Modifier.fillMaxSize().onRotaryScrollEvent { e -> scope.launch { scroll.scrollBy(e.verticalScrollPixels) }; true }.focusRequester(crown).focusable().verticalScroll(scroll).padding(start = 26.dp, end = 26.dp, top = 26.dp, bottom = 40.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.size(22.dp)) { val w = size.width; val s = 3.dp.toPx(); if (r.code == 0) { drawLine(hue, Offset(w * 0.1f, w * 0.55f), Offset(w * 0.4f, w * 0.85f), s, StrokeCap.Round); drawLine(hue, Offset(w * 0.4f, w * 0.85f), Offset(w * 0.92f, w * 0.2f), s, StrokeCap.Round) } else { drawLine(hue, Offset(w * 0.2f, w * 0.2f), Offset(w * 0.8f, w * 0.8f), s, StrokeCap.Round); drawLine(hue, Offset(w * 0.8f, w * 0.2f), Offset(w * 0.2f, w * 0.8f), s, StrokeCap.Round) } }
        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center)
        Text(when (r.code) { null -> "Stopped after ${r.seconds} s"; 0 -> "Done in ${r.seconds} s"; else -> "Ended with ${r.code}" }, fontSize = 12.sp, color = hue)
        Text(r.text.ifBlank { "It printed nothing." }, Modifier.fillMaxWidth(), fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFD5DEEC), fontFamily = FontFamily.Monospace)
        Text("Run it again", fontSize = 15.sp, color = Color(0xFF06140D), fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(Good).clickable(onClick = onAgain).padding(horizontal = 20.dp, vertical = 12.dp))
        Text("All commands", fontSize = 14.sp, color = Quiet, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onBack).padding(horizontal = 18.dp, vertical = 12.dp))
    }
}

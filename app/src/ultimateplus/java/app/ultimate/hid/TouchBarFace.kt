package app.ultimate.hid

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.Liquid
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.TextButton
import app.ultimate.orb.Fresh

private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

/** The whole screen as a Touch Bar: sideways, stays on, and remembers your layout and your own buttons. */
@Composable
internal fun TouchBarScreen(link: HidLink, onClose: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; val s by link.state.collectAsState()
    val kept = remember { c.getSharedPreferences("touchbar", Context.MODE_PRIVATE) }
    var own by remember { mutableStateOf(TouchBar.read(kept.getString("own", null))) }; var at by remember { mutableIntStateOf(kept.getInt("at", 0)) }
    DisposableEffect(Unit) { val a = c.activity(); val was = a?.requestedOrientation; a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; view.keepScreenOn = true
        onDispose { a?.requestedOrientation = was ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; view.keepScreenOn = false } }
    BackHandler(onBack = onClose)
    TouchBarFace(s.connected?.name, at, { at = it; kept.edit().putInt("at", it).apply() }, own, { own = it; kept.edit().putString("own", TouchBar.save(it)).apply() },
        { link.press(it); Fresh.did(c, "touchbar") }, { link.scroll(it) }, onClose)
}

/** [host] is the computer's name, or null when none is connected. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TouchBarFace(host: String?, at: Int, onAt: (Int) -> Unit, own: List<TouchBar.Press>, onOwn: (List<TouchBar.Press>) -> Unit, send: (TouchBar.Press) -> Unit, scroll: (Int) -> Unit, onClose: () -> Unit) {
    val haptic = LocalHapticFeedback.current; var adding by remember { mutableStateOf(false) }
    val names = TouchBar.layouts.map { it.name } + "Mine"; val i = at.coerceIn(0, names.lastIndex)
    val press: (TouchBar.Press) -> Unit = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); send(it) }
    Column(Modifier.fillMaxSize().background(Color(0xFF07090F)).systemBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Key("Esc", Modifier.width(64.dp).fillMaxHeight()) { press(TouchBar.Press("Esc", code = HidReports.Key.Escape.code)) }
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { names.forEachIndexed { n, t -> FilterChip(n == i, { onAt(n) }, { Text(t) }) } }
            Text(host ?: "Not connected", color = if (host != null) Liquid.teal else Color(0xFFFFB4A9), fontSize = 12.sp, maxLines = 1)
            Key("\u2715", Modifier.width(48.dp).fillMaxHeight(), "Close the Touch Bar", onClick = onClose)
        }
        if (adding) { Adding({ adding = false }) { onOwn(own + it); adding = false }; return@Column }
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(8.dp)) {
            val mine = i == names.lastIndex
            val keys: List<TouchBar.Press?> = if (mine) own + null else TouchBar.layouts[i].keys
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val across = if (keys.size <= 6) 3 else 4
                keys.chunked(across).forEach { row -> Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(8.dp)) {
                    row.forEach { k -> if (k == null) Key("+ Add", Modifier.weight(1f).fillMaxHeight()) { adding = true }
                        else Key(k.label, Modifier.weight(1f).fillMaxHeight(), onHold = if (mine) ({ onOwn(own - k) }) else null) { press(k) } }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f)) } } }
                if (mine && own.isNotEmpty()) Text("Hold one of yours to remove it", color = Liquid.dim, fontSize = 11.sp)
            }
            Slider("Volume", Liquid.teal, { press(TouchBar.Press("", media = if (it > 0) HidReports.Media.VolumeUp else HidReports.Media.VolumeDown)) })
            Slider("Bright", Color(0xFFFFC978), { press(TouchBar.Press("", media = if (it > 0) HidReports.Media.BrightnessUp else HidReports.Media.BrightnessDown)) })
            Slider("Scroll", Liquid.violet, { scroll(it) })
        }
        Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.spacedBy(8.dp)) { TouchBar.media.forEach { k -> Key(k.label, Modifier.weight(1f).fillMaxHeight(), k.media!!.name) { press(k) } } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Key(label: String, modifier: Modifier, says: String? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF1B2030), Color(0xFF111522)))).border(1.dp, Color(0x22FFFFFF), shape)
        .combinedClickable(onClick = onClick, onLongClick = onHold).then(if (says != null) Modifier.semantics { contentDescription = says } else Modifier), Alignment.Center) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.padding(4.dp))
    }
}

/** Drag up or down: one step for every twentieth of its height. */
@Composable
private fun Slider(name: String, hue: Color, step: (Int) -> Unit) {
    val now by rememberUpdatedState(step)
    Box(Modifier.width(56.dp).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(listOf(hue.copy(alpha = 0.35f), hue.copy(alpha = 0.06f))))
        .pointerInput(Unit) { var from = 0f; var done = 0; var total = 0f
            detectVerticalDragGestures(onDragStart = { total = 0f; done = 0; from = it.y }) { ch, d -> ch.consume(); total -= d / size.height; val n = TouchBar.steps(total); while (done < n) { done++; now(1) }; while (done > n) { done--; now(-1) } } }
        .semantics { contentDescription = "$name: drag up or down" }, Alignment.BottomCenter) {
        Text(name, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(bottom = 10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Adding(onCancel: () -> Unit, onAdd: (TouchBar.Press) -> Unit) {
    var label by remember { mutableStateOf("") }; var key by remember { mutableStateOf("") }
    var ctrl by remember { mutableStateOf(false) }; var shift by remember { mutableStateOf(false) }; var alt by remember { mutableStateOf(false) }; var win by remember { mutableStateOf(false) }
    val made = TouchBar.own(label, ctrl, shift, alt, win, key)
    Column(Modifier.fillMaxSize().imePadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(label, { label = it }, Modifier.weight(1f), singleLine = true, label = { Text("Name") })
            OutlinedTextField(key, { key = it }, Modifier.weight(1f), singleLine = true, label = { Text("Key: a, 5, F4, Enter") })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(ctrl, { ctrl = !ctrl }, { Text("Ctrl") }); FilterChip(shift, { shift = !shift }, { Text("Shift") }); FilterChip(alt, { alt = !alt }, { Text("Alt") }); FilterChip(win, { win = !win }, { Text("Win") })
            TextButton({ made?.let(onAdd) }, enabled = made != null) { Text("Add it") }; TextButton(onCancel) { Text("Cancel") }
        }
    }
}

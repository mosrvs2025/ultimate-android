package app.ultimate.orb

import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.TextButton
import android.content.SharedPreferences
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import kotlin.math.*

/** Each event lights once. Uses existing on-device discovery flags, never sensor content. */
@Composable
internal fun LivingSky(app: UltimateApp) {
    val prefs = remember { app.getSharedPreferences("fresh", 0) }
    var done by remember { mutableStateOf(Fresh.memory(app).done) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "done") done = Fresh.memory(app).done
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val tools = remember { app.tools.associateBy { it.id } }
    val stars = remember { Fresh.all.filter { it.tool in tools } }
    if (stars.isEmpty()) return
    val count = stars.count { it.id in done }
    var expanded by remember { mutableStateOf(false) }
    var cursor by remember(done) { mutableIntStateOf(0) }
    val next = stars.filter { it.id !in done && (it.after == null || it.after in done) }
    val reveal by animateFloatAsState(if (expanded) 1f else 0f, tween(380), label = "Sky")
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF101934), Color(0xFF281947))),
        RoundedCornerShape(22.dp)).animateContentSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${Called.now}’s sky", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("$count / ${stars.size} discoveries", color = Color(0xFF9CF5EE), style = MaterialTheme.typography.labelMedium)
            }
            Canvas(Modifier.size(96.dp, 46.dp)) {
                var last: Offset? = null
                stars.forEachIndexed { i, star ->
                    val angle = i * 2.4f + reveal * .7f
                    val radius = sqrt((i + 1f) / stars.size)
                    val p = center + Offset(cos(angle) * size.width, sin(angle) * size.height) * (.44f * radius)
                    if (star.id in done) {
                        last?.let { drawLine(Color(0x6676D7FF), it, p, 1.dp.toPx()) }
                        drawCircle(Color(0x446AFEFF), 5.dp.toPx(), p)
                        drawCircle(Color.White, 2.dp.toPx(), p)
                        last = p
                    } else drawCircle(Color(0x809FADDD), 1.3.dp.toPx(), p)
                }
            }
            Text(if (expanded) "Close" else "Explore", color = Color.White)
        }
        if (expanded) {
            val t = next.getOrNull(cursor)
            if (t == null) Text("Every available path explored.", Modifier.padding(bottom = 16.dp), color = Color.White)
            else {
                Text(t.say, color = Color.White)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton({ tools[t.tool]?.let { app.shell.open(it) } }, Modifier.weight(1f)) {
                        Text("Open " + tools.getValue(t.tool).title)
                    }
                    if (next.size > 1) TextButton({ cursor = (cursor + 1) % next.size }) { Text("Another", color = Color.White) }
                }
            }
            if ("health" in tools) TextButton({ app.shell.open(tools.getValue("health")) }) { Text("My workout goals →", color = Color(0xFF9CF5EE)) }
        }
    }
}

package app.ultimate.alfie

import app.ultimate.core.alive.Button
import app.ultimate.core.alive.Card
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.FilterChip
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.orb.*
import kotlin.math.*

@Composable
private fun Sky(page: String) {
    val phase = remember { Animatable(0f) }
    val c = LocalContext.current
    val power = c.getSystemService(android.os.PowerManager::class.java)
    LaunchedEffect(page) {
        if (power?.isPowerSaveMode != true && android.animation.ValueAnimator.areAnimatorsEnabled())
            phase.animateTo(phase.value + 1f, tween(860, easing = FastOutSlowInEasing))
    }
    Box(Modifier.fillMaxWidth().height(122.dp).background(Color(0xFF090F23), RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val a = phase.value
            val r = size.minDimension
            drawCircle(Brush.radialGradient(listOf(Color(0x994668CC), Color.Transparent), center, r * .49f), r * .49f)
            repeat(47) { i ->
                drawCircle(Color.White.copy(alpha = .16f + (i % 5) * .1f), (.5f + i % 2).dp.toPx(),
                    Offset(size.width * (.08f + .84f * (i * 37 % 47) / 47f), size.height * (.1f + .8f * (i * 19 % 47) / 47f)))
            }
            repeat(3) { i ->
                val rx = size.width * (.23f + .065f * i)
                val ry = r * (.25f + .09f * i)
                drawOval(Color(0x445EDAF4), center - Offset(rx, ry), androidx.compose.ui.geometry.Size(rx * 2, ry * 2), style = Stroke(1.dp.toPx()))
                val angle = i * 2.1f + a * (1.4f + i)
                val pos = center + Offset(rx * cos(angle), ry * sin(angle))
                val tint = listOf(Color(0xFF67FFE1), Color(0xFFFFBA82), Color(0xFFBDACFF))[i]
                drawCircle(tint.copy(alpha = .2f), 10.dp.toPx(), pos)
                drawCircle(tint, 4.dp.toPx(), pos)
            }
        }
        BuddyFace(Buddy.look(c).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it }, Mood.Curious, Modifier.size(66.dp))
    }
}

@Composable
internal fun OrbitLab(initial: String, send: (String) -> Unit, exit: () -> Unit) {
    BackHandler { exit() }
    val c = LocalContext.current
    val name by Called.flow.collectAsState()
    val tools = remember { (c.applicationContext as UltimateApp).tools }
    val tabs = listOf("Tools", "Routines", "Voice") + if (BuildConfig.HAS_NETWORK) listOf("PC") else emptyList()
    var page by remember { mutableStateOf(initial.takeIf { it in tabs } ?: "Tools") }
    var search by remember { mutableStateOf("") }
    val prefs = remember { c.getSharedPreferences("alfieOrbit", 0) }
    var queue by remember { mutableStateOf(prefs.getString("steps", "").orEmpty().split(",").filter { id -> tools.any { it.id == id } }) }
    fun save(ids: List<String>) {
        queue = ids.distinct().take(8)
        prefs.edit().putString("steps", queue.joinToString(",")).apply()
    }
    fun open(id: String) {
        if (tools.any { it.id == id }) c.startActivity(Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, id))
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = exit) { Text("‹ Chat") }
            Text("$name’s Lab", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEach { tab -> FilterChip(selected = tab == page, onClick = { page = tab }, label = { Text(tab) }) }
        }
        val scroll = rememberLazyListState()
        LaunchedEffect(page) { scroll.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f), state = scroll, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Sky(page) }
            item(key = "page-$page") {
                Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (page) {
                        "Tools" -> {
                            OutlinedTextField(search, { search = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("Search ${tools.size} tools") })
                        }
                        "Routines" -> {
                            Text("My routine · ${queue.size}/8", style = MaterialTheme.typography.titleLarge)
                            Text("Add steps in Tools. Tap each to open it, then return for the next. Nothing runs in the background.")
                            if (queue.isEmpty()) {
                                Button(onClick = { page = "Tools" }) { Text("Choose tools") }
                                mapOf("Drive home" to listOf("shift","drive"), "Explore" to listOf("echo","spatial","mesh"), "Create" to listOf("recorder","studio","squeeze")).forEach { (name, ids) ->
                                    val available = ids.filter { id -> tools.any { it.id == id } }
                                    if (available.size >= 2) OutlinedButton(onClick = { save(available) }) { Text("Try $name") }
                                }
                            }
                            queue.forEachIndexed { index, id ->
                                val t = tools.first { it.id == id }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Button(onClick = { open(id) }, modifier = Modifier.weight(1f)) { Text("${index+1}   ${t.title}") }
                                    TextButton(onClick = { save(queue - id) }) { Text("Remove") }
                                }
                            }
                        }
                        "PC" -> if (BuildConfig.HAS_NETWORK) DesktopQuestions()
                        "Voice" -> LocalVoicePad(send)
                    }
                }
            }
            if (page == "Tools") {
                val found = tools.filter { t -> OrbitRules.matches(search, "${t.title} ${t.tagline} ${t.id}") }
                if (found.isEmpty()) item { Text("Try a shorter name, like Drive.") }
                items(found, key = { "tool-" + it.id }) { t ->
                Card(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable { open(t.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(t.title, fontWeight = FontWeight.Bold)
                                Text(t.tagline, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        val added = t.id in queue
                        TextButton(onClick = { save(if (added) queue - t.id else queue + t.id) }, enabled = added || queue.size < 8) { Text(if (added) "Remove" else "+ Step") }
                    }
                }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

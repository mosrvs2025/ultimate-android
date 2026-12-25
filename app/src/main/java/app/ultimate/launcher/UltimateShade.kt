package app.ultimate.launcher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.text.format.DateFormat
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.ultimate.UltimateApp
import app.ultimate.inbox.*
import kotlinx.coroutines.delay
import java.util.Date

private val mint = Color(0xFF8DF0D1)
private val glass = Color(0x18FFFFFF)

@Composable
internal fun UltimateShade(repo: LauncherRepo, tool: (String, String?) -> Unit, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        val context = LocalContext.current
        val app = context.applicationContext as UltimateApp
        val log = app.notificationLog
        val live by LiveNotifications.waiting.collectAsState()
        val prefs = remember { context.getSharedPreferences("ultimate_shade", Context.MODE_PRIVATE) }
        var pins by remember { mutableStateOf(prefs.getStringSet("pins", emptySet()).orEmpty().toSet()) }
        var privateMode by remember { mutableStateOf(prefs.getBoolean("private", false)) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val entrance = remember { Animatable(0f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f, spring(dampingRatio = 1f, stiffness = 320f)) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(15000)
                now = System.currentTimeMillis()
            }
        }
        val status = when {
            log.paused -> "Notification history paused"
            !log.isConnected -> "Connect notification access in History"
            else -> null
        }
        val groups = if (status != null) emptyList() else News.groups(
            live.values.filterNot { it.pkg in log.excluded }, 0L
        ).sortedByDescending { it.pkg in pins }
        fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        fun open(id: String) { close(); tool(id, null) }
        fun settings(action: String) {
            runCatching { context.startActivity(Intent(action)); close() }
                .onFailure { message("Use phone settings for this control") }
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
                translationY = (entrance.value - 1f) * size.height
            }.background(Brush.linearGradient(listOf(Color(0xFA173B42), Color(0xFC101828), Color(0xFC211B38))))
                .safeDrawingPadding().padding(horizontal = 14.dp)) {
                val wide = maxWidth >= 640.dp && maxHeight >= 440.dp
                val controls: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(DateFormat.getTimeFormat(context).format(Date(now)), fontSize = 34.sp, fontWeight = FontWeight.Light)
                                Text(DateFormat.format("EEE, MMM d", now).toString(), color = mint)
                            }
                            IconButton(onClick = {
                                privateMode = !privateMode
                                prefs.edit().putBoolean("private", privateMode).apply()
                            }) { Icon(if (privateMode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                if (privateMode) "Show previews" else "Hide previews") }
                            IconButton(onClick = close) { Icon(Icons.Rounded.Close, "Close shade") }
                        }
                        Surface(shape = RoundedCornerShape(24.dp), color = mint, contentColor = Color(0xFF092E30)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                Text("ALFIE   /   NOW", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(status ?: if (groups.isEmpty()) "No priority alerts" else if (privateMode)
                                    "${groups.sumOf { it.items.size }} alerts" else
                                    groups.take(3).joinToString("   ·   ") { "${it.app}  ${it.items.size}" } +
                                        if (groups.size > 3) "   +${groups.size - 3}" else "",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        val actions = buildList<Pair<String, () -> Unit>> {
                            add("Internet" to { settings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) })
                            add("Bluetooth" to { settings(Settings.ACTION_BLUETOOTH_SETTINGS) })
                            add("Volume" to { settings(Settings.Panel.ACTION_VOLUME) })
                            add("History" to { open("inbox") })
                            if (app.tools.any { it.id == "orb" }) add("Alfie" to { open("orb") })
                            if (app.tools.any { it.id == "mesh" }) add("Mesh" to { open("mesh") })
                        }
                        actions.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { (label, action) ->
                                    Surface(onClick = action, modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
                                        color = glass, contentColor = Color.White) {
                                        Box(Modifier.heightIn(min = 52.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                                            Text(label, fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                        val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
                        fun media(code: Int) {
                            runCatching {
                                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                            }.onFailure { message("No player available") }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ media(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }) { Icon(Icons.Rounded.SkipPrevious, "Previous") }
                            IconButton({ media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }) { Icon(Icons.Rounded.PlayArrow, "Play or pause", tint = mint) }
                            IconButton({ media(KeyEvent.KEYCODE_MEDIA_NEXT) }) { Icon(Icons.Rounded.SkipNext, "Next") }
                            TextButton({ close(); if (!repo.pullShade(false)) message("Swipe from the top edge") }) {
                                Text("All alerts", color = mint)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (wide) LazyColumn(Modifier.weight(1f)) { item { controls() } }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 28.dp)) {
                        if (!wide) item { controls() }
                        item {
                            Text("Priority alerts", color = mint, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                                    var drag = 0f
                                    detectVerticalDragGestures(onDragStart = { drag = 0f },
                                        onDragEnd = { if (drag < -36.dp.toPx()) close() }) { _, delta -> drag += delta }
                                }.padding(vertical = 12.dp))
                        }
                        if (groups.isEmpty()) item {
                            Text(status ?: "Quiet for now. Silent and ongoing notifications stay in All alerts.",
                                color = Color.White.copy(alpha = .72f))
                        }
                        groups.forEach { group ->
                            item(key = "app:" + group.pkg) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text((if (privateMode) "Hidden" else group.app) + "  ·  " + group.items.size,
                                        Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                    if (!privateMode) TextButton({
                                        pins = if (group.pkg in pins) pins - group.pkg else pins + group.pkg
                                        prefs.edit().putStringSet("pins", pins).apply()
                                    }) { Text(if (group.pkg in pins) "Unpin" else "Pin", color = mint) }
                                }
                            }
                            if (!privateMode) items(group.items, key = { "alert:" + it.key }) { alert ->
                                Surface(shape = RoundedCornerShape(22.dp), color = glass, contentColor = Color.White) {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                        val intent = LiveNotifications.intent(alert.key)
                                        Column(Modifier.fillMaxWidth().clickable(enabled = intent != null) {
                                            runCatching {
                                                check(LiveNotifications.waiting.value[alert.key] == alert)
                                                checkNotNull(intent).send()
                                                close()
                                            }.onFailure { message("Alert no longer available") }
                                        }.padding(vertical = 10.dp)) {
                                            Text(alert.title.ifBlank { alert.app }, fontWeight = FontWeight.SemiBold,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            if (alert.text.isNotBlank()) Text(alert.text, maxLines = 3,
                                                overflow = TextOverflow.Ellipsis, color = Color.White.copy(alpha = .78f))
                                        }
                                        fun act(snooze: Boolean) {
                                            if (!NotificationCatcher.actOnAlert(alert, snooze)) message("Can't change this alert")
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(News.ago(alert.at, now), Modifier.weight(1f), fontSize = 12.sp)
                                            TextButton({ act(true) }) { Text("Snooze 15m", color = mint) }
                                            TextButton({ act(false) }) { Text("Dismiss", color = mint) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

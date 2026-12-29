package app.ultimate.launcher

import app.ultimate.orb.Called
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import app.ultimate.capture.CaptureMath
import app.ultimate.capture.RecordingLine
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.capture.Capture
import app.ultimate.capture.Record
import app.ultimate.core.motionOn
import app.ultimate.edge.EdgeControls
import app.ultimate.edge.GooSlider
import app.ultimate.edge.Torch
import app.ultimate.inbox.LiveNotifications
import app.ultimate.inbox.News
import app.ultimate.inbox.NotificationCatcher
import app.ultimate.inbox.Waiting
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Mood
import app.ultimate.orb.OrbService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.abs

/** What the shade asks of whoever shows it: home, or Edge gestures over any app. The nulls are things home can't do. */
internal class ShadeHost(
    val tool: (String) -> Unit,
    /** Android's own quick settings. */
    val android: () -> Unit,
    val record: () -> Unit,
    val screenshot: (() -> Unit)? = null,
    val lock: (() -> Unit)? = null,
    /** The window can blur what is behind it, so the shade can be more see-through. */
    val blurred: Boolean = false,
)

/** One button. [on] is null when there is nothing honest to show: Android doesn't tell an app, or only opens its own page. */
private class ShadeTile(val label: String, val icon: ImageVector, val on: Boolean? = null, val says: String = "", val act: () -> Unit)

/**
 * Ultimate's own pull-down: the controls, what is playing and what is waiting, in home's colours. It follows the finger both ways ([pull]). Nothing
 * here is made up: a control Android keeps to itself opens Android's page for it, and says so.
 */
@Composable
internal fun UltimateShade(repo: LauncherRepo, pull: ShadePull, host: ShadeHost) {
    val context = LocalContext.current
    val app = context.applicationContext as UltimateApp
    val log = app.notificationLog
    val live by LiveNotifications.waiting.collectAsState()
    val prefs = remember { context.getSharedPreferences("ultimate_shade", Context.MODE_PRIVATE) }
    var pins by remember { mutableStateOf(prefs.getStringSet("pins", emptySet()).orEmpty().toSet()) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("private", false)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val settings = repo.living.collectAsState().value.settings
    // Paper and other light looks keep their colours here on the dark sheet their search uses.
    val look = settings.tokens().onSheet(); val th: Palette = if (settings.tokens().light) Accent.Amber else settings.accent
    val ink = readableOnDark(th.a)
    val status = when { log.paused -> "Notification history is paused, so I can't show what's waiting."; !log.isConnected -> "Let me see your notifications and they show up here."; else -> null }
    val groups = if (status != null) emptyList() else News.groups(live.values.filterNot { it.pkg in log.excluded }, 0L).sortedByDescending { it.pkg in pins }
    val track = rememberTrack()
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun away(then: () -> Unit) { pull.close(); then() }
    // His face is in here, so the one that floats steps aside until it is up again.
    DisposableEffect(Unit) { Buddy.shade.value = true; onDispose { Buddy.shade.value = false } }

    CompositionLocalProvider(LocalLook provides look, LocalLauncherTheme provides th) {
        BoxWithConstraints(Modifier.fillMaxSize().onSizeChanged { pull.sized(it.height.toFloat()) }
            .graphicsLayer { translationY = (pull.at - 1f) * size.height }
            .drawBehind {
                val deep = look.sheet.copy(alpha = 1f)
                val a = if (host.blurred) 0.74f else 1f
                drawRect(Brush.verticalGradient(listOf(th.b.copy(alpha = 0.16f).compositeOver(deep), deep, th.a.copy(alpha = 0.10f).compositeOver(deep))), alpha = a)
                drawRect(Brush.radialGradient(listOf(th.a.copy(alpha = 0.26f), Color.Transparent), Offset(size.width * 0.12f, 0f), size.maxDimension * 0.5f))
                // The lower edge glows while it is on its way.
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, th.a.copy(alpha = 0.55f * (1f - pull.at))), size.height - 40.dp.toPx(), size.height))
            }
            // Touches between the parts stay here instead of reaching home.
            .pointerInput(Unit) { val v = VelocityTracker()
                detectVerticalDragGestures(onDragStart = { v.resetTracking(); pull.grab(size.height.toFloat()) }, onDragEnd = { pull.release(v.calculateVelocity().y) }, onDragCancel = { pull.release(0f) }) { c, dy -> v.addPosition(c.uptimeMillis, Offset(0f, pull.at * size.height)); pull.by(dy) } }
            .safeDrawingPadding().padding(horizontal = 16.dp)) {
            val wide = maxWidth >= 640.dp && maxHeight >= 440.dp
            val controls: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Part(pull, 0) { Top(now, hidden) { hidden = !hidden; prefs.edit().putBoolean("private", hidden).apply() } }
                    RecordingLine(look.fg, look.face) { pull.close() }
                    Part(pull, 1) { Controls(host, app, ink, ::away) }
                    if (track != null) Part(pull, 2) { Playing(track, ink) { away { openPlayer(context, track, null) } } }
                }
            }
            val alerts: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                item(key = "line") {
                    Part(pull, 3) {
                        val hasBuddy = remember { app.tools.any { it.id == "orb" } }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 2.dp)) {
                            if (hasBuddy) BuddyFace(Buddy.look(context), if (groups.isEmpty()) Mood.Calm else Mood.Curious, Modifier.size(46.dp).clip(CircleShape)
                                .clickable { away { if (!OrbService.recall(context)) host.tool("orb") } }.semantics { contentDescription = "Bring ${Called.now} out" }, pep = Buddy.pep.collectAsState().value)
                            Text(status ?: ShadeMath.line(groups, hidden), color = look.fg, fontFamily = look.face, fontSize = 16.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                            if (groups.isNotEmpty()) Word("Clear", ink) { val left = groups.flatMap { it.items }.count { !NotificationCatcher.actOnAlert(it, false) }; if (left > 0) say("$left wouldn't go") }
                            if (status != null) Word("Open", ink) { away { host.tool("inbox") } }
                        }
                    }
                }
                groups.forEach { g ->
                    if (hidden) item(key = "h:" + g.pkg) { Glass { Text("${g.items.size} hidden", color = look.dim, fontSize = 14.sp, modifier = Modifier.padding(16.dp)) } }
                    else items(g.items, key = { it.key }) { w ->
                        Alert(repo, w, now, g.pkg in pins, ink, Modifier.animateItem(), ::say, onPin = {
                            pins = if (g.pkg in pins) pins - g.pkg else pins + g.pkg; prefs.edit().putStringSet("pins", pins).apply()
                        }, onLeave = { pull.close() })
                    }
                }
                item(key = "end") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 26.dp), horizontalArrangement = Arrangement.Center) {
                        Word("Android's own", look.dim) { away(host.android) }
                        Word("Everything you got", look.dim) { away { host.tool("inbox") } }
                    }
                }
            }
            val gap = Arrangement.spacedBy(10.dp)
            Row(Modifier.fillMaxSize().nestedScroll(pull.scroll), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                if (wide) LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(top = 14.dp, bottom = 26.dp)) { item { controls() } }
                LazyColumn(Modifier.weight(1f).fillMaxHeight().fadeBelow(34.dp), verticalArrangement = gap, contentPadding = PaddingValues(top = 14.dp)) {
                    if (!wide) item(key = "controls") { controls() }
                    alerts()
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(44.dp, 4.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.35f)))
        }
    }
}

/** What scrolls past fades out before it meets the little bar at the bottom. */
private fun Modifier.fadeBelow(h: Dp): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent { drawContent(); drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h.toPx(), size.height - h.toPx() * 0.25f), blendMode = BlendMode.DstIn) }

/** Each part grows into its place a little after the one above it (it never leaves its place, so nothing overlaps), all from how far the finger has pulled. */
@Composable
private fun Part(pull: ShadePull, i: Int, content: @Composable () -> Unit) =
    Box(Modifier.graphicsLayer { val late = ((pull.at - 0.25f - i * 0.07f) / 0.5f).coerceIn(0f, 1f); alpha = late; val s = 0.9f + 0.1f * late; scaleX = s; scaleY = s }) { content() }

@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val look = LocalLook.current
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(look.fg.copy(alpha = 0.085f)).border(1.dp, Brush.verticalGradient(listOf(look.fg.copy(alpha = 0.16f), look.fg.copy(alpha = 0.03f))), RoundedCornerShape(24.dp))) { content() }
}

@Composable
private fun Word(text: String, colour: Color, onClick: () -> Unit) =
    Text(text, color = colour, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = LocalLook.current.face, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp))

@Composable
private fun Top(now: Long, hidden: Boolean, onHide: () -> Unit) {
    val context = LocalContext.current; val look = LocalLook.current
    var battery by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    DisposableEffect(Unit) {
        fun read(i: Intent?) { val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100; if (l >= 0 && s > 0) battery = l * 100 / s to (i!!.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) }
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = read(i) }
        runCatching { read(context.applicationContext.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) }
        onDispose { runCatching { context.applicationContext.unregisterReceiver(r) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(DateFormat.getTimeFormat(context).format(Date(now)), color = look.fg, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Light, fontFamily = look.face)
            Text(DateFormat.format("EEEE, MMMM d", now).toString() + (battery?.let { (l, plugged) -> "  ·  $l%" + if (plugged) " charging" else "" } ?: ""), color = look.dim, fontSize = 14.sp, fontFamily = look.face)
        }
        Icon(if (hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (hidden) "Show what they say" else "Hide what they say", tint = look.fg.copy(alpha = 0.8f),
            modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onHide).padding(12.dp))
    }
}

@Composable
private fun Controls(host: ShadeHost, app: UltimateApp, ink: Color, away: (() -> Unit) -> Unit) {
    val context = LocalContext.current; val look = LocalLook.current
    var tick by remember { mutableIntStateOf(0) }
    val torch = remember { Torch(context) }; var lit by remember { mutableStateOf(torch.on) }
    DisposableEffect(torch) { torch.onChange = { lit = torch.on }; torch.start(); onDispose { torch.onChange = null; torch.stop() } }
    // The volume keys and other apps change these too while it is open.
    LaunchedEffect(Unit) { while (true) { delay(1_000); tick++ } }
    val nm = remember { context.getSystemService(NotificationManager::class.java) }
    val quietOk = remember(tick) { nm.isNotificationPolicyAccessGranted }
    val quiet = remember(tick) { nm.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } }
    val ring = remember(tick) { !EdgeControls.muted(context) }; val turns = remember(tick) { !EdgeControls.rotationLocked(context) }; val mayWrite = remember(tick) { EdgeControls.canWriteSettings(context) }
    val filming by Capture.state.collectAsState(); val recording = filming.busy || remember(tick) { Record.voice(context) }
    fun page(i: Intent) = away { EdgeControls.open(context, i) }
    val big = listOf(
        ShadeTile("Internet", Icons.Rounded.Wifi, says = "Wi-Fi and data") { page(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) },
        ShadeTile("Bluetooth", Icons.Rounded.Bluetooth, says = "Your devices") { away { EdgeControls.bluetooth(context) } },
    )
    val small = buildList {
        if (torch.cameraId != null) add(ShadeTile("Torch", Icons.Rounded.FlashlightOn, lit) { if (!torch.toggle()) Toast.makeText(context, "The camera is using the light", Toast.LENGTH_SHORT).show() })
        add(ShadeTile(if (ring) "Sound" else "Vibrate", if (ring) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Vibration, ring) { EdgeControls.toggleMute(context); tick++ })
        add(ShadeTile("Quiet", Icons.Rounded.DoNotDisturbOn, quiet) {
            if (!quietOk) page(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            else { runCatching { nm.setInterruptionFilter(if (quiet) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY) }; tick++ }
        })
        add(ShadeTile("Rotate", Icons.Rounded.ScreenRotation, turns) { if (mayWrite) { EdgeControls.toggleRotation(context); tick++ } else page(EdgeControls.writeSettingsIntent(context)) })
        host.screenshot?.let { shot -> add(ShadeTile("Picture", Icons.Rounded.Screenshot) { away(shot) }) }
        if (app.tools.any { it.id == "capture" }) add(ShadeTile(if (filming.rewind && filming.busy) "Rewind" else if (filming.busy) CaptureMath.clock(filming.ms) else if (recording) "Recording" else "Record", Icons.Rounded.FiberManualRecord, recording.takeIf { it }) { away(host.record) })
        if (app.tools.any { it.id == "mesh" }) add(ShadeTile("Mesh", Icons.Rounded.Hub) { away { host.tool("mesh") } })
        host.lock?.let { lock -> add(ShadeTile("Lock", Icons.Rounded.Lock) { away(lock) }) }
        add(ShadeTile("Settings", Icons.Rounded.Settings) { page(Intent(Settings.ACTION_SETTINGS)) })
    }.take(8)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            big.forEach { t ->
                Glass(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().clickable(onClick = t.act).padding(horizontal = 14.dp, vertical = 14.dp).semantics(mergeDescendants = true) { contentDescription = "${t.label}, opens Android's page" }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(t.icon, null, tint = ink, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
                        Column { Text(t.label, color = look.fg, fontSize = 15.sp, fontFamily = look.face, maxLines = 1); Text(t.says, color = look.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        small.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { t -> Round(t, ink, Modifier.weight(1f)) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Slide(Icons.Rounded.BrightnessMedium, "Brightness", ink) {
            if (mayWrite) GooSlider(remember { EdgeControls.brightness(context) }, ink, Modifier.fillMaxWidth()) { EdgeControls.setBrightness(context, it) }
            else Text("Let me change the brightness", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(50)).background(ink).clickable { page(EdgeControls.writeSettingsIntent(context)) }.padding(horizontal = 18.dp, vertical = 10.dp))
        }
        Slide(Icons.AutoMirrored.Rounded.VolumeUp, "Volume", ink) { GooSlider(remember(tick) { EdgeControls.volume(context) }, ink, Modifier.fillMaxWidth()) { EdgeControls.setVolume(context, it) } }
    }
}

@Composable
private fun Slide(icon: ImageVector, label: String, ink: Color, content: @Composable () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, label, tint = ink, modifier = Modifier.size(22.dp)); Box(Modifier.weight(1f)) { content() }
    }

@Composable
private fun Round(t: ShadeTile, ink: Color, modifier: Modifier) {
    val look = LocalLook.current
    val fill by animateColorAsState(if (t.on == true) ink else look.fg.copy(alpha = 0.11f), label = "tile")
    val pop = remember { Animatable(1f) }; val scope = rememberCoroutineScope(); val motion = motionOn()
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = t.label + when (t.on) { true -> ", on"; false -> ", off"; null -> "" } }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(58.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(RoundedCornerShape(if (t.on == true) 20.dp else 29.dp)).background(fill)
            .clickable { if (motion) scope.launch { pop.snapTo(0.86f); pop.animateTo(1f, spring(0.4f, 500f)) }; t.act() }, contentAlignment = Alignment.Center) {
            Icon(t.icon, null, tint = if (t.on == true) Color(0xFF0A0E14) else look.fg, modifier = Modifier.size(24.dp))
        }
        Text(t.label, color = look.fg.copy(alpha = 0.8f), fontSize = 12.sp, fontFamily = look.face, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Playing(t: Track, ink: Color, onOpen: () -> Unit) {
    val context = LocalContext.current; val look = LocalLook.current
    Glass {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
                val art = remember(t.art) { t.art?.asImageBitmap() }
                if (art != null) Image(art, null, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                else Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(ink.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, tint = ink) }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Text(t.title, color = look.fg, fontSize = 15.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    t.artist?.takeIf { it.isNotBlank() }?.let { Text(it, color = look.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            listOf(Triple(Transport.Previous, Icons.Rounded.SkipPrevious, "Previous"), Triple(Transport.Toggle, if (t.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (t.playing) "Pause" else "Play"), Triple(Transport.Next, Icons.Rounded.SkipNext, "Next")).forEach { (a, icon, label) ->
                Icon(icon, label, tint = if (a == Transport.Toggle) ink else look.fg, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { sendTransport(context, t, a) }.padding(8.dp))
            }
        }
    }
}

/** One waiting notification. Tap opens it, a push to the side dismisses it, and the dots show what its app offers: reply, mark as read and so on. */
@Composable
private fun Alert(repo: LauncherRepo, w: Waiting, now: Long, pinned: Boolean, ink: Color, modifier: Modifier, say: (String) -> Unit, onPin: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current; val look = LocalLook.current; val scope = rememberCoroutineScope(); val off = remember(w) { Animatable(0f) }
    var icon by remember(w.pkg) { mutableStateOf<ImageBitmap?>(repo.icon(w.pkg)) }
    LaunchedEffect(w.pkg) { if (icon == null) icon = repo.loadIcon(w.pkg) }
    var more by remember(w.key) { mutableStateOf(false) }; var reply by remember(w.key) { mutableStateOf<NotificationCatcher.Offer?>(null) }; var text by remember(w.key) { mutableStateOf("") }
    val offers = remember(w, more) { if (more) NotificationCatcher.offers(w) else emptyList() }
    fun act(snooze: Boolean) { if (!NotificationCatcher.actOnAlert(w, snooze)) { say("Its app keeps this one here"); scope.launch { off.animateTo(0f, spring(0.6f, 400f)) } } }
    fun send() { val r = reply; if (r != null && text.isNotBlank()) { if (r.send(context, text.trim())) { reply = null; text = ""; more = false; say("Sent") } else say("It didn't go. Open the app to answer.") } }
    Glass(modifier.graphicsLayer { translationX = off.value; alpha = 1f - (abs(off.value) / size.width).coerceIn(0f, 0.8f) }.pointerInput(w) {
        detectHorizontalDragGestures(onDragEnd = { scope.launch { if (abs(off.value) > size.width * 0.32f) { off.animateTo(if (off.value > 0) size.width * 1.1f else -size.width * 1.1f, spring(1f, 700f)); act(false) } else off.animateTo(0f, spring(0.6f, 400f)) } },
            onDragCancel = { scope.launch { off.animateTo(0f) } }) { _, dx -> scope.launch { off.snapTo(off.value + dx) } }
    }) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { if (LiveNotifications.waiting.value[w.key] == w && NotificationCatcher.open(context, w)) onLeave() else say("It has already gone") }.padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(icon, 40.dp, look.iconShape, w.app, LocalLauncherTheme.current)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Row { Text(w.app, color = look.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Text("  ·  " + News.ago(w.at, now) + if (pinned) "  ·  pinned" else "", color = look.dim, fontSize = 12.sp, maxLines = 1) }
                    if (w.title.isNotBlank()) Text(w.title, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (w.text.isNotBlank()) Text(w.text, color = look.fg.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 18.sp, maxLines = if (more) 8 else 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (more) Icons.Rounded.ExpandLess else Icons.Rounded.MoreHoriz, if (more) "Less" else "What you can do", tint = look.dim, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { more = !more; reply = null }.padding(12.dp))
            }
            AnimatedVisibility(more) {
                Column(Modifier.padding(start = 6.dp, end = 10.dp, bottom = 8.dp)) {
                    val r = reply
                    if (r != null) Row(Modifier.padding(horizontal = 8.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(look.fg.copy(alpha = 0.1f)), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(text, { text = it }, textStyle = TextStyle(color = look.fg, fontSize = 15.sp), cursorBrush = SolidColor(ink), maxLines = 4, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                            modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp).semantics { contentDescription = "Your reply" }, decorationBox = { inner -> if (text.isEmpty()) Text("Reply to ${w.title.ifBlank { w.app }}", color = look.dim, fontSize = 15.sp, maxLines = 1); inner() })
                        Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = ink, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { send() }.padding(12.dp))
                    }
                    else ShadeWords {
                        offers.forEach { o -> Word(o.title, ink) { if (o.replies) reply = o else if (o.send(context, null)) more = false else say("Open the app for that") } }
                        Word("In 15 minutes", look.fg) { act(true) }
                        Word(if (pinned) "Unpin" else "Pin on top", look.fg, onPin)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShadeWords(content: @Composable () -> Unit) = FlowRow { content() }

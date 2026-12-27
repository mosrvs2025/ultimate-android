package app.ultimate.launcher

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.ask.Around
import app.ultimate.ask.AroundMath
import app.ultimate.ask.AskAnswer
import app.ultimate.ask.AskKind
import app.ultimate.ask.AskMemory
import app.ultimate.ask.AskName
import app.ultimate.ask.AskQuery
import app.ultimate.ask.AskReader
import app.ultimate.ask.AskRow
import app.ultimate.ask.AskThumb
import app.ultimate.ask.Hint
import app.ultimate.ask.PhoneControl
import app.ultimate.ask.Quick
import app.ultimate.ask.QuickAsk
import app.ultimate.battery.BatterySampler
import app.ultimate.core.AppIcon
import app.ultimate.core.copyText
import app.ultimate.drive.RoadStore
import app.ultimate.edge.EdgeControls
import app.ultimate.edge.GooSlider
import app.ultimate.edge.Torch
import app.ultimate.insights.track
import app.ultimate.left.LeftStore
import app.ultimate.room.WhereIs
import app.ultimate.left.LeftThings
import app.ultimate.search.Hit
import app.ultimate.search.Kind
import app.ultimate.search.PaletteMath
import app.ultimate.search.PaletteSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar

/** What search found for the words typed so far, besides apps. Everything comes from this phone. */
internal class AskState(val app: UltimateApp, val hidden: Set<String>) {
    var quick by mutableStateOf<Quick?>(null)
    var query by mutableStateOf<AskQuery?>(null)
    var answer by mutableStateOf<AskAnswer?>(null)
    var hits by mutableStateOf<List<Pair<Kind, List<Hit>>>>(emptyList())
    var hint by mutableStateOf<Hint?>(null)
    var retry by mutableIntStateOf(0)
    /** The kind picked on a "not this?" chip, for the words it was picked for. */
    var meant by mutableStateOf<Pair<String, AskKind>?>(null)
    val reader = AskReader(app, hidden)
    val sources = PaletteSources(app) { id, l ->
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, id).putExtra(MainActivity.EXTRA_QUERY, l.query).putExtra(MainActivity.EXTRA_SOURCE, l.source))
    }
    var people: List<String>? = null

    /** What kind of question [text] is. Typed or spoken, it is read the same way. */
    suspend fun read(text: String, names: List<AskName>): AskQuery = withContext(Dispatchers.Default) {
        val parser = AskMemory.of(app).parser()
        val known = people ?: parser.names(contacts(app)).also { people = it }
        parser.parse(text, names, known, System.currentTimeMillis())
    }.let { r ->
        // Something a room scan may have seen ("where's my backpack"), which reads like a file.
        if (r.kind != AskKind.Things && app.tools.any { it.id == "roomscan" } && WhereIs.asked(app, text).isNotEmpty()) r.copy(kind = AskKind.Things, sure = 1f, next = (listOf(r.kind) + r.next).filter { it != AskKind.Other && it != AskKind.Things }) else r
    }.let { r ->
        // One of your own things by its own name ("where are my Bose"), which the phrases can't know.
        if (r.kind != AskKind.Things && r.kind != AskKind.Drives && LeftStore.here && LeftStore.get(app).let { it.on && LeftThings.asked(text, it.things.value) })
            r.copy(kind = AskKind.Things, sure = 1f, next = (listOf(r.kind) + r.next).filter { it != AskKind.Other && it != AskKind.Things }) else r
    }
}

/** Reads what's typed: simple things at once, questions and the rest of the phone a moment after the typing stops. Null in editions without the launcher's app. */
@Composable
internal fun rememberAsk(q: String, apps: List<HomeApp>, hidden: Set<String>): AskState? {
    val app = LocalContext.current.applicationContext as? UltimateApp ?: return null
    val s = remember(app, hidden) { AskState(app, hidden) }
    val text = q.trim()
    s.quick = remember(text) { QuickAsk.of(text) }
    LaunchedEffect(text, s.retry, s.meant) {
        if (text.length < 2) { s.query = null; s.answer = null; s.hits = emptyList(); return@LaunchedEffect }
        delay(160)
        val names = apps.map { AskName(it.pkg, it.label) }
        val read = s.read(text, names).let { r -> s.meant?.takeIf { it.first == text }?.let { r.copy(kind = it.second, sure = 1f, next = (listOf(r.kind) + r.next).filter { k -> k != it.second && k != AskKind.Other }) } ?: r }
        val ask = s.quick == null && read.answers
        val answer = if (ask) s.reader.answer(read) else null
        s.query = read; s.answer = answer
        if (answer != null && s.retry == 0) app.track("ask_answered")
        s.hits = if (answer != null) emptyList() else PaletteMath.arrange(s.sources.search(text).filter { it.kind != Kind.App && it.iconPackage !in hidden }, 3).let { (top, rest) ->
            // The best hit joins its own kind, first.
            if (top == null) rest else listOf(top.kind to (listOf(top) + rest.firstOrNull { it.first == top.kind }?.second.orEmpty()).take(3)) + rest.filter { it.first != top.kind } }
    }
    // Something may have been allowed in Android's settings since.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (s.answer?.need != null) s.retry++ }
    Around(s)
    return s
}

private fun contacts(c: Context): List<String> {
    if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
    return runCatching { c.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { k -> buildList { while (k.moveToNext() && size < 3_000) k.getString(0)?.let(::add) } } }.getOrNull().orEmpty()
}

/** One look around when search opens: light, battery, headphones. The light sensor is only on until its first reading. */
@Composable
private fun Around(s: AskState) {
    var lux by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = s.app.getSystemService(SensorManager::class.java)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { lux = e.values[0]; sm.unregisterListener(this) }
            override fun onAccuracyChanged(x: Sensor?, a: Int) {}
        }
        sm?.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm?.unregisterListener(l) }
    }
    LaunchedEffect(lux) {
        val b = withContext(Dispatchers.IO) { BatterySampler.read(s.app) }
        val ear = s.app.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.type in EARS }
        s.hint = AroundMath.hint(Around(lux, Calendar.getInstance().get(Calendar.HOUR_OF_DAY), b?.levelPct, b?.charging == true, ear?.let { it.productName?.toString()?.takeIf { n -> n.isNotBlank() && n != android.os.Build.MODEL } ?: "Headphones" }))
    }
}
private val EARS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* TYPE_BLE_HEADSET */)

// ---- the pieces, each one item in the results list

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(24.dp)).background(LocalLook.current.fg.copy(alpha = 0.08f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun T(t: String, size: Int = 16, dim: Boolean = false, bold: Boolean = false, color: Color? = null, lines: Int = 2, modifier: Modifier = Modifier) { val look = LocalLook.current
    Text(t, modifier, color = color ?: if (dim) look.dim else look.fg, fontSize = size.sp, fontWeight = if (bold) FontWeight.Medium else null, fontFamily = look.face, maxLines = lines, overflow = TextOverflow.Ellipsis) }

@Composable
private fun Chip(t: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(LocalLook.current.fg.copy(alpha = 0.10f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { T(t, 14, lines = 1) }

/** Phone controls you can use without leaving the results. */
@Composable
internal fun ControlPanel(list: List<PhoneControl>, why: String? = null, value: Int? = null) = Panel {
    why?.let { T(it, 13, dim = true) }
    list.forEach { ControlRow(it, value.takeIf { _ -> list.first() == it }) }
}

private fun icon(c: PhoneControl): ImageVector = when (c) {
    PhoneControl.Brightness -> Icons.Rounded.BrightnessMedium; PhoneControl.Volume -> Icons.AutoMirrored.Rounded.VolumeUp; PhoneControl.Flashlight -> Icons.Rounded.FlashlightOn; PhoneControl.Wifi -> Icons.Rounded.Wifi
    PhoneControl.Bluetooth -> Icons.Rounded.Bluetooth; PhoneControl.Vibrate -> Icons.Rounded.Vibration; PhoneControl.Dnd -> Icons.Rounded.DoNotDisturbOn; PhoneControl.Rotation -> Icons.Rounded.ScreenRotation; PhoneControl.BatterySaver -> Icons.Rounded.BatterySaver
}

@Composable
private fun ControlRow(c: PhoneControl, value: Int?) {
    val context = LocalContext.current; val th = LocalLauncherTheme.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    @Composable fun row(sub: String, end: @Composable () -> Unit, onClick: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon(c), null, tint = th.a, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { T(c.label, bold = true, lines = 1); if (sub.isNotEmpty()) T(sub, 13, dim = true) }
        end()
    }
    when (c) {
        PhoneControl.Brightness, PhoneControl.Volume -> {
            val bright = c == PhoneControl.Brightness
            val can = remember(tick) { !bright || EdgeControls.canWriteSettings(context) }
            var v by remember(tick) { mutableFloatStateOf(if (bright) EdgeControls.brightness(context) else EdgeControls.volume(context)) }
            fun set(x: Float) { v = x; if (bright) EdgeControls.setBrightness(context, x) else EdgeControls.setVolume(context, x) }
            row(if (can) "" else "Android asks you to allow this once", { if (can) T("${(v * 100).toInt()}%", 16, dim = true) else Chip("Allow") { EdgeControls.open(context, EdgeControls.writeSettingsIntent(context)) } })
            if (can) GooSlider(v, th.a, Modifier.fillMaxWidth().semantics { contentDescription = c.label }) { set(it) }
            if (can && value != null) Chip("Set to $value%") { set(value / 100f) }
        }
        PhoneControl.Flashlight -> {
            var on by remember { mutableStateOf(false) }
            val torch = remember { Torch(context) }
            DisposableEffect(Unit) { torch.onChange = { on = torch.on }; torch.start(); onDispose { torch.stop() } }
            if (torch.cameraId == null) row("This phone has no flash", {})
            else row(if (on) "On" else "Off", { app.ultimate.core.GooeySwitch(on, { torch.toggle() }) }) { torch.toggle() }
        }
        PhoneControl.Wifi -> row((if (remember(tick) { runCatching { context.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled }.getOrDefault(false) }) "On" else "Off") + " · tap to change or pick a network", {}) { EdgeControls.wifiPanel(context) }
        PhoneControl.Bluetooth -> row("Tap to connect something or switch it off", {}) { EdgeControls.bluetooth(context) }
        PhoneControl.Vibrate -> { val on = remember(tick) { EdgeControls.muted(context) }; val go = { EdgeControls.toggleMute(context); tick++; Unit }; row(if (on) "On" else "Off", { app.ultimate.core.GooeySwitch(on, { go() }) }, go) }
        PhoneControl.Rotation -> { val can = remember(tick) { EdgeControls.canWriteSettings(context) }; val on = remember(tick) { !EdgeControls.rotationLocked(context) }; val go = { EdgeControls.toggleRotation(context); tick++; Unit }
            row(if (!can) "Android asks you to allow this once" else if (on) "On" else "Off", { if (can) app.ultimate.core.GooeySwitch(on, { go() }) else Chip("Allow", go) }, go) }
        PhoneControl.Dnd -> {
            val nm = context.getSystemService(NotificationManager::class.java)
            val can = remember(tick) { nm.isNotificationPolicyAccessGranted }; val on = remember(tick) { nm.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } }
            val go = { if (!can) EdgeControls.open(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) else { runCatching { nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY) }; tick++ }; Unit }
            // Android takes a moment to say the new state.
            LaunchedEffect(tick) { if (tick > 0) { delay(300); if (nm.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } != on) tick++ } }
            row(if (!can) "Android asks you to allow this once" else if (on) "On" else "Off", { if (can) app.ultimate.core.GooeySwitch(on, { go() }) else Chip("Allow", go) }, go)
        }
        PhoneControl.BatterySaver -> row((if (remember(tick) { context.getSystemService(PowerManager::class.java).isPowerSaveMode }) "On" else "Off") + " · tap to change", {}) { EdgeControls.open(context, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
    }
}

/** Does what a finished line says when Enter is pressed: "brightness 40", "flashlight", "timer 5 min". False when there's nothing to do. */
internal fun runQuick(context: Context, q: Quick): Boolean = when (q) {
    is Quick.Controls -> when (q.list.first()) {
        PhoneControl.Brightness -> q.value?.let { if (!EdgeControls.setBrightness(context, it / 100f)) EdgeControls.open(context, EdgeControls.writeSettingsIntent(context)); true } ?: q.exact
        PhoneControl.Volume -> q.value?.let { EdgeControls.setVolume(context, it / 100f); true } ?: q.exact
        PhoneControl.Wifi -> q.exact.also { if (it) EdgeControls.wifiPanel(context) }
        PhoneControl.Bluetooth -> q.exact.also { if (it) EdgeControls.bluetooth(context) }
        PhoneControl.Flashlight -> q.on?.let { on -> val t = Torch(context); t.cameraId?.let { id -> runCatching { context.getSystemService(android.hardware.camera2.CameraManager::class.java).setTorchMode(id, on) } }; true } ?: q.exact
        else -> q.exact
    }
    is Quick.Sum -> { copyText(context, "Answer", q.answer.substringBefore(' ')); Toast.makeText(context, "Copied ${q.answer.substringBefore(' ')}", Toast.LENGTH_SHORT).show(); true }
    is Quick.Timer -> clock(context, Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, q.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Timer set")
    is Quick.Alarm -> clock(context, Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, q.hour).putExtra(AlarmClock.EXTRA_MINUTES, q.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Alarm set")
}
private fun clock(c: Context, i: Intent, done: String): Boolean {
    val ok = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    Toast.makeText(c, if (ok) done else "No clock app here can do that", Toast.LENGTH_SHORT).show(); return true
}

@Composable
internal fun QuickPanel(q: Quick) {
    val context = LocalContext.current
    fun span(s: Int) = listOf(s / 3600 to "h", s / 60 % 60 to "min", s % 60 to "s").filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
    when (q) {
        is Quick.Controls -> ControlPanel(q.list, value = q.value)
        is Quick.Sum -> Panel(Modifier.clickable(role = Role.Button, onClickLabel = "Copy") { runQuick(context, q) }) { T(q.answer, 30, bold = true, lines = 1); T("${q.question.trim().trimEnd('=')} · tap to copy", 14, dim = true) }
        is Quick.Timer -> Panel { T("Timer for ${span(q.seconds)}", 20, bold = true); Chip("Start") { runQuick(context, q) } }
        is Quick.Alarm -> Panel { val at = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, q.hour); set(Calendar.MINUTE, q.minute) }.time
            T("Alarm at ${android.text.format.DateFormat.getTimeFormat(context).format(at)}", 20, bold = true); Chip("Set it") { runQuick(context, q) } }
    }
}

/** The answer, what it rests on, and a way to say it meant something else. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnswerPanel(s: AskState, q: AskQuery, a: AskAnswer) {
    val th = LocalLauncherTheme.current; val context = LocalContext.current
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { s.people = null; s.retry++ }
    Panel {
        T(a.title, if (a.title.length > 60) 18 else 24, bold = true, lines = 4, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (a.detail.isNotBlank()) T(a.detail, 14, dim = true, lines = 4)
        a.need?.let { n -> Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(th.a).clickable(role = Role.Button) { if (n.permissions.isNotEmpty()) allow.launch(n.permissions.toTypedArray()) else n.open?.let { EdgeControls.open(context, it) } }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { T(n.label, 15, bold = true, color = Color(0xFF0B0F14), lines = 1) } }
        if (a.thumbs.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(a.thumbs, key = { it.uri }) { Thumb(it) } }
        a.rows.forEach { r -> Line(r) }
        a.more?.let { m -> T(m.title, 15, color = th.a, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = m.run).padding(vertical = 13.dp)) }
        if (q.next.isNotEmpty()) {
            var fix by remember(q.text) { mutableStateOf(false) }
            if (fix) MeantChips(s, q, "Then it's about")
            else T("Not what you meant?", 13, dim = true, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { fix = true }.padding(vertical = 14.dp))
        }
    }
}

/** Tapping one answers that instead, and it remembers how you put it (never the names or topics in it). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeantChips(s: AskState, q: AskQuery, title: String) {
    T(title, 13, dim = true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        q.next.take(3).forEach { k -> Chip(k.label) { s.meant = q.text to k; s.app.track("ask_taught"); Thread { AskMemory.of(s.app).teach(k, q.shape) }.start() } }
    }
}

@Composable
private fun Line(r: AskRow) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = r.run).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    r.pkg?.let { AppIcon(it, size = 30.dp); Box(Modifier.size(12.dp)) }
    Column(Modifier.weight(1f)) { T(r.title, 15, lines = 2); if (r.sub.isNotBlank()) T(r.sub, 13, dim = true) }
}

@Composable
private fun Thumb(t: AskThumb) {
    val context = LocalContext.current
    var b by remember(t.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(t.uri) { b = withContext(Dispatchers.IO) { if (android.os.Build.VERSION.SDK_INT >= 29) runCatching { context.contentResolver.loadThumbnail(t.uri, Size(320, 320), null) }.getOrNull() else null } }
    Box(Modifier.size(104.dp).clip(RoundedCornerShape(16.dp)).background(LocalLook.current.fg.copy(alpha = 0.10f)).clickable(role = Role.Button, onClick = t.run).semantics { contentDescription = t.label }, contentAlignment = Alignment.Center) {
        b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (t.video) Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x88000000)).padding(4.dp))
    }
}

/** Everything else on the phone that matches, under its kind. */
internal fun LazyListScope.phoneHits(s: AskState, onDone: () -> Unit) {
    // The list grows upwards, so a kind's name goes in after its results.
    s.hits.forEach { (kind, hits) ->
        items(hits, key = { "hit:${it.key}" }) { h -> Line(AskRow(h.title, h.subtitle, h.iconPackage) { onDone(); h.run() }) }
        item(key = "kind:$kind") { T(kind.section, 13, color = LocalLauncherTheme.current.a, modifier = Modifier.padding(top = 10.dp)) }
    }
}

internal val AI_APPS = listOf("com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini", "ai.x.grok" to "Grok")

/** A question about the world, not the phone: hands it to an AI app you already have. Nothing is sent until you send it there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AskElsewhere(q: String) {
    val context = LocalContext.current
    fun send(pkg: String) = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, q)
    val have = remember { AI_APPS.filter { (p, _) -> context.packageManager.resolveActivity(send(p), 0) != null } }
    if (have.isEmpty()) return
    Panel {
        T("Not something on this phone. Ask one of your AI apps", 14, dim = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { have.forEach { (p, name) -> Chip(name) { context.track("ask_elsewhere"); EdgeControls.open(context, send(p)) } } }
    }
}

/** Before anything is typed: what fits this moment, and a few things you can ask. */
@Composable
internal fun BeforeYouType(s: AskState, onAsk: (String) -> Unit) {
    val asks = remember { buildList {
        val ids = s.app.tools.map { it.id }.toSet()
        if ("drive" in ids && runCatching { RoadStore.trips(s.app).isNotEmpty() }.getOrDefault(false)) add("Anything curious on my last drive?")
        if ("screentime" in ids) add("How long was I on my phone today?")
        if (LeftStore.here) add("Where are my earbuds?")
        add("Photos from yesterday"); if ("inbox" in ids) add("Did I miss anything?"); add("How much space is left?")
    } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("Ask your phone", 13, dim = true, modifier = Modifier.padding(top = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(asks) { a -> Chip(a) { onAsk(a) } } }
        s.hint?.let { h -> ControlPanel(h.controls, h.why) }
    }
}

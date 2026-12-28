package app.ultimate.launcher

import app.ultimate.core.alive.TextButton
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import app.ultimate.drive.MusicApp
import app.ultimate.drive.RoadStore
import app.ultimate.footprint.MediaLog
import app.ultimate.health.HealthKind
import app.ultimate.health.HealthReader
import app.ultimate.inbox.NotificationCatcher
import app.ultimate.left.ThingKind
import app.ultimate.moments.DriveFacts
import app.ultimate.moments.MomentReader
import app.ultimate.schedule.ScheduleReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads what [HomeScenes] picks from, only while home is in front and only from what Ultimate may already see: it never asks for a permission, and
 * what it can't see is simply left out. Nothing is sent. Kept on the phone: when home was last looked at, for "your first look since".
 */
internal class SceneReader(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(People.file(app, "launcher"), Context.MODE_PRIVATE)
    private val audio = app.getSystemService(AudioManager::class.java)
    private var budsSince: Long? = null; private var budsName: String? = null; private var played = false
    private var sleep: Pair<Long, Long?>? = null
    private var usual: Pair<LocalDate, UsualDrive?>? = null

    suspend fun read(drive: DriveFacts?, on: Set<SceneKind>, labels: Map<String, String>, now: Long = System.currentTimeMillis()): SceneFacts = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val woke = look(now, zone)
        buds(now)
        val driving = drive?.takeIf { it.driving && it.since > 0 }
        val morning = SceneKind.Morning in on && woke != null && now - woke <= HomeScenes.MORNING_MS
        val hour = java.time.Instant.ofEpochMilli(now).atZone(zone).hour
        val evening = SceneKind.Evening in on && (hour >= 20 || hour < 4)
        val battery = if (evening) runCatching { app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() else null
        val nav = if (driving != null) runCatching { MomentReader.mapsApp(app, labels) }.getOrNull() else null
        SceneFacts(now, zone, android.text.format.DateFormat.is24HourFormat(app),
            driveSince = driving?.since, carName = driving?.carName,
            maps = nav?.pkg, carMaps = nav?.let { it.pkg to it.label },
            carMusic = if (driving != null) runCatching { MomentReader.carMusic(app, labels).map { it.pkg to it.label } }.getOrDefault(emptyList()) else emptyList(),
            music = if (driving != null) runCatching { MusicApp.current(app, labels.keys) }.getOrNull() else null,
            budsSince = budsSince, budsName = budsName, played = played,
            last = if (SceneKind.Buds in on && !played && budsSince?.let { now - it <= HomeScenes.BUDS_MS } == true) runCatching { last(labels, now) }.getOrNull() else null,
            wokeAt = woke, lastLook = prefs.getLong("scene.restedFrom", 0L).takeIf { it > 0 },
            sleepMin = if (morning) slept(now) else null,
            usual = if (morning) usual(now, zone) else null,
            events = if (morning || evening) runCatching { ScheduleReader.events(app, now, zone) }.getOrNull() else null,
            alarm = if (evening) runCatching { app.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull() else null,
            battery = battery?.let { i -> val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100); if (l < 0 || s <= 0) null else l * 100 / s },
            charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
    }

    private fun look(now: Long, zone: ZoneId): Long? {
        val last = prefs.getLong("scene.lastLook", 0L).takeIf { it > 0 }; val before = prefs.getLong("scene.woke", 0L).takeIf { it > 0 }
        val woke = FirstLook.woke(last, now, before, zone)
        prefs.edit().putLong("scene.lastLook", now).apply { if (woke != null && woke != before) { putLong("scene.woke", woke); putLong("scene.restedFrom", last ?: 0L) } }.apply()
        return woke
    }

    private fun buds(now: Long) {
        val d = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull(::isBuds) }.getOrNull()
        if (d == null) { budsSince = null; budsName = null; played = false; return }
        if (budsSince == null) { budsSince = now; played = false; budsName = if (d.type in WIRELESS) d.productName?.toString() else null }
        if (audio.isMusicActive) played = true
    }

    /** Earphones, not a speaker or a car, which connect the same way: told apart by their name. */
    private fun isBuds(d: AudioDeviceInfo): Boolean = d.type in WIRED || (d.type in WIRELESS && ThingKind.of(0, 0, d.productName?.toString().orEmpty()) !in setOf(ThingKind.Car, ThingKind.Speaker))

    private fun last(labels: Map<String, String>, now: Long): LastPlayed? {
        sessions(app).firstNotNullOfOrNull { c ->
            val title = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return@firstNotNullOfOrNull null
            val name = labels[c.packageName] ?: return@firstNotNullOfOrNull null
            LastPlayed(title, c.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), c.packageName, name, live = true)
        }?.let { return it }
        val log = MediaLog(app)
        val p = try { if (log.enabled) log.since(now - 7 * 86_400_000L, 1).firstOrNull() else null } finally { log.close() }
        p?.let { x -> labels[x.pkg]?.let { return LastPlayed(x.title, x.artist, x.pkg, it, live = false) } }
        return MusicApp.current(app, labels.keys)?.let { m -> labels[m]?.let { LastPlayed("", "", m, it, live = false) } }
    }

    /** Last night's sleep. A watch can take a while to hand it over, so a missing night is looked for again every ten minutes. */
    private suspend fun slept(now: Long): Long? {
        val today = LocalDate.now().toEpochDay()
        sleep?.let { (at, min) -> if (min != null && java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() == today || now - at < 10 * 60_000L) return min }
        val min = runCatching {
            if (!HealthReader.available(app) || HealthKind.Sleep !in HealthReader.readable(app)) null
            else HealthReader.days(app, setOf(HealthKind.Sleep), 2).firstOrNull { it.day == today }?.sleepMin
        }.getOrNull()
        sleep = now to min
        return min
    }

    private fun usual(now: Long, zone: ZoneId): UsualDrive? {
        val today = LocalDate.now(zone)
        usual?.takeIf { it.first == today }?.let { return it.second }
        return runCatching { UsualDrive.find(RoadStore.trips(app), now, zone) }.getOrNull().also { usual = today to it }
    }

    companion object {
        private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        private val WIRELESS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET)

        /** The players still around. Empty without notification access. */
        fun sessions(c: Context): List<MediaController> = runCatching {
            c.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(c, NotificationCatcher::class.java))
        }.getOrDefault(emptyList())
    }
}

/** The scene home is in, or null. Looked at again every 20 seconds, when you come home, and the moment earphones connect. */
@Composable
internal fun rememberScene(repo: LauncherRepo, on: Set<SceneKind>, drive: DriveFacts?, homePresses: Int, live: Boolean): Scene? {
    val memory by repo.sceneMemory.collectAsState()
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val apps by repo.apps.collectAsState()
    val reader = remember { SceneReader(context) }
    var facts by remember { mutableStateOf<SceneFacts?>(null) }
    val fixed = repo.sceneFixed
    LaunchedEffect(owner, on, drive, homePresses, apps.size, live) {
        if (!live || fixed != null || on.isEmpty()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val poke = Channel<Unit>(Channel.CONFLATED)
            val audio = context.getSystemService(AudioManager::class.java)
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) { poke.trySend(Unit) }
                override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) { poke.trySend(Unit) }
            }
            runCatching { audio.registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper())) }
            try {
                val labels = apps.associate { it.pkg to it.label }
                while (true) { facts = reader.read(drive, on, labels); withTimeoutOrNull(20_000) { poke.receive() } }
            } finally { runCatching { audio.unregisterAudioDeviceCallback(cb) } }
        }
    }
    val scene = remember(fixed ?: facts, on, memory) { (fixed ?: facts)?.let { HomeScenes.pick(it, on, memory) } }
    LaunchedEffect(scene?.key) { scene?.let { repo.sceneShown(it) } }
    return scene
}

/** The app whose player is playing now, or null (also without notification access). */
internal fun playingNow(context: Context): String? = SceneReader.sessions(context).firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.packageName

/** Carries on in [pkg] without leaving home when its player is still there; opens the app when it isn't, or doesn't answer. */
internal fun startMusic(context: Context, repo: LauncherRepo, pkg: String): Boolean {
    val c = SceneReader.sessions(context).firstOrNull { it.packageName == pkg } ?: return repo.launch(pkg)
    c.transportControls.play()
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        if (c.playbackState?.state !in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING)) repo.launch(pkg)
    }, 2_500)
    return true
}

/** Does what a tile says. False when nothing on the phone could. */
internal fun runScene(context: Context, repo: LauncherRepo, line: SceneLine): Boolean = when (line.does) {
    SceneDo.Play -> startMusic(context, repo, line.arg)
    SceneDo.OpenApp -> repo.launch(line.arg)
    SceneDo.Alarm -> { openClock(context); true }
    SceneDo.Month, null -> false
}

private fun icon(k: SceneKind) = when (k) { SceneKind.Car -> Icons.Rounded.DirectionsCar; SceneKind.Buds -> Icons.Rounded.Headphones; SceneKind.Morning -> Icons.Rounded.WbSunny; SceneKind.Evening -> Icons.Rounded.Bedtime }
private fun icon(i: SceneIcon) = when (i) {
    SceneIcon.Sleep -> Icons.Rounded.Bedtime; SceneIcon.Event -> Icons.Rounded.CalendarToday; SceneIcon.Leave -> Icons.Rounded.DirectionsCar
    SceneIcon.Alarm -> Icons.Rounded.Alarm; SceneIcon.Battery -> Icons.Rounded.BatteryAlert; SceneIcon.Music -> Icons.Rounded.MusicNote
}

/** Where the scene says what it did, why, and how to undo it. [tight]: something else needs the room, so only the first line shows. */
@Composable
internal fun SceneSlot(repo: LauncherRepo, scene: Scene?, tight: Boolean, onMonth: () -> Unit, modifier: Modifier = Modifier, brief: Boolean = false) {
    val context = LocalContext.current
    val motion = motionOn()
    val leaving = LocalLeaving.current; val goodbye = LocalEffects.current.goodbye
    AnimatedContent(scene, contentKey = { it?.key }, transitionSpec = {
        if (motion) (fadeIn() + scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), 0.94f)).togetherWith(fadeOut(androidx.compose.animation.core.tween(if (goodbye == Goodbye.Fade) 200 else 40))).using(SizeTransform(clip = false))
        else EnterTransition.None togetherWith ExitTransition.None
    }, label = "scene") { s ->
        if (s != null) SceneCard(s, tight, brief = brief, onUndo = {
          fun undo() {
            val stopped = repo.undoScene(s)
            Toast.makeText(context, if (stopped) "Okay, home won't do \"${s.kind.label}\" again. Turn it back on in Settings, Home screen." else "Back to normal", if (stopped) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
          }
          if (leaving != null) leaving.leave("scene", goodbye, null, ::undo) else undo()
        }, onAway = { pushed ->
            fun put() { repo.putAwayScene(s) }
            if (leaving != null && !pushed) leaving.leave("scene", goodbye, null, ::put) else put()
        }, onFold = { repo.foldScene(s.kind, it) }, modifier = modifier.canLeave("scene")) { line ->
            if (line.does == SceneDo.Month) onMonth()
            else if (!runScene(context, repo, line)) Toast.makeText(context, "Couldn't open that", Toast.LENGTH_SHORT).show()
        }
    }
}

/** [brief]: the card above already says why, so this is one line. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SceneCard(s: Scene, tight: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier, brief: Boolean = false, /** Put away for this once; true when it was pushed off the side. */ onAway: (Boolean) -> Unit = {}, onFold: (Boolean) -> Unit = {}, onDo: (SceneLine) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val tilt = LocalTilt.current
    val shape = RoundedCornerShape(24.dp)
    // A tap on the words folds the tiles away for as long as this scene lasts.
    // With no room for them they are folded to begin with, and a tap opens them all the same.
    val room = LocalHomeRoom.current
    var mine by remember(s.key) { mutableStateOf(false) }
    val folded = room?.sceneFolded ?: mine
    val open = s.lines.isNotEmpty() && !folded && !tight
    val foldable = s.lines.isNotEmpty() && !tight
    fun fold() { onFold(!folded); if (room != null) room.sceneOpen = folded else mine = !folded }
    // Holding the words says what changed and why, with Undo. With nothing to fold, a tap does.
    var why by remember(s.key) { mutableStateOf(false) }
    if (why) androidx.compose.material3.AlertDialog(onDismissRequest = { why = false }, title = { Text(s.title) },
        text = { Text(s.because + ".\n\n" + (if (s.kind == SceneKind.Car) "Your favourites are bigger when there's room, and maps and music come first in the dock. Your recording and trip settings stay as they are.\n\n" else "") +
            "Undo puts home back to normal. Undo it twice in a row and home stops doing this. You can turn it back on in Settings, Home screen.") },
        confirmButton = { TextButton({ why = false }) { Text("Keep it") } },
        dismissButton = { TextButton({ why = false; onUndo() }) { Text("Undo") } })
    Column(modifier.widthIn(max = 460.dp).pushAway(s.key) { onAway(true) }.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(th.a.copy(alpha = 0.16f), th.b.copy(alpha = 0.09f))))
        .border(1.dp, Brush.linearGradient(listOf(th.a.copy(alpha = 0.38f), th.b.copy(alpha = 0.18f))), shape).sheen(tilt, 24.dp)
        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = if (open) 12.dp else 2.dp)) {
        Row(Modifier.heightIn(min = if (s.kind == SceneKind.Car) 48.dp else 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(if (foldable) Modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(onClickLabel = if (folded) "Show more" else "Show less", onLongClickLabel = "Why home changed", onLongClick = { why = true }) { fold() } else Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Why home changed") { why = true }).padding(vertical = if (s.kind == SceneKind.Car) 2.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(icon(s.kind), null, tint = th.a, modifier = Modifier.size(22.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text(s.title, color = look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    if (!brief) Text(s.because, color = look.dim, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
            }
            if (foldable) {
                val turn by androidx.compose.animation.core.animateFloatAsState(if (folded) 0f else 180f, if (motionOn()) spring(0.7f, Spring.StiffnessMediumLow) else androidx.compose.animation.core.snap(), label = "fold")
                Box(Modifier.size(40.dp, 48.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { fold() }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ExpandMore, if (folded) "Show all of it" else "Make it small", tint = look.fg.copy(alpha = 0.8f), modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn }) }
            }
            Box(Modifier.size(44.dp, 48.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button) { onAway(false) }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Put this away", tint = look.fg.copy(alpha = 0.8f), modifier = Modifier.size(20.dp)) }
        }
        // The other card that would have these isn't here: music and maps, one tap each and big enough for the car.
        if (s.quick.isNotEmpty() && !brief) Row(Modifier.fillMaxWidth().padding(top = 2.dp, end = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.quick.forEachIndexed { i, l ->
                Box(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(if (i == 0) th.a else look.fg.copy(alpha = 0.10f))
                    .clickable(role = Role.Button) { onDo(l) }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Text(l.title, color = if (i == 0) androidx.compose.ui.graphics.Color(0xFF0B0F14) else look.fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
            }
        }
        AnimatedVisibility(open, enter = if (motionOn()) expandVertically() + fadeIn() else EnterTransition.None, exit = if (motionOn()) shrinkVertically() + fadeOut() else ExitTransition.None) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(end = 8.dp, top = 4.dp)) {
            // Three tiles need room for whole words. On the cover screen each is a line instead.
            if (maxWidth < 340.dp && s.lines.size > 1) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                s.lines.forEach { l ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(14.dp)).background(look.fg.copy(alpha = 0.07f))
                        .then(if (l.does != null) Modifier.clickable(role = Role.Button, onClickLabel = l.button) { onDo(l) } else Modifier).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon(l.icon), null, tint = th.b, modifier = Modifier.size(18.dp))
                        // One under the other, so when it is is never cut off.
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(l.title, color = look.fg, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                            if (l.sub.isNotEmpty()) Text(l.sub, color = look.dim, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                        }
                    }
                }
            } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val one = s.lines.size == 1
                s.lines.forEach { l ->
                    val tile = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(look.fg.copy(alpha = 0.07f))
                        .then(if (l.does != null) Modifier.clickable(role = Role.Button, onClickLabel = l.button) { onDo(l) } else Modifier).padding(10.dp)
                    @Composable fun words() {
                        Text(l.title, color = look.fg, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                        if (l.sub.isNotEmpty()) Text(l.sub, color = look.dim, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    }
                    // On its own it has the width for a row, with its button in words.
                    if (one) Row(tile, verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon(l.icon), null, tint = th.b, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { words() }
                        if (l.button.isNotEmpty()) Text(l.button, color = th.a, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                    } else Column(tile, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(icon(l.icon), null, tint = th.b, modifier = Modifier.size(18.dp))
                        words()
                    }
                }
            }
            }
        }
    }
}

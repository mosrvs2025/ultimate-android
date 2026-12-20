package app.ultimate.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import app.ultimate.inbox.NotificationCatcher
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * The smart dock: a glass shelf of the apps you open, scrolled sideways. Icons swell as they pass the middle (like a magnifier), the
 * app you usually open at this hour wears a soft accent ring, and holding one pins it to your favourites, hides it, or opens its info.
 * Nothing animates while it sits still, so it costs nothing when you're not touching it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SmartDockRow(repo: LauncherRepo, pkgs: List<String>, labels: Map<String, String>, glow: String?, modifier: Modifier = Modifier) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val state = rememberLazyListState()
    val motion = motionOn()
    Box(modifier.fillMaxWidth().height(DOCK_HEIGHT).clip(RoundedCornerShape(28.dp))
        .background(Brush.verticalGradient(listOf(look.fg.copy(alpha = 0.07f), look.fg.copy(alpha = 0.035f))))
        .border(1.dp, Brush.horizontalGradient(listOf(th.a.copy(alpha = 0.30f), th.b.copy(alpha = 0.18f))), RoundedCornerShape(28.dp))
        .semantics { contentDescription = "Smart dock: apps you open most. Scroll sideways." }) {
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(DOCK_HEIGHT)) {
            items(pkgs, key = { it }) { pkg ->
                val i = pkgs.indexOf(pkg)
                val enter = remember(pkg) { Animatable(if (motion) 0f else 1f) }
                LaunchedEffect(pkg) { if (motion) { delay(45L * i.coerceAtMost(8)); enter.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) } }
                Box(Modifier.animateItem().graphicsLayer {
                    // The magnifier: biggest at the middle of the shelf, back to normal a third of the way out.
                    val info = state.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.key == pkg }
                    val mag = if (item == null || !motion) 1f else {
                        val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val d = abs(item.offset + item.size / 2f - mid) / ((info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1) / 2f)
                        1f + 0.16f * (1f - (d * 1.6f).coerceIn(0f, 1f))
                    }
                    val s = mag * (0.5f + 0.5f * enter.value)
                    scaleX = s; scaleY = s; alpha = enter.value.coerceIn(0f, 1f)
                }) { DockIcon(repo, pkg, labels[pkg] ?: pkg, pkg == glow) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockIcon(repo: LauncherRepo, pkg: String, label: String, glowing: Boolean) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    var icon by remember(pkg) { mutableStateOf(repo.icon(pkg)) }
    LaunchedEffect(pkg) { if (icon == null) icon = repo.loadIcon(pkg) }
    var menu by remember { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press = remember { Animatable(1f) }
    LaunchedEffect(pressed) { press.animateTo(if (pressed) 0.86f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    Box {
        Column(Modifier.width(62.dp).graphicsLayer { scaleX = press.value; scaleY = press.value }
            .combinedClickable(interactionSource = source, indication = null,
                onClick = { repo.launch(pkg) },
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true })
            .semantics { contentDescription = label + if (glowing) ", usual for now" else "" }
            .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                // The app for this hour: a still ring in the accent colours (no endless animation, so no battery spent on it).
                if (glowing) Box(Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).border(2.dp, Brush.sweepGradient(listOf(th.a, th.b, th.a)), RoundedCornerShape(26.dp))
                    .background(Brush.radialGradient(listOf(th.a.copy(alpha = 0.28f), th.a.copy(alpha = 0f)))))
                AppIcon(icon, 42.dp, look.iconShape, label, th)
            }
            Text(label, color = look.fg.copy(alpha = 0.82f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, fontFamily = look.face, modifier = Modifier.padding(top = 2.dp))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Pin to favourites") }, { repo.toggleFavourite(pkg); menu = false })
            DropdownMenuItem({ Text("Don't show in the dock") }, { repo.hideFromDock(pkg); menu = false })
            DropdownMenuItem({ Text("App info") }, { repo.appInfo(pkg); menu = false })
        }
    }
}

internal val DOCK_HEIGHT = 84.dp

/**
 * The live line under the date (see [LiveLine]): what's playing, with a tap to pause or play and a hold to open the player; else
 * charging and when it'll be full; else tonight's alarm. It listens only while the home screen is on screen, and only to events
 * Android sends anyway (music changes, battery changes), so it never polls.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveLineView(repo: LauncherRepo, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val owner = LocalLifecycleOwner.current
    var playing by remember { mutableStateOf<LiveLine.Playing?>(null) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var charging by remember { mutableStateOf<LiveLine.Charging?>(null) }
    var alarm by remember { mutableStateOf<Long?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val app = context.applicationContext
            // Music: only with notification access (already given for Inbox); never asked for here.
            val msm = app.getSystemService(MediaSessionManager::class.java)
            val component = ComponentName(app, NotificationCatcher::class.java)
            var watched: MediaController? = null
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) { playing = watched?.let { read(it) } }
                override fun onMetadataChanged(metadata: android.media.MediaMetadata?) { playing = watched?.let { read(it) } }
                override fun onSessionDestroyed() { playing = null; controller = null }
            }
            fun pick(list: List<MediaController>?) {
                watched?.unregisterCallback(callback)
                val c = list.orEmpty().firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.orEmpty().firstOrNull { it.metadata != null }
                watched = c; controller = c
                c?.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
                playing = c?.let { read(it) }
            }
            val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }
            val music = runCatching { msm.addOnActiveSessionsChangedListener(sessions, component); pick(msm.getActiveSessions(component)); true }.getOrDefault(false)
            // Battery: the sticky broadcast Android sends on every change; read right away and then on each one.
            val bm = app.getSystemService(BatteryManager::class.java)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
                    charging = if (!plugged || level < 0) null else {
                        val left = runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1L)
                        LiveLine.Charging(level * 100 / scale, if (left > 0) System.currentTimeMillis() + left else null)
                    }
                    now = System.currentTimeMillis()
                }
            }
            runCatching { androidx.core.content.ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
            try {
                while (true) {
                    // The alarm and the clock for "in 7 h": once a minute while home is showing.
                    alarm = runCatching { app.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()
                    now = System.currentTimeMillis()
                    delay(60_000)
                }
            } finally {
                runCatching { app.unregisterReceiver(receiver) }
                if (music) runCatching { msm.removeOnActiveSessionsChangedListener(sessions) }
                watched?.unregisterCallback(callback)
            }
        }
    }

    val fmt = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
    val line = LiveLine.pick(playing, charging, alarm, now, hour) { fmt.format(java.util.Date(it)) } ?: return
    val haptic = LocalHapticFeedback.current
    val enter = remember(line::class) { Animatable(0f) }
    LaunchedEffect(line::class) { enter.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) }
    val tint = when (line) { is LiveLine.Music -> th.a; is LiveLine.Power -> look.ok; is LiveLine.Alarm -> th.b }
    Text(line.text, color = look.fg.copy(alpha = 0.86f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face,
        modifier = modifier.alpha(enter.value.coerceIn(0f, 1f)).graphicsLayer { translationY = (1f - enter.value) * 12f }
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.04f))))
            .combinedClickable(
                onClick = {
                    val c = controller
                    if (line is LiveLine.Music && c != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (line.playing) c.transportControls.pause() else c.transportControls.play()
                    }
                },
                onLongClick = { if (line is LiveLine.Music) repo.launch(line.pkg) })
            .padding(horizontal = 12.dp, vertical = 6.dp))
}

private fun read(c: MediaController): LiveLine.Playing? {
    val m = c.metadata ?: return null
    val title = m.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
    val artist = m.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
    return LiveLine.Playing(title, artist, c.playbackState?.state == PlaybackState.STATE_PLAYING, c.packageName)
}

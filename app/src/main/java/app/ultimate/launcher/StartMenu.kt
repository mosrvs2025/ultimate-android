package app.ultimate.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

/** What the Start menu lists. Pure. */
object StartMath {
    const val PINNED = 8
    const val LATELY = 4
    /** Your own first: the dock's apps, then your favourites, each once, only what is installed and not hidden. */
    fun pinned(dock: List<String>, favourites: List<String>, there: Set<String>): List<String> = (dock + favourites).distinct().filter { it in there }.take(PINNED)
    /** What you opened last, leaving out what is pinned right above it. */
    fun lately(recent: List<String>, pinned: List<String>, there: Set<String>): List<String> = recent.distinct().filter { it in there && it !in pinned }.take(LATELY)
}

/** What its buttons do, given by the home screen. [lock] is null when Ultimate has no way to lock the phone (its Edge gestures are off). */
internal class StartActions(val search: () -> Unit, val ultimate: () -> Unit, val apps: () -> Unit, val look: () -> Unit, val settings: () -> Unit, val lock: (() -> Unit)?, val people: (() -> Unit)? = null)

/**
 * The Start menu: grows out of the round button in the bottom left, like the one on a computer. Search, the apps you put first, what you
 * opened lately, and the way into Ultimate, every app, looks, settings and lock.
 */
@Composable
internal fun StartMenu(repo: LauncherRepo, apps: List<HomeApp>, dock: List<String>, favourites: List<String>, recent: List<String>, motion: Boolean, actions: StartActions, onClosed: () -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val by = remember(apps) { apps.associateBy { it.pkg } }
    val pinned = remember(dock, favourites, by) { StartMath.pinned(dock, favourites, by.keys) }
    val lately = remember(recent, pinned, by) { StartMath.lately(recent, pinned, by.keys) }
    val open = remember { Animatable(if (motion) 0f else 1f) }; val scope = rememberCoroutineScope()
    var going by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(0.78f, Spring.StiffnessMediumLow)) }
    fun close(then: () -> Unit = {}) { if (going) return; going = true; scope.launch { if (motion) open.animateTo(0f, spring(1f, Spring.StiffnessMedium)); onClosed(); then() } }
    // An app opens at once, over the menu, so tapping never waits for an animation.
    fun start(pkg: String) { if (going) return; going = true; repo.launch(pkg); onClosed() }
    androidx.activity.compose.BackHandler { close() }
    // He would sit on its buttons.
    DisposableEffect(Unit) { app.ultimate.orb.Buddy.aside(true); onDispose { app.ultimate.orb.Buddy.aside(false) } }
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.42f * open.value.coerceIn(0f, 1f)) }
        .clickable(remember { MutableInteractionSource() }, null) { close() }.semantics { contentDescription = "Close the Start menu" }, contentAlignment = Alignment.BottomStart) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(12.dp).widthIn(max = 400.dp).fillMaxWidth()
            .graphicsLayer { val p = open.value; transformOrigin = TransformOrigin(0.07f, 1f); scaleX = 0.55f + 0.45f * p; scaleY = 0.35f + 0.65f * p; alpha = (p * 1.6f).coerceIn(0f, 1f) }
            .clip(shape).background(look.sheet).background(Brush.verticalGradient(listOf(th.a.copy(alpha = 0.10f), Color.Transparent)))
            .border(1.dp, Brush.linearGradient(listOf(th.a.copy(alpha = 0.45f), look.fg.copy(alpha = 0.08f), th.b.copy(alpha = 0.35f))), shape)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            actions.people?.let { switch ->
                val me = People.get(LocalContext.current).let { p -> remember { p.me } }
                if (me != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "Switch person") { close(switch) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Circle(me, 38.dp); Spacer(Modifier.width(12.dp))
                    Text(me.name, color = look.fg, fontSize = 18.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("Switch", color = look.dim, fontSize = 14.sp, fontFamily = look.face, modifier = Modifier.padding(end = 6.dp))
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(25.dp)).background(look.fg.copy(alpha = 0.08f)).clickable { close(actions.search) }
                .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = look.fg.copy(alpha = 0.6f), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                Text("Search or ask", color = look.fg.copy(alpha = 0.6f), fontSize = 16.sp, fontFamily = look.face)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (pinned.isNotEmpty()) Apps("Pinned", pinned.mapNotNull(by::get), repo, ::start)
                if (lately.isNotEmpty()) Apps("Lately", lately.mapNotNull(by::get), repo, ::start)
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(look.fg.copy(alpha = 0.10f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Foot(null, "Ultimate") { close(actions.ultimate) }
                Foot(Icons.Rounded.Apps, "All apps") { close(actions.apps) }
                Foot(Icons.Rounded.Palette, "Looks") { close(actions.look) }
                Foot(Icons.Rounded.Settings, "Settings") { close(actions.settings) }
                actions.lock?.let { l -> Foot(Icons.Rounded.Lock, "Lock") { close(l) } }
            }
        }
    }
}

@Composable
private fun Apps(title: String, list: List<HomeApp>, repo: LauncherRepo, onOpen: (String) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = look.dim, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, modifier = Modifier.padding(start = 6.dp))
        for (row in list.chunked(4)) Row(Modifier.fillMaxWidth()) {
            for (a in row) {
                var icon by remember(a.pkg) { mutableStateOf(repo.icon(a.pkg)) }
                LaunchedEffect(a.pkg) { if (icon == null) icon = repo.loadIcon(a.pkg) }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { onOpen(a.pkg) }.padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AppIcon(icon, 46.dp, look.iconShape, a.label, th)
                    Text(a.label, color = look.fg.copy(alpha = 0.88f), fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Foot(icon: ImageVector?, label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).widthIn(min = 56.dp).padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { if (icon != null) Icon(icon, null, tint = look.fg.copy(alpha = 0.85f), modifier = Modifier.size(22.dp)) else OrbDot(22.dp) }
        Text(label, color = look.fg.copy(alpha = 0.72f), fontSize = 12.sp, fontFamily = look.face, maxLines = 1, modifier = Modifier.padding(top = 5.dp))
    }
}

/** The far end of the taskbar: the time over the battery. Tap for the shade, as on a computer. */
@Composable
internal fun TaskTray(onOpen: () -> Unit) {
    val c = LocalContext.current; val look = LocalLook.current; val th = LocalLauncherTheme.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var charge by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(60_000 - now % 60_000) } }
    DisposableEffect(Unit) {
        fun read(i: Intent?) {
            val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (l >= 0 && s > 0) charge = l * 100 / s to ((i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
        }
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = read(i) }
        runCatching { read(c.applicationContext.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) }
        onDispose { runCatching { c.applicationContext.unregisterReceiver(r) } }
    }
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Open the shade", onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 10.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
        Text(DateFormat.getTimeFormat(c).format(Date(now)), color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1)
        charge?.let { (l, plugged) -> Text("$l%" + if (plugged) " +" else "", color = if (plugged) th.a else look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1,
            modifier = Modifier.semantics { contentDescription = "Battery $l percent" + if (plugged) ", charging" else "" }) }
    }
}

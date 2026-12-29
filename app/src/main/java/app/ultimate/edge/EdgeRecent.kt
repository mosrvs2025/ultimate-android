package app.ultimate.edge

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.capture.CaptureLook
import app.ultimate.capture.Hear
import app.ultimate.capture.Mode
import app.ultimate.capture.Rewind
import app.ultimate.core.Liquid
import kotlin.math.roundToInt

/** The apps you had open last, for the small list by your thumb. Read once each time it opens, never in between. */
object RecentApps {
    const val MOST = 14
    private const val BACK = 3 * 86_400_000L

    /** Pinned ones first in the order you pinned them, then the last used first; without the [leave] ones. */
    fun order(used: Map<String, Long>, pinned: List<String>, leave: Set<String>, most: Int = MOST): List<String> =
        (pinned.filter { it !in leave } + used.entries.filter { it.value > 0 && it.key !in leave && it.key !in pinned }.sortedByDescending { it.value }.map { it.key }).take(most)

    fun allowed(c: Context): Boolean = runCatching {
        c.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Every app that can be opened, last used first, without the one in [front] and without home screens. Not for the main thread. */
    fun read(c: Context, front: String?): List<String> = runCatching {
        val now = System.currentTimeMillis(); val pm = c.packageManager
        val used = HashMap<String, Long>()
        c.getSystemService(UsageStatsManager::class.java).queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - BACK, now).forEach { used[it.packageName] = maxOf(used[it.packageName] ?: 0, it.lastTimeUsed) }
        val homes = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }
        val leave = homes.toSet() + c.packageName + listOfNotNull(front)
        order(used.filterKeys { pm.getLaunchIntentForPackage(it) != null }, pinned(c).filter { pm.getLaunchIntentForPackage(it) != null }, leave)
    }.getOrDefault(emptyList())

    private fun prefs(c: Context) = c.getSharedPreferences("edge_recent", Context.MODE_PRIVATE)
    fun pinned(c: Context): List<String> = prefs(c).getString("pinned", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    fun pin(c: Context, pkg: String): List<String> = pinned(c).let { if (pkg in it) it - pkg else it + pkg }.also { prefs(c).edit().putString("pinned", it.joinToString(",")).apply() }
}

/** The finger that opened the list and is still down: slide it onto an app and let go. */
class RecentSlide {
    private val rows = HashMap<String, LayoutCoordinates>()
    /** The app under the finger. */ var over by mutableStateOf<String?>(null); private set
    fun row(pkg: String, at: LayoutCoordinates?) { if (at == null) rows.remove(pkg) else rows[pkg] = at }
    /** True when it is on another app than before. */
    fun move(p: Offset?): Boolean { val was = over; over = p?.let { f -> rows.entries.firstOrNull { it.value.isAttached && it.value.boundsInRoot().contains(f) }?.key }; return over != null && over != was }
}

/** [apps] is null while they are looked up, and [allowed] is false until Android lets Ultimate see which apps you used. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentListPanel(
    apps: List<DrawerApp>?, pinned: List<String>, allowed: Boolean, edge: Edge, fingerY: Float, colour: Color, slide: RecentSlide = remember { RecentSlide() }, moving: Boolean = true,
    onOpen: (String) -> Unit = {}, onPin: (String) -> Unit = {}, onAllow: () -> Unit = {}, onAll: () -> Unit = {},
) {
    val right = edge == Edge.RIGHT; val come = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { come.animateTo(1f, spring(0.72f, 700f)) }
    val tall = (LocalConfiguration.current.screenHeightDp * 0.56f).dp
    Column(
        Modifier.layout { m, c ->
            // By the edge it came from and level with the thumb, but all of it on the screen.
            val gap = 10.dp.roundToPx(); val end = 40.dp.roundToPx(); val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(c.maxWidth, c.maxHeight) { p.place(if (right) c.maxWidth - p.width - gap else gap, (fingerY - p.height * 0.4f).roundToInt().coerceIn(end, maxOf(end, c.maxHeight - p.height - end))) }
        }.graphicsLayer { transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.4f); val s = 0.6f + 0.4f * come.value; scaleX = s; scaleY = s; alpha = come.value.coerceIn(0f, 1f) }
            .width(236.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xF2141A24)).border(1.dp, colour.copy(alpha = 0.35f), RoundedCornerShape(26.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(6.dp),
    ) {
        when {
            !allowed -> Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your last apps, right here", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Android asks you to allow it once: turn on Usage access for Ultimate. It stays on this phone.", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, lineHeight = 19.sp)
                Pill("Allow", colour, onAllow)
            }
            apps != null && apps.isEmpty() -> Text("No other apps lately", Modifier.padding(16.dp), color = Liquid.dim, fontSize = 14.sp)
            else -> LazyColumn(Modifier.heightIn(max = tall)) {
                items(apps.orEmpty(), key = { it.pkg }) { a ->
                    DisposableEffect(a.pkg) { onDispose { slide.row(a.pkg, null) } }
                    val on = slide.over == a.pkg; val held = a.pkg in pinned
                    Row(Modifier.animateItem().fillMaxWidth().onGloballyPositioned { slide.row(a.pkg, it) }.clip(RoundedCornerShape(20.dp)).background(if (on) colour.copy(alpha = 0.32f) else Color.Transparent).clickable { onOpen(a.pkg) }
                        .padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val big = if (on) 1.15f else 1f
                        if (a.icon != null) Image(a.icon, null, Modifier.size(34.dp).graphicsLayer { scaleX = big; scaleY = big })
                        else Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(colour.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Text(a.label.take(1), color = Color.White, fontWeight = FontWeight.Bold) }
                        Text(a.label, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.PushPin, if (held) "Unpin ${a.label}" else "Keep ${a.label} on top", Modifier.clip(CircleShape).clickable { onPin(a.pkg) }.size(48.dp).padding(15.dp), tint = if (held) colour else Color.White.copy(alpha = 0.28f))
                    }
                }
            }
        }
        Text("All open apps", Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onAll).padding(vertical = 14.dp), color = colour, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Pill(text: String, colour: Color, onClick: () -> Unit) = Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(colour).clickable(onClick = onClick).padding(vertical = 13.dp),
    color = Color(0xFF0A0E14), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)

/** What a quick swipe opens to record: what it hears, and one button. */
@Composable
fun RecordPanel(look: CaptureLook, colour: Color, onLook: (CaptureLook) -> Unit = {}, onRewind: () -> Unit = {}, onBegin: (Mode) -> Unit = {}) {
    var l by remember { mutableStateOf(look) }
    fun set(n: CaptureLook) { l = n; onLook(n) }
    PanelShell(colour, "Record") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Hear.entries.reversed().chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { h -> Choice(if (h == Hear.Both) "My voice and phone" else h.label, l.hear == h, colour, Modifier.weight(1f)) { set(l.copy(hear = h)) } } } }
            Choice(if (l.face) "My face is in the corner" else "Add my face in the corner", l.face, colour, Modifier.fillMaxWidth()) { set(l.copy(face = !l.face)) }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0xFFFF5A4F)).clickable { onBegin(Mode.Screen) }.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(Color(0xFF1B0705), CircleShape)); Text("Record the screen", color = Color(0xFF1B0705), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF)).clickable { onBegin(Mode.Camera) }.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Videocam, null, Modifier.size(20.dp), tint = Color.White); Text("Film with the camera", color = Color.White, fontSize = 15.sp)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF)).clickable { onRewind() }.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Replay, null, Modifier.size(20.dp), tint = Color.White); Text("Rewind: keep the last ${Rewind.says(l.back)}", color = Color.White, fontSize = 15.sp)
        }
        Text("The same swipe stops it, or saves with Rewind.", Modifier.fillMaxWidth(), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Choice(text: String, on: Boolean, colour: Color, modifier: Modifier, onClick: () -> Unit) =
    Text(text, modifier.clip(RoundedCornerShape(16.dp)).background(if (on) colour.copy(alpha = 0.26f) else Color(0x12FFFFFF)).border(1.dp, if (on) colour else Color.Transparent, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
        .semantics { contentDescription = text + if (on) ", on" else "" }.padding(horizontal = 10.dp, vertical = 14.dp), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)

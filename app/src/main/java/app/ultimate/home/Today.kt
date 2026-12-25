package app.ultimate.home

import app.ultimate.core.orSay
import app.ultimate.core.glassFill
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SystemUpdate
import app.ultimate.core.alive.Button
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.checkup.engine.Collector
import app.ultimate.files.UpdateInstallActivity
import app.ultimate.files.UpdateWatcher
import app.ultimate.inbox.listenerEnabled
import app.ultimate.screentime.ScreenTime
import app.ultimate.screentime.UsageMath
import app.ultimate.core.ToolLaunch
import app.ultimate.core.appear
import app.ultimate.core.copyText
import app.ultimate.core.formatBytes
import app.ultimate.core.pressScale
import app.ultimate.core.relativeTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar
import app.ultimate.core.motionOn
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.AutoGraph
import app.ultimate.timeline.TimelineReader
import app.ultimate.timeline.TimelineMath
import app.ultimate.timeline.Moment
import app.ultimate.timeline.Source
import app.ultimate.core.rememberLightTick

/** What the Today Battery glance does; pure so it is tested without a phone. */
object TodayBattery {
    /** The glance opens Tune whenever this edition has it; editions without Tune keep opening Android's battery usage. */
    fun opensTune(toolIds: Set<String>) = "tune" in toolIds

    fun detail(opensTune: Boolean, charging: Boolean) = when {
        opensTune && charging -> "charging · tap for Tune"
        opensTune -> "tap for timeline & Tune"
        charging -> "charging"
        else -> "tap for what's using it"
    }
}

/** The phone's state as the dashboard sees it; anything unknown is null rather than zero. */
data class Facts(
    val battery: Int?, val charging: Boolean, val free: Long, val total: Long,
    val screenMsToday: Long?, val notificationsToday: Int?, val notificationAccess: Boolean?,
    val checkupScore: Int?, val checkupAt: Long?, val updateVersion: String?, val now: Long,
    /** Everything kept today, from every record, and one finding from reading the last month together. */
    val today: List<Moment> = emptyList(), val finding: String? = null,
    /** What the finding is about, so tapping it lands on exactly those records. */
    val findingTarget: app.ultimate.timeline.Finding? = null,
)

/** A suggestion on Home: something worth doing now, and the tool that does it. */
data class Nudge(val id: String, val text: String, val action: String, val toolId: String?)

/** Which suggestions to show, most useful first. Pure, so the rules are tested. */
object Nudges {
    fun build(f: Facts, tools: Set<String>): List<Nudge> = buildList {
        if (f.updateVersion != null) add(Nudge("update", "Ultimate ${f.updateVersion} is ready to install", "Install", null))
        if (f.total > 0 && f.free.toDouble() / f.total < 0.10 && "cleanup" in tools) add(Nudge("space", "Only ${formatBytes(f.free)} left on your phone", "Clean up", "cleanup"))
        if ("checkup" in tools && (f.checkupAt == null || f.now - f.checkupAt > 7 * 86_400_000L)) add(Nudge("checkup", if (f.checkupAt == null) "You haven't checked your phone yet" else "Your last checkup was ${(f.now - f.checkupAt) / 86_400_000L} days ago", "Check now", "checkup"))
        if ("inbox" in tools && f.notificationAccess == false) add(Nudge("inbox", "Keep every notification, even unsent messages", "Turn on", "inbox"))
        if ("screentime" in tools && f.screenMsToday != null && f.screenMsToday > 4 * 3_600_000L) add(Nudge("screen", "Over ${f.screenMsToday / 3_600_000L} hours on screen today", "See where", "screentime"))
    }

    fun greeting(at: Long): String = when (Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello, night owl"
    }
}

private fun gather(app: UltimateApp, now: Long): Facts {
    val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) }?.takeIf { it >= 0 }
    val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val stat = StatFs(Environment.getDataDirectory().path)
    val ids = app.tools.map { it.id }.toSet()
    val usage = "screentime" in ids && runCatching { Collector(app).hasUsageAccess() }.getOrDefault(false)
    val screen = if (usage) runCatching {
        val launchable = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
        val home = app.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        ScreenTime(app).days(1, now).last().second.filterKeys { it in launchable && it != home }.values.sum()
    }.getOrNull() else null
    val inbox = "inbox" in ids
    val last = if ("checkup" in ids) app.checkupManager.last.value else null
    // Today from every record, and one of Timeline's findings (a different one each day, so Home keeps telling you something new).
    val (today, picked) = if ("timeline" in ids) runCatching {
        val month = TimelineReader.read(app, now - 30 * 86_400_000L)
        val all = TimelineMath.findings(month, now)
        TimelineMath.onDay(month, TimelineMath.dayOf(now)) to all.getOrNull((TimelineMath.dayOf(now) % all.size.coerceAtLeast(1)).toInt())
    }.getOrDefault(emptyList<Moment>() to null) else emptyList<Moment>() to null
    val finding = picked?.text
    return Facts(
        level, status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL, stat.availableBytes, stat.totalBytes,
        screen, if (inbox) runCatching { app.notificationLog.today(now) }.getOrNull() else null, if (inbox) listenerEnabled(app) else null,
        last?.first, last?.second, if (BuildConfig.HAS_FILES) runCatching { UpdateWatcher.find(app)?.versionName }.getOrNull() else null, now,
        today, finding, picked,
    )
}

/** What Home knows about the phone now, starting from what was on screen last time so nothing pops in, then read afresh. [tick] counts the reads. */
@Composable
internal fun rememberFacts(app: UltimateApp): Pair<Facts?, Int> {
    var facts by remember { mutableStateOf(FactsCache.load(app)) }
    var tick by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(tick) { facts = withContext(Dispatchers.IO) { gather(app, System.currentTimeMillis()).also { FactsCache.save(app, it) } } }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    return facts to tick
}

private fun UltimateApp.openCard(id: String, launch: ToolLaunch? = null) { tools.firstOrNull { it.id == id }?.let { insights.count("home.card.$id"); if (launch != null) shell.open(it, launch) else shell.open(it) } }

/** Back to a drive, when there is one to go back to. */
@Composable
internal fun DriveNowCard(app: UltimateApp, tick: Int) {
    if (app.tools.any { it.id == "drive" }) DriveResumeCard(tick) { withCam -> app.openCard("drive", ToolLaunch(source = if (withCam) "car+cam" else "car")) }
}

@Composable
internal fun BlueprintCard(onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Blueprint", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Record sound and sensors together", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("Open  ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** The row of small cards about today: battery, storage, screen time and the rest. */
@Composable
internal fun TodayGlances(app: UltimateApp, facts: Facts?) {
    val context = LocalContext.current
    val ids = remember { app.tools.map { it.id }.toSet() }
    val seen = remember { mutableSetOf<Any>() }
    val lightTick = rememberLightTick()
    fun open(id: String, launch: ToolLaunch? = null) = app.openCard(id, launch)
    Column {
        val f = facts
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            if (YouTarget.TOOL_ID in ids) item("chakra") {
                Glance(Modifier, Icons.Rounded.CenterFocusStrong, "You", "Chakra", "Rate your centers") {
                    lightTick()
                    open(YouTarget.TOOL_ID, ToolLaunch(source = YouTarget.Chakra.source))
                }
            }
            if (f != null) {
                // Two things, two cards: the battery (opens Tune when this edition has it, with Android's own battery usage on the
                // corner button; otherwise Android's battery usage) and the storage (opens the storage map).
                item("battery") {
                    val tune = TodayBattery.opensTune(ids)
                    val systemBattery = { runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context); Unit }
                    Glance(Modifier.appear("g-bat", seen, 0), if (f.charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd, "Battery",
                        (f.battery?.let { "$it%" } ?: "–"), TodayBattery.detail(tune, f.charging), ring = f.battery?.let { it / 100f },
                        cornerIcon = if (tune) Icons.AutoMirrored.Rounded.OpenInNew else null, cornerLabel = "Android battery usage", onCorner = systemBattery,
                        onClick = { if (tune) open("tune") else systemBattery() })
                }
                item("storage") {
                    Glance(Modifier.appear("g-sto", seen, 1), Icons.Rounded.Storage, "Storage", formatBytes(f.free), "free · tap for the map",
                        onClick = { if ("storage" in ids) open("storage") else if ("cleanup" in ids) open("cleanup") })
                }
                if ("screentime" in ids) item("screen") {
                    Glance(Modifier.appear("g-st", seen, 1), Icons.Rounded.HourglassBottom, "Screen today", f.screenMsToday?.let { UsageMath.hm(it) } ?: "Set up", if (f.screenMsToday == null) "Tap to allow" else "across your apps") { open("screentime") }
                }
                if ("inbox" in ids) item("inbox") {
                    val top = f.today.filter { it.source == Source.Notification }.groupingBy { it.app }.eachCount().maxByOrNull { it.value }
                    Glance(Modifier.appear("g-in", seen, 2), Icons.Rounded.NotificationsActive, "Notifications", if (f.notificationAccess == true) "${f.notificationsToday ?: 0}" else "Off",
                        if (f.notificationAccess != true) "Tap to turn on" else top?.let { "most from ${it.key}" } ?: "kept today") { open("inbox") }
                }
                val played = f.today.filter { it.source == Source.Watched }
                if (played.isNotEmpty()) item("played") {
                    val ms = played.sumOf { it.end - it.at }
                    Glance(Modifier.appear("g-pl", seen, 3), Icons.Rounded.PlayCircle, "Played today", UsageMath.hm(ms), played.groupingBy { it.app }.eachCount().maxByOrNull { it.value }?.key?.let { "mostly $it · tap for the list" } ?: "") { open("timeline", ToolLaunch(source = Source.Watched.name)) }
                }
                if ("focus" in ids) item("focus") {
                    val focused = f.today.filter { it.source == Source.Focus }.sumOf { it.end - it.at }
                    Glance(Modifier.appear("g-fo", seen, 4), Icons.Rounded.CenterFocusStrong, "Focus", if (focused > 0) UsageMath.hm(focused) else "Start", if (focused > 0) "focused today" else "a session with a little companion") { open("focus") }
                }
                val pics = f.today.count { it.source == Source.Photo }
                if (pics > 0) item("photos") {
                    Glance(Modifier.appear("g-ph", seen, 5), Icons.Rounded.PhotoCamera, "Photos today", "$pics", f.today.count { it.source == Source.Screenshot }.takeIf { it > 0 }?.let { "and $it screenshots · tap to tidy" } ?: "taken") { if ("cleanup" in ids) open("cleanup") else open("timeline", ToolLaunch(source = Source.Photo.name)) }
                }
                if ("checkup" in ids) item("checkup") {
                    Glance(Modifier.appear("g-ch", seen, 3), Icons.Rounded.HealthAndSafety, "Phone health", f.checkupScore?.let { "$it/100" } ?: "–", f.checkupAt?.let { relativeTime(it) } ?: "Not checked yet",
                        ring = f.checkupScore?.let { it / 100f }) { open("checkup") }
                }
                if ("clips" in ids) item("clip") {
                    val clips by app.clips.clips.collectAsStateWithLifecycle()
                    val last = clips.firstOrNull()
                    // The card opens the clipboard history; the little copy icon puts this one back on the clipboard.
                    Glance(Modifier.appear("g-cl", seen, 4), Icons.Rounded.ContentPaste, "Last copied", last?.text?.lines()?.first()?.take(28) ?: "Nothing yet", if (last != null) "Tap for your clipboard history" else "Copy something, then open Ultimate",
                        small = true, cornerIcon = if (last != null) Icons.Rounded.ContentCopy else null, onCorner = { last?.let { copyText(context, "Clip", it.text) } }) { open("clips") }
                }
            }
        }
    }
}

/** Whether [ForYou] would have anything in it. */
internal fun hasForYou(app: UltimateApp, f: Facts?): Boolean = f != null && (f.finding != null || Nudges.build(f, app.tools.map { it.id }.toSet()).isNotEmpty())

/** Things worth a look: a finding from your records, and what is worth doing now. */
@Composable
internal fun ForYou(app: UltimateApp, f: Facts?) {
    val context = LocalContext.current
    val ids = remember { app.tools.map { it.id }.toSet() }
    val seen = remember { mutableSetOf<Any>() }
    fun open(id: String) = app.openCard(id)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Something you would not have noticed: one finding from reading your records together.
        f?.finding?.let { found ->
            Row(
                Modifier.fillMaxWidth().appear("finding", seen, 6).pressScale(0.98f).clip(RoundedCornerShape(18.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer)
                    .clickable {
                        // Land on the records the finding is about, not on the general You screen.
                        val t = f.findingTarget
                        app.tools.firstOrNull { it.id == "timeline" }?.let { tl -> app.insights.count("home.card.timeline"); app.shell.open(tl, ToolLaunch(query = t?.query, source = t?.source?.name, lateNight = t?.lateNight == true)) }
                    }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoGraph, null, tint = MaterialTheme.colorScheme.onPrimaryContainer); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(found, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    f.findingTarget?.behind?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)) }
                }
                Text("See ›", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        // One suggestion at a time keeps Home calm; the rest are a tap away.
        val nudges = f?.let { Nudges.build(it, ids) }.orEmpty().take(3)
        var allNudges by remember { mutableStateOf(false) }
        (if (allNudges) nudges else nudges.take(1)).forEachIndexed { i, n ->
            Row(
                Modifier.fillMaxWidth().appear("n-${n.id}", seen, i + 5).pressScale(0.98f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.tertiaryContainer)
                    .clickable {
                        app.insights.count("home.nudge.${n.id}")
                        if (n.id == "update") context.startActivity(Intent(context, UpdateInstallActivity::class.java))
                        else n.toolId?.let(::open)
                    }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (n.id == "update") Icons.Rounded.SystemUpdate else Icons.Rounded.Lightbulb, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.width(12.dp))
                Text(n.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(n.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
        if (!allNudges && nudges.size > 1) Text(
            "${nudges.size - 1} more suggestion" + if (nudges.size > 2) "s" else "", Modifier.clip(RoundedCornerShape(8.dp)).clickable { allNudges = true }.padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun Glance(modifier: Modifier, icon: ImageVector, label: String, value: String, detail: String, ring: Float? = null, small: Boolean = false, cornerIcon: ImageVector? = null, cornerLabel: String = "Copy", onCorner: () -> Unit = {}, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(
        modifier.width(150.dp).height(132.dp).pressScale(0.95f).clip(RoundedCornerShape(22.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                ring?.let { r -> Canvas(Modifier.size(30.dp)) { drawArc(track, -90f, 360f, false, style = Stroke(3.dp.toPx())); drawArc(primary, -90f, 360f * r.coerceIn(0f, 1f), false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) } }
                Icon(icon, null, Modifier.size(if (ring != null) 16.dp else 22.dp), tint = primary)
            }
            Spacer(Modifier.width(8.dp))
            // The label has the whole row (the corner button sits by the value), so "Battery" is never cut to "Batte".
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f, fill = false), style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (cornerIcon != null) { Spacer(Modifier.weight(1f)); Icon(cornerIcon, cornerLabel, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).clickable { onCorner() }.padding(3.dp), tint = primary) }
            }
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Back to the drive, first thing on Home: while the dash cam records, after it stopped without Stop (Android closed the app, or it
 * crashed), or while your car is connected. One big button; Resume also starts the dash cam again.
 */
@Composable
private fun DriveResumeCard(tick: Int, onOpen: (withCam: Boolean) -> Unit) {
    val context = LocalContext.current
    val car by app.ultimate.drive.DriveSignal.car.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(false) }
    val now = remember(tick) { System.currentTimeMillis() }
    val card = remember(tick, car, hidden) {
        if (hidden) null else app.ultimate.drive.DriveResume.card(app.ultimate.drive.DriveSignal.dashLive, app.ultimate.drive.DriveSignal.dashInterrupted(context, now), car?.name, car != null, now)
    } ?: return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).glassFill(MaterialTheme.colorScheme.primaryContainer).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.DirectionsCar, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(card.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button({ if (card.withCam) app.ultimate.drive.DriveSignal.forgetInterrupted(context); onOpen(card.withCam) }, Modifier.weight(1f).height(52.dp)) { Text(card.button, maxLines = 1) }
            if (card.kind != app.ultimate.drive.DriveResume.Kind.Recording) TextButton({ if (card.withCam) app.ultimate.drive.DriveSignal.forgetInterrupted(context); hidden = true }) { Text("Not now") }
        }
    }
}

/** The computer link, one tap from Home: off, on and waiting, or connected (with which browser). */
@Composable
internal fun ComputerCard(app: UltimateApp) {
    val server = app.sendServer
    val state by server.state.collectAsStateWithLifecycle()
    val visitors by server.visitors.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Re-checked every few seconds, so a computer that closed the page stops showing as connected.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.running) { while (state.running) { delay(5_000); now = System.currentTimeMillis() } }
    val live = visitors.firstOrNull { now - it.lastSeen < 20_000 }
    val pulse = if (motionOn()) rememberInfiniteTransition(label = "link").animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dot").value else 1f
    val bg = when { live != null -> MaterialTheme.colorScheme.primaryContainer; state.running -> MaterialTheme.colorScheme.secondaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerLow }
    Row(
        Modifier.fillMaxWidth().pressScale(0.98f).clip(RoundedCornerShape(24.dp)).background(bg)
            .clickable { app.tools.firstOrNull { it.id == "send" }?.let { app.shell.open(it) } }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Computer, null, tint = MaterialTheme.colorScheme.primary)
            if (state.running) Canvas(Modifier.size(44.dp)) { drawCircle(Color(0xFF2E9E5B).copy(alpha = pulse), 5.dp.toPx(), Offset(size.width - 6.dp.toPx(), 6.dp.toPx())) }
        }
        Spacer(Modifier.width(14.dp))
        AnimatedContent(Triple(state.running, state.address, live?.label), Modifier.weight(1f), label = "link") { (on, address, who) ->
            Column {
                Text(
                    when { who != null -> "$who is connected"; on -> "Ready for your computer"; else -> "Use this phone from your computer" },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                )
                Text(
                    when { on && address != null -> address.removePrefix("http://"); else -> "Files, clipboard, notifications and camera in your browser" },
                    style = MaterialTheme.typography.bodySmall, fontFamily = if (on) FontFamily.Monospace else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!state.running) Button({ server.start(); app.insights.count("home.link.on") }) { Text("Turn on") }
        else if (live == null) TextButton({ state.address?.let { copyText(context, "Address", it) } }) { Text("Copy") }
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
}

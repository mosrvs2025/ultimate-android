package app.ultimate.launcher

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.health.ActivityLoaded
import app.ultimate.health.ActivityMath
import app.ultimate.health.ActivityRings
import app.ultimate.health.CheckInMode
import app.ultimate.health.HeartBrief
import app.ultimate.health.HeartGlance
import app.ultimate.health.HeartWords
import app.ultimate.health.JournalEntry
import app.ultimate.health.JournalWriteResult
import app.ultimate.health.MindCheck
import app.ultimate.health.YouJournalMath
import app.ultimate.home.YouTarget
import app.ultimate.core.motionOn
import app.ultimate.core.pressScale
import app.ultimate.core.rememberLightTick
import app.ultimate.mesh.CamNodes
import app.ultimate.mesh.MeshDevices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Small cards on the home screen that show something from Ultimate: today's activity rings, your heart rate, and the cameras your own
 * devices are sharing. Every one is off until you switch it on (Settings, Home screen), draws in the look you are wearing, and a tap
 * opens the matching page of Ultimate. They only read what Ultimate already may read: the launcher never asks for permission, so a card
 * without it says so and a tap goes where it can be allowed.
 */
enum class HomeCard(val label: String, val sub: String) {
    Activity("Activity", "Your rings, steps and how the day is going against your usual"),
    Heart("Heart", "Your latest heart rate and resting rate, from Health Connect"),
    Cameras("Cameras", "Which of your own devices are sharing a camera right now"),
    Battery("Battery", "Battery level and measured drain; tap for Tune, with Android's battery usage one tap away"),
    Devices("Devices", "Your other devices on Octopus Mesh: battery, distance and camera, with their flashlight and ringer one tap away"),
    You("You", "Mood, quick check-in and Chakra for your private health journal"),
    Schedule("Schedule", "When work starts and ends today, and what's next, from your phone's calendar"),
}

/** What the Schedule card has: whether the calendar may be read, today's and tomorrow's events, and what counts as work. */
data class ScheduleGlance(val allowed: Boolean, val events: List<app.ultimate.schedule.CalEvent>, val rule: app.ultimate.schedule.WorkRule)

/** What the You Today card shows on the home screen (never dial, chakra, tag or note values). */
data class YouGlance(val todayCount: Int, val latestMoodIndex: Int?)

/** What the Battery card shows: the latest reading from the shared battery log and the latest measured drain. */
data class BatteryGlance(val levelPct: Int?, val charging: Boolean?, val latest: app.ultimate.battery.DrainResult, val readingAtMs: Long = 0L)

/** What a card has to show, kept in memory only. */
data class CardData(
    val activity: ActivityLoaded? = null,
    val heart: HeartGlance.Result? = null,
    val cameras: List<CamNodes.Node> = emptyList(),
    val at: Long = 0,
    val battery: BatteryGlance? = null,
    val you: YouGlance? = null,
    val schedule: ScheduleGlance? = null,
)

/** Pure parts of the cards: what each one says, and the setting's storage. Tested without a phone. */
object HomeCards {
    fun encode(cards: Set<HomeCard>): String = HomeCard.entries.filter { it in cards }.joinToString(",") { it.name }
    fun decode(text: String?): Set<HomeCard> = text.orEmpty().split(',').mapNotNull { n -> HomeCard.entries.firstOrNull { it.name == n.trim() } }.toSet()

    /** The tool (and, for the Timeline, the tab) a card's tap opens. */
    fun target(card: HomeCard, needsPermission: Boolean = false): Pair<String, String?> = when (card) {
        HomeCard.Activity -> "timeline" to "activity"
        HomeCard.Heart -> "health" to null
        HomeCard.Cameras -> "mesh" to null
        HomeCard.Battery -> "tune" to null
        HomeCard.Devices -> "mesh" to null
        HomeCard.You -> YouTarget.TOOL_ID to YouTarget.CheckIn.source
        HomeCard.Schedule -> "schedule" to null
    }

    /** Whether this edition has Octopus Mesh (and so the Devices card). */
    val meshHere: Boolean get() = runCatching { app.ultimate.BuildConfig.FLAVOR == "ultimateplus" }.getOrDefault(false)

    /** The cards this edition can show, in order. */
    fun offered(mesh: Boolean = meshHere): List<HomeCard> = HomeCard.entries.filter { mesh || it != HomeCard.Devices }

    /**
     * Headline for the home screen You card (visible in Recents; not FLAG_SECURE).
     * Shows only today's mood (as in 2.62.0) or a neutral "Checked in today" — never dial, chakra, tag or note values.
     */
    fun youHeadline(latestMoodIndex: Int?, todayCount: Int): String = when {
        latestMoodIndex != null -> {
            val (emoji, name) = MindCheck.MOODS[latestMoodIndex.coerceIn(0, MindCheck.MOODS.lastIndex)]
            "$emoji $name today"
        }
        todayCount > 0 -> "Checked in today"
        else -> "How do you feel?"
    }

    /** "64%", "64% · charging", or "Battery" when Android reported no level (never "0%"). */
    fun batteryTitle(g: BatteryGlance): String = g.levelPct?.let { "$it%" + if (g.charging == true) " \u00b7 charging" else "" } ?: "Battery"

    /** The drain line under it, held to the same 30 min / 2 % rule as Tune. */
    fun batteryDetail(g: BatteryGlance): String = when (val r = g.latest) {
        is app.ultimate.battery.DrainResult.Rate -> "using about ${String.format(java.util.Locale.US, "%.1f", r.pctPerHour)} %/h on battery"
        is app.ultimate.battery.DrainResult.TooLittleChange -> "too little change yet to measure drain"
        app.ultimate.battery.DrainResult.Unavailable -> if (g.charging == true) "drain is measured once it's off the charger" else "drain unavailable until there are more readings"
    }

    /** "Kitchen camera" for one, "3 cameras" for more; null with none. */
    fun cameraTitle(nodes: List<CamNodes.Node>): String? = when (nodes.size) {
        0 -> null
        1 -> "${nodes[0].name.ifBlank { "A device" }} camera"
        else -> "${nodes.size} cameras"
    }

    /** The line under it: who is sharing (names for a few, "sharing now" for one) and how many are being watched from this phone. */
    fun cameraDetail(nodes: List<CamNodes.Node>): String {
        val who = if (nodes.size == 1) "sharing now" else nodes.map { it.name.ifBlank { "A device" } }.let { n -> if (n.size <= 3) n.joinToString(", ") else n.take(2).joinToString(", ") + " and ${n.size - 2} more" }
        val w = watching(nodes)
        return if (w > 0) "$who \u00b7 watching ${if (w == nodes.size && nodes.size > 1) "all" else w.toString()}" else who
    }

    /** A short pace line for a small card: , "on your usual pace". Null with no usual to compare to. */
    fun paceShort(p: ActivityMath.Pace?): String? {
        p ?: return null
        val gap = Math.round(p.ahead / 100.0) * 100
        return when {
            gap == 0L || ActivityMath.onPace(p) -> "on your usual pace"
            gap > 0 -> "+%,d vs usual".format(gap)
            else -> "\u2212%,d vs usual".format(-gap)
        }
    }

    /** Whether any of the cameras is being watched from this phone right now. */
    fun watching(nodes: List<CamNodes.Node>) = nodes.count { it.viewing }

    fun minuteOfDay(ms: Long, zone: ZoneId = ZoneId.systemDefault()): Int = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }
}

@Composable
private fun CardShell(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(look.fg.copy(alpha = 0.06f)).border(BorderStroke(1.dp, look.pulse.copy(alpha = 0.34f)), shape).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = if (slim()) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

/** Home is short of room, so a card is only its first line. */
@Composable private fun slim() = (LocalHomeRoom.current?.level ?: 0) >= RoomMath.CARDS

/** The cards you switched on, one under the other. A card with nothing to say (no cameras sharing) isn't drawn at all. */
@Composable
internal fun HomeCardsBlock(cards: Set<HomeCard>, data: CardData, nowMs: Long, onOpen: (tool: String, source: String?) -> Unit) {
    if (cards.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (HomeCard.Activity in cards) ActivityCard(data.activity, onOpen)
        if (HomeCard.Heart in cards) HeartCard(data.heart, nowMs, onOpen)
        if (HomeCard.Cameras in cards) CamerasCard(data.cameras, onOpen)
        if (HomeCard.Battery in cards) BatteryCard(data.battery, onOpen)
        if (HomeCard.Devices in cards && HomeCards.meshHere) DevicesCard(onOpen)
        if (HomeCard.You in cards) YouCard(data.you, onOpen)
        if (HomeCard.Schedule in cards) ScheduleCard(data.schedule, nowMs, onOpen)
    }
}

/** One card, by itself: what the Today page of Desktop draws for each card you placed there. */
@Composable
internal fun HomeCardView(card: HomeCard, data: CardData, nowMs: Long, onOpen: (tool: String, source: String?) -> Unit) {
    // On the Today page a card always takes its place: one with nothing to show yet says so, instead of leaving a gap.
    @Composable fun waiting(line: String) {
        val look = LocalLook.current
        val (tool, source) = HomeCards.target(card)
        CardShell({ onOpen(tool, source) }) {
            Column {
                Text(card.label, color = look.fg, fontSize = 16.sp, fontFamily = look.face)
                Text(line, color = look.dim, fontSize = 13.sp, fontFamily = look.face)
            }
        }
    }
    when (card) {
        HomeCard.Activity -> if (data.activity == null) waiting("Loading\u2026") else ActivityCard(data.activity, onOpen)
        HomeCard.Heart -> if (data.heart == null) waiting("Loading\u2026") else HeartCard(data.heart, nowMs, onOpen)
        HomeCard.Cameras -> if (data.cameras.isEmpty()) waiting("None of your devices is sharing a camera right now") else CamerasCard(data.cameras, onOpen)
        HomeCard.Battery -> if (data.battery == null) waiting("Loading\u2026") else BatteryCard(data.battery, onOpen)
        HomeCard.Devices -> DevicesCard(onOpen)
        HomeCard.You -> YouCard(data.you, onOpen)
        HomeCard.Schedule -> if (data.schedule == null) waiting("Loading\u2026") else ScheduleCard(data.schedule, nowMs, onOpen)
    }
}

/**
 * Your other devices on Octopus Mesh, live: a line each (camera, battery, how far), the flashlight and the ringer right there, and a tap
 * on a device opens everything else you can do with it. It only shows what the mesh already knows, and does nothing until you tap.
 */
@Composable
private fun DevicesCard(onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val preview = LocalHomePreview.current
    val all by app.ultimate.mesh.MeshDevices.devices.collectAsState()
    val running by app.ultimate.mesh.MeshDevices.running.collectAsState()
    val list = if (preview && all.isEmpty()) emptyList() else app.ultimate.mesh.MeshDevices.forCard(all)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.fg.copy(alpha = 0.06f)).border(BorderStroke(1.dp, look.pulse.copy(alpha = 0.34f)), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen("mesh", null) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Devices, null, tint = th.a, modifier = Modifier.size(22.dp))
            Text("  My devices", color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, modifier = Modifier.weight(1f))
            if (all.size > list.size) Text("+${all.size - list.size} more", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
        }
        when {
            !running && all.isEmpty() -> Text("Octopus Mesh is off. Tap to start it and see your other devices here.", color = look.dim, fontSize = 13.sp, fontFamily = look.face,
                modifier = Modifier.clickable { onOpen("mesh", null) })
            list.isEmpty() -> Text("No other devices yet. Pair one in Octopus Mesh.", color = look.dim, fontSize = 13.sp, fontFamily = look.face,
                modifier = Modifier.clickable { onOpen("mesh", null) })
            else -> list.forEach { d -> DeviceRowHome(d, onOpen) }
        }
    }
}

@Composable
private fun DeviceRowHome(d: app.ultimate.mesh.MeshDevices.Device, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val M = MeshDevices
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open ${d.name}") { onOpen("mesh", M.hubSource(d.id)) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (d.online) th.a else look.dim.copy(alpha = 0.5f)))
        Column(Modifier.weight(1f)) {
            Text(d.name, color = if (d.online) look.fg else look.dim, fontSize = 15.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.line, color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Flashlight and ringer only where that device lends itself and can be reached; anything else is in its hub, a tap away.
        if (d.online && d.lends) {
            DeviceButton(if (d.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (d.torchOn) "Turn off ${d.name}'s flashlight" else "Turn on ${d.name}'s flashlight", d.torchOn, Color(0xFFFFC107)) {
                M.act(d.id, if (d.torchOn) MeshDevices.Action.TorchOff else MeshDevices.Action.TorchOn)
            }
            DeviceButton(Icons.Rounded.NotificationsActive, if (d.ringing) "Stop ringing ${d.name}" else "Ring ${d.name}", d.ringing, Color(0xFFFF7043)) {
                M.act(d.id, if (d.ringing) MeshDevices.Action.StopRinging else MeshDevices.Action.Ring)
            }
        }
        if (d.online && d.camOn) DeviceButton(Icons.Rounded.Videocam, "Watch ${d.name}'s camera", false, th.a) { onOpen("mesh", M.hubSource(d.id)) }
    }
}

@Composable
private fun DeviceButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, lit: Boolean, litColor: Color, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (lit) litColor.copy(alpha = 0.3f) else look.fg.copy(alpha = 0.08f)).clickable(onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (lit) litColor else look.fg.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ActivityCard(d: ActivityLoaded?, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val (tool, source) = HomeCards.target(HomeCard.Activity)
    val day = d?.day
    if (d == null) return
    if (day == null) {
        CardShell({ onOpen(tool, source) }) {
            Column {
                Text("Activity", color = look.fg, fontSize = 16.sp, fontFamily = look.face)
                Text(if (d.status == ActivityLoaded.Status.NeedsPermission) "Tap to allow steps in Ultimate" else "Health Connect isn't available", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
            }
        }
        return
    }
    val (s, a, k) = day.rings(d.goals)
    CardShell({ onOpen(tool, source) }) {
        val slim = slim()
        ActivityRings(s, a, k, Modifier.size(if (slim) 30.dp else 56.dp), stroke = if (slim) 3.dp else 6.dp)
        Column(Modifier.weight(1f)) {
            Text("%,d steps".format(day.steps), color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = day.activeMin?.let { "${ActivityMath.minutesWords(it)} active" } ?: day.activeKcal?.let { "${"%,d".format(it.roundToInt())} Cal" } ?: day.metres?.let { ActivityMath.distance(it, d.miles) }.orEmpty()
            if (line.isNotBlank() && !slim) Text(line, color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!slim) HomeCards.paceShort(day.pace)?.let { Text(it, color = th.a, fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun HeartCard(r: HeartGlance.Result?, nowMs: Long, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val (tool, source) = HomeCards.target(HomeCard.Heart)
    if (r == null) return
    val (title, detail) = when (r) {
        is HeartGlance.Result.Ready -> (HeartWords.headline(r.brief, nowMs) ?: "No readings yet") to HeartWords.detail(r.brief, nowMs, range = false)
        HeartGlance.Result.NeedsPermission -> "Heart" to "Tap to allow heart rate in Ultimate"
        HeartGlance.Result.Empty -> "Heart" to "Nothing in Health Connect yet. Check that your watch is syncing"
        HeartGlance.Result.Unavailable -> "Heart" to "Health Connect isn't available"
    }
    CardShell({ onOpen(tool, source) }) {
        Icon(Icons.Rounded.Favorite, null, tint = th.a, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CamerasCard(nodes: List<CamNodes.Node>, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val title = HomeCards.cameraTitle(nodes) ?: return
    val (tool, source) = HomeCards.target(HomeCard.Cameras)
    CardShell({ onOpen(tool, source) }) {
        Icon(Icons.Rounded.Videocam, null, tint = th.a, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(HomeCards.cameraDetail(nodes), color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}


@Composable
private fun BatteryCard(g: BatteryGlance?, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    if (g == null) return
    val (tool, source) = HomeCards.target(HomeCard.Battery)
    val context = androidx.compose.ui.platform.LocalContext.current
    CardShell({ onOpen(tool, source) }) {
        Icon(if (g.charging == true) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd, null, tint = th.a, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
            Text(HomeCards.batteryTitle(g), color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(HomeCards.batteryDetail(g), color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // Android's own battery usage screen, one tap from home; the rest of the card opens Tune.
        Text("Usage", color = th.a, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { app.ultimate.battery.BatterySettings.openBatteryUsage(context) }.padding(horizontal = 8.dp, vertical = 6.dp))
    }
}

@Composable
private fun YouCard(g: YouGlance?, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val preview = LocalHomePreview.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val (tool, source) = HomeCards.target(HomeCard.You)
    val tick = rememberLightTick()
    @Composable fun ChakraButton() {
        Text("Chakra", color = th.a, fontWeight = FontWeight.Medium, fontFamily = look.face,
            modifier = (if (motionOn()) Modifier.pressScale() else Modifier)
                .clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open Chakra") {
                    tick()
                    onOpen(tool, YouTarget.Chakra.source)
                }.padding(horizontal = 6.dp, vertical = 12.dp))
    }
    if ((context.applicationContext as? UltimateApp)?.youLock?.locked == true) {
        CardShell({ onOpen(tool, source) }) {
            Text("Unlock You", color = look.fg, modifier = Modifier.weight(1f))
            ChakraButton()
        }
        return
    }
    var localMood by remember(g) { mutableStateOf(g?.latestMoodIndex) }
    var localCount by remember(g) { mutableStateOf(g?.todayCount ?: 0) }

    CardShell({ onOpen(tool, source) }) {
        ChakraButton()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val moodIdx = localMood
            val headline = HomeCards.youHeadline(moodIdx, localCount)
            if (moodIdx != null || localCount > 0) {
                Text(headline, color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (localCount > 1) "$localCount check-ins today · tap for You" else "Tap for full check-in",
                    color = look.dim,
                    fontSize = 12.sp,
                    fontFamily = look.face,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(headline, color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1)
                Text("One-tap mood or tap for 4 dials", color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1)
            }
        }
        if (localMood == null && localCount == 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                MindCheck.MOODS.forEachIndexed { i, (emoji, name) ->
                    Text(
                        emoji,
                        fontSize = 20.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !preview, onClickLabel = "Log mood $name") {
                                val uApp = context.applicationContext as? UltimateApp ?: return@clickable
                                localMood = i
                                localCount = 1
                                scope.launch {
                                    val today = LocalDate.now().toEpochDay()
                                    val entry = JournalEntry(
                                        id = uApp.youJournal.newId(),
                                        day = today,
                                        atMs = System.currentTimeMillis(),
                                        mode = CheckInMode.QuickMood,
                                        legacyMoodIndex = i,
                                        emotional = YouJournalMath.moodIndexToEmotional(i),
                                    )
                                    val res = withContext(Dispatchers.IO) { uApp.youJournal.upsert(entry) }
                                    // Rules still hear the mood even if the journal could not save it (as in 2.62.0).
                                    uApp.senses.publish(YouJournalMath.moodSignal(i))
                                    if (res !is JournalWriteResult.Ok) {
                                        localMood = null
                                        localCount = 0
                                    }
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        } else {
            Text("Check in", color = th.a, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
        }
    }
}

/** When work starts and ends today (or what's next), and up to two more things coming up today. A tap opens Schedule. */
@Composable
private fun ScheduleCard(g: ScheduleGlance?, nowMs: Long, onOpen: (String, String?) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    if (g == null) return
    val (tool, source) = HomeCards.target(HomeCard.Schedule)
    val context = androidx.compose.ui.platform.LocalContext.current
    val h24 = android.text.format.DateFormat.is24HourFormat(context)
    val zone = ZoneId.systemDefault()
    val now = if (nowMs > 0) nowMs else System.currentTimeMillis()
    val shift = if (app.ultimate.BuildConfig.HAS_ORB) app.ultimate.shift.Shifts.get(context).now.collectAsStateWithLifecycle().value else null
    CardShell({ if (shift != null) onOpen("shift", null) else onOpen(tool, source) }) {
        Icon(Icons.Rounded.CalendarMonth, null, tint = th.a, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
            if (!g.allowed) {
                Text("Schedule", color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                Text("Tap to show your work hours from your calendar", color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 2, overflow = TextOverflow.Ellipsis)
                return@Column
            }
            val h = app.ultimate.schedule.ScheduleMath.headline(g.events, g.rule, now, zone, h24)
            Text(h.title, color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(h.detail, color = if (h is app.ultimate.schedule.ScheduleMath.Headline.AtWork || h is app.ultimate.schedule.ScheduleMath.Headline.WorkLater) th.a else look.dim,
                fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (shift != null) Text("${shift.job ?: "Shift on"} \u00b7 ${app.ultimate.shift.ShiftMath.num(shift.steps)} steps", color = th.a, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Other things still to come today (work is already in the headline).
            app.ultimate.schedule.ScheduleMath.upcoming(g.events, now, zone, 6)
                .filter { !app.ultimate.schedule.ScheduleMath.isWork(it, g.rule) && !h.title.endsWith(it.title.ifBlank { "Busy" }) }.take(2).forEach { e ->
                    val t = if (e.allDay) "All day" else app.ultimate.schedule.ScheduleMath.time(e.startMs, zone, h24)
                    Text("$t  ${e.title.ifBlank { "Busy" }}", color = look.dim, fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
        }
    }
}

package app.ultimate.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.provider.AlarmClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import app.ultimate.drive.RoadStore
import app.ultimate.drive.TripText
import app.ultimate.schedule.ScheduleMath
import app.ultimate.schedule.ScheduleReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the dial beside your favourites can hold. */
enum class SideFace(val label: String, val sub: String) {
    Note("Note", "Your last note. Tap to write."),
    Next("Next up", "What's next on your calendar. Tap to open the month."),
    Battery("Battery", "How full it is, and when it will be charged."),
    Torch("Torch", "Tap for the flashlight."),
    Timer("Timer", "Tap to set one in your clock app."),
    Record("Record", "Voice, video or your screen."),
    Drive("Last drive", "How far and how long. Only if you keep trips."),
    ;

    companion object {
        /** Stored by name; "-" is none, so switching everything off is kept. */
        fun encode(s: Set<SideFace>) = if (s.isEmpty()) "-" else entries.filter { it in s }.joinToString(",") { it.name }
        fun decode(text: String): Set<SideFace> = text.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.trim() } }.toSet()
    }
}

/** Where each card on the wheel is: [d] is how many cards from the front. Pure. */
object DialMath {
    /** Degrees between two cards on the wheel. */
    const val STEP = 52f
    fun angle(d: Float) = d * STEP
    /** Up or down from the middle, as a part of the wheel's radius. */
    fun y(d: Float) = sin(angle(d).coerceIn(-90f, 90f) * PI.toFloat() / 180f)
    fun front(d: Float) = cos(angle(d).coerceIn(-90f, 90f) * PI.toFloat() / 180f)
    fun scale(d: Float) = 0.62f + 0.38f * front(d)
    /** Full in front, half gone beside it, and all the way gone before it is taken away, so a card never just stops being there. */
    fun alpha(d: Float) = front(d) * (1f - ((abs(d) - 1f) / (GONE - 1f)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) })
    /** How many cards from the front there is nothing left to see. */
    const val GONE = 1.6f
    fun seen(d: Float) = abs(d) < GONE

    /** How far a card has folded round the edge it shares with the front one: none at rest, most of the way between two cards. */
    fun fold(d: Float) = abs(d).coerceAtMost(1f).let { 4f * it * (1f - it) }
    /** Its lean in degrees. At rest it follows the wheel; on the way it folds like the side of a box, and never so far that it is seen edge-on. */
    fun lean(d: Float) = -(angle(d) * 0.75f).let { it + (90f * d - it) * fold(d) * 0.9f }
    /** The height in the card it leans about: its middle at rest, the shared edge while it folds. */
    fun hinge(d: Float) = 0.5f + (if (d < 0f) 0.5f else -0.5f) * fold(d)
    /** Past an end it gives a little, less and less, and is let go of softly. */
    fun pull(to: Float, n: Int): Float {
        val end = (n - 1).coerceAtLeast(0).toFloat()
        return when { to < 0f -> -give(-to); to > end -> end + give(to - end); else -> to }
    }
    private fun give(x: Float) = 0.45f * x / (x + 0.45f)

    /** Where it comes to rest: flung on by its speed (cards a second), at most three further, always on a card. With [loops] off, never past an end. */
    fun rest(at: Float, speed: Float, n: Int, loops: Boolean): Int {
        val to = (at + (speed * 0.10f).coerceIn(-3f, 3f)).roundToInt()
        return if (loops) to else to.coerceIn(0, (n - 1).coerceAtLeast(0))
    }
}

/** What the dial's cards say, all from this phone. Null is unknown (its card says what a tap does, or isn't there). */
internal data class SideFacts(
    val note: String? = null, val next: Pair<String, String>? = null, val calendar: Boolean = false,
    val battery: Int? = null, val charging: Boolean = false, val torch: Boolean? = null, val drive: Pair<String, String>? = null,
)

internal data class SideCard(val face: SideFace, val icon: ImageVector, val title: String, val line: String, val lit: Boolean = false)

internal object SideCards {
    /** [driving]: in the car the Drive card is there even without a drive to show. */
    fun build(want: Set<SideFace>, f: SideFacts, driving: Boolean = false): List<SideCard> = SideFace.entries.filter { it in want }.mapNotNull { face ->
        when (face) {
            SideFace.Note -> SideCard(face, Icons.Rounded.EditNote, f.note?.takeIf { it.isNotBlank() } ?: "Write a note", if (f.note.isNullOrBlank()) "" else "Note")
            SideFace.Next -> SideCard(face, Icons.Rounded.CalendarToday, f.next?.first ?: if (f.calendar) "Nothing next" else "Your day", f.next?.second ?: if (f.calendar) "Today" else "Tap to see it")
            SideFace.Battery -> f.battery?.let { SideCard(face, Icons.Rounded.BatteryStd, "$it%", if (f.charging) "Charging" else "Battery", f.charging) }
            SideFace.Torch -> f.torch?.let { SideCard(face, Icons.Rounded.FlashlightOn, "Torch", if (it) "On" else "Off", it) }
            SideFace.Timer -> SideCard(face, Icons.Rounded.Timer, "Timer", "Set one")
            SideFace.Record -> SideCard(face, Icons.Rounded.Mic, "Record", "Voice or video")
            SideFace.Drive -> if (driving) SideCard(face, Icons.Rounded.DirectionsCar, "Drive mode", "", lit = true) else f.drive?.let { SideCard(face, Icons.Rounded.DirectionsCar, it.first, it.second) }
        }
    }
}

/** Reads what the dial shows while home is on screen: the calendar and the last trip once a minute, battery and torch when they change. */
@Composable
internal fun rememberSideFacts(repo: LauncherRepo, want: Set<SideFace>, homePresses: Int): SideFacts {
    repo.sideFixed?.let { return it }
    val context = LocalContext.current.applicationContext
    val notes by HomeNotes.get(context).all.collectAsState()
    val owner = LocalLifecycleOwner.current
    var facts by remember { mutableStateOf(SideFacts()) }
    LaunchedEffect(owner, want, homePresses) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val read = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis(); val zone = ZoneId.systemDefault()
                    val events = if (SideFace.Next in want) runCatching { ScheduleReader.events(context, now, zone) }.getOrNull() else null
                    val h24 = android.text.format.DateFormat.is24HourFormat(context)
                    val next = events?.let { e -> ScheduleMath.upcoming(e.filter { !it.allDay }, now, zone, 1).firstOrNull() }
                    val trip = if (SideFace.Drive in want) RoadStore.trips(context).maxByOrNull { it.endMs } else null
                    Triple(events != null, next?.let { it.title.ifBlank { "Busy" } to if (it.startMs <= now) "until ${ScheduleMath.time(it.endMs, zone, h24)}" else ScheduleMath.time(it.startMs, zone, h24) },
                        trip?.let { TripText.distance(it.distanceM, RoadStore.mph(context)) to "Last drive, ${TripText.duration(it.endMs - it.startMs)}" })
                }
                facts = facts.copy(calendar = read.first, next = read.second, drive = read.third)
                delay(60_000)
            }
        }
    }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val battery = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
                    facts = facts.copy(battery = if (level < 0) null else level * 100 / scale, charging = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
                }
            }
            val cameras = context.getSystemService(CameraManager::class.java)
            val torch = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, on: Boolean) { if (id == flash(cameras)) facts = facts.copy(torch = on) }
                override fun onTorchModeUnavailable(id: String) { if (id == flash(cameras)) facts = facts.copy(torch = null) }
            }
            runCatching { androidx.core.content.ContextCompat.registerReceiver(context, battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
            runCatching { cameras.registerTorchCallback(torch, android.os.Handler(android.os.Looper.getMainLooper())) }
            try { kotlinx.coroutines.awaitCancellation() } finally { runCatching { context.unregisterReceiver(battery) }; runCatching { cameras.unregisterTorchCallback(torch) } }
        }
    }
    return facts.copy(note = notes.firstOrNull()?.title)
}

private fun flash(m: CameraManager?): String? = runCatching { m?.cameraIdList?.firstOrNull { m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull()

/** Carries out a tap on a card that acts by itself; false for the ones the home screen opens. */
internal fun runSide(context: Context, card: SideCard): Boolean = when (card.face) {
    SideFace.Torch -> { runCatching { context.getSystemService(CameraManager::class.java).let { m -> flash(m)?.let { m.setTorchMode(it, !card.lit) } } }; true }
    SideFace.Timer -> { runCatching { context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { openClock(context) }; true }
    else -> false
}

/**
 * A wheel of small cards in the room beside your favourites. Turn it with a thumb: it clicks from card to card, spins on when flung, and the one
 * in front is what a tap does. A tap on the one above or below brings it round. Holding opens the choice of cards.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SideDial(cards: List<SideCard>, start: SideFace?, onRest: (SideFace) -> Unit, onOpen: (SideCard) -> Unit, onChoose: () -> Unit, modifier: Modifier = Modifier, lead: SideFace? = null) {
    if (cards.isEmpty()) return
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val motion = motionOn()
    val n = cards.size
    // Fewer than three would meet themselves coming round.
    val loops = n >= 3
    val pos = remember { Animatable(cards.indexOfFirst { it.face == start }.coerceAtLeast(0).toFloat()) }
    val cardsNow by rememberUpdatedState(cards); val restNow by rememberUpdatedState(onRest)
    // A card that comes or goes (the torch, a drive) keeps the one you were on in front.
    var front by remember { mutableStateOf(cards[pos.value.roundToInt().coerceIn(0, n - 1)].face) }
    LaunchedEffect(cards.map { it.face }) { val i = cards.indexOfFirst { it.face == front }; if (i >= 0 && !pos.isRunning && cards[Math.floorMod(pos.value.roundToInt(), n)].face != front) pos.snapTo(i.toFloat()) }
    val dialDensity = LocalDensity.current
    var tall by remember { mutableStateOf(0) }
    // In a low space the wheel is smaller, so the cards above and below still fit.
    val radius = with(dialDensity) { val full = 104.dp.toPx(); if (tall == 0) full else ((tall / 2f - 36.dp.toPx()) / DialMath.y(1f)).coerceIn(60.dp.toPx(), full) }
    val perCard = with(dialDensity) { 74.dp.toPx() }
    val tilt = LocalTilt.current
    // The home that adapts turns it to a card, and back to the one you had when it is over. Turning it yourself always wins, and only that is remembered.
    var mine by remember { mutableStateOf<SideFace?>(null) }
    fun turnTo(i: Int, keep: Boolean = true) { front = cardsNow[Math.floorMod(i, cardsNow.size)].face; if (keep) { restNow(front); mine = null }; scope.launch { if (motion) pos.animateTo(i.toFloat(), spring(0.62f, Spring.StiffnessMediumLow)) else pos.snapTo(i.toFloat()) } }
    LaunchedEffect(lead, cards.any { it.face == lead }) {
        val to = lead ?: mine
        mine = if (lead != null) mine ?: front else null
        val here = pos.value.roundToInt(); val i = cardsNow.indexOfFirst { it.face == to }
        if (i < 0 || cardsNow[Math.floorMod(here, cardsNow.size)].face == to) return@LaunchedEffect
        // The short way round.
        val by = Math.floorMod(i - here, cardsNow.size).let { if (loops && it > cardsNow.size / 2) it - cardsNow.size else it }
        turnTo(if (loops) here + by else i, keep = false)
    }
    // Only a card coming to the front, or one coming or going, composes anything; the turning itself is drawing alone.
    val at by remember { derivedStateOf { pos.value.roundToInt() } }
    val round by remember(n, loops) { derivedStateOf { val p = pos.value; (p.roundToInt() - 2..p.roundToInt() + 2).filter { (loops || it in 0 until n) && DialMath.seen(it - p) } } }
    LaunchedEffect(at) { if (pos.isRunning || abs(pos.value - at) > 0.01f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val shown = cards[Math.floorMod(at, n)]
    var held by remember { mutableStateOf(0f) }
    Box(modifier.fillMaxSize().onSizeChanged { tall = it.height }.floats(tilt, 5.dp)
        .semantics {
            contentDescription = "Dial, on ${shown.face.label}: ${shown.title}. Swipe up or down to turn it."
            if (n > 1) customActions = listOf(CustomAccessibilityAction("Next card") { turnTo(at + 1); true }, CustomAccessibilityAction("Card before") { turnTo(at - 1); true })
        }
        .pointerInput(loops) {
            val v = androidx.compose.ui.input.pointer.util.VelocityTracker()
            fun end(speed: Float) = turnTo(DialMath.rest(pos.value, speed, cardsNow.size, loops))
            detectVerticalDragGestures(onDragStart = { v.resetTracking(); held = pos.value }, onDragEnd = { end(-v.calculateVelocity().y / perCard) }, onDragCancel = { end(0f) }) { c, dy ->
                c.consume(); v.addPosition(c.uptimeMillis, c.position)
                held -= dy / perCard; val to = held
                scope.launch { pos.snapTo(if (loops) to else DialMath.pull(to, cardsNow.size)) }
            }
        }, contentAlignment = Alignment.Center) {
        // The glass stays where it is and the cards turn through it.
        androidx.compose.foundation.layout.Spacer(Modifier.fillMaxWidth().height(94.dp).pane(1, 24.dp))
        for (i in round) {
            val c = cards[Math.floorMod(i, n)]
            val isFront = i == at
            key(i) {
                Column(Modifier.zIndex(-abs(i - at).toFloat()).fillMaxWidth().height(94.dp).graphicsLayer {
                    val d = i - pos.value; val fold = if (motion && n > 1) DialMath.fold(d) else 0f; val wheel = DialMath.y(d) * radius; val s = DialMath.scale(d)
                    alpha = DialMath.alpha(d)
                    translationY = wheel + (d * size.height - wheel) * fold
                    scaleX = s + (1f - s) * fold; scaleY = scaleX
                    if (motion) { rotationX = if (n > 1) DialMath.lean(d) else 0f; transformOrigin = TransformOrigin(0.5f, DialMath.hinge(d)) }
                    cameraDistance = 14f * dialDensity.density
                }.clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(th.a.copy(alpha = if (c.lit) 0.55f else 0.20f), th.b.copy(alpha = if (c.lit) 0.35f else 0.08f))))
                    .border(1.dp, th.a.copy(alpha = if (isFront) 0.45f else 0.2f), RoundedCornerShape(24.dp)).sheen(tilt.takeIf { isFront }, 24.dp)
                    .combinedClickable(onClickLabel = if (isFront) c.face.label else "Turn to ${c.face.label}", onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onChoose() }) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isFront) onOpen(c) else turnTo(i)
                    }.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Icon(c.icon, null, tint = if (c.lit) Color.White else th.a, modifier = Modifier.size(20.dp))
                    Column {
                        Text(c.title, color = look.fg, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = if (c.line.isEmpty() || c.face == SideFace.Note) 2 else 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                        if (c.line.isNotEmpty() && c.face != SideFace.Note) Text(c.line, color = look.dim, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                    }
                }
            }
        }
    }
}

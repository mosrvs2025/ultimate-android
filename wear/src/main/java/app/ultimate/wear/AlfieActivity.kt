package app.ultimate.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.orb.AlfieFace
import app.ultimate.orb.Body
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.BuddyMove
import app.ultimate.orb.Mood
import app.ultimate.orb.Pep
import app.ultimate.orb.Play
import app.ultimate.orb.PlayTalk
import app.ultimate.orb.Style
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Him on the watch, as the phone last said he is, and what the phone says to him. One of him: here, or there. */
internal object Alfie {
    data class Me(val look: BuddyLook = BuddyLook.Dots, val style: Style = Style(), val name: String = "Alfie")
    sealed interface Word { data object Come : Word; data object Back : Word; data object There : Word; data class Stay(val why: String) : Word; data class Say(val text: String, val mood: Mood) : Word
        /** You asked something; it is on its way. */ data object Sent : Word; /** The phone has it and he thinks. */ data object Thinks : Word; data class Told(val text: String) : Word
        /** You often ask this around now. */ data class Often(val ask: String) : Word }

    val me = MutableStateFlow(Me()); val words = MutableSharedFlow<Word>(extraBufferCapacity = 8)
    /** His page is on the screen. */ @Volatile var open = false
    private var loaded = false

    fun load(c: Context) { if (!loaded) { loaded = true; c.getSharedPreferences("alfie", Context.MODE_PRIVATE).getString("me", null)?.let { parse(it) }?.let { me.value = it } } }
    /** "alfie:me:<look>:<style>:<name>"; what this version doesn't know is left off. */
    fun parse(s: String): Me? { val p = s.split(':', limit = 5); if (p.size < 5 || p[1] != "me") return null
        return Me(BuddyLook.entries.firstOrNull { it.name == p[2] && it != BuddyLook.Plain } ?: BuddyLook.Dots, Style.decode(p[3]), p[4].trim().take(14).ifEmpty { "Alfie" }) }

    fun fromPhone(c: Context, s: String) {
        if (!s.startsWith("alfie:")) return
        val p = s.split(':', limit = 4)
        when (p.getOrNull(1)) {
            "me" -> parse(s)?.let { me.value = it; c.getSharedPreferences("alfie", Context.MODE_PRIVATE).edit().putString("me", s).apply() }
            "come" -> if (open) { words.tryEmit(Word.Come); PhoneLink(c).send("alfie:in") }
                // Thrown at a watch nobody looks at he doesn't come; sent here on purpose, he knocks.
                else if (s.endsWith(":1")) PhoneLink(c).send("alfie:no:he isn't open there") else { load(c); PhoneLink(c).send(if (knock(c)) "alfie:in" else "alfie:no:open me on the watch first") }
            "back" -> { c.getSystemService(NotificationManager::class.java).cancel(NOTE); words.tryEmit(Word.Back) }
            "there" -> words.tryEmit(Word.There)
            "stay" -> words.tryEmit(Word.Stay(s.removePrefix("alfie:stay:")))
            "hm" -> words.tryEmit(Word.Thinks)
            "often" -> s.removePrefix("alfie:often:").trim().take(80).takeIf { it.isNotEmpty() }?.let { words.tryEmit(Word.Often(it)) }
            // Something you asked for from here is finished: he says it, or taps your wrist when his page is closed.
            "made" -> s.removePrefix("alfie:made:").trim().takeIf { it.isNotEmpty() }?.let { t -> if (open) words.tryEmit(Word.Told(t)) else { load(c); if (knock(c, t)) waiting = t } }
            "told" -> words.tryEmit(Word.Told(s.removePrefix("alfie:told:")))
            "say" -> if (open) words.tryEmit(Word.Say(p.getOrNull(3).orEmpty(), Mood.entries.firstOrNull { it.name == p.getOrNull(2) } ?: Mood.Talking))
        }
    }
    private const val NOTE = 77
    /** What he came to say while his page was closed. */ @Volatile internal var waiting: String? = null
    private fun knock(c: Context, done: String? = null): Boolean {
        val nm = c.getSystemService(NotificationManager::class.java); if (!nm.areNotificationsEnabled()) return false
        nm.createNotificationChannel(NotificationChannel("alfie", "Visits", NotificationManager.IMPORTANCE_HIGH))
        val go = PendingIntent.getActivity(c, NOTE, Intent(c, AlfieActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTE, Notification.Builder(c, "alfie").setSmallIcon(R.mipmap.ic_launcher).setContentTitle(if (done != null) "${me.value.name} is done" else "${me.value.name} is here").setContentText(done ?: "Tap to see him").setStyle(done?.let { Notification.BigTextStyle().bigText(it) }).setContentIntent(go).setAutoCancel(true).build()); return true
    }
    fun seen(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(NOTE)
}

/** Play with him on your wrist. He hops over from the phone when this opens, and home again when it closes. */
class AlfieActivity : ComponentActivity() {
    private val link by lazy { PhoneLink(this) }
    /** He was thrown over to the phone from here, so closing this says nothing. */ private var there = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); Alfie.load(this)
        setContent {
            val hear = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> heard(r.data) }
            AlfiePage({ link.send(it) }, { ask { hear.launch(it) } }) { there = it }
        }
    }
    /** The watch's own voice typing is in front; he waits here meanwhile. */ private var asking = false
    private fun heard(data: Intent?) {
        asking = false; data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { Alfie.words.tryEmit(Alfie.Word.Sent); link.send("alfie:ask:" + it.take(400)) }
    }
    private fun ask(open: (Intent) -> Unit) {
        asking = true
        link.send("alfie:hear")
        runCatching { open(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Ask ${Alfie.me.value.name}")) }
            .onFailure { asking = false; Alfie.words.tryEmit(Alfie.Word.Told("This watch has no voice typing for me to use")) }
    }
    override fun onStart() { super.onStart(); Alfie.open = true; Alfie.seen(this); if (asking) return; there = false; link.send("alfie:open") }
    override fun onStop() { super.onStop(); if (asking && !isFinishing) return; Alfie.open = false; if (!there) link.send("alfie:home") }
}

private fun pepOf(c: Context): Pep { val b = c.getSystemService(BatteryManager::class.java); return Pep(b?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }, b?.isCharging == true) }

@Composable
internal fun AlfiePage(send: (String) -> Unit, onAsk: () -> Unit = {}, onAway: (Boolean) -> Unit) {
    val c = LocalContext.current; val view = LocalView.current; val u = LocalDensity.current.density; val me by Alfie.me.collectAsState(); val sky = remember { WatchSky() }
    val moves = remember { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    var away by remember { mutableStateOf(false) }; var mood by remember { mutableStateOf(Mood.Happy) }; var says by remember { mutableStateOf<String?>(null) }; var said by remember { mutableIntStateOf(0) }
    val pep = remember { pepOf(c) }; val told = remember { ArrayDeque<String>() }; val crown = remember { FocusRequester() }
    /** What you often ask around now: one tap instead of saying it. */ var often by remember { mutableStateOf<String?>(null) }
    var wind by remember { mutableFloatStateOf(0f) }; var turned by remember { mutableIntStateOf(0) }
    /** A tap: he does the trick that goes with his clothes. */
    val act = remember { app.ultimate.orb.Act() }; var tricks by remember { mutableIntStateOf(0) }; LaunchedEffect(tricks) { if (tricks > 0 && moves) act.play(me.style) }
    /** 1: sent to the phone, 2: he thinks there, 0: neither. */ var thinks by remember { mutableIntStateOf(0) }
    LaunchedEffect(thinks) { when (thinks) { 1 -> { delay(5_000); thinks = 0; says = "I can't find your phone"; mood = Mood.Dizzy; said++ }; 2 -> { delay(60_000); thinks = 0; says = "That took too long. Ask me again?"; mood = Mood.Dizzy; said++ } } }
    fun talk(text: String, m: Mood) { says = text; mood = m; said++ }
    fun play(p: Play, m: Mood) { val t = PlayTalk.line(p, 0, told, temper = me.style.temper); told.addLast(t); if (told.size > 6) told.removeFirst(); talk(t, m) }
    // At night he sleeps here too, until you wake him.
    var asleep by remember { mutableStateOf(java.time.LocalTime.now().hour.let { it >= 23 || it < 6 }) }
    /** An answer you asked for stays until you touch him; small talk goes by itself. */ var keeps by remember { mutableStateOf(false) }
    /** A long answer turns with the crown; each turn gives you the time again. */ val page = rememberScrollState(); var reads by remember { mutableIntStateOf(0) }; LaunchedEffect(said) { page.scrollTo(0) }
    LaunchedEffect(said, reads) { delay(if (keeps) 30_000L else maxOf(3_200L, (says?.length ?: 0) * 85L)); keeps = false; says = null; if (thinks == 0) mood = if (asleep) Mood.Sleepy else if (pep.vigor < 0.2f) Mood.Tired else Mood.Calm }

    WatchPage(0.35f, sky, rings = false) {
        BoxWithConstraints(Modifier.fillMaxSize().onRotaryScrollEvent { e ->
            if (keeps && says != null && page.maxValue > 0) { val was = page.value; page.dispatchRawDelta(e.verticalScrollPixels); if (page.value != was) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); reads++ }
            else if (!away) { val by = e.verticalScrollPixels / (220f * u); wind = (wind + by).coerceIn(-4f, 4f); turned++; sky.whirl(by * 2.4f); if (asleep) { asleep = false; play(Play.SpunAwake, Mood.Whoa) } else { mood = Mood.Whoa; says = null }; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }; true
        }.focusRequester(crown).focusable(), Alignment.Center) {
            val half = minOf(maxWidth, maxHeight).value / 2f; val big = half * 0.62f; val bowl = remember(half) { Bowl(half - big / 2f) }; val move = remember { BuddyMove() }
            var at by remember { mutableStateOf(Offset.Zero) }; var feet by remember { mutableFloatStateOf(0f) }; var lively by remember { mutableIntStateOf(0) }; var held by remember { mutableStateOf(false) }
            val pull = remember { FloatArray(2) }; var asked by remember { mutableStateOf<Offset?>(null) }

            // Down is where it is for you: the wrist's own tilt. He only listens while his page is up.
            if (moves && !away) DisposableEffect(Unit) {
                val sm = c.getSystemService(SensorManager::class.java); val was = FloatArray(2)
                val l = object : SensorEventListener {
                    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
                    override fun onSensorChanged(e: SensorEvent) { val (x, y) = Bowl.pull(e.values[0], e.values[1]); pull[0] = x; pull[1] = y; if (hypot(x - was[0], y - was[1]) > Bowl.G * 0.07f) { was[0] = x; was[1] = y; lively++ } }
                }
                sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_GAME) }; onDispose { sm?.unregisterListener(l) }
            }
            fun gone() { away = true; onAway(true); asked = null; says = null }
            fun comeIn() { away = false; onAway(false); asked = null; bowl.put(-half, 0f); bowl.throwIt(700f, -300f); lively++; sky.drop(Offset(0f, half * u), 1f) }
            LaunchedEffect(Unit) { runCatching { crown.requestFocus() }; if (moves) { bowl.put(-half, 0f); bowl.throwIt(650f, -260f); lively++ }; delay(700); val done = Alfie.waiting.also { Alfie.waiting = null }; if (done != null) { asleep = false; keeps = true; talk(done, Mood.Happy) } else if (asleep) mood = Mood.Sleepy else hint(c)?.let { talk(it, Mood.Waving) } ?: play(Play.Waved, Mood.Waving) }
            // Off to the phone, if it lets him in. No word within a second: he stays.
            LaunchedEffect(asked) { if (asked != null) { delay(1_500); if (asked != null) { asked = null; bowl.throwIt(-bowl.x * 6, -bowl.y * 6); lively++; talk("I can't find your phone", Mood.Dizzy) } } }
            LaunchedEffect(Unit) { Alfie.words.collect { w -> when (w) {
                Alfie.Word.Come -> { comeIn(); play(Play.Broke, Mood.Dizzy) }
                Alfie.Word.Back -> gone()
                Alfie.Word.There -> gone()
                is Alfie.Word.Stay -> { asked = null; bowl.throwIt(-bowl.x * 6, -bowl.y * 6); lively++; talk("I can't get in: ${w.why}", Mood.Dizzy) }
                Alfie.Word.Sent -> { asleep = false; says = null; thinks = 1; mood = Mood.Thinking }
                Alfie.Word.Thinks -> if (thinks > 0) { thinks = 2; mood = Mood.Thinking }
                is Alfie.Word.Often -> often = w.ask
                is Alfie.Word.Told -> { thinks = 0; keeps = true; talk(w.text, Mood.Happy); view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
                is Alfie.Word.Say -> if (!away && thinks == 0) { talk(w.text, w.mood); view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
            } } }
            // The crown let go: he unwinds.
            LaunchedEffect(turned) { if (turned > 0) { delay(260); val s = Bowl.wound(wind); val a = -1.2f - 0.7f * wind.coerceIn(-1f, 1f); wind = 0f; bowl.throwIt(s * kotlin.math.cos(a), s * kotlin.math.sin(a)); lively++ } }
            // He moves only while something moves him; then nothing is drawn.
            if (moves && !away) LaunchedEffect(bowl) {
                while (true) {
                    val from = lively; var last = 0L; var still = false
                    while (!still) withFrameNanos { now ->
                        val dt = if (last == 0L) 0.016f else (now - last) / 1e9f; last = now
                        if (held || asked != null) return@withFrameNanos
                        still = bowl.step(pull[0], pull[1], dt); at = Offset(bowl.x, bowl.y); move.vx = bowl.vx / 1_600f; move.vy = bowl.vy / 1_600f
                        val lean = if (hypot(pull[0], pull[1]) < Bowl.G * 0.25f) 0f else Math.toDegrees(atan2(-pull[0], pull[1]).toDouble()).toFloat(); val by = ((lean - feet) % 360 + 540) % 360 - 180; feet += by * (dt * 7f).coerceAtMost(1f)
                        if (kotlin.math.abs(by) > 1.5f) still = false
                        val k = bowl.knock
                        if (k > 160f) { view.performHapticFeedback(if (k > Bowl.DIZZY) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK); sky.drop(Offset((bowl.x + half) * u, (bowl.y + half) * u), (k / 1_200f).coerceIn(0.2f, 1f)); move.hit = (k / 1_400f).coerceAtMost(1f); move.side = if (kotlin.math.abs(bowl.x) > kotlin.math.abs(bowl.y)) 1f else 0f }
                        else move.hit = (move.hit - dt * 6f).coerceAtLeast(0f)
                        if (k > Bowl.THROUGH) { val (wall, y) = Bowl.side(bowl.x, bowl.y, half); val o = Offset(bowl.x, bowl.y); asked = o; send("alfie:hop:${opposite(wall)}:${"%.2f".format(java.util.Locale.ROOT, y)}") } else if (k > Bowl.DIZZY) play(Play.Threw, Mood.Dizzy)
                    }
                    move.still(); if (lively == from) snapshotFlow { lively }.first { it != from }
                }
            }

            if (away) Hole(me.name) { send("alfie:open"); comeIn() } else {
                AlfieFace(me.look, mood, Modifier.offset { IntOffset((at.x * u).roundToInt(), (at.y * u).roundToInt()) }.size(big.dp)
                    .graphicsLayer { rotationZ = feet + wind * 320f; alpha = if (asked != null) 0f else 1f }
                    .semantics { contentDescription = "${me.name}. Hold to ask something, throw to play"; onLongClick("Ask something") { onAsk(); true } }
                    .pointerInput(bowl) { awaitEachGesture {
                        val d = awaitFirstDown(); d.consume(); held = true; if (keeps) { keeps = false; says = null }; bowl.put(bowl.x, bowl.y); val path = ArrayList<Triple<Long, Float, Float>>(); var gone = 0f; var asks = false; mood = Mood.Whoa; sky.wake()
                        while (true) { val e = if (asks || gone >= 8f) awaitPointerEvent() else { val left = 500 - ((path.lastOrNull()?.first ?: d.uptimeMillis) - d.uptimeMillis)
                                if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent() } }
                            // Held still: he listens.
                            if (e == null) { asks = true; held = false; mood = Mood.Listening; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onAsk(); continue }
                            if (asks) { val p = e.changes.first(); p.consume(); if (!p.pressed) break; continue }
                            val p = e.changes.first(); val by = (p.position - p.previousPosition).let { v -> val a = Math.toRadians(feet.toDouble()); val s = kotlin.math.sin(a).toFloat(); val k = kotlin.math.cos(a).toFloat(); Offset(v.x * k - v.y * s, v.x * s + v.y * k) } / u
                            gone += by.getDistance(); bowl.put(bowl.x + by.x, bowl.y + by.y); at = Offset(bowl.x, bowl.y); path += Triple(p.uptimeMillis, bowl.x, bowl.y); p.consume(); if (!p.pressed) break }
                        if (asks) return@awaitEachGesture; held = false; val (fx, fy) = Body.flick(path)
                        if (asleep) { asleep = false; play(if (gone < 8f) Play.Woken else Play.ThrownAwake, Mood.Whoa); if (gone >= 8f) bowl.throwIt(fx * 1.6f, fy * 1.6f) } else if (gone < 8f) { play(Play.Petted, Mood.Happy); tricks++ } else { mood = Mood.Happy; bowl.throwIt(fx * 1.6f, fy * 1.6f) }; lively++
                    } }, move = move, pep = pep, style = me.style, act = act, awake = sky.awake)
            }
            // Where he isn't, and it only changes sides once he is well past the middle, so it doesn't jump away from your finger.
            var up by remember { mutableStateOf(true) }; LaunchedEffect(half) { snapshotFlow { at.y }.collect { y -> if (y > half * 0.2f) up = true else if (y < -half * 0.2f) up = false } }
            AnimatedVisibility(often != null && !away && thinks == 0 && says == null && !held, Modifier.align(if (up) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = (half * 0.14f).dp), enter = fadeIn(), exit = fadeOut()) {
                var ask by remember { mutableStateOf("") }; often?.let { ask = it }
                Box(Modifier.widthIn(max = (half * 1.25f).dp).background(Color(0xD9141C30), RoundedCornerShape(18.dp)).clickable(onClickLabel = "Ask this") { often = null; asleep = false; Alfie.words.tryEmit(Alfie.Word.Sent); send("alfie:ask:$ask") }.padding(14.dp, 9.dp)) { Text(ask, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center, color = Color(0xFF7DF3E6)) } }
            if (thinks > 0 && !away) Dots(moves, Modifier.align(if (at.y > 0f) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = (half * 0.24f).dp))
            AnimatedVisibility(says != null && !away, Modifier.align(if (at.y > 0f) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = (half * 0.2f).dp), enter = fadeIn(), exit = fadeOut()) {
                var shown by remember { mutableStateOf("") }; says?.let { shown = it }
                Box(Modifier.widthIn(max = (half * 1.3f).dp).background(Color(0xD9141C30), RoundedCornerShape(16.dp)).drawWithContent { drawContent()
                    // How far you are, at the side, only when there is more than fits.
                    if (page.maxValue in 1 until Int.MAX_VALUE) { val h = size.height - 24.dp.toPx(); val part = h * h / (h + page.maxValue); drawRoundRect(Color(0xFF7DF3E6), Offset(size.width - 6.dp.toPx(), 12.dp.toPx() + (h - part) * page.value / page.maxValue), androidx.compose.ui.geometry.Size(3.dp.toPx(), part), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), alpha = 0.8f) }
                }.padding(12.dp, 7.dp)) { Text(shown, Modifier.heightIn(max = (half * 0.98f).dp).verticalScroll(page, enabled = false), fontSize = 13.sp, textAlign = TextAlign.Center, color = Color.White) }
            }
        }
    }
}

/** Out through the right here is in from the left there. */
private fun opposite(w: app.ultimate.orb.Wall) = when (w) { app.ultimate.orb.Wall.Left -> "Right"; app.ultimate.orb.Wall.Right -> "Left"; app.ultimate.orb.Wall.Ceiling -> "Floor"; app.ultimate.orb.Wall.Floor -> "Ceiling" }

/** The first few times he says what he can do; after that you know. */
private val HINTS = listOf("Hold me and ask me anything", "Hold me and ask: am I free tomorrow?", "Hold me and ask: how did I sleep last night?", "Hold me and ask: do I need a jacket tonight?", "Hold me and ask: did I walk more yesterday than Friday?", "Hold me and ask: why am I so tired?")
/** Something to ask him, a new one each of the first times you open him. */
private fun hint(c: Context): String? { val p = c.getSharedPreferences("alfie", Context.MODE_PRIVATE); val n = p.getInt("ideas", 0); if (n >= HINTS.size) return null; p.edit().putInt("ideas", n + 1).apply(); return HINTS[n] }

/** Three dots that take turns while he thinks. */
@Composable
private fun Dots(moves: Boolean, modifier: Modifier) {
    var t by remember { mutableFloatStateOf(0f) }; LaunchedEffect(moves) { if (moves) { val t0 = withFrameNanos { it }; while (true) withFrameNanos { t = (it - t0) / 1e9f } } }
    Canvas(modifier.background(Color(0xD9141C30), RoundedCornerShape(16.dp)).padding(14.dp, 12.dp).size(38.dp, 10.dp).semantics { contentDescription = "Thinking" }) {
        for (i in 0..2) { val up = kotlin.math.sin(t * 6.2f - i * 0.9f).coerceAtLeast(0f); drawCircle(Color(0xFF7DF3E6), 3.5.dp.toPx(), Offset(size.width * (0.12f + 0.38f * i), size.height * (0.65f - 0.3f * up)), alpha = 0.45f + 0.55f * up) } }
}

/** Where he went through. */
@Composable
private fun Hole(name: String, onCall: () -> Unit) = Box(Modifier.fillMaxSize().clickable(onClickLabel = "Call him back", onClick = onCall), Alignment.Center) {
    Canvas(Modifier.size(96.dp)) { val d = size.minDimension
        drawCircle(Brush.radialGradient(0f to Color(0xBF8E7CFF), 0.62f to Color(0x6B4FC3F7), 1f to Color.Transparent), d / 2); drawCircle(Color(0xFF05060C), d * 0.33f); for (k in 0..2) drawCircle(Color(0xFF7DF3E6), d * (0.08f + 0.08f * k), alpha = 0.55f - 0.17f * k, style = Stroke(d * 0.018f)) }
    Text("$name is on your phone.\nTap to call him back", Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp), fontSize = 13.sp, textAlign = TextAlign.Center)
}

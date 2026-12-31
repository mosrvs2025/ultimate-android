package app.ultimate.orb

import app.ultimate.core.alive.TextButton
import app.ultimate.alfie.PlanCatch
import app.ultimate.drive.ParkTalk

import app.ultimate.core.orSay
import app.ultimate.capture.Record
import app.ultimate.lens.Lens
import app.ultimate.files.UpdateInstallActivity
import app.ultimate.files.UpdateLook
import app.ultimate.keeps.KeepTalk
import app.ultimate.keeps.Keeps
import app.ultimate.keeps.Keepsake
import app.ultimate.keeps.SkyColors
import app.ultimate.keeps.SkyMath
import app.ultimate.keeps.gather
import app.ultimate.launcher.NowReader
import app.ultimate.make.Made
import app.ultimate.make.Maker
import app.ultimate.inbox.BackAgain
import app.ultimate.inbox.Matters
import app.ultimate.inbox.MattersReader
import app.ultimate.moments.MomentReader.DISCORD
import app.ultimate.shift.ShiftKeeper
import app.ultimate.shift.Shifts
import app.ultimate.play.GameKind
import app.ultimate.play.PlayActivity
import app.ultimate.voice.Thing
import app.ultimate.voice.ThatReader
import app.ultimate.voice.VoiceActivity

import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.ui.draw.drawBehind
import app.ultimate.home.HomeLayout

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.MainActivity
import app.ultimate.home.YouTarget
import app.ultimate.UltimateApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import app.ultimate.core.gooey
import app.ultimate.voice.VoiceMouth
import app.ultimate.glow.GlowChoice
import app.ultimate.glow.GlowStyle
import app.ultimate.glow.GlowBuzz
import app.ultimate.glow.GlowShow
import app.ultimate.glow.ZapMath
import app.ultimate.glow.Zaps
import app.ultimate.glow.Moment
import app.ultimate.glow.PlugFacts
import app.ultimate.core.motionOn
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.geometry.CornerRadius
import app.ultimate.core.GooeyMath
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.withContext
import app.ultimate.BuildConfig
import app.ultimate.timeline.TimelineMath
import app.ultimate.focus.FocusMath
import app.ultimate.core.UltimateTheme
import app.ultimate.home.JumpContents
import app.ultimate.home.JumpActions
import app.ultimate.core.Tool
import app.ultimate.launcher.People
import app.ultimate.core.AppIcon
import app.ultimate.inbox.LiveNotifications
import app.ultimate.inbox.News
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.height

/** One petal of the bloom: a tool to open (or Home, for null). */
data class OrbAction(val key: String, val label: String, val icon: ImageVector, val toolId: String?, val source: String? = null)

internal val chakraAction = OrbAction("chakra", "Chakra", Icons.Rounded.AutoAwesome, YouTarget.TOOL_ID, YouTarget.Chakra.source)

/** One recent notification in the orb's glance; [key] finds its tap action while it is still in the shade. */
data class GlanceNote(val key: String, val pkg: String, val app: String, val text: String)

/** What the orb shows when it opens: today's notifications and who sent them, what you copied, a running focus session, and the latest notifications. */
data class OrbGlance(
    val notifications: Int? = null, val senders: List<Pair<String, Int>> = emptyList(), val copied: List<String> = emptyList(),
    val focus: String? = null, val latest: List<GlanceNote> = emptyList(),
) { val empty get() = notifications == null && copied.isEmpty() && focus == null && latest.isEmpty() }

/**
 * The Ultimate orb: a bubble that floats over other apps. Drag it anywhere and it springs to the nearest edge; tap it and the
 * tools bloom out around it; drag it onto the ✕ to put it away; drop text on it to keep it. It breathes while work runs,
 * with the job's progress as a ring, and a card peeks out of it when something finishes.
 */
class OrbService : Service() {
    /** Null only in tests that run the orb without the full app. */
    private val app get() = application as? UltimateApp
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val owner = OverlayOwner()
    private val density get() = resources.displayMetrics.density
    private val orbPx get() = (60 * density).roundToInt()

    private var orbView: View? = null
    private var bloomView: View? = null
    private var peekView: View? = null
    private var targetView: View? = null
    private lateinit var orbParams: WindowManager.LayoutParams
    private var peekJob: Job? = null

    // Shared with the Compose content of every window.
    private val progress = MutableStateFlow<Float?>(null)
    private val busy = MutableStateFlow(false)
    /** What the running job is working on, shown in the orb in place of its own mark. */
    private val workIcon = MutableStateFlow<androidx.compose.ui.graphics.vector.ImageVector?>(null)
    private val nearTarget = MutableStateFlow(false)
    private val dropHover = MutableStateFlow(false)
    private val peek = MutableStateFlow<Pair<String, String?>?>(null)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this) || People.guest(this)) { stopSelf(); return }
        prefs.edit().putBoolean("starting", true).commit()
        running = true
        owner.start()
        val shown = runCatching { showOrb(); watchWork(); watchApp(); watchMood(); watchDay(); watchWalks(); watchKeeps(); watchMade(); watchMoves(); watchVibes(); watchTravel() }
        if (shown.isFailure) { set(this, false); stopSelf(); return }
        scope.launch { delay(4_000); prefs.edit().putBoolean("starting", false).apply() }
    }

    /** Called back from inside Ultimate, he stays there until you leave it. */
    private var recalledInside = false
    /** Ultimate is in front and he is keeping out of its way. */
    private val inside get() = app?.inApp?.value == true && !recalledInside

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_PEEK)?.let { showPeek(it, null) }
        // Opened or closed from outside, like bringing the watch to the phone (Spatial).
        if (intent?.action == RECALL && orbView != null) {
            recalledInside = true
            tucked.value = false
            prefs.edit().putBoolean("tucked", false).apply()
            if (Travel.away.value != null) callBack() else back()
        }
        when (intent?.action) { BLOOM -> if (orbView != null) bloom(); CLOSE -> bloomClose?.invoke(); NEWS -> if (orbView != null) news(); WAVE -> if (loose()) wave(); SPELL -> spell(intent.getStringExtra("did")); WALK -> askWalk(NowReader.moving(this), home = true); HOME -> callBack(); GO -> sendTo(intent.getStringExtra("id").orEmpty(), intent.getStringExtra("name").orEmpty()) }
        // Asked for again (by voice, say) while its goodbye was still up.
        if (away && on(this)) back()
        // One you keep around comes back when Android has closed the app to make room.
        return if (on(this)) START_STICKY else START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val turn = turnOf(); val quarters = turn - lastTurn; val (w, h) = lastScreen; lastTurn = turn; lastScreen = screen(); feel.turned()
        orbView?.let { bound = null; if (quarters == 0 || !hangs(quarters, w, h)) snapToEdge(it) }
        // On a fold the size of the screen can still be the old one here.
        settleSoon(700)
    }

    // ---- The phone moves, and it feels that ----

    private val feel = Feel(); private val spin = Spin()
    private var lastTurn = 0; private var lastScreen = 0 to 0; private var hangT = 0f; private var quartersOff = 0
    /** In the air because the phone was jerked. */
    private var jolted = false; private var jolts = 0; private var feltAt = 0L; private var floatT = 0f; private var saidTurn = 0L
    private val gravity = FloatArray(3)
    private fun turnOf() = runCatching { getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY).rotation }.getOrDefault(0)
    private val sensors by lazy { getSystemService(android.hardware.SensorManager::class.java) }
    private val moves = object : android.hardware.SensorEventListener {
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) = Unit
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            when (e.sensor.type) {
                android.hardware.Sensor.TYPE_LIGHT -> { around.light(e.values[0]); return }
                android.hardware.Sensor.TYPE_PROXIMITY -> { around.near(e.values[0] < minOf(e.sensor.maximumRange, 5f)); return }
                android.hardware.Sensor.TYPE_PRESSURE -> { lift.step(e.values[0], e.timestamp / 1_000_000)?.let(::notice); return }
                android.hardware.Sensor.TYPE_HINGE_ANGLE -> { hinge.turn(e.values[0]); return }
            }
            if (e.sensor.type == android.hardware.Sensor.TYPE_GRAVITY) { e.values.copyInto(gravity, 0, 0, 3); return }
            // The gravity sensor points up, away from the floor.
            val (ax, ay) = Feel.across(e.values[0], e.values[1], lastTurn); val (gx, gy) = Feel.across(-gravity[0], -gravity[1], lastTurn)
            sense(ax, ay, e.values[2], gx, gy, -gravity[2], e.timestamp)
        }
    }
    private val screenOnOff = object : android.content.BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (i?.action == android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) { sensing(); return }; left(i?.action); if (i?.action == Intent.ACTION_USER_PRESENT) return; Buddy.awake.value = i?.action != Intent.ACTION_SCREEN_OFF; sensing() } }

    /** Only while the screen is on: a dark phone has nobody to play with. */
    private fun watchMoves() {
        lastTurn = turnOf(); lastScreen = screen()
        androidx.core.content.ContextCompat.registerReceiver(this, screenOnOff, android.content.IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT); addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch { Buddy.sensing.collect { sensing() } }
    }
    private fun sensing() {
        sensors.unregisterListener(moves); feel.rest(); around.forget(); knock.forget(); lift.forget(); hinge.forget(); perched = false; if (feels.value == Mood.Hiding) feels.value = null
        Buddy.outfit.value = Buddy.outfit.value.copy(lamp = false, shades = false); Buddy.dress(this)
        // With battery saver on he leaves the motion sensors alone; he still talks and can still be thrown.
        val power = getSystemService(android.os.PowerManager::class.java); if (!Buddy.senses(this) || !power.isInteractive || power.isPowerSaveMode) return
        // A jerk or a knock is over in a moment, which way is down is not.
        for ((t, often) in listOf(android.hardware.Sensor.TYPE_GRAVITY to android.hardware.SensorManager.SENSOR_DELAY_UI, android.hardware.Sensor.TYPE_LINEAR_ACCELERATION to android.hardware.SensorManager.SENSOR_DELAY_GAME)) sensors.getDefaultSensor(t)?.let { sensors.registerListener(moves, it, often) }
        // These say something only when it changes, or a few times a second. None needs a permission.
        for (t in listOf(android.hardware.Sensor.TYPE_LIGHT, android.hardware.Sensor.TYPE_PROXIMITY, android.hardware.Sensor.TYPE_PRESSURE, android.hardware.Sensor.TYPE_HINGE_ANGLE)) if (t != android.hardware.Sensor.TYPE_HINGE_ANGLE || Build.VERSION.SDK_INT >= 30) sensors.getDefaultSensor(t)?.let { sensors.registerListener(moves, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
    }

    // ---- Where the phone is: light, a hand over it, its fold, a lift ----

    private val around = Around(); private val lift = Lift(); private val hinge = Hinge(); private var lookedAt = 0L; private var perched = false; private val saidAt = HashMap<Play, Long>()
    /** Something that happens all day long gets a word now and then. */
    private fun seldom(p: Play, every: Long) { val t = SystemClock.elapsedRealtime(); if (saidAt[p]?.let { t - it < every } == true) return; saidAt[p] = t; say(p) }
    /** A small jump on the spot, and what it says when it is down again. */
    private fun hop(p: Play, up: Float = 520f) { if (going != Going.Nowhere) return; lift(); thrown = false; jolted = false; body.throwIt(0f, -up * density); after = p }
    internal fun notice(n: Noticed) {
        // What it wears is just how things are; the rest is only when it may play.
        when (n) { Noticed.Dark -> Buddy.outfit.value = Buddy.outfit.value.copy(lamp = true); Noticed.Lit -> Buddy.outfit.value = Buddy.outfit.value.copy(lamp = false); Noticed.Sun -> Buddy.outfit.value = Buddy.outfit.value.copy(shades = true); Noticed.Shade -> Buddy.outfit.value = Buddy.outfit.value.copy(shades = false); else -> Unit }
        val hid = feels.value == Mood.Hiding; if (hid && n != Noticed.Covered) feels.value = null
        if (n == Noticed.Flat) { if (perched) { perched = false; if (going == Going.Nowhere) { orbParams.y = throwY; resting().let { (x, y) -> goTo(x, y) } } }; return }
        if (!loose() || going != Going.Nowhere || tucked.value) return
        when (n) {
            Noticed.Covered -> if (thought.value == null) { feels.value = Mood.Hiding; orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
            Noticed.Peekaboo -> if (hid) { bits { stars(it) }; hop(Play.Peekaboo); Fresh.did(this, "peek") }
            Noticed.Dark -> { bits { shine() }; seldom(Play.Dark, 30 * 60_000L) }
            Noticed.Lit -> seldom(Play.Lit, 30 * 60_000L)
            Noticed.Sun -> seldom(Play.Sun, 60 * 60_000L)
            Noticed.Up -> seldom(Play.Up, 60_000L); Noticed.Down -> seldom(Play.Down, 60_000L); Noticed.Arrived -> hop(Play.Arrived, 380f)
            Noticed.Opened -> { bits { stars(it) }; hop(Play.Opened, 640f) }
            Noticed.Pinched -> seldom(Play.Pinched, 10 * 60_000L)
            Noticed.Bent -> { val (w, h) = screen(); if (Hinge.shelf(w, h, turnOf())) { throwY = orbParams.y; perched = true; if (thought.value?.kind == ThoughtKind.Play) goAway(); goTo(orbParams.x, h / 2 - orbPx); saidAt[Play.Perched].let { t -> val now = SystemClock.elapsedRealtime(); if (t == null || now - t > 10 * 60_000L) { saidAt[Play.Perched] = now; after = Play.Perched } } } }
            else -> Unit
        }
    }

    // ---- Two phones tapped together ----

    private val knock = Knock(); private val fives = HighFive(); private var askedFive = 0L
    /** This phone was tapped against something. Your other phones are asked whether that was them. */
    internal fun knocked(hard: Float) {
        val now = SystemClock.elapsedRealtime(); if (!Travel.on(this) || DayReader.hushed(this) || now - askedFive < 1_200) return
        val all = Travel.phones().filter { !Travel.isPlace(it.id) }.take(3); if (all.isEmpty()) return
        askedFive = now; val m = fives.felt(now, hard)
        scope.launch { all.forEach { p -> launch { Travel.ask(p.id, mapOf("do" to Travel.FIVE, "hard" to "%.2f".format(java.util.Locale.ROOT, hard))) } } }
        m?.let(::highFive)
    }
    /** A high five; and he jumps over from the phone you tapped with, or comes home through it. */
    private fun highFive(m: HighFive.Match) {
        orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        Travel.away.value?.let { if (it.id == m.id) callBack(); return }
        scope.launch {
            // The tap may have thrown him about a bit.
            for (i in 0 until 10) if (going != Going.Nowhere) delay(200)
            if (!loose() || going != Going.Nowhere || thought.value?.let { it.kind != ThoughtKind.Play } == true) return@launch
            Fresh.did(this@OrbService, "five"); bits { stars(it) }; say(Play.HighFive); feels.value = Mood.Waving; delay(1_100); if (feels.value == Mood.Waving) feels.value = null
            if (m.go) sendTo(m.id, m.name)
        }
    }

    // ---- You were away ----

    /** Asleep when the screen comes on after hours, and awake once you are in. */
    private fun left(action: String?) {
        val now = System.currentTimeMillis()
        when (action) {
            Intent.ACTION_SCREEN_OFF -> { if (feels.value == Mood.Sleepy) feels.value = null; if (prefs.getLong("leftAt", 0L) == 0L) prefs.edit().putLong("leftAt", now).apply() }
            Intent.ACTION_SCREEN_ON -> if (Missed.of(now - prefs.getLong("leftAt", now), 12) != null && going == Going.Nowhere) feels.value = Mood.Sleepy
            Intent.ACTION_USER_PRESENT -> { val gone = now - prefs.getLong("leftAt", now); prefs.edit().remove("leftAt").apply()
                val p = Missed.of(gone, java.time.LocalTime.now().hour); welcome(now - gone, gone, if (p != null) 4_500 else 1_800)
                scope.launch { delay(1_100); val slept = feels.value == Mood.Sleepy; if (slept) feels.value = null; if (p != null && loose() && going == Going.Nowhere && !tucked.value && thought.value == null) { bits { hearts(it) }; hop(p) } } }
        }
    }

    /** Back after a while: who wrote, once you are really looking. Everything is still where Android put it. */
    private fun welcome(since: Long, gone: Long, after: Long) {
        val a = app ?: return; val now = System.currentTimeMillis()
        if (!BuildConfig.HAS_INBOX || !BackAgain.may(gone, now, prefs.getLong("backAt", 0L)) || ThoughtStore.chatty(this) == Chatty.Quiet || (ThoughtStore.memory(this).rest[ThoughtKind.News] ?: 0L) > now) return
        scope.launch {
            delay(after)
            repeat(8) {
                if (Buddy.shown.value && going == Going.Nowhere && thoughtView == null && bloomView == null && peekView == null && Buddy.voice.value == null && Travel.away.value == null && !DayReader.busy(this@OrbService, wide())) {
                    val line = withContext(Dispatchers.IO) { runCatching { Matters.line(MattersReader.read(a, since)) }.getOrNull() } ?: return@launch
                    prefs.edit().putLong("backAt", System.currentTimeMillis()).apply()
                    think(Thought(ThoughtKind.News, "back:$since", line, listOf(Choice("Show me", ThoughtDo.News), Choice("Thanks", ThoughtDo.Close)), Mood.Happy), 12_000)
                    return@launch
                }
                delay(1_500)
            }
        }
    }

    /** Hearts, stars and light have a window of their own, over everything, that lets touches through and is gone when they are. */
    private val bits by lazy { Bits(density) }; private var bitsView: View? = null; private var bitsAt = 0L; private val bitsTick = androidx.compose.runtime.mutableFloatStateOf(0f)
    private fun middle() = Offset(orbParams.x + orbPx / 2f, orbParams.y + orbPx / 2f)
    private fun bits(add: Bits.(Offset) -> Unit) {
        if (!ValueAnimator.areAnimatorsEnabled() || orbView == null) return
        bits.add(middle()); if (bitsView != null) return
        val v = compose { Canvas(Modifier.fillMaxSize()) { if (bitsTick.floatValue >= 0f) bits.draw(this, middle()) } }
        if (runCatching { wm.addView(v, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, touchable = false).apply { alpha = 0.8f }) }.isFailure) return
        bitsView = v; bitsAt = 0L; android.view.Choreographer.getInstance().postFrameCallback(bitsFrame)
    }
    private val bitsFrame = object : android.view.Choreographer.FrameCallback { override fun doFrame(now: Long) {
        val v = bitsView ?: return; bits.step(if (bitsAt == 0L) 0.008f else ((now - bitsAt) / 1e9f).coerceAtMost(0.05f)); bitsAt = now; bitsTick.floatValue += 1f
        if (bits.done) { bitsView = null; runCatching { wm.removeView(v) } } else android.view.Choreographer.getInstance().postFrameCallback(this)
    } }

    /** Whether it may be moved around right now: it is there, awake, not in your hand, and nothing more important is going on. */
    private fun loose() = Travel.away.value == null && leaving == null && orbView?.isAttachedToWindow == true && orbView?.visibility == View.VISIBLE && Buddy.senses(this) && ValueAnimator.areAnimatorsEnabled() && going != Going.Finger && !fingerOnSplat && !tucked.value && bloomView == null &&
        Buddy.voice.value == null && !DayReader.hushed(this)
    private val waver = Waver()
    /** The wand on your wrist: he lights up when it wakes, and throws stars when a spell lands. */
    private fun spell(did: String?) {
        if (orbView == null || Travel.away.value != null || DayReader.hushed(this)) return
        orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        bits { at -> if (did == null) shine() else stars(at) }
    }
    /** You waved: it waves back, and says hi unless it is told to be quiet. */
    internal fun wave() {
        if (Travel.away.value != null || going != Going.Nowhere || thought.value?.let { it.kind != ThoughtKind.Play } == true) return
        orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        say(Play.Waved); Buddy.waved.tryEmit(Unit)
        if (thought.value == null) { feels.value = Mood.Waving; scope.launch { delay(1_900); if (feels.value == Mood.Waving) feels.value = null } }
    }
    /** Off into the air from wherever it is, to come back here afterwards. */
    private fun lift() { if (going == Going.Nowhere) throwY = orbParams.y; if (thought.value?.kind == ThoughtKind.Play) goAway(); run(Going.Flying) }

    internal fun sense(ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float, at: Long) {
        feltAt = SystemClock.elapsedRealtime()
        if (feltAt - lookedAt > 90) { lookedAt = feltAt; around.step(feltAt)?.let(::notice); hinge.step(feltAt)?.let(::notice) }
        val did = feel.step(ax, ay, az, gx, gy, gz, at)
        knock.step(kotlin.math.sqrt(ax * ax + ay * ay + az * az), at / 1_000_000)?.let(::knocked)
        if (did.isNotEmpty()) waver.hush(at) else if (waver.step(ax, ay, at) && loose()) wave()
        for (f in did) if (loose()) when (f) {
            is Felt.Jolt -> when {
                // A splat takes a moment before it can be shaken off: the end of the same jerk doesn't do it.
                going == Going.Stuck -> if (splat.t > 0.7f) { after = Play.ShookOff; peel() }
                going == Going.Gone || going == Going.Flying || going == Going.Hanging -> Unit
                else -> { rouse(); lift(); after = null; thrown = true; jolted = true; body.throwIt(f.vx * density, f.vy * density) }
            }
            Felt.Falling -> if (going != Going.Stuck && going != Going.Gone) { lift(); after = Play.Fell; thrown = false; jolted = true; floatT = 3f; feels.value = Mood.Whoa; body.throwIt(body.vx * 0.3f + 90 * density, body.vy * 0.3f - 260 * density); spin.v = 200f }
            Felt.Landed -> floatT = 0f
            is Felt.Lean -> if (f.down != Wall.Floor && going == Going.Nowhere) { lift(); after = Play.Tipped; thrown = false; jolted = false }
        }
    }

    /** The screen turned under it: it stays where it was on the glass, the way it was, for as long as it takes to notice. False when it doesn't. */
    internal fun hangs(quarters: Int, w: Int, h: Int): Boolean {
        // Turned to watch something: then it just goes to its place.
        if (!loose() || w < 1 || getSystemService(android.media.AudioManager::class.java).isMusicActive) return false
        if (going == Going.Nowhere) { body.x = orbParams.x.toFloat(); body.y = orbParams.y.toFloat() }
        val o = orbPx / 2f; val (x, y) = Feel.moved(body.x + o, body.y + o, w.toFloat(), h.toFloat(), quarters); halt()
        val r = room(); orbParams.x = (x - o).coerceIn(r.left, maxOf(r.left, r.right)).roundToInt(); orbParams.y = (y - o).coerceIn(r.top, maxOf(r.top, r.bottom)).roundToInt(); throwY = orbParams.y
        if (thoughtView != null) goAway()
        hangT = 0f; quartersOff = quarters; spin.angle = Spin.hang(quarters, 0f); feels.value = Mood.Whoa; run(Going.Hanging); return true
    }

    override fun onDestroy() { Buddy.where = null;
        running = false
        Buddy.awake.value = true; runCatching { sensors.unregisterListener(moves) }; runCatching { unregisterReceiver(screenOnOff) }
        halt()
        scope.cancel()
        listOfNotNull(awayView, orbView, bloomView, peekView, targetView, thoughtView, tailView, splatView, keepView, bitsView).forEach { v -> runCatching { wm.removeViewImmediate(v) } }
        orbView = null; bloomView = null; peekView = null; targetView = null; bitsView = null; Buddy.outfit.value = Outfit()
        runCatching { owner.stop() }
        super.onDestroy()
    }

    private fun overlayParams(w: Int, h: Int, touchable: Boolean = true) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun compose(content: @Composable () -> Unit): ComposeView = ComposeView(this).apply {
        setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner)
        setContent(content)
    }

    private fun screen(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.let { it.width() to it.height() }
        else resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private val prefs get() = getSharedPreferences("orb", Context.MODE_PRIVATE)

    // ---- The orb itself ----

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrb() {
        val (sw, sh) = screen()
        orbParams = overlayParams(orbPx, orbPx).apply {
            x = prefs.getInt("x", sw - orbPx - (6 * density).toInt()); y = prefs.getInt("y", (sh * 0.35f).toInt())
        }
        Travel.load(this)
        val content = compose { val gone by Travel.away.collectAsState(); gone?.let { HoleFace(Modifier.fillMaxSize(), it.name) } ?: OrbFace(progress, busy, nearTarget, dropHover, Buddy.news, workIcon, look, mood, move) }
        // A frame takes every touch itself (Compose would measure drags against a window that moves with the finger).
        val frame = object : FrameLayout(this) { override fun onInterceptTouchEvent(ev: MotionEvent?) = true }
        // Compose looks for its lifecycle from the window's root view, so the frame carries it too, not just the ComposeView.
        frame.setViewTreeLifecycleOwner(owner); frame.setViewTreeSavedStateRegistryOwner(owner); frame.setViewTreeViewModelStoreOwner(owner)
        frame.addView(content)
        frame.setOnTouchListener(touch)
        frame.setOnDragListener { _, e -> onDrag(e) }
        frame.contentDescription = "Ultimate helper. Tap to talk, hold for tools, drag to move."
        // For screen readers and switches, which can't tell a tap from a hold here.
        androidx.core.view.ViewCompat.addAccessibilityAction(frame, "Talk") { _, _ -> VoiceActivity.open(this); true }
        androidx.core.view.ViewCompat.addAccessibilityAction(frame, "Open tools") { _, _ -> bloom(); true }
        // What it leaves behind has a window under its own, over the whole screen and hidden while nothing moves. Under it, because a window can't be
        // moved below another later. Android lets touches through to the app below only when a window over it is a bit see-through.
        tailView = compose { val words = androidx.compose.ui.text.rememberTextMeasurer(); Canvas(Modifier.fillMaxSize()) { if (tick.floatValue >= 0f) { val o = orbPx.toFloat(); if (going != Going.Stuck) tail(tail.beads(), o); goo.draw(this, Offset(body.x + o / 2, body.y + o / 2)); smash.draw(this); meter.draw(this, words, Offset(orbParams.x + o / 2, orbParams.y + o / 2), o / 2) } } }.also { t ->
            t.tag = "tail"; t.visibility = View.GONE; if (runCatching { wm.addView(t, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, touchable = false).apply { alpha = 0.8f }) }.isFailure) tailView = null
        }
        wm.addView(frame, orbParams)
        orbView = frame
        val (sx, sy) = OrbMath.place(OrbSettings.place(this), orbParams.x, orbParams.y, orbPx, sw, sh, (6 * density).toInt(), statusBar(), navBar(), (28 * density).toInt())
        orbParams.x = sx; orbParams.y = sy
        if (tucked.value) orbParams.x = if (prefs.getInt("tuckX", 0) < 0) -orbPx * 45 / 100 else sw - orbPx * 55 / 100
        wm.updateViewLayout(frame, orbParams); placeHole()
    }

    private fun statusBar() = resources.getIdentifier("status_bar_height", "dimen", "android").takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: (24 * density).toInt()
    private fun navBar() = resources.getIdentifier("navigation_bar_height", "dimen", "android").takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: 0

    // ---- How it moves: it trails your finger, flies when thrown, and walks back to where it rests ----

    private enum class Going { Nowhere, Finger, Flying, Lying, Resting, /** Flat against a wall. */ Stuck, /** Nothing under it, and it hasn't noticed yet. */ Hanging, /** Out through the edge of the screen. */ Gone }
    private val body by lazy { Body(0f, 0f, density) }
    private val move = BuddyMove()
    private var going = Going.Nowhere
    private var goalX = 0f; private var goalY = 0f; private var throwY = 0; private var lastFrame = 0L; private var lieUntil = 0L
    private val frame = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val v = orbView; if (v == null || !v.isAttachedToWindow || going == Going.Nowhere) { halt(); return }
            val dt = if (lastFrame == 0L) 1 / 120f else (now - lastFrame) / 1e9f; lastFrame = now
            when (going) {
                Going.Finger -> body.follow(goalX, goalY, dt, 1_100f, 44f)
                Going.Flying -> {
                    if (SystemClock.elapsedRealtime() - feltAt < 80 && Buddy.senses(this@OrbService)) body.push(feel.pushX, feel.pushY, dt)
                    floatT = (floatT - dt).coerceAtLeast(0f)
                    val still = body.fly(room(), dt, feel.down, if (floatT > 0f) 0f else 1f)
                    if (jolted) spin.free(dt) else spin.upright(dt, feel.down, 45f, 7f)
                    // A jerk of the phone that is hard enough sticks him too; thrown, he has to be wound up or thrown really hard.
                    val sticks = thrown && if (jolted) body.knock > Body.SPLAT else Power.sticks(threw, wound, body.knock, meter.wall)
                    val zapped = body.knock > 0f && leaving == null && zap()
                    if (zapped) Unit else if (body.knock > 0f && (leaving != null || threw > 0f && thrown && Power.breaks(threw, wound, meter.wall))) { breakOut(v) } else if (body.knock > 0f) { count()
                        if (jolted) spin.v = (body.knock * 0.32f).coerceAtMost(900f) * if (spin.v > 0) -1 else 1
                        move.hit = (body.knock / 1_800f).coerceIn(0.25f, 1f); move.side = if (body.knockSide) 1f else 0f
                        if (!sticks) Thump.hit(body.knock)?.let { feel(it) }
                        if (body.knock > 420f && !sticks) atWall(body.wall).let { bump(it.x, it.y, (body.knock / 2_600f).coerceIn(0.25f, 0.9f)) }
                    }
                    if (going == Going.Gone || zapped) Unit else if (sticks) stick(v)
                    else if (still) { if (feels.value == Mood.Whoa) feels.value = null; body.vx = 0f; body.vy = 0f; val dizzy = body.hits >= 4; if (dizzy && thoughtView == null) feels.value = Mood.Dizzy; if (shock != null) { after = shock; shock = null } else if (thrown) after = if (dizzy) Play.Wild else if (jolted) Play.Jolted else Play.Threw; thrown = false; jolted = false; going = Going.Lying; lieUntil = now + if (dizzy) 1_500_000_000L else 500_000_000L }
                }
                Going.Hanging -> { hangT += dt; spin.angle = Spin.hang(quartersOff, hangT); if (hangT > Spin.HANG) { thrown = false; jolted = false; after = Play.Turned; run(Going.Flying) } }
                Going.Lying -> if (now >= lieUntil) { if (feels.value == Mood.Dizzy) feels.value = null; orbParams.x = body.x.roundToInt(); orbParams.y = throwY; val (x, y) = resting(); goTo(x, y) }
                Going.Resting -> if (body.follow(goalX, goalY, dt, 190f, 20f)) going = Going.Nowhere
                Going.Stuck -> {
                    val s = splat.t; splat.t = s + dt
                    if (s < 0.5f && splat.t >= 0.5f) say(Play.Splat)
                    // It slides down a side a little.
                    if (splat.wall.side && s > 0.8f) body.y = (body.y + 9 * density * dt).coerceAtMost(room().bottom)
                    goo.slide(body.y + orbPx / 2f)
                    for (k in SplatMath.let(s, splat.t)) SplatMath.root(splat.wall, k)?.let { (x, y) -> val p = splatParams ?: return@let; val o = orbPx.toFloat(); goo.fall(Offset(p.x + p.width / 2f + x * o, p.y + p.height / 2f + (y + SplatMath.hang(k, s)) * o), o * SplatMath.drips[k].wide * 0.6f) }
                    splatPlace(); if (s > SplatMath.HOLD) { after = Play.Slipped; peel() }
                }
                // Gone to another phone: the hole has its place now, and nothing here may move it.
                Going.Gone -> { onGone(v, dt); if (going == Going.Nowhere) return }
                Going.Nowhere -> Unit
            }
            when (going) { Going.Lying -> spin.upright(dt, feel.down); Going.Resting, Going.Finger -> spin.upright(dt); else -> Unit }
            v.rotation = spin.angle + if (shaking > 0f) { shaking -= dt; 9f * kotlin.math.sin(shaking * 95f) * (shaking / SHAKES).coerceIn(0f, 1f) } else 0f
            if (Zaps.body != null) Zaps.moved(Offset(body.x + orbPx / 2f, body.y + orbPx / 2f))
            goo.step(dt.coerceAtMost(0.05f), (screen().second - navBar()).toFloat()) { bump(it.x, it.y, 0.3f) }
            smash.step(dt.coerceAtMost(0.05f)); meter.step(dt.coerceAtMost(0.05f)); if (smash.holes.isNotEmpty() && going != Going.Gone && smash.holes.last().age > 0.7f) smash.close()
            tail.add(body.x + orbPx / 2f, body.y + orbPx / 2f, body.speed, dt); tick.floatValue += 1f
            orbParams.x = body.x.roundToInt(); orbParams.y = body.y.roundToInt()
            move.vx = body.vx / density / 2_600f; move.vy = body.vy / density / 2_600f; move.hit = (move.hit * kotlin.math.exp(-11f * dt)).let { if (it < 0.01f) 0f else it }
            wm.updateViewLayout(v, orbParams)
            if (going == Going.Nowhere) { val p = after; val l = landed; landed = null; halt(); if (l != null) l() else p?.let(::say) } else android.view.Choreographer.getInstance().let { it.removeFrameCallback(this); it.postFrameCallback(this) }
        }
    }

    // ---- Electricity, while it charges ----

    private var shock: Play? = null; private var shaking = 0f; private val shocks = ArrayList<Long>()
    /** He flew into a wall that is live: lightning, a shake, and off he bounces, charged. False when it isn't. */
    private fun zap(): Boolean { val now = SystemClock.elapsedRealtime(); val g = GlowChoice.load(this)
        if (!ZapMath.live(GlowShow.plugged.value, g.on && g.style == GlowStyle.Electric, GlowShow.showing, body.knock, shocks.lastOrNull()?.let { (now - it) / 1000f })) return false
        Fresh.did(this, "zap"); shocks += now; shocks.removeAll { now - it > 120_000 }; val at = atWall(body.wall); val me = Offset(body.x + orbPx / 2f, body.y + orbPx / 2f)
        Zaps.charge(me, orbPx / 2f); Zaps.strike(at, 1f, me); GlowShow.zapping(this); feel(Thump.zap); bump(at.x, at.y, 0.8f); feels.value = Mood.Whoa; shaking = SHAKES; move.hit = 1f
        // Away from the wall, faster than he came.
        val kick = maxOf(900f, body.knock * 0.7f) * density; when (body.wall) { Wall.Left -> body.vx = kick; Wall.Right -> body.vx = -kick; Wall.Ceiling -> body.vy = kick * 0.6f; Wall.Floor -> body.vy = -kick }
        shock = if (ZapMath.onPurpose(shocks, now)) Play.ZapAgain else Play.Zapped; return true }
    /** Whoever touches him while he is charged gets it. */
    private fun discharge(x: Float, y: Float, caught: Boolean) { if (Zaps.left < 0.12f) return; val me = Offset(orbParams.x + orbPx / 2f, orbParams.y + orbPx / 2f); Zaps.drained(); Zaps.strike(atWall(if (me.x < screen().first / 2f) Wall.Left else Wall.Right).copy(y = me.y), 0.5f, Offset(x, y)); GlowShow.zapping(this); feel(Thump.zap); if (!caught) say(Play.Static) }

    /** Off it goes, from where it is. */
    private fun run(g: Going) {
        if (going == Going.Nowhere) { body.x = orbParams.x.toFloat(); body.y = orbParams.y.toFloat(); body.halt(); lastFrame = 0L; android.view.Choreographer.getInstance().postFrameCallback(frame) }
        if (g == Going.Finger || g == Going.Flying) tailView?.visibility = View.VISIBLE
        going = g
    }

    // ---- What it leaves behind, sticking to walls, and what it says about it ----

    private val touch by lazy { OrbTouch() }
    private val tail by lazy { Tail(density) }
    private val tick = androidx.compose.runtime.mutableFloatStateOf(0f)
    private var tailView: View? = null
    private val splat = SplatMove()
    private var splatView: View? = null
    private var splatParams: WindowManager.LayoutParams? = null
    /** Your finger is down on the splat: its window has to stay until you let go, or the touch would end. */
    private var fingerOnSplat = false
    /** In the air because you threw it, and not because it came off a wall. */
    private var thrown = false
    /** What to talk about once it is back in its place. */
    private var after: Play? = null
    private var streak = 0; private var threwAt = 0L; private val lately = ArrayList<String>()

    /** Plays [t] as touch feedback, so your phone's own switch and strength for that still decide. */
    private fun feel(t: Thump) { runCatching {
        val m = getSystemService(android.os.Vibrator::class.java)?.takeIf { it.hasVibrator() } ?: return; val e = android.os.VibrationEffect.createWaveform(t.ms, t.hard, -1)
        if (Build.VERSION.SDK_INT >= 33) m.vibrate(e, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH))
        else if (android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0) m.vibrate(e)
    } }

    @SuppressLint("ClickableViewAccessibility")
    private fun stick(v: View) {
        feel(Thump.splat(body.knock)); body.vx = 0f; body.vy = 0f; thrown = false; splat.pull = 0f; splat.wall = body.wall; splat.seed = (0..999).random(); splat.t = 0f; going = Going.Stuck
        tail.clear(); goo.stick(splat.wall, atWall(splat.wall), splat.seed); atWall(splat.wall).let { bump(it.x, it.y, 1.5f); goo.spray(it, splat.wall, splat.seed) }; removeSplat()
        val s = (orbPx * SplatMath.ROOM).roundToInt(); val p = overlayParams(s, s); splatParams = p
        val f = FrameLayout(this).apply { setViewTreeLifecycleOwner(owner); setViewTreeSavedStateRegistryOwner(owner); setViewTreeViewModelStoreOwner(owner); contentDescription = "Ultimate helper, stuck. Tap to get it off." }
        val inner = object : FrameLayout(this) { override fun onInterceptTouchEvent(ev: MotionEvent?) = true }
        inner.addView(compose { SplatFace(look.collectAsState().value, splat, Modifier.fillMaxSize()) }); f.addView(inner)
        inner.setOnTouchListener { _, e ->
            val orb = orbView ?: return@setOnTouchListener false
            if (e.actionMasked == MotionEvent.ACTION_DOWN) fingerOnSplat = true
            touch.onTouch(orb, e)
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { fingerOnSplat = false; inner.post { if (going != Going.Stuck) removeSplat() } }
            true
        }
        androidx.core.view.ViewCompat.addAccessibilityAction(f, "Get it off") { _, _ -> if (going == Going.Stuck) { after = Play.Peeled; peel() }; true }
        splatView = f; splatPlace()
        if (runCatching { wm.addView(f, p) }.isFailure) { splatView = null; peel() } else v.alpha = 0f
    }
    private fun splatPlace() {
        val p = splatParams ?: return; val (sw, sh) = screen(); val s = p.width; val cx = (body.x + orbPx / 2f - s / 2f).roundToInt(); val cy = (body.y + orbPx / 2f - s / 2f).roundToInt()
        val x = when (splat.wall) { Wall.Left -> 0; Wall.Right -> sw - s; else -> cx }; val y = when (splat.wall) { Wall.Ceiling -> statusBar(); Wall.Floor -> sh - navBar() - s; else -> cy }
        if (p.x == x && p.y == y) return
        p.x = x; p.y = y; splatView?.takeIf { it.isAttachedToWindow }?.let { wm.updateViewLayout(it, p) }
    }
    /** Pops off the wall, into the room. */
    private fun peel() {
        val w = splat.wall; val what = after; val from = goo.startY; val now = goo.y; halt(); after = what; goo.stick(w, atWall(w).let { if (w.side) it.copy(y = from) else it }, splat.seed); if (w.side) goo.slide(now); goo.pull(); thrown = false; jolted = false; run(Going.Flying); move.hit = 1f; move.side = if (w.side) 1f else 0f
        val d = density; when (w) { Wall.Left -> body.throwIt(620 * d, -420 * d); Wall.Right -> body.throwIt(-620 * d, -420 * d); Wall.Ceiling -> body.throwIt(120 * d, 200 * d); Wall.Floor -> body.throwIt(160 * d, -1_250 * d) }
    }

    // ---- The throwing game ----

    private val meter = Meter(); private val smash by lazy { Smash(density) }
    /** How fast the last throw was let go, or 0 once it has been counted. */
    private var threw = 0f; private val windup by lazy { Windup(density) }; private var wound = 0f
    private var goneT = 0f; private var outAt = Wall.Left

    /** The points, the moment it hits something. */
    private fun count(through: Boolean = false) {
        if (threw <= 0f) return
        val p = Power.points(threw, wound); val best = Power.best(this); val record = Power.keep(this, p, through); threw = 0f
        if (!Power.on(this)) return
        // The first throw ever isn't a record yet.
        meter.score(p, record && best > 0, through); if (record) orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }
    /** Through the edge, and away. */
    private fun breakOut(v: View) {
        outAt = body.wall; val at = atWall(outAt); outY = (body.y + orbPx / 2f) / screen().second; crossed = leaving; asking = false; held = 0f
        if (leaving == null) { count(through = true); cross() }; leaving = null; thrown = false; goneT = 0f; going = Going.Gone; after = null; tail.clear()
        val hard = (body.knock * density).coerceAtLeast(1f); val (sw, sh) = screen(); smash.behind = null; smash.along = 0f; smash.floor = (sh - navBar()).toFloat()
        route = Smash.behind(outAt, at, (if (outAt.side) body.vy else body.vx) / hard, sw.toFloat(), sh.toFloat())
        body.halt(); smash.burst(outAt, at, (0..999).random()); bump(at.x, at.y, 2f)
        v.alpha = 0f; feel(Thump.shatter)
    }
    /** Which way he goes behind the glass, this time. */
    private var route = Smash.Behind(Offset.Zero, Offset.Zero, Offset.Zero)
    /** Behind the screen: quiet, his light goes by under the glass, a few knocks, and in on the other side. */
    private fun onGone(v: View, dt: Float) {
        val was = goneT; goneT += dt; val into = Smash.back(outAt); val o = orbPx / 2f
        if (was == 0f) { val r = room(); body.x = when (into) { Wall.Left -> r.left; Wall.Right -> r.right; else -> (route.to.x - o).coerceIn(r.left, maxOf(r.left, r.right)) }
            body.y = when (into) { Wall.Ceiling -> r.top; Wall.Floor -> r.bottom; else -> (route.to.y - o).coerceIn(r.top, maxOf(r.top, r.bottom)) } }
        // On another phone: only the hole stays. Not known yet: quiet until it is.
        crossed?.let { smash.behind = null; if (goneT + held > 0.7f) settleAway(it); return }
        if (asking) { held += dt; if (held < 3f) { goneT = goneT.coerceAtMost(Smash.QUIET - 0.01f); return }; asking = false }
        fun past(at: Float) = was < at && goneT >= at
        if (past(Smash.QUIET)) { smash.behind = route; smash.close() }
        val q = ((goneT - Smash.QUIET) / (Smash.THERE - Smash.QUIET)).coerceIn(0f, 1f); smash.along = q * q * (3 - 2 * q)
        for ((k, at) in Smash.BUMPS.withIndex()) if (past(at)) { feel(Thump.behind(k)); route.at(smash.along).let { smash.bumped(it, 60 + k); bump(it.x, it.y, 0.35f) } }
        for ((k, at) in Smash.KNOCKS.withIndex()) if (past(at)) { feel(Thump.knocking(k)); smash.burst(into, atWall(into), 40 + k, 0.2f + 0.16f * k, 4 + 3 * k); bump(atWall(into).x, atWall(into).y, 0.5f) }
        if (goneT < Smash.AWAY) return
        smash.behind = null; smash.holes.removeAll { it.size < 1f && !it.star }; after = Play.Broke; burstIn(v, into)
    }
    /** In through [into], pieces flying. */
    private fun burstIn(v: View, into: Wall) {
        smash.floor = (screen().second - navBar()).toFloat(); smash.burst(into, atWall(into), (0..999).random()); atWall(into).let { bump(it.x, it.y, 1.6f) }
        feel(Thump.burst); v.alpha = 1f; feels.value = Mood.Dizzy; going = Going.Flying; jolted = true; spin.v = 420f
        when (into) { Wall.Left -> body.throwIt(1_300 * density, -700 * density); Wall.Right -> body.throwIt(-1_300 * density, -700 * density)
            Wall.Ceiling -> body.throwIt((-260..260).random() * density, 300 * density); Wall.Floor -> body.throwIt((-260..260).random() * density, -kotlin.math.sqrt(2 * Body.GRAVITY * 0.55f * screen().second / density) * density) }
    }

    // ---- To your other phone, and back ----

    /** Where he is flying off to. */ private var leaving: Pair<String, String>? = null
    /** He got through to this phone. */ private var crossed: Pair<String, String>? = null
    /** Still finding out whether he can. */ private var asking = false
    private var held = 0f; private var outY = 0.4f
    /** What to do once he lies still. */ private var landed: (() -> Unit)? = null
    private var parcel: android.app.PendingIntent? = null

    private fun watchTravel() {
        scope.launch { Travel.events.collect { e -> when (e) {
            is Travel.Event.Come -> { delay(e.trip.wait); arrive(e.trip.wall, e.trip.y, e.from, e.fromId) }
            is Travel.Event.Go -> leave(e.toId, e.to)
            is Travel.Event.Home -> Travel.away.value?.takeIf { it.id == e.fromId }?.let { arrive(it.wall, it.y, it.name, null) }
            is Travel.Event.Five -> fives.heard(SystemClock.elapsedRealtime(), e.id, e.name, e.hard)?.let(::highFive)
            is Travel.Event.Parcel -> if (orbView?.visibility == View.VISIBLE && !DayReader.busy(this@OrbService, wide()) && thought.value?.let { it.kind != ThoughtKind.Play && it.kind != ThoughtKind.Vibe } != true) { parcel = e.open
                think(Thought(ThoughtKind.Play, "away:parcel:${SystemClock.elapsedRealtime()}", e.text, listOf(Choice("Open", ThoughtDo.Open), Choice("Later", ThoughtDo.Close)), Mood.Happy), 12_000) }
        } } }
        Travel.waiting()?.let { e -> scope.launch { delay(e.trip.wait + 300); arrive(e.trip.wall, e.trip.y, e.from, e.fromId) } }
    }
    /** Thrown through the edge: out on the nearest of your phones that is awake. */
    private fun cross() {
        if (!Travel.on(this) || DayReader.hushed(this)) return
        val all = Travel.phones().take(3); if (all.isEmpty()) return
        asking = true; val trip = Trip(Trip.through(outAt), outY, awake = true).encode()
        scope.launch { for (p in all) if (Travel.ask(p.id, trip) == null) {
            // Too late, he is back here already.
            if (going == Going.Gone && asking) { crossed = p.id to p.name; asking = false } else Travel.ask(p.id, mapOf("do" to Travel.CALL)); return@launch }
            asking = false }
    }
    /** Off to another phone because you said so. */
    private fun sendTo(id: String, name: String) {
        if (id.isEmpty() || Travel.away.value != null || leaving != null) return
        scope.launch { val no = Travel.ask(id, Trip(Trip.through(farSide()), 0.4f, 450).encode())
            if (no == null) leave(id, name) else think(Thought(ThoughtKind.Play, "away:no:${SystemClock.elapsedRealtime()}", "I can't get to your $name: $no", mood = Mood.Calm), 6_000) }
    }
    private fun farSide() = if (orbParams.x + orbPx / 2 < screen().first / 2) Wall.Right else Wall.Left
    private fun leave(id: String, name: String) {
        val v = orbView ?: return; if (Travel.away.value != null) return
        if (thoughtView != null) goAway(); val far = farSide(); halt(); outY = 0.4f; outAt = far
        if (v.visibility != View.VISIBLE || !ValueAnimator.areAnimatorsEnabled()) { settleAway(id to name); return }
        tucked.value = false; prefs.edit().putBoolean("tucked", false).apply(); leaving = id to name; threw = 0f
        run(Going.Flying); body.throwIt((if (far == Wall.Left) -3_400 else 3_400) * density, -520 * density)
    }
    /** He is there now. Here is only the hole, or nothing where he was just visiting. */
    private fun settleAway(p: Pair<String, String>) {
        val wall = if (outAt.side) outAt else if (body.x + orbPx / 2f < screen().first / 2f) Wall.Left else Wall.Right
        crossed = null; asking = false; halt()
        if (!on(this)) { stopSelf(); return }
        Travel.gone(this, Away(p.first, p.second, System.currentTimeMillis(), wall, outY.coerceIn(0.12f, 0.8f))); placeHole()
        if (orbView?.visibility == View.VISIBLE) think(Thought(ThoughtKind.Play, "away:here", "I'm on your ${p.second}! Tap the hole and I'll come back", mood = Mood.Happy), 6_000)
    }
    private fun placeHole() {
        val a = Travel.away.value ?: return; val (sw, sh) = screen(); tucked.value = false
        orbParams.x = if (a.wall == Wall.Left) -orbPx / 2 else sw - orbPx / 2; orbParams.y = (a.y * sh - orbPx / 2f).roundToInt().coerceIn(statusBar(), maxOf(statusBar(), sh - navBar() - orbPx))
        orbView?.let { it.rotation = 0f; it.alpha = 1f; if (it.isAttachedToWindow) wm.updateViewLayout(it, orbParams) }
    }
    /** Back through the hole. He comes whether or not the other phone answers. */
    private fun callBack() {
        val a = Travel.away.value ?: return
        orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); scope.launch { Travel.ask(a.id, mapOf("do" to Travel.CALL)) }
        scope.launch { delay(380); arrive(a.wall, a.y, a.name, null) }
    }
    /** Bursts in through [wall]. [fromId] is null when he only comes home. */
    private fun arrive(wall: Wall, y: Float, from: String, fromId: String?) {
        val v = orbView ?: return; val was = Travel.away.value; if (fromId == null && was == null) return
        Travel.gone(this, null); leaving = null; crossed = null; asking = false; landed = null; if (away) { goodbyeDone(); away = false; prefs.edit().putBoolean("on", true).apply() }
        if (thoughtView != null) goAway(); tucked.value = false; prefs.edit().putBoolean("tucked", false).apply(); halt(); show()
        val hello = { think(if (fromId == null) Thought(ThoughtKind.Play, "away:home", TravelTalk.home.random(), mood = Mood.Happy)
            else Thought(ThoughtKind.Play, "away:came", TravelTalk.came(from), listOf(Choice("Send me back", ThoughtDo.Travel, "$fromId\t$from"), Choice("Stay here", ThoughtDo.Close)), Mood.Happy), if (fromId == null) 3_000 else 9_000) }
        val r = room(); val o = orbPx / 2f; val (sw, sh) = screen()
        orbParams.x = when (wall) { Wall.Left -> r.left; Wall.Right -> r.right; else -> sw / 2f - o }.roundToInt(); orbParams.y = when (wall) { Wall.Ceiling -> r.top; Wall.Floor -> r.bottom; else -> (y * sh - o).coerceIn(r.top, maxOf(r.top, r.bottom)) }.roundToInt()
        throwY = (sh * 0.4f).toInt()
        // Behind another screen of Ultimate, or with animations off, he is simply there.
        if (v.visibility != View.VISIBLE || !ValueAnimator.areAnimatorsEnabled()) { val (x, y2) = resting(); goTo(x, y2); if (v.visibility == View.VISIBLE) hello(); return }
        landed = hello; run(Going.Flying); burstIn(v, wall)
    }
    private fun removeSplat() { splatView?.let { runCatching { wm.removeView(it) } }; splatView = null; splatParams = null }
    private fun dropTail() { tailView?.visibility = View.GONE; tail.clear(); goo.clear(); smash.clear(); meter.clear(); threw = 0f }
    private val goo by lazy { Goo(orbPx.toFloat(), density) }
    /** It hit something here: home feels it. */
    private fun bump(x: Float, y: Float, strength: Float) { Buddy.bumps.tryEmit(Buddy.Bump(x, y, strength)) }
    private fun atWall(w: Wall): Offset { val o = orbPx / 2f; val (sw, sh) = screen(); return when (w) { Wall.Left -> Offset(0f, body.y + o); Wall.Right -> Offset(sw.toFloat(), body.y + o); Wall.Ceiling -> Offset(body.x + o, statusBar().toFloat()); Wall.Floor -> Offset(body.x + o, (sh - navBar()).toFloat()) } }

    private var offered = false; private var noGame = 0L
    /** Three throws in a row, and he is down again: do you want to play? Once for every time you get going. */
    private fun offerGame(p: Play): Boolean {
        if (streak < 3 || offered || p == Play.Splat || !Buddy.games(this) || app?.inApp?.value == true || Buddy.playing.value || bloomView != null || Buddy.voice.value != null) return false
        if (noGame > 0 && SystemClock.elapsedRealtime() - noGame < 600_000 || thought.value?.let { it.kind != ThoughtKind.Play } == true || DayReader.hushed(this)) return false
        offered = true; val line = PlayTalk.wants.random()
        think(Thought(ThoughtKind.Play, "game:${SystemClock.elapsedRealtime()}", line, GameKind.entries.map { Choice(it.label, ThoughtDo.Game, it.name) } + Choice("Not now", ThoughtDo.NoGame), Mood.Happy), 9_000)
        if (Buddy.banter(this)) speak(line); return true
    }

    // ---- He was asleep ----

    /** He slept when this began, and hasn't said so yet. */
    private var roused = false; private var yelped = false; private var wokeAt = 0L
    /** Whatever touched or shook him: if he was asleep he is awake at once, and remembers that he was. */
    private fun rouse() {
        touched = SystemClock.elapsedRealtime(); val slept = mood.value == Mood.Sleepy && thought.value == null
        mind.value = mind.value.copy(idleMs = 0); if (feels.value == Mood.Sleepy) feels.value = null
        if (slept) { roused = true; yelped = false; feels.value = Mood.Whoa }
    }
    /** What he says about being woken, with the one thing worth knowing and what he can do. False when this is no moment to talk. */
    private fun woken(p: Play): Boolean {
        if (!Buddy.banter(this) || look.value == BuddyLook.Plain || app?.inApp?.value == true || bloomView != null || Buddy.voice.value != null || thought.value?.let { it.kind != ThoughtKind.Play } == true || DayReader.hushed(this)) return false
        val now = SystemClock.elapsedRealtime(); val how = WakeTalk.how(p, if (wokeAt > 0) now - wokeAt else null); wokeAt = now
        val line = PlayTalk.line(how, 1, lately, temper = Buddy.style(this).temper); lately += line; while (lately.size > 12) lately.removeAt(0)
        speak(line); scope.launch {
            val f = kotlinx.coroutines.withTimeoutOrNull(700) { withContext(Dispatchers.IO) { runCatching { DayReader.read(this@OrbService, mind.value.battery, mind.value.charging, 0) }.getOrNull() } }
            if (thought.value?.let { it.kind != ThoughtKind.Play } == true || going == Going.Finger || going == Going.Flying || Buddy.voice.value != null) return@launch
            val n = Buddy.news.value; think(WakeTalk.thought(line, WakeTalk.news(f, n), n, talks(), "woke:$now"), 9_000)
        }; return true
    }
    /** Back to sleep, until something wakes him again. */
    private fun nap() { thoughtJob?.cancel(); thoughtJob = scope.launch { letGo(); feels.value = Mood.Sleepy } }

    /** A few words about what you just did, in a bubble, and out loud when that is on and the phone isn't silenced or playing something. */
    private fun say(p: Play) {
        if (Travel.away.value != null) return
        // Stuck to a wall he only wants off; he tells once he is down.
        if (roused && p != Play.Splat) { roused = false; if (woken(p)) return }; if (p == Play.Woken) return
        if (offerGame(p)) return
        // Turning the phone is something you do all day: it says so now and then. A jerk gets a word every other time.
        if (p == Play.Turned || p == Play.Tipped) { val t = SystemClock.elapsedRealtime(); if (saidTurn > 0 && t - saidTurn < 180_000) return; saidTurn = t }
        if (p == Play.Jolted && jolts++ % 2 == 1) return
        if (!Buddy.banter(this) || look.value == BuddyLook.Plain || !PlayTalk.speaks(p, streak) || app?.inApp?.value == true || bloomView != null || Buddy.voice.value != null) return
        // Something that matters is being said: that stays.
        if (thought.value?.let { it.kind != ThoughtKind.Play } == true || DayReader.hushed(this)) return
        val line = PlayTalk.line(p, streak, lately, temper = Buddy.style(this).temper); lately += line; while (lately.size > 12) lately.removeAt(0)
        // Nice to him: he shows what goes with his clothes.
        if (p == Play.Petted || p == Play.HighFive || p == Play.Caught) scope.launch { Buddy.act.play(Buddy.style(this@OrbService)) }
        think(Thought(ThoughtKind.Play, "play:${SystemClock.elapsedRealtime()}", line, mood = PlayTalk.mood(p)), if (p == Play.Splat) 4_000 else 2_800)
        speak(line)
    }

    // ---- What happens to the phone, happens to it ----

    private val plugs = ArrayList<Long>()
    private var sparked = 0L
    private fun watchVibes() { scope.launch { Zaps.touched.collect { val t = SystemClock.elapsedRealtime(); if (sparked == 0L || t - sparked > 60_000) { sparked = t; delay(500); say(Play.Sparked) } } }
        scope.launch { GlowShow.felt.collect { m ->
        val now = SystemClock.elapsedRealtime(); if (m is Moment.Plug || m == Moment.Unplug) { plugs += now; plugs.removeAll { now - it > 120_000 } }
        scope.launch { delay(if (m is Moment.Plug) 2_100 else 700); react(m) }
    } } }
    private suspend fun react(m: Moment) {
        // In the air or stuck somewhere: first it comes down.
        for (i in 0 until 20) if (going != Going.Nowhere) delay(250)
        if (Travel.away.value != null || going != Going.Nowhere || !VibeTalk.wanted(this) || !getSystemService(android.os.PowerManager::class.java).isInteractive || app?.inApp?.value == true || bloomView != null || peekView != null || Buddy.voice.value != null) return
        if (thought.value?.let { it.kind != ThoughtKind.Play && it.kind != ThoughtKind.Vibe } == true || DayReader.busy(this, wide())) return
        val plugged = GlowShow.plugged.value; if (m is Moment.Plug && !plugged || m == Moment.Unplug && plugged) return
        val level = PlugFacts.read(this).level; val on = VibeTalk.of(m, level, java.time.LocalTime.now().hour, plugs.size > 3) ?: return
        val line = VibeTalk.line(on, lately); lately += line; while (lately.size > 12) lately.removeAt(0)
        // Said now, so the daily "plug me in soon" isn't said on top of it.
        if (m is Moment.Low && m.mark <= 20) ThoughtStore.save(this, ThoughtStore.memory(this).let { it.copy(said = (it.said + "battery:${java.time.LocalDate.now()}").takeLast(80)) })
        think(Thought(ThoughtKind.Vibe, "vibe:${SystemClock.elapsedRealtime()}", line, mood = on.mood), 4_200); speak(line)
    }

    private fun speak(line: String) {
        if (!Buddy.aloud(this)) return
        val am = getSystemService(android.media.AudioManager::class.java); val quiet = runCatching { getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter }.getOrDefault(1)
        if (GlowBuzz.mayListen(am.ringerMode, am.mode, am.isMusicActive, quiet)) runCatching { VoiceMouth.get(this).say(line, Buddy.pep.value.vigor) }
    }

    private fun halt() { going = Going.Nowhere; jolted = false; floatT = 0f; spin.still(); orbView?.rotation = 0f; android.view.Choreographer.getInstance().removeFrameCallback(frame); body.halt(); move.still(); after = null; dropTail(); orbView?.alpha = 1f; if (fingerOnSplat) splatView?.alpha = 0f else removeSplat(); if (feels.value == Mood.Dizzy || feels.value == Mood.Whoa) feels.value = null }
    private fun room(): Room { val (sw, sh) = screen(); val m = 6 * density; return Room(m, statusBar() + m, sw - orbPx - m, sh - navBar() - orbPx - m) }
    /** Where it comes to rest from here, by your setting. */
    private fun resting(): Pair<Int, Int> { val (sw, sh) = screen(); return clear(OrbMath.place(OrbSettings.place(this), orbParams.x, orbParams.y, orbPx, sw, sh, (6 * density).toInt(), statusBar(), navBar(), (28 * density).toInt())) }
    private fun clear(at: Pair<Int, Int>): Pair<Int, Int> { val r = KeepClear.taken.value ?: return at; val m = (6 * density).toInt(); return OrbMath.beside(at, listOf(r.left, r.top, r.right, r.bottom), orbPx, m, statusBar() + m, screen().second - navBar() - orbPx - m) }
    /** Where he sat before he made room, until you move him yourself. */
    private var seat: Pair<Int, Int>? = null
    private fun makeRoom() { scope.launch { KeepClear.taken.collectLatest { r ->
        delay(250); if (touching || tucked.value || going != Going.Nowhere || orbView == null) return@collectLatest
        val now = seat ?: (orbParams.x to orbParams.y); val to = clear(now)
        if (r != null && to != now) seat = now
        else { if (seat == null) return@collectLatest; seat = null }
        bound = to; settleSoon(0) } } }
    private fun goTo(x: Int, y: Int) {
        if (Travel.away.value != null) { placeHole(); return }
        if (going == Going.Stuck || going == Going.Gone) halt()
        prefs.edit().putInt("x", x).putInt("y", y).apply()
        if (ValueAnimator.areAnimatorsEnabled()) { goalX = x.toFloat(); goalY = y.toFloat(); run(Going.Resting) }
        else { halt(); orbParams.x = x; orbParams.y = y; orbView?.let { if (it.isAttachedToWindow) wm.updateViewLayout(it, orbParams) } }
    }

    private inner class OrbTouch : View.OnTouchListener {
        private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0
        private var dragging = false; private var playing = false; private var tosses = false
        private var held = false
        /** Touched in mid-air: that catches it, and is neither a tap nor a hold. */
        private var caught = false
        /** Touched while it was flat against a wall: that gets it off. */
        private var stuck = false; private var midair = false
        private val path = ArrayList<Triple<Long, Float, Float>>(); private val strokes = Strokes(); private var petted = false
        private val hold = Runnable { held = true; orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); if (talks()) bloom() else VoiceActivity.open(this@OrbService) }
        private val slop = ViewConfiguration.get(this@OrbService).scaledTouchSlop
        private var taking = false
        private val take = Runnable { val v = orbView ?: return@Runnable
            nearTarget.value = true; v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            val (tx, ty) = targetCenter(); goalX = tx - orbPx / 2; goalY = ty - orbPx / 2; if (ValueAnimator.areAnimatorsEnabled()) run(Going.Finger) }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            // Only the hole is here: a tap calls him back. On his way out there is nothing to hold.
            if (Travel.away.value != null) { if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < 800) callBack(); return true }
            if (leaving != null || going == Going.Gone && (asking || crossed != null)) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (going == Going.Resting) bound = goalX.roundToInt() to goalY.roundToInt(); touching = true; seat = null
                    stuck = going == Going.Stuck; midair = going == Going.Flying || going == Going.Hanging; caught = midair || stuck || going == Going.Lying
                    if (stuck) android.view.Choreographer.getInstance().removeFrameCallback(frame) else halt()
                    if (thought.value?.kind == ThoughtKind.Play) goAway(); path.clear(); path += Triple(e.eventTime, e.rawX, e.rawY)
                    downX = e.rawX; downY = e.rawY; startX = orbParams.x; startY = orbParams.y; dragging = false; held = false; rouse()
                    shock = null; if (!stuck) discharge(e.rawX, e.rawY, caught)
                    if (!caught) v.postDelayed(hold, 420)
                    strokes.start(e.rawX / density, e.rawY / density, e.eventTime); petted = false
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    path += Triple(e.eventTime, e.rawX, e.rawY); while (path.size > 40) path.removeAt(0)
                    if (stuck && !dragging && going == Going.Stuck) {
                        val away = when (splat.wall) {
                            Wall.Left -> dx
                            Wall.Right -> -dx
                            Wall.Ceiling -> dy
                            Wall.Floor -> -dy
                        } / density
                        val along = (if (splat.wall.side) dy else dx) / density
                        val enabled = ValueAnimator.areAnimatorsEnabled()
                        if (enabled && PeelMotion.holds(away, along, slop / density)) {
                            splat.pull = PeelMotion.tension(away)
                            return true
                        }
                        if (kotlin.math.abs(dx) <= slop && kotlin.math.abs(dy) <= slop) return true
                        if (enabled && splat.pull > 0f && !DayReader.hushed(this@OrbService))
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        splat.pull = 0f
                        halt()
                    }
                    if (!dragging && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) { if (held) return true; dragging = true; tosses = Buddy.tosses(this@OrbService) && !DayReader.hushed(this@OrbService); playing = tosses && Power.on(this@OrbService); windup.clear(); wound = 0f; if (tosses) meter.start(Power.wall(this@OrbService), Power.best(this@OrbService)); bound = null; v.removeCallbacks(hold); if (thoughtView != null) goAway(); v.animate().scaleX(1f).scaleY(1f).setDuration(120).start() }
                    // Stroked: hearts, and you feel it purr.
                    if (dragging && look.value != BuddyLook.Plain && wound < 0.5f && strokes.move(e.rawX / density, e.rawY / density, e.eventTime) && !DayReader.hushed(this@OrbService)) { petted = true; feels.value = Mood.Happy; bits { hearts(it) }; v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
                    if (dragging) {
                        if (tosses) { val was = wound; wound = windup.move(e.eventTime, e.rawX, e.rawY, meter.wall.swing)
                            // You feel him getting wound up: a click once he will stick, a tick for every fifth of it, and a thump when he can go right through.
                            if (wound >= 1f && was < 1f) { v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); feels.value = Mood.Dizzy } else if (wound >= meter.wall.part && was < meter.wall.part) v.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK) else if ((wound * 5).toInt() > (was * 5).toInt()) v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            else if (wound < 1f && was >= 1f && feels.value == Mood.Dizzy) feels.value = null }
                        // Wound up out of his sleep: you hear it before you let go.
                        if (roused && !yelped && wound >= 0.3f) { yelped = true; if (Buddy.banter(this@OrbService) && look.value != BuddyLook.Plain && !DayReader.hushed(this@OrbService)) speak(PlayTalk.line(Play.SpunAwake, 1, lately)) }
                        if (playing) meter.pull((if (wound >= 1f) Body.flick(path, Body.SNAP) else Body.flick(path)).let { (px, py) -> kotlin.math.hypot(px, py) / density }, wound)
                        val (tx, ty) = targetCenter()
                        // The ✕ only comes up low on the screen, and only takes it once you have held still there. Thrown past it, it flies on.
                        if (e.rawY > screen().second * 0.58f) showTarget() else hideTarget()
                        val over = OrbMath.overTarget(e.rawX, e.rawY, tx, ty, 64 * density)
                        val quick = path.lastOrNull { e.eventTime - it.first >= 60 }?.let { kotlin.math.hypot(e.rawX - it.second, e.rawY - it.third) / (e.eventTime - it.first) / density > 0.35f } ?: true
                        if (!over) { nearTarget.value = false; v.removeCallbacks(take); taking = false } else if (!nearTarget.value && (quick || !taking)) { taking = true; v.removeCallbacks(take); v.postDelayed(take, HOLD_OVER) }
                        val near = nearTarget.value
                        // Near the ✕ the orb is pulled onto it, so letting go there is easy.
                        goalX = if (near) tx - orbPx / 2 else startX + dx; goalY = if (near) ty - orbPx / 2 else startY + dy
                        if (ValueAnimator.areAnimatorsEnabled()) run(Going.Finger) else { orbParams.x = goalX.toInt(); orbParams.y = goalY.toInt(); wm.updateViewLayout(v, orbParams) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    touching = false; settleSoon(500); if (petted && feels.value == Mood.Happy) feels.value = null
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(OvershootInterpolator(3f)).start()
                    hideTarget(); v.removeCallbacks(hold); v.removeCallbacks(take); taking = false
                    if (dragging) {
                        if (nearTarget.value) { nearTarget.value = false; if (e.actionMasked == MotionEvent.ACTION_UP) { putAway(); return true } }
                        path += Triple(e.eventTime, e.rawX, e.rawY)
                        val (px, py) = if (wound >= 1f) Body.flick(path, Body.SNAP) else Body.flick(path)
                        val side = BuddyMind.tuck(goalX.toInt(), orbPx, screen().first)
                        val flung = e.actionMasked == MotionEvent.ACTION_UP && Buddy.tosses(this@OrbService) && ValueAnimator.areAnimatorsEnabled()
                        when {
                            // Pushed into the side, that is. Flung at it, it splats.
                            side != null && !(flung && kotlin.math.hypot(px, py) / density > Body.SPLAT) -> { halt(); tuck(v, side) }
                            flung && kotlin.math.hypot(px, py) / density > Body.THROW -> { out(); if (!caught) throwY = startY; run(Going.Flying); after = null; val speed = kotlin.math.hypot(px, py) / density; thrown = true; body.throwIt(px, py)
                                // Where throwing isn't a game right now, on the road or in a call, it isn't counted and nothing breaks.
                                if (!DayReader.hushed(this@OrbService)) { if (!playing) meter.start(Power.wall(this@OrbService), Power.best(this@OrbService)); threw = speed; if (Power.on(this@OrbService)) meter.release(speed) }
                                val t = SystemClock.elapsedRealtime(); streak = if (t - threwAt < 25_000) streak + 1 else 1; if (streak == 1) offered = false; threwAt = t }
                            // Where you let go, not where it has got to on its way there.
                            else -> { meter.away(); out(); val fromX = orbParams.x; val fromY = orbParams.y; orbParams.x = goalX.toInt(); orbParams.y = goalY.toInt(); val (x, y) = resting(); orbParams.x = fromX; orbParams.y = fromY; goTo(x, y); if (petted) after = Play.Petted else if (roused) after = Play.Woken }
                        }
                    } else if (stuck) {
                        splat.pull = 0f
                        if (going == Going.Stuck) {
                            if (e.actionMasked == MotionEvent.ACTION_CANCEL) {
                                lastFrame = 0L
                                android.view.Choreographer.getInstance().postFrameCallback(frame)
                            } else { after = Play.Peeled; peel() }
                        }
                    }
                    else if (caught) resting().let { (x, y) -> goTo(x, y); if (midair) after = Play.Caught }
                    // A tap is already answered by what it opens.
                    else if (e.actionMasked == MotionEvent.ACTION_UP && !held) { roused = false; if (feels.value == Mood.Whoa) feels.value = null; when {
                        // Peeking: a tap brings it out first.
                        tucked.value -> { out(); snapToEdge(v) }
                        // On the number: what it counts.
                        Buddy.news.value > 0 && e.x > orbPx * 0.52f && e.y < orbPx * 0.48f -> news()
                        talks() -> VoiceActivity.open(this@OrbService)
                        else -> bloom()
                    } } else { roused = false; if (feels.value == Mood.Whoa) feels.value = null }
                }
            }
            return true
        }
        private fun out() { tucked.value = false; prefs.edit().putBoolean("tucked", false).apply() }
    }

    /** Half over the side, with its eyes showing. */
    private fun tuck(v: View, x: Int) {
        tucked.value = true
        prefs.edit().putBoolean("tucked", true).putInt("tuckX", x).putInt("x", x).putInt("y", orbParams.y).apply()
        val from = orbParams.x
        ValueAnimator.ofFloat(0f, 1f).apply { duration = 260; addUpdateListener { a -> orbParams.x = (from + (x - from) * a.animatedValue as Float).toInt(); if (v.isAttachedToWindow) wm.updateViewLayout(v, orbParams) } }.start()
    }

    /** Where it was going when a touch stopped it on the way. */
    private var bound: Pair<Int, Int>? = null
    private var touching = false
    /** Nothing leaves it halfway: whatever stopped it, it finishes the way to its place. */
    private val settle = Runnable {
        val v = orbView
        if (v != null && Travel.away.value == null && v.visibility == View.VISIBLE && going == Going.Nowhere && !touching && !tucked.value && bloomView == null) {
            val (x, y) = bound ?: resting(); bound = null; if (x != orbParams.x || y != orbParams.y) goTo(x, y)
        }
    }
    private fun settleSoon(ms: Long) { orbView?.let { it.removeCallbacks(settle); it.postDelayed(settle, ms) } }
    private fun snapToEdge(v: View) {
        if (Travel.away.value != null) { placeHole(); return }
        val (sw, sh) = screen()
        if (tucked.value) { tuck(v, if (prefs.getInt("tuckX", 0) < 0) -orbPx * 45 / 100 else sw - orbPx * 55 / 100); return }
        val (sx, sy) = resting(); goTo(sx, sy)
    }

    private var torchOn = false
    /** The media and quick row: keys go out as media buttons (any player listens), the rest open the system's own small panels. */
    private fun quick(key: String) {
        val audio = getSystemService(android.media.AudioManager::class.java)
        fun key(code: Int) { audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code)); audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code)) }
        fun panel(action: String) { bloomClose?.invoke(); runCatching { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
        when (key) {
            "prev" -> key(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS); "next" -> key(android.view.KeyEvent.KEYCODE_MEDIA_NEXT); "playpause" -> key(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "volup" -> audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, android.media.AudioManager.FLAG_SHOW_UI)
            "voldown" -> audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI)
            "torch" -> runCatching { val cm = getSystemService(android.hardware.camera2.CameraManager::class.java); val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }; torchOn = !torchOn; cm.setTorchMode(id, torchOn) }
            "internet" -> panel(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            "sound" -> panel(android.provider.Settings.Panel.ACTION_VOLUME)
            "brightness" -> panel(android.provider.Settings.ACTION_DISPLAY_SETTINGS)
        }
    }

    private val look by lazy { MutableStateFlow(Buddy.look(this)) }
    private val mood = MutableStateFlow(Mood.Calm)
    /** What his mood comes from. */
    private val mind = MutableStateFlow(BuddyMind.Facts())
    private val tucked by lazy { MutableStateFlow(prefs.getBoolean("tucked", false)) }
    private var touched = SystemClock.elapsedRealtime()
    /** Whether a tap talks. Without a face it stays the orb it was: a tap opens the tools. */
    private fun talks() = look.value != BuddyLook.Plain && Buddy.tapTalks(this) && VoiceActivity.here(this)

    /** What it notices: the voice card, work, new notifications, music, the battery and the hour. Looked at only while the screen is on. */
    private fun watchMood() {
        scope.launch { Buddy.looks.collect { it?.let { l -> look.value = l } } }
        scope.launch {
            val power = getSystemService(android.os.PowerManager::class.java)
            while (true) {
                if (power.isInteractive && look.value != BuddyLook.Plain) {
                    val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = b?.let { it.getIntExtra("level", -1) * 100 / it.getIntExtra("scale", 100).coerceAtLeast(1) }?.takeIf { it >= 0 }
                    val music = withContext(Dispatchers.IO) { OrbMedia.playing(this@OrbService) }
                    mind.value = BuddyMind.Facts(music = music, battery = level, charging = (b?.getIntExtra("plugged", 0) ?: 0) != 0, hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), idleMs = SystemClock.elapsedRealtime() - touched)
                }
                delay(12_000)
            }
        }
        scope.launch { combine(mind, combine(Buddy.voice, feels, Buddy.pep) { v, x, p -> (v ?: x) to p }, busy, Buddy.news, tucked) { f, v, w, n, t -> BuddyMind.mood(f.copy(voice = v.first, battery = v.second.level ?: f.battery, charging = if (v.second.level == null) f.charging else v.second.charging, working = w, news = n > 0, tucked = t)) }.collect { mood.value = it } }
    }

    // ---- What it has on its mind ----

    private var thoughtView: View? = null
    internal val thought = MutableStateFlow<Thought?>(null)
    private val thoughtShown = MutableStateFlow(false)
    private var thoughtJob: kotlinx.coroutines.Job? = null
    /** The face that goes with what it is saying. */
    private val feels = MutableStateFlow<Mood?>(null)
    private fun wide() = screen().let { (w, h) -> w > h * 1.25f }

    /** Looks at your day once a minute while the screen is on, and speaks up when there is a reason to. */
    private fun watchDay() {
        // Parked: he asks (or says so), and lets go of it when you drive on.
        scope.launch { ParkTalk.now.collect { p ->
            if (p == null) { inTurn.drop("park:"); if (thought.value?.key?.startsWith("park:") == true) goAway(); return@collect }
            val left = p.endsAtMs - System.currentTimeMillis()
            think(Thought(ThoughtKind.Work, "park:${p.atMs}", ParkTalk.say(p), when { p.done -> emptyList(); p.sure -> listOf(Choice("Still driving", ThoughtDo.Parked, "no"))
                else -> listOf(Choice("Yes, finish up", ThoughtDo.Parked, "yes"), Choice("Still driving", ThoughtDo.Parked, "no")) }, if (p.done) Mood.Happy else Mood.Curious), if (p.done) 4_000 else if (p.sure) left.coerceIn(1_000, 10_000) else 20_000)
        } }
        // The steps on the way, and how it went. If now is a bad time, the page asks when you come back to it.
        scope.launch { Buddy.voice.map { it == null }.distinctUntilChanged().drop(1).collect { if (it) nextInTurn() } }
        scope.launch { Tries.say.collect { t -> if (!DayReader.busy(this@OrbService, wide())) think(t, if (t.key.startsWith("try:")) 14_000 else 30_000) } }
        scope.launch { ShiftKeeper.say.collect { r -> think(Thought(ThoughtKind.Work, r.key, r.text, r.choices.map { (l, a) -> Choice(l, ThoughtDo.Work, a) }, if (r.asks) Mood.Curious else Mood.Happy), 25_000) } }
        scope.launch { Reminders.ringing.collect { r -> if (r != null) { Reminders.ringing.value = null; if (!DayReader.busy(this@OrbService, wide())) think(Thoughts.reminder(r), 30_000) } } }
        scope.launch {
            val power = getSystemService(android.os.PowerManager::class.java)
            var since = SystemClock.elapsedRealtime(); var last = since
            // Fresh from an update he says so soon, not a minute later.
            var first = VersionSeen.arrived(this@OrbService) != null
            while (true) {
                delay(if (first) 4_000 else 60_000); first = false
                val t = SystemClock.elapsedRealtime()
                // Slept or dark in between: the stretch of looking at the screen starts over.
                if (!power.isInteractive || t - last > 150_000) since = t
                last = t
                // How the phone usually is at this hour, in a few numbers. He says something only when today is different.
                val sight = if (power.isInteractive) withContext(Dispatchers.IO) { runCatching { val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    HunchStore.glimpse(this@OrbService, b?.let { it.getIntExtra("level", -1) * 100 / it.getIntExtra("scale", 100).coerceAtLeast(1) }?.takeIf { it >= 0 }, (b?.getIntExtra("plugged", 0) ?: 0) != 0).also { HunchStore.look(this@OrbService, it) } }.getOrNull() } else null
                if (!power.isInteractive || app?.inApp?.value == true || thoughtView != null || bloomView != null || peekView != null || Buddy.voice.value != null || DayReader.busy(this@OrbService, wide())) continue
                val said = withContext(Dispatchers.IO) { runCatching {
                    val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = b?.let { it.getIntExtra("level", -1) * 100 / it.getIntExtra("scale", 100).coerceAtLeast(1) }?.takeIf { it >= 0 }
                    val f = DayReader.read(this@OrbService, level, (b?.getIntExtra("plugged", 0) ?: 0) != 0, ((t - since) / 60_000).toInt()).copy(hunch = sight?.let { runCatching { HunchStore.tell(this@OrbService, it) }.getOrNull() })
                    val m = ThoughtStore.memory(this@OrbService)
                    Thoughts.pick(f, m, ThoughtStore.chatty(this@OrbService))?.also { ThoughtStore.save(this@OrbService, m.said(it, f)); if (it.kind == ThoughtKind.Cheer) CheerNews.told(this@OrbService, f.now); if (it.key.startsWith("updated:")) VersionSeen.seen(this@OrbService); if (it.kind == ThoughtKind.Fresh) f.fresh?.let { x -> Fresh.told(this@OrbService, x.id, f.now) }; f.waiting?.takeIf { w -> it.key.startsWith("again:${w.id}:") }?.let { w -> Reminders.get(this@OrbService).nagged(w.id) } }
                }.getOrNull() } ?: continue
                think(said, if (said.kind == ThoughtKind.Update) 25_000 else 15_000); if (said.kind == ThoughtKind.Cheer || said.kind == ThoughtKind.Update) speak(said.text)
            }
        }
    }

    // ---- something you asked him to make: he comes back with it, and you say where it goes
    private fun watchMade() { scope.launch { Maker.made.collect { m ->
        // Not in the car, in a call or on the lock screen: it waits for you.
        while (DayReader.hushed(this@OrbService) || !getSystemService(android.os.PowerManager::class.java).isInteractive || Buddy.voice.value != null) delay(3_000)
        think(Thought(ThoughtKind.Made, "made:${m.id}", m.said, buildList {
            if (m.computer && m.uri != null) add(Choice("To my computer", ThoughtDo.Made, "computer"))
            else if ((m.uri != null || m.app != null) && m.ok) add(Choice(m.app?.let { p -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)) }.getOrNull()?.let { "Send on $it" } } ?: if (m.place == "Discord" && packageManager.getLaunchIntentForPackage(DISCORD) != null) "Send on Discord" else "Send it", ThoughtDo.Made, "send"))
            if (m.uri != null) add(Choice("Show me", ThoughtDo.Made, "show")); if (m.text != null) add(Choice("Copy", ThoughtDo.Made, "copy"))
        }, if (m.ok) Mood.Happy else Mood.Calm), 20_000)
        delay(1_000)
    } } }
    private fun made(m: Made, what: String) {
        if (what == "copy") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("What was said", m.text)); think(Thought(ThoughtKind.Made, "made:${m.id}:ok", "Copied, all of it", mood = Mood.Happy), 2_600); return }
        if (what == "computer") { val u = m.uri ?: return; (application as UltimateApp).sendServer.offer(listOf(u)); runCatching { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "send").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; return }
        // The app you named, with the file or the words in it. You pick who, and press send there.
        if (what == "send" && m.app != null) { val t = Thing("", m.id, m.uri, m.mime, m.text); if (runCatching { startActivity(ThatReader.send(t, m.app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return }
        val u = m.uri ?: return
        val i = if (what == "show") Intent(Intent.ACTION_VIEW).setDataAndType(u, m.mime) else Intent(Intent.ACTION_SEND).setType(m.mime).putExtra(Intent.EXTRA_STREAM, u).apply { clipData = android.content.ClipData.newRawUri(null, u) }
            .let { s -> if (m.place == "Discord" && packageManager.getLaunchIntentForPackage(DISCORD) != null) s.setPackage(DISCORD) else Intent.createChooser(s, null) }
        if (runCatching { startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) think(Thought(ThoughtKind.Made, "made:${m.id}:no", "Nothing here could open that. It's in your gallery.", mood = Mood.Calm), 5_000)
    }

    // ---- a moment you keep: the light of the screen falls into him, and he says what he has
    private var keepView: View? = null
    private fun watchKeeps() { scope.launch { Keeps.kept.collect { k -> if (Travel.away.value == null && getSystemService(android.os.PowerManager::class.java).isInteractive && !DayReader.hushed(this@OrbService)) catchIt(k) } } }
    private fun catchIt(k: Keepsake) {
        dropKeep(); halt()
        val (sw, sh) = screen(); val h = SkyMath.height(k, java.time.ZoneId.systemDefault()); val (a, b) = SkyColors.at(h)
        fun say() { if (Buddy.voice.value == null && bloomView == null) think(Thought(ThoughtKind.Keep, "kept:${k.at}", KeepTalk.kept(k), listOf(Choice("See it", ThoughtDo.Keep, "${k.at}"), Choice("Undo", ThoughtDo.Unkeep, "${k.at}")), Mood.Happy), 7_000) }
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { say(); return }
        val to = androidx.compose.ui.geometry.Offset(orbParams.x + orbPx / 2f, orbParams.y + orbPx / 2f); val p = androidx.compose.runtime.mutableFloatStateOf(0f)
        val v = compose { androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { gather(p.floatValue, to, orbPx / 2f, b, a, k.at) } }
        if (runCatching { wm.addView(v, overlayParams(sw, sh, touchable = false)) }.isFailure) { say(); return }
        keepView = v; feels.value = Mood.Whoa
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply { duration = 1_150; interpolator = android.view.animation.LinearInterpolator(); addUpdateListener { p.floatValue = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { if (keepView === v) { dropKeep(); feels.value = null; orbView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); say() } } }) }.start()
    }
    private fun dropKeep() { keepView?.let { runCatching { wm.removeView(it) } }; keepView = null }

    /** Walks your watch notices, and what became of a recording. */
    private var pushed = -60_000L
    private fun watchWalks() {
        val senses = app?.senses ?: return
        scope.launch { senses.signals.collect { s -> when (s.key) {
            "watch:walking", "watch:running" -> askWalk(s.kind, home = false)
            "movement:failed" -> tellWalk(WalkAsk.failed(s.label), 8_000)
            "movement:saved" -> if ("seen" !in s.data) tellWalk(WalkAsk.saved(), 8_000)
            "movement:short" -> tellWalk(WalkAsk.short(), 4_500)
            // A hand pushed at the phone while Echo listens is a hand pushed at him.
            "echo:push", "echo:learned_push" -> if (loose() && SystemClock.elapsedRealtime() - pushed > 8_000) { pushed = SystemClock.elapsedRealtime(); hop(Play.Waved, 380f) }
        } } }
        scope.launch { senses.sessions.map { NowReader.recording(this@OrbService) }.distinctUntilChanged().drop(1).collect { if (it) tellWalk(WalkAsk.started(), 6_000) } }
    }
    private fun tellWalk(t: Thought, ms: Long) { if (!DayReader.hushed(this) && getSystemService(android.os.PowerManager::class.java).isInteractive) think(t, ms) }
    /** On [home] a bubble takes the place of a card that would have been there anyway, so it may also come in Do Not Disturb. He never says it aloud. */
    private fun askWalk(kind: String?, home: Boolean) {
        val now = System.currentTimeMillis()
        if (kind == null || !WalkAsk.due(this, now) || thoughtView != null || bloomView != null || peekView != null || Buddy.voice.value != null) return
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive || (if (home) DayReader.hushed(this) else DayReader.busy(this, wide()))) return
        WalkAsk.asked(this, now); think(WalkAsk.ask(kind, now), 20_000)
    }
    private fun walk(what: String) { when (what) {
        "go" -> { think(WalkAsk.starting(), 5_000); NowReader.act(this, "movement.record") }
        "no" -> { WalkAsk.no(this, System.currentTimeMillis()); goAway() }
        "stop" -> { goAway(); NowReader.stopRecording(this) }
        else -> { goAway(); NowReader.act(this, "movement.open") }
    } }

    private val inTurn = InTurn(); private var answering = false
    /** What waited, once there is room for it. */
    private fun nextInTurn() { scope.launch { delay(700); if (thoughtView == null && bloomView == null && peekView == null && Buddy.voice.value == null && app?.inApp?.value != true && getSystemService(android.os.PowerManager::class.java).isInteractive) inTurn.next(SystemClock.elapsedRealtime())?.let { (t, ms) -> think(t, ms) } } }

    private fun think(t: Thought, forMs: Long) {
        // While he is away only what matters is said here. On the watch or in a browser he says it there.
        if (!t.key.startsWith("away:")) Travel.at(Travel.away.value?.id)?.say(t)
        if (Travel.away.value != null && (t.kind == ThoughtKind.Play || t.kind == ThoughtKind.Vibe) && !t.key.startsWith("away:")) return
        if (inTurn.waits(thought.value, t, Buddy.voice.value != null, answering)) { inTurn.add(t, forMs, SystemClock.elapsedRealtime()); return }
        thoughtJob?.cancel(); thought.value = t; feels.value = t.mood
        if (thoughtView == null) {
            val (sw, sh) = screen()
            val orbAt = orbParams.x.coerceIn(0, sw - orbPx); val onLeft = orbAt + orbPx / 2 < sw / 2
            // The part of it that shows, when it is tucked into the side.
            val edge = if (onLeft) orbParams.x + orbPx else sw - orbParams.x
            val w = (300 * density).toInt().coerceAtMost(sw - edge - (8 * density).toInt())
            val p = overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = if (onLeft) edge else sw - edge - w
                y = orbParams.y.coerceAtMost(sh - (190 * density).toInt()).coerceAtLeast(0)
            }
            thoughtView = compose {
                val now by thought.collectAsState(); val on by thoughtShown.collectAsState()
                now?.let { ThoughtBubble(it, on, onLeft, onChoice = { c -> choose(it, c) }) { closed(it) } }
            }.also { v ->
                // It takes its full size at once; near the bottom it goes up until all of it fits, before you see it.
                v.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ -> val most = (sh - (bottom - top) - (24 * density).toInt()).coerceAtLeast(0); if (p.y > most && thoughtView === v) { p.y = most; v.post { if (thoughtView === v) runCatching { wm.updateViewLayout(v, p) } } } }
                wm.addView(v, p)
            }
        }
        // The window first, then the growing: it starts from nothing.
        scope.launch { delay(16); thoughtShown.value = true }
        thoughtJob = scope.launch { delay(forMs); letGo() }
    }

    private suspend fun letGo() { thoughtShown.value = false; feels.value = null; delay(350); thoughtView?.let { runCatching { wm.removeView(it) } }; thoughtView = null; thought.value = null; nextInTurn() }
    private fun goAway() { thoughtJob?.cancel(); thoughtJob = scope.launch { letGo() } }
    private fun closed(t: Thought) { if (t.kind != ThoughtKind.Work && t.kind != ThoughtKind.Reminder && t.kind != ThoughtKind.Play && t.kind != ThoughtKind.Vibe) ThoughtStore.save(this, ThoughtStore.memory(this).closed(t.kind, System.currentTimeMillis())); goAway() }

    internal fun choose(t: Thought, c: Choice) { answering = true; try { chosen(t, c) } finally { answering = false } }
    private fun chosen(t: Thought, c: Choice) {
        ThoughtStore.save(this, ThoughtStore.memory(this).liked(t.kind))
        when (c.what) {
            ThoughtDo.Close -> goAway()
            ThoughtDo.Parked -> { goAway(); ParkTalk.answer?.invoke(c.arg == "yes") }
            ThoughtDo.Travel -> { goAway(); sendTo(c.arg.substringBefore('\t'), c.arg.substringAfter('\t')) }
            ThoughtDo.Open -> { goAway(); parcel?.let(::sendIntent); parcel = null }
            ThoughtDo.Game -> { goAway(); streak = 0; runCatching { PlayActivity.open(this, GameKind.valueOf(c.arg)) } }
            ThoughtDo.NoGame -> { goAway(); noGame = SystemClock.elapsedRealtime() }
            ThoughtDo.Update -> { goAway(); runCatching { startActivity(Intent(this, UpdateInstallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
            ThoughtDo.WhatsNew -> { goAway(); runCatching { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_NEWS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.orSay(this) }
            ThoughtDo.Watch -> { val yes = c.arg == "yes"; UpdateLook.set(this, yes); think(Thought(t.kind, t.key + ":ok", if (yes) "On it! I'll tell you when there's one." else "Okay! You can change that in my settings.", mood = if (yes) Mood.Happy else Mood.Calm), 4_000) }
            ThoughtDo.Try -> { goAway(); runCatching { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, c.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.orSay(this) }
            ThoughtDo.Walk -> walk(c.arg)
            ThoughtDo.News -> { goAway(); news() }
            ThoughtDo.Diary -> { goAway(); runCatching { startActivity(Intent().setClassName(this, "app.ultimate.alfie.ChatActivity").putExtra("diary", c.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
            ThoughtDo.Plan -> { goAway(); PlanCatch.by(c.arg)?.let { p -> runCatching { startActivity(PlanCatch.entry(p)) }.orSay(this); PlanCatch.drop(p.key) } }
            ThoughtDo.NoPlan -> { PlanCatch.drop(c.arg); goAway() }
            ThoughtDo.Talk -> { goAway(); VoiceActivity.open(this) }
            ThoughtDo.Nap -> nap()
            ThoughtDo.Night -> { goAway(); runCatching { NightActivity.open(this) }.orSay(this) }
            ThoughtDo.Keep -> { goAway(); runCatching { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "keeps").putExtra(MainActivity.EXTRA_QUERY, c.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }.orSay(this) }
            ThoughtDo.Unkeep -> { c.arg.toLongOrNull()?.let { Keeps.get(this).remove(it); Keeps.get(this).forget(it) }; think(Thought(t.kind, t.key + ":ok", "Okay, I let it go.", mood = Mood.Calm), 2_600) }
            ThoughtDo.Made -> { goAway(); Maker.last?.let { made(it, c.arg) } }
            ThoughtDo.Verdict -> { val id = c.arg.substringBefore(':'); val v = Verdict.valueOf(c.arg.substringAfter(':')); Tries.answer(this, id, v); think(TryTalk.after(id, v), 12_000) }
            ThoughtDo.Tried -> { Fresh.did(this, c.arg); think(Thought(t.kind, t.key + ":ok", "Nice! I won't bring it up again.", mood = Mood.Happy), 3_200) }
            ThoughtDo.Done -> { c.arg.toLongOrNull()?.let { Reminders.get(this).done(it) }; think(Thought(t.kind, t.key + ":ok", "Nice, done!", mood = Mood.Happy), 3_200) }
            ThoughtDo.Later -> { c.arg.toLongOrNull()?.let { Reminders.get(this).later(it, 60) }; think(Thought(t.kind, t.key + ":ok", "Okay, I'll ask again in an hour", mood = Mood.Calm), 3_200) }
            ThoughtDo.Feel -> { val f = Feeling.valueOf(c.arg); ThoughtStore.feel(this, java.time.LocalDate.now().toString(), f); think(Thought(t.kind, t.key + ":ok", f.answer, mood = if (f == Feeling.Rough) Mood.Calm else Mood.Happy), 4_500) }
            // Some phones keep the sound behind Do Not Disturb access; then its settings open.
            ThoughtDo.Sound -> { val on = runCatching { getSystemService(android.media.AudioManager::class.java).let { it.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL; it.ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL } }.getOrDefault(false); Fresh.did(this, "hunch")
                if (on) think(Thought(t.kind, t.key + ":ok", "Sound's on", mood = Mood.Happy), 3_200) else { goAway(); runCatching { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) } }
            ThoughtDo.Alarm -> { if (t.kind == ThoughtKind.Hunch) Fresh.did(this, "hunch"); goAway(); val at = java.time.Instant.ofEpochMilli(c.arg.toLong()).atZone(java.time.ZoneId.systemDefault())
                // The clock app opens with the time filled in, for you to change or save.
                runCatching { startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, at.hour).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, at.minute).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
            ThoughtDo.Work -> { val back = Shifts.get(this).act(c.arg); ShiftKeeper.wake(); if (back == null) goAway() else think(Thought(t.kind, t.key + ":ok", back, mood = Mood.Happy), if (back.length > 60) 9_000 else 3_200) }
            ThoughtDo.Directions -> { goAway(); runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(c.arg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
        }
    }

    private var away = false; private var awayView: View? = null; private var awayJob: kotlinx.coroutines.Job? = null
    /** Gone from the screen, with a few seconds to change your mind; only then is it really off. */
    private fun putAway() {
        if (away) return
        away = true; halt(); goAway(); prefs.edit().putBoolean("on", false).remove("backAt").apply(); show()
        fun off(backAt: Long?) { if (backAt != null) prefs.edit().putLong("backAt", backAt).apply(); goodbyeDone(); stopSelf() }
        val shown = runCatching {
            val v = compose { AwayCard(onBack = { prefs.edit().putBoolean("on", true).apply(); back() }, onHour = { off(System.currentTimeMillis() + 3_600_000) }) }
            val (sw, sh) = screen(); val w = minOf(sw - (24 * density).toInt(), (360 * density).toInt()); val h = (64 * density).toInt()
            wm.addView(v, overlayParams(w, h).apply { x = (sw - w) / 2; y = sh - navBar() - h - (24 * density).toInt() }); awayView = v
        }.isSuccess
        if (!shown) { off(null); return }
        awayJob = scope.launch { delay(8_000); off(null) }
    }
    private fun goodbyeDone() { awayJob?.cancel(); awayJob = null; awayView?.let { runCatching { wm.removeView(it) } }; awayView = null }
    /** Back on its side, away from the ✕ it was dropped on. */
    private fun back() {
        goodbyeDone(); away = false; orbParams.y = (screen().second * 0.4f).toInt()
        val (x, y) = resting(); orbParams.x = x; orbParams.y = y; prefs.edit().putInt("x", x).putInt("y", y).apply()
        orbView?.let { if (it.isAttachedToWindow) wm.updateViewLayout(it, orbParams) }; show()
    }

    // ---- The ✕ that appears while dragging ----

    private fun targetCenter(): Pair<Float, Float> { val (sw, sh) = screen(); return sw / 2f to sh - navBar() - 90 * density }

    private fun showTarget() {
        if (targetView != null) return
        val size = (72 * density).toInt()
        val (cx, cy) = targetCenter()
        val p = overlayParams(size, size, touchable = false).apply { x = (cx - size / 2).toInt(); y = (cy - size / 2).toInt() }
        targetView = compose { DismissTarget(nearTarget) }.also { wm.addView(it, p) }
    }

    private fun hideTarget() { targetView?.let { runCatching { wm.removeView(it) } }; targetView = null }

    /**
     * Steps aside while Ultimate is on screen (the jump bubble is there), and counts the notifications waiting
     * in the shade that you haven't looked at, for its number: clear or open one there and it counts down.
     */
    private fun watchApp() {
        scope.launch { Buddy.playing.collect { show() } }
        scope.launch { Buddy.shade.collect { show() } }
        scope.launch { Buddy.looking.collect { show() } }
        scope.launch { Buddy.driven.collect { show() } }
        makeRoom()
        // The cursor flies from where he is.
        Buddy.where = { if (orbView?.visibility == View.VISIBLE) orbParams.x + orbPx / 2f to orbParams.y + orbPx / 2f else null }
        val a = app ?: return
        scope.launch { combine(a.inApp, Buddy.voice) { inside, _ -> inside }.collect { inside -> if (!inside) recalledInside = false; show(); if (inside) bloomClose?.invoke() } }
        if (BuildConfig.HAS_INBOX) scope.launch {
            LiveNotifications.waiting.collect { Buddy.news.value = News.fresh(it.values, Buddy.seen(this@OrbService)) }
        }
    }
    /** Already on screen in some other way: in a game, in the shade, in his camera, or as the cursor. */
    private val elsewhere get() = Buddy.playing.value || Buddy.shade.value || Buddy.looking.value || Buddy.driven.value
    /** Out of the way in Ultimate, behind its own menu, and while the voice card is open, which has its face already. */
    private fun show() { if ((going == Going.Stuck || going == Going.Gone) && (inside || Buddy.voice.value != null || elsewhere)) { val to = crossed; if (to != null) settleAway(to) else resting().let { (x, y) -> halt(); orbParams.x = x; orbParams.y = y } }
        if (inside || Buddy.voice.value != null || elsewhere) tailView?.visibility = View.GONE
        orbView?.visibility = if (away || inside || Buddy.voice.value != null || elsewhere) View.GONE else if (bloomView != null) View.INVISIBLE else View.VISIBLE
        Buddy.shown.value = orbView?.visibility == View.VISIBLE
        settleSoon(200) }

    /** What the number stands for. Looking at it counts as seen. */
    private fun news() {
        if (bloomView != null) return
        halt()
        val groups = News.groups(LiveNotifications.waiting.value.values, Buddy.seen(this)); Buddy.see(this)
        val open = mutableStateOf(false); lateinit var view: View
        fun close(then: () -> Unit = {}) { open.value = false; scope.launch { delay(260); runCatching { wm.removeView(view) }; bloomView = null; bloomClose = null; show(); then() } }
        view = compose { NewsCard(open.value, groups, look.collectAsState().value, System.currentTimeMillis(), onOpen = { w -> close { openNote(GlanceNote(w.key, w.pkg, w.app, w.text)) } }, onHistory = { close { launch("inbox") } }, onApp = { g -> close { launch("inbox", query = g.app) } }) { close() } }
        orbView?.visibility = View.INVISIBLE
        wm.addView(view, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)); bloomView = view; bloomClose = { close() }
        scope.launch { delay(16); open.value = true }
    }

    private var bloomClose: (() -> Unit)? = null

    /** What the orb shows at a glance when it opens: today's numbers and the latest notifications. */
    private fun glance(): OrbGlance {
        val a = app ?: return OrbGlance()
        val now = System.currentTimeMillis()
        val start = TimelineMath.startOf(TimelineMath.dayOf(now))
        val today = if (BuildConfig.HAS_INBOX) runCatching { a.notificationLog.since(start, limit = 5_000) }.getOrDefault(emptyList()) else emptyList()
        val senders = today.groupingBy { it.app }.eachCount().entries.sortedByDescending { it.value }.take(4).map { it.key to it.value }
        val copied = if (BuildConfig.HAS_CLIPS) a.clips.clips.value.filter { it.at >= start }.sortedByDescending { it.at }.take(4).map { it.text } else emptyList()
        val focus = if (BuildConfig.HAS_FOCUS) a.focus.current.value?.let { "${it.task.ifBlank { "Focus" }} · ${FocusMath.countdown(it.left(now))} left" } else null
        val latest = if (BuildConfig.HAS_INBOX) runCatching { a.notificationLog.search("", null, false, limit = 20).map { GlanceNote(it.key, it.pkg, it.app, listOf(it.title, it.text).filter { s -> s.isNotBlank() }.joinToString(": ")) } }.getOrDefault(emptyList()) else emptyList()
        return OrbGlance(if (BuildConfig.HAS_INBOX) today.size else null, senders, copied, focus, latest)
    }

    private fun sendIntent(pi: android.app.PendingIntent): Boolean =
        runCatching {
                val opts = if (Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
                pi.send(this, 0, null, null, null, null, opts); true
            }.getOrDefault(false)

    /** Opens a notification the way tapping it in the shade would; if it is gone from the shade, opens its app. */
    private fun openNote(n: GlanceNote) {
        val sent = LiveNotifications.intent(n.key)?.let(::sendIntent) ?: false
        if (!sent) packageManager.getLaunchIntentForPackage(n.pkg)?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(this) }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultimate", text))
        android.widget.Toast.makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    // ---- Bloom: the tools around the orb ----

    private fun actions(): List<OrbAction> {
        val tools = app?.tools.orEmpty()
        val ids = tools.map { it.id }.toSet()
        val all = listOf(
            OrbAction("home", "Ultimate", Icons.Rounded.AutoAwesome, null),
            OrbAction("clips", "Clipboard", tools.firstOrNull { it.id == "clips" }?.icon ?: Icons.Rounded.AutoAwesome, "clips"),
            OrbAction("recorder", "Record", tools.firstOrNull { it.id == "recorder" }?.icon ?: Icons.Rounded.AutoAwesome, "recorder"),
            OrbAction("voice", "Talk", Icons.Rounded.Mic, null),
            OrbAction("lens", "Camera", Icons.Rounded.PhotoCamera, null),
            OrbAction("keep", "Save moment", Icons.Rounded.Favorite, null),
            chakraAction,
            OrbAction("terminal", "Terminal", tools.firstOrNull { it.id == "terminal" }?.icon ?: Icons.Rounded.AutoAwesome, "terminal"),
            OrbAction("storage", "Storage", tools.firstOrNull { it.id == "storage" }?.icon ?: Icons.Rounded.AutoAwesome, "storage"),
            OrbAction("send", "Computer", tools.firstOrNull { it.id == "send" }?.icon ?: Icons.Rounded.AutoAwesome, "send"),
            OrbAction("inbox", "Notifications", tools.firstOrNull { it.id == "inbox" }?.icon ?: Icons.Rounded.AutoAwesome, "inbox"),
            OrbAction("media", "Media and quick", Icons.Rounded.MusicNote, null),
            OrbAction("cleanup", "Clean up", tools.firstOrNull { it.id == "cleanup" }?.icon ?: Icons.Rounded.AutoAwesome, "cleanup"),
        ).filter { it.toolId == null || it.toolId in ids }
        // Home stays first. Tools you pinned (hold one in More) come next, in the order you pinned them; without pins the
        // rest learn from what you tap most. More is always last, for everything else.
        val pinned = pins().mapNotNull { key -> everything().firstOrNull { it.key == key } }
        val rest = if (pinned.isNotEmpty()) pinned.take(6) else OrbMath.byUse(all.drop(1), { it.key }) { prefs.getInt("use.$it", 0) }.take(6)
        return listOf(all.first()) + rest + OrbAction("more", "More", Icons.Rounded.Apps, null)
    }

    /** Every tool, for the More drawer. */
    private fun everything(): List<OrbAction> = buildList {
        app?.tools.orEmpty().forEach {
            add(OrbAction(it.id, it.title, it.icon, it.id))
            if (it.id == YouTarget.TOOL_ID) add(chakraAction)
        }
    }

    private fun pins(): List<String> = prefs.getString("pins", "").orEmpty().split(',').filter { it.isNotBlank() }
    private fun togglePin(key: String): List<String> {
        val now = pins().let { if (key in it) it - key else (it + key).takeLast(6) }
        prefs.edit().putString("pins", now.joinToString(",")).apply()
        return now
    }

    private fun bloom() {
        if (bloomView != null) return
        halt()
        val (sw, sh) = screen()
        val cx = orbParams.x + orbPx / 2f; val cy = orbParams.y + orbPx / 2f
        val list = actions()
        val spots = OrbMath.stack(cx, cy, list.size, 54 * density, PILL_W * density, orbPx / 2f + 14 * density, 26 * density, sw.toFloat(), sh.toFloat(), 16 * density)
        val pinned = mutableStateOf(pins().toSet())
        Buddy.see(this)
        val glance = glance()
        val open = mutableStateOf(true)
        val origin = MutableStateFlow(IntOffset.Zero)
        lateinit var view: View
        fun close(then: (() -> Unit)? = null) {
            open.value = false
            scope.launch { delay(230); runCatching { wm.removeView(view) }; bloomView = null; bloomClose = null; show(); then?.invoke() }
        }
        view = compose {
            Bloom(open.value, cx, cy, list, spots, orbPx, origin, everything(), pinned.value, glance, app, onQuick = { quick(it) }, nowPlaying = { OrbMedia.nowPlaying(this@OrbService) },
                onKeyboard = { on -> runCatching { (view.layoutParams as WindowManager.LayoutParams).apply { flags = if (on) flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() else flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE }.also { wm.updateViewLayout(view, it) } } },
                onOpenTool = { id -> close { launch(id) } },
                onOpenNote = { n -> close { openNote(n) } }, onCopy = { copy(it) },
                onPin = { pinned.value = togglePin(it).toSet() }, onPick = { a ->
                prefs.edit().putInt("use.${a.key}", prefs.getInt("use.${a.key}", 0) + 1).apply()
                // Record asks which: voice, video or the screen. The next tap starts it.
                close { if (a.key == "voice") VoiceActivity.open(this) else if (a.key == "lens") Lens.open(this) else if (a.key == "keep") Keeps.get(this).saveSeen() else if (a.key == "recorder") runCatching { startActivity(Record.ask(this)) }.orSay(this) else launch(a.toolId, a.source) }
            }) { close() }
        }
        orbView?.visibility = View.INVISIBLE
        wm.addView(view, overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT))
        // The orb's position is in screen pixels; the bloom draws in its window's, which may not start at the screen's corner.
        view.post { IntArray(2).also { view.getLocationOnScreen(it); origin.value = IntOffset(it[0], it[1]) } }
        bloomView = view
        bloomClose = { close() }
    }

    private fun launch(toolId: String?, source: String? = null, query: String? = null) {
        // Holding "display over other apps" lets the orb open Ultimate from the background.
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { toolId?.let { putExtra(MainActivity.EXTRA_TOOL, it) }; source?.let { putExtra(MainActivity.EXTRA_SOURCE, it) }; query?.let { putExtra(MainActivity.EXTRA_QUERY, it) } })
    }

    // ---- Peeks: a card that slides out of the orb ----

    private fun showPeek(text: String, toolId: String?) {
        peekJob?.cancel()
        peek.value = text to toolId
        if (peekView == null) {
            val (sw, _) = screen()
            val onLeft = orbParams.x + orbPx / 2 < sw / 2
            val w = (240 * density).toInt()
            val p = overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT).apply {
                x = if (onLeft) orbParams.x + orbPx + (6 * density).toInt() else orbParams.x - w - (6 * density).toInt()
                y = orbParams.y + (6 * density).toInt()
            }
            peekView = compose { PeekCard(peek, onLeft) { t -> peek.value = null; launch(t) } }.also { wm.addView(it, p) }
        }
        peekJob = scope.launch {
            delay(4200); peek.value = null; delay(300)
            peekView?.let { runCatching { wm.removeView(it) } }; peekView = null
        }
    }

    private fun watchWork() {
        val sources = app?.work?.sources.orEmpty()
        if (sources.isEmpty()) return
        val last = HashMap<String, Boolean>()
        scope.launch {
            combine(sources.map { s -> s.work }) { it.toList() }.collect { snaps ->
                val running = snaps.filter { it.active }
                busy.value = running.isNotEmpty()
                workIcon.value = sources.zip(snaps).firstOrNull { it.second.active }?.first?.workId?.let { id -> workGlyph(id) ?: app?.tools?.firstOrNull { it.id == id }?.icon }
                progress.value = running.mapNotNull { it.percent }.takeIf { it.isNotEmpty() }?.average()?.toFloat()?.div(100f)
                sources.zip(snaps).forEach { (src, w) ->
                    if (last[src.workId] == true && !w.active) showPeek(w.doneTitle ?: (if (w.failed) "${src.workTitle} stopped" else "${src.workTitle} finished"), src.workId)
                    last[src.workId] = w.active
                }
            }
        }
    }

    // ---- Drop text on the orb to keep it ----

    private fun onDrag(e: DragEvent): Boolean = when (e.action) {
        DragEvent.ACTION_DRAG_STARTED -> e.clipDescription?.let { it.hasMimeType("text/*") } ?: false
        DragEvent.ACTION_DRAG_ENTERED -> { dropHover.value = true; true }
        DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { dropHover.value = false; true }
        DragEvent.ACTION_DROP -> {
            dropHover.value = false
            val text = e.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (text.isNotBlank()) {
                app?.clips?.add(text, "Orb")
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultimate", text))
                showPeek("Kept and copied: " + text.lines().first().take(60), "clips")
            }
            true
        }
        else -> true
    }

    companion object {
        /** How long he shakes after a shock, in seconds. */ private const val SHAKES = 0.55f

        private const val RECALL = "app.ultimate.orb.RECALL"
        internal fun recall(c: Context): Boolean {
            if (!Settings.canDrawOverlays(c)) return false
            val p = c.getSharedPreferences("orb", Context.MODE_PRIVATE)
            if (!running && (p.getBoolean("starting", false) || p.getBoolean("crashed", false))) return false
            if (!runCatching { c.startService(Intent(c, OrbService::class.java).setAction(RECALL)) != null }.getOrDefault(false)) return false
            p.edit().putBoolean("on", true).remove("backAt").apply()
            return true
        }
        const val EXTRA_PEEK = "peek"
        /** The orb is up in this process: a second start is not a crash. */
        @Volatile internal var running = false; private set
        private const val HOME = "app.ultimate.orb.HOME"; private const val GO = "app.ultimate.orb.GO"
        /** Calls him back from your other phone. */
        fun home(c: Context) { runCatching { c.startService(Intent(c, OrbService::class.java).setAction(HOME)) } }
        /** Sends him to your other phone. */
        fun go(c: Context, id: String, name: String) { runCatching { c.startService(Intent(c, OrbService::class.java).setAction(GO).putExtra("id", id).putExtra("name", name)) } }
        /** Starts it only for as long as he is here on a visit. */
        internal fun visit(c: Context) = runCatching { c.startService(Intent(c, OrbService::class.java)) != null }.getOrDefault(false)
        const val BLOOM = "app.ultimate.orb.BLOOM"
        const val CLOSE = "app.ultimate.orb.CLOSE"
        const val NEWS = "app.ultimate.orb.NEWS"
        private const val WAVE = "app.ultimate.orb.WAVE"
        private const val SPELL = "app.ultimate.orb.SPELL"
        /** The watch's wand woke ([did] is null) or cast something. Never starts him. */
        fun spell(c: Context, did: String?) { if (running) runCatching { c.startService(Intent(c, OrbService::class.java).setAction(SPELL).putExtra("did", did)) } }
        /** Opens him up, if he is out. */
        fun open(c: Context) { if (running) runCatching { c.startService(Intent(c, OrbService::class.java).setAction(BLOOM)) } }
        private const val WALK = "app.ultimate.orb.WALK"
        /** Home is in front: he may ask about a walk your watch noticed. */
        fun walk(c: Context) { if (NowReader.moving(c) != null && WalkAsk.due(c, System.currentTimeMillis())) runCatching { c.startService(Intent(c, OrbService::class.java).setAction(WALK)) } }
        /** You waved with your watch hand. Never starts him: he has to be out. */
        fun waved(c: Context) { if (running) runCatching { c.startService(Intent(c, OrbService::class.java).setAction(WAVE)) } }
        /** Whether he is out where he can see you. */
        fun out(c: Context) = running && Travel.away.value == null && Buddy.senses(c)
        /** Shows what is waiting, over whatever is open. Only while the helper floats. */
        fun news(c: Context) { runCatching { c.startService(Intent(c, OrbService::class.java).setAction(NEWS)) } }
        fun on(context: Context) = context.getSharedPreferences("orb", Context.MODE_PRIVATE).getBoolean("on", false)
        fun set(context: Context, on: Boolean) {
            context.getSharedPreferences("orb", Context.MODE_PRIVATE).edit().putBoolean("on", on).remove("backAt").apply(); if (!on) Travel.gone(context, null)
            val i = Intent(context, OrbService::class.java)
            if (on) runCatching { context.startService(i) } else context.stopService(i)
        }
        /** Starts the orb if it was left on; called whenever Ultimate comes to the front. */
        fun resume(context: Context) {
            // Not with a guest on.
            if (app.ultimate.launcher.People.guest(context)) return
            val prefs = context.getSharedPreferences("orb", Context.MODE_PRIVATE)
            // Sent off for an hour, and the hour is up.
            prefs.getLong("backAt", 0).let { at -> if (at > 0 && System.currentTimeMillis() >= at) prefs.edit().remove("backAt").putBoolean("on", true).commit() }
            // The last start never got past its first seconds: it crashed, so leave the orb off rather than crash again.
            if (prefs.getBoolean("starting", false) && !running) { prefs.edit().putBoolean("starting", false).putBoolean("on", false).putBoolean("crashed", true).apply(); return }
            if (on(context) && Settings.canDrawOverlays(context)) runCatching { context.startService(Intent(context, OrbService::class.java)) }
        }
        /** True once after the orb was switched off because it crashed. */
        fun crashed(context: Context): Boolean = context.getSharedPreferences("orb", Context.MODE_PRIVATE).let { p -> p.getBoolean("crashed", false).also { if (it) p.edit().putBoolean("crashed", false).apply() } }
    }
}

/** Lifecycle and saved state for Compose views that live in overlay windows rather than an activity. */
internal class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore = ViewModelStore()
    private var started = false
    fun start() { saved.performRestore(null); registry.currentState = Lifecycle.State.RESUMED; started = true }
    // A lifecycle that never started cannot be destroyed (it throws), e.g. when the permission was missing.
    fun stop() {
        // Never let tearing down a half-started overlay crash the service.
        runCatching { if (started && registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.DESTROYED }
        runCatching { viewModelStore.clear() }
        started = false
    }
}

private val PETAL = Color(0xFF26262C)
/** Width of an action pill, in dp. */
private const val PILL_W = 168f
private val ORB_BRUSH = Brush.linearGradient(listOf(Color(0xFF8E7CFF), Color(0xFF4FC3F7)))

@Composable
private fun OrbFace(progress: MutableStateFlow<Float?>, busy: MutableStateFlow<Boolean>, near: MutableStateFlow<Boolean>, hover: MutableStateFlow<Boolean>, unread: MutableStateFlow<Int>, job: MutableStateFlow<androidx.compose.ui.graphics.vector.ImageVector?>, looks: MutableStateFlow<BuddyLook>, moods: MutableStateFlow<Mood>, move: BuddyMove) {
    val jobIcon by job.collectAsState()
    val p by progress.collectAsState()
    val news by unread.collectAsState()
    val working by busy.collectAsState()
    val overTarget by near.collectAsState()
    val dropping by hover.collectAsState()
    // It breathes only while work runs (and never with animations off): an idle orb runs no frames at all, which
    // saves battery and lets the main thread go quiet.
    val breath = if (working && motionOn()) rememberInfiniteTransition(label = "breath").animateFloat(1f, 1.07f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b").value else 1f
    val scale by animateFloatAsState(if (overTarget) 0.75f else if (dropping) 1.12f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "s")
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
    Box(Modifier.fillMaxSize().padding(4.dp).graphicsLayer { scaleX = scale * breath * appear.value; scaleY = scale * breath * appear.value }, contentAlignment = Alignment.Center) {
        val look by looks.collectAsState(); val mood by moods.collectAsState()
        // With a face, only a drag onto the ✕ covers it: at work it looks busy, inside its progress ring.
        if (look != BuddyLook.Plain && !overTarget) BuddyFace(look, mood, Modifier.fillMaxSize(), move = move, act = Buddy.act, pep = Buddy.pep.collectAsState().value, follows = Buddy.shown.collectAsState().value, outfit = Buddy.outfit.collectAsState().value)
        else Box(Modifier.fillMaxSize().softShadow().clip(CircleShape).background(ORB_BRUSH), contentAlignment = Alignment.Center) {
            // Idle it wears its own mark; at work it shows what it is working on (a video being squeezed, a song being cut)
            // with the percentage under it.
            androidx.compose.animation.Crossfade(if (overTarget) "x" else if (working && jobIcon != null) "job" else "idle", label = "face") { face ->
                when (face) {
                    "x" -> Icon(Icons.Rounded.Close, null, Modifier.size(26.dp), tint = Color.White)
                    "job" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(jobIcon!!, null, Modifier.size(if (p != null) 22.dp else 26.dp), tint = Color.White)
                        p?.let { Text("${(it * 100).toInt()}%", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 10.sp) }
                    }
                    else -> OrbMark(Modifier.size(28.dp))
                }
            }
        }
        // New notifications since you last opened the orb.
        if (news > 0 && !overTarget) Box(Modifier.align(Alignment.TopEnd).widthIn(min = 20.dp).height(20.dp).clip(CircleShape).background(Color(0xFFE5484D)), contentAlignment = Alignment.Center) {
            Text(if (news > 99) "99+" else "$news", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        p?.let { f ->
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.dp.toPx()
                drawArc(Color.White.copy(alpha = 0.3f), 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
                drawArc(Color.White, -90f, 360f * f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
    }
}

/** How long it has to be held still over the ✕ before that takes it. */
internal const val HOLD_OVER = 450L

/** After it was put away: two ways back, for a few seconds. */
@Composable
internal fun AwayCard(onBack: () -> Unit, onHour: () -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(32.dp)).background(Color(0xFF171B22)).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Text("${Called.now} is off", color = Color.White, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
        TextButton(onHour) { androidx.compose.material3.Text("Back in an hour", color = Color(0xFFB8C0CC), fontSize = 14.sp, maxLines = 1) }
        TextButton(onBack) { androidx.compose.material3.Text("Bring back", color = Color(0xFF5FE3D0), fontSize = 14.sp, maxLines = 1) }
    }
}

@Composable
private fun DismissTarget(near: MutableStateFlow<Boolean>) {
    val over by near.collectAsState()
    val scale by animateFloatAsState(if (over) 1.25f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "t")
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(Spring.DampingRatioMediumBouncy)) }
    Box(Modifier.fillMaxSize().padding(8.dp).graphicsLayer { scaleX = scale * appear.value; scaleY = scale * appear.value; alpha = appear.value }
        .clip(CircleShape).background(if (over) Color(0xFFE53935) else Color(0xCC202024)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, "Put the orb away", tint = Color.White)
    }
}

/**
 * A soft dark halo drawn inside the view's own bounds. Android's elevation shadow reaches outside the view, and an overlay
 * window is only a little bigger than the orb, so the window's edge cut it off in a hard square. This stays inside, so no box shows.
 */
private fun Modifier.softShadow(corner: androidx.compose.ui.unit.Dp? = null): Modifier = if (corner != null) this else this.drawBehind {
    // Faint wide rings first, darker ones nearer the edge, all within 4dp (the orb's own padding), so nothing reaches the window's edge.
    val c = Offset(size.width / 2, size.height / 2)
    repeat(4) { i -> drawCircle(Color.Black.copy(alpha = 0.05f + 0.05f * i), size.minDimension / 2 + (3 - i) * 1.1.dp.toPx(), c) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Bloom(
    shown: Boolean, cx: Float, cy: Float, actions: List<OrbAction>, spots: List<Pair<Float, Float>>, orbPx: Int,
    windowOrigin: MutableStateFlow<IntOffset>, all: List<OrbAction>, pinned: Set<String>, glance: OrbGlance, app: UltimateApp?, onQuick: (String) -> Unit, nowPlaying: () -> String?,
    onKeyboard: (Boolean) -> Unit, onOpenTool: (String?) -> Unit, onOpenNote: (GlanceNote) -> Unit, onCopy: (String) -> Unit, onPin: (String) -> Unit, onPick: (OrbAction) -> Unit, onClose: () -> Unit,
) {
    // More swaps the petals for a drawer of every tool; tapping outside the drawer goes back to the petals.
    var more by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    LaunchedEffect(more) { onKeyboard(more) }
    val open = shown && !more && !media
    val scrim by animateFloatAsState(if (shown) (if (more) 0.6f else 0.42f) else 0f, tween(220), label = "scrim")
    val d = LocalDensity.current
    val origin by windowOrigin.collectAsState()
    var tall by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize().onSizeChanged { tall = it.height }.background(Color.Black.copy(alpha = scrim))
        .clickable(remember { MutableInteractionSource() }, indication = null) { if (more) more = false else if (media) media = false else onClose() }) {
        // Each petal flies out from the orb on a spring, a beat after the one before; closing pulls them back in.
        val motion = motionOn()
        val ts = remember(actions.size) { List(actions.size) { Animatable(if (motion) 0f else 1f) } }
        actions.indices.forEach { i -> LaunchedEffect(open) { val t = ts[i]; if (!motion) t.snapTo(if (open) 1f else 0f) else if (open) { delay(28L * i); t.animateTo(1f, spring(0.55f, 380f)) } else t.animateTo(0f, tween(180)) } }
        // The actions are pills in a curved column beside the orb, drawn as one gooey layer: each buds out of the orb
        // on a neck of liquid that thins and snaps as it slides out to its place. Labels sit inside, so nothing collides.
        Canvas(Modifier.fillMaxSize().gooey(10f)) {
            val ocx = cx - origin.x; val ocy = cy - origin.y
            if (ts.any { it.value < 0.98f }) drawCircle(PETAL, orbPx / 2f - 4.dp.toPx(), Offset(ocx, ocy))
            ts.forEachIndexed { i, t ->
                val v = t.value; if (v <= 0.01f) return@forEachIndexed
                val (px, py) = spots[i]
                val x = ocx + (px - cx) * v; val y = ocy + (py - cy) * v
                val pw = GooeyMath.lerp(orbPx * 0.5f, PILL_W.dp.toPx(), v.coerceIn(0f, 1f)); val ph = GooeyMath.lerp(26.dp.toPx(), 46.dp.toPx(), v.coerceIn(0f, 1f))
                drawRoundRect(PETAL, Offset(x - pw / 2, y - ph / 2), Size(pw, ph), CornerRadius(ph / 2))
                val neck = (1f - v).coerceIn(0f, 1f)
                if (neck > 0.05f) for (k in 1..3) { val f = k / 4f; drawCircle(PETAL, 14.dp.toPx() * neck, Offset(ocx + (x - ocx) * f, ocy + (y - ocy) * f)) }
            }
        }
        actions.forEachIndexed { i, a ->
            val t = ts[i]
            val (px, py) = spots[i]
            val x = cx + (px - cx) * t.value - origin.x; val y = cy + (py - cy) * t.value - origin.y
            val w = with(d) { PILL_W.dp.toPx() }; val h = with(d) { 46.dp.toPx() }
            Row(
                Modifier.offset { IntOffset((x - w / 2).roundToInt(), (y - h / 2).roundToInt()) }.size(PILL_W.dp, 46.dp)
                    .graphicsLayer { alpha = ((t.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(50)).clickable(enabled = open) { if (a.key == "more") more = true else if (a.key == "media") media = true else onPick(a) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(a.icon, null, tint = if (a.key == "more") Color(0xFFB9C2FF) else Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(a.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Media and quick controls: play, skip, volume and a few phone shortcuts, without leaving what you are doing.
        androidx.compose.animation.AnimatedVisibility(
            media && shown, Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically { it / 2 } + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.slideOutVertically { it / 2 } + androidx.compose.animation.fadeOut(),
        ) {
            var title by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(media) { while (media) { title = nowPlaying(); delay(1500) } }
            Column(Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(PETAL).clickable(remember { MutableInteractionSource() }, indication = null) {}.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title ?: "Nothing is playing", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    listOf("prev" to "⏮", "playpause" to "⏯", "next" to "⏭", "voldown" to "🔉", "volup" to "🔊").forEach { (k, g) ->
                        Text(g, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).clickable { onQuick(k) }.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
                Text("Quick", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("torch" to "🔦 Torch", "internet" to "📶 Internet", "sound" to "🔔 Sound", "brightness" to "☀ Display").forEach { (k, g) ->
                        Text(g, color = Color.White, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable { onQuick(k) }.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            more && shown, Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.scaleIn(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), initialScale = 0.6f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.scaleOut(targetScale = 0.8f) + androidx.compose.animation.fadeOut(),
        ) {
            // The same panel as Jump to inside the app: today's numbers, search across tools and your records, every tool.
            UltimateTheme {
                androidx.compose.material3.Surface(Modifier.padding(12.dp).fillMaxWidth().fillMaxHeight(0.72f).clickable(remember { MutableInteractionSource() }, indication = null) {}, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 12.dp) {
                    if (app != null) JumpContents(app, null, emptySet(), object : JumpActions {
                        override fun tool(t: Tool, query: String?) = onOpenTool(t.id)
                        override fun chakra() = onPick(chakraAction)
                        override fun home() = onOpenTool(null)
                        override fun library() = onOpenTool(null)
                        override fun activity() = onOpenTool(null)
                    }, showNav = false, placeholder = "Search tools and your records", pins = pinned, onPin = { onPin(it.id) }, onPinChakra = { onPin(chakraAction.key) })
                    else Drawer(all, pinned, onPin, onPick)
                }
            }
        }
        // At a glance, beside the column of actions: today's numbers as chips that open up right here (who sent the
        // notifications, what you copied), and the latest notifications, which open in their own app.
        if (!glance.empty) {
            var chip by remember { mutableStateOf<String?>(null) }
            val g by animateFloatAsState(if (open) 1f else 0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), label = "glance")
            val top = spots.minOf { it.second } - origin.y; val bottom = spots.maxOf { it.second } - origin.y
            val cardH = with(d) { (92 + 46 * glance.latest.size.coerceAtMost(4)).dp.toPx() }; val gap = with(d) { 40.dp.toPx() }
            val above = top - gap - cardH > with(d) { 60.dp.toPx() }
            val y = if (above) top - gap - cardH else bottom + gap
            // Everything of today is in here, scrolling in the room there is.
            val limit = with(d) { (if (above) cardH + gap * 0.6f else tall - y - 56.dp.toPx()).coerceAtLeast(150.dp.toPx()).toDp() }
            Column(
                Modifier.align(Alignment.TopCenter).offset { IntOffset(0, y.roundToInt()) }.padding(horizontal = 24.dp).fillMaxWidth()
                    .graphicsLayer { alpha = g.coerceIn(0f, 1f); translationY = (1f - g) * 40f; scaleX = 0.9f + 0.1f * g; scaleY = 0.9f + 0.1f * g }
                    .clip(RoundedCornerShape(24.dp)).background(PETAL).clickable(remember { MutableInteractionSource() }, indication = null) {}.animateContentSize().heightIn(max = limit).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    glance.notifications?.let { n -> GlanceChip("$n notifications today", chip == "n") { chip = if (chip == "n") null else "n" } }
                    if (glance.copied.isNotEmpty()) GlanceChip("${glance.copied.size} copied", chip == "c") { chip = if (chip == "c") null else "c" }
                }
                glance.focus?.let { Text(it, color = Color(0xFF9BE0B4), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = open) { onOpenTool("focus") }.padding(vertical = 2.dp)) }
                when (chip) {
                    "n" -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Who sent them", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        val most = glance.senders.firstOrNull()?.second ?: 1
                        glance.senders.forEach { (who, n) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(who, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
                                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.1f))) {
                                    Box(Modifier.fillMaxWidth(n / most.toFloat()).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF8E9BFF)))
                                }
                                Text("  $n", color = Color.White, fontSize = 12.sp)
                            }
                        }
                        Text("See all in history", color = Color(0xFFB9C2FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = open) { onOpenTool("inbox") }.padding(vertical = 4.dp))
                    }
                    "c" -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Tap one to copy it again", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        glance.copied.forEach { t ->
                            Text(t.lineSequence().first().take(80), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = open) { onCopy(t) }.padding(vertical = 6.dp))
                        }
                    }
                }
                if (glance.latest.isNotEmpty()) Text("Latest · tap to open in its app, hold for history", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
                glance.latest.forEach { n ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(enabled = open, onLongClick = { onOpenTool("inbox") }) { onOpenNote(n) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(n.pkg, size = 28.dp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.app, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1)
                            Text(n.text, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        // The orb stays where it was, turning into a close button. The drawer and the media row close with a tap outside them, so there it would only be in the way.
        if (more || media) return@Box
        val spin by animateFloatAsState(if (open) 135f else 0f, spring(Spring.DampingRatioMediumBouncy), label = "spin")
        Box(Modifier.offset { IntOffset((cx - orbPx / 2f - origin.x).roundToInt(), (cy - orbPx / 2f - origin.y).roundToInt()) }.size(with(d) { orbPx.toDp() }).padding(4.dp)
            .softShadow().clip(CircleShape).background(ORB_BRUSH).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Close", Modifier.size(26.dp).graphicsLayer { rotationZ = spin - 135f }, tint = Color.White)
        }
    }
}

/** Every tool in a compact grid, over any app. Tap one to open it; hold one to pin it to the orb's fan (up to six). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Drawer(all: List<OrbAction>, pinned: Set<String>, onPin: (String) -> Unit, onPick: (OrbAction) -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        Modifier.padding(12.dp).fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(28.dp)).background(PETAL)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}.padding(16.dp),
    ) {
        Text("All tools", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Hold one to pin it to the orb. Pinned: ${pinned.size} of 6.", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(4), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all.size) { i ->
                val a = all[i]
                val on = a.key in pinned
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onPin(a.key) }) { onPick(a) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) Color(0xFF6F7CFF) else Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                            Icon(a.icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        if (on) Box(Modifier.align(Alignment.TopEnd).size(14.dp).clip(CircleShape).background(Color(0xFFFFC857)))
                    }
                    Text(a.label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun GlanceChip(text: String, on: Boolean, onClick: () -> Unit) = Text(
    text + if (on) "  ▴" else "  ▾", color = if (on) Color(0xFF1B1F3B) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFB9C2FF) else Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
)

@Composable
private fun PeekCard(peek: MutableStateFlow<Pair<String, String?>?>, fromLeft: Boolean, onOpen: (String?) -> Unit) {
    val now by peek.collectAsState()
    var shown by remember { mutableStateOf<Pair<String, String?>?>(null) }
    if (now != null) shown = now
    val t by animateFloatAsState(if (now != null) 1f else 0f, spring(0.6f, 300f), label = "peek")
    Row(Modifier.graphicsLayer { alpha = t; translationX = (1 - t) * (if (fromLeft) -60f else 60f) * density; scaleX = 0.85f + 0.15f * t; scaleY = 0.85f + 0.15f * t }
        .widthIn(max = 240.dp).softShadow(16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF26262C))
        .clickable { onOpen(shown?.second) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(ORB_BRUSH)); Spacer(Modifier.width(10.dp))
        Text(shown?.first.orEmpty(), color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}


/** A picture of the work itself for the jobs where the tool's own icon says less. */
private fun workGlyph(id: String): androidx.compose.ui.graphics.vector.ImageVector? = when (id) {
    "squeeze" -> Icons.Rounded.VideoFile
    "studio" -> Icons.Rounded.Movie
    "audio" -> Icons.Rounded.Audiotrack
    "photos" -> Icons.Rounded.Photo
    else -> null
}

/** The orb's own mark: three drops caught merging, like the gooey motion through the app. */
@Composable
private fun OrbMark(modifier: Modifier) {
    Canvas(modifier) {
        val c = center; val r = size.minDimension
        val white = Color.White
        drawCircle(white, r * 0.22f, c + Offset(-r * 0.12f, r * 0.08f))
        drawCircle(white, r * 0.15f, c + Offset(r * 0.2f, -r * 0.16f))
        drawCircle(white, r * 0.09f, c + Offset(r * 0.25f, r * 0.24f))
        // Necks between the drops, so they read as one liquid shape rather than three dots.
        drawLine(white, c + Offset(-r * 0.12f, r * 0.08f), c + Offset(r * 0.2f, -r * 0.16f), strokeWidth = r * 0.14f, cap = StrokeCap.Round)
        drawLine(white, c + Offset(-r * 0.12f, r * 0.08f), c + Offset(r * 0.25f, r * 0.24f), strokeWidth = r * 0.08f, cap = StrokeCap.Round)
    }
}

package app.ultimate.voice

import app.ultimate.core.orSay
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import app.ultimate.MainActivity
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import app.ultimate.core.alive.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.alfie.ChatStore
import app.ultimate.alfie.Chats
import app.ultimate.alfie.LocalChat
import app.ultimate.alfie.Said
import app.ultimate.launcher.LauncherRepo
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Fresh
import app.ultimate.orb.Mood
import app.ultimate.orb.OrbService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import app.ultimate.insights.AlfieLog
import app.ultimate.insights.AlfieTurn

enum class VoiceMode { Listening, Thinking, Answer, Idle }

/** What the pop-up shows. */
data class VoiceScreen(val mode: VoiceMode = VoiceMode.Idle, val heard: String = "", val reply: VoiceReply? = null, val note: String? = null, val offerTyping: Boolean = false, val offerMic: Boolean = false,
    /** What the phone found, while he still looks for the words. */ val facts: List<app.ultimate.ask.AskRow> = emptyList())

/**
 * The helper: a small card over whatever is on screen. It listens only while it is open and says so, and closes by itself when the thing you
 * asked for is done. Opened from home, Drive, the dash cam's pop-up, the orb, or the phone's assistant button if you choose it for that.
 */
class VoiceActivity : ComponentActivity() {
    private var screen by mutableStateOf(VoiceScreen())
    private var level by mutableFloatStateOf(0f)
    private var ear: VoiceEar? = null
    /** Listens for you while he talks. Twice for nothing, and it leaves him be until the card opens again: this phone hears him too well. */
    private val cutIn = Listener { heard -> cuts = true; mouth.hush(); listen(true, heard) }
    private var cuts = false; private var vain = 0; private var open by mutableStateOf(false)
    private val flows get() = flow && prefs.getBoolean("talk", true)
    /** Whether he listens again by himself after an answer. */
    private var flow by mutableStateOf(true)
    private fun flow(on: Boolean) {
        prefs.edit().putBoolean("flow", on).apply(); flow = on; app.ultimate.orb.Fresh.did(this, "ear"); vain = 0; if (on) return
        cutIn.stop(); open = false
        // It means now, too: the microphone goes off at once.
        if (screen.mode == VoiceMode.Listening) { ear?.cancel(); ear = null; level = 0f; audio.abandonAudioFocusRequest(hold); screen = if (screen.reply != null) screen.copy(mode = VoiceMode.Answer) else VoiceScreen() }
    }
    private var turn = 0L
    /** He has finished: your turn, without a tap, when there is something to go on about. */
    private fun yourTurn() { val r = screen.reply ?: return; if (flows && !isFinishing && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && screen.mode == VoiceMode.Answer && !r.done && !r.pass && r.need == null) listen(true) }
    /** His camera in this card. Opened by you, and gone with the card. */
    private var sight by mutableStateOf<Sight?>(null)
    private val camera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) see(true) else screen = VoiceScreen(note = "I need the camera to see. I only look when you ask, and no picture is kept.") }
    private fun see(on: Boolean) {
        if (!on) { sight = null; helper.sight = null; return }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { camera.launch(Manifest.permission.CAMERA); return }
        sight = Sight(this).also { helper.sight = it }; LocalChat.engine?.wakeEyes(this); Fresh.did(this, "sight")
        if (screen.mode != VoiceMode.Listening && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen(true)
    }
    private var work: Job? = null
    private var again = 0
    private val app get() = application as UltimateApp
    private val helper by lazy { VoiceHelper(app, LauncherRepo.shared(this)) }
    private val mouth by lazy { VoiceMouth.get(this) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val prefs by lazy { getSharedPreferences("voice", Context.MODE_PRIVATE) }
    /** Music waits while you talk, and carries on after. */
    private val hold = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
    private val mic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) listen() else screen = VoiceScreen(note = "I need the microphone to hear you. Nothing you say is kept or sent.", offerMic = true) }
    private val more = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { screen = screen.copy(reply = null, mode = VoiceMode.Idle); if (it.values.any { v -> v }) lastSay?.let(::carry) }
    private var lastSay: Say? = null
    /** What was said before, here or typed: the chat goes on in this card. */
    private var before by mutableStateOf<List<Said>>(emptyList())
    private var brainy by mutableStateOf<Boolean?>(null)
    private fun goOn() { if (!BuildConfig.HAS_LOCAL_AI) return
        lifecycleScope.launch {
            // Behind the lock it may not be you.
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) { before = emptyList(); return@launch }
            brainy = LocalChat.engine?.ready(this@VoiceActivity)
            val c = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Chats.going(ChatStore.load(this@VoiceActivity), System.currentTimeMillis()) } ?: return@launch
            if (helper.chatId == 0L && before.isEmpty()) { helper.goOn(c); before = c.lines.takeLast(4) }
        } }
    /** What is on the card moves up into the chat when you say the next thing. */
    private fun moveUp() { val r = screen.reply ?: return; val words = listOf(r.title, r.detail).filter { it.isNotBlank() }.joinToString("\n"); if (screen.heard.isNotBlank() && words.isNotBlank()) before = (before + Said(true, screen.heard) + Said(false, words)).takeLast(12) }
    private var buddyLook by mutableStateOf(BuddyLook.Dots)
    /** Whether the helper floats on screen when this card is closed. */
    private var stays by mutableStateOf(false)
    private fun stay(on: Boolean) {
        if (on && !Settings.canDrawOverlays(this)) { getSharedPreferences("orb", MODE_PRIVATE).edit().putBoolean("on", true).apply(); runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))) }.orSay(this); return }
        OrbService.set(this, on); stays = on
    }
    override fun onResume() {
        super.onResume(); buddyLook = Buddy.look(this)
        // Back from Android's page with the OK given: it does what you had asked for.
        if (BuildConfig.HAS_ORB) { stays = OrbService.on(this) && Settings.canDrawOverlays(this); if (stays) OrbService.resume(this) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(); chosen = AiApps.chosen(this); flow = prefs.getBoolean("flow", true)
        setContent {
            val speaking by mouth.speaking.collectAsState()
            val mood = moodOf(screen, speaking); LaunchedEffect(mood) { Buddy.voice.value = mood }
            VoiceCard(screen, { level }, prefs.getBoolean("talk", true), prefs.getBoolean("typing", false), carButton(this),
                onMic = { when (screen.mode) { VoiceMode.Listening -> ear?.done(); else -> { again = 0; start() } } }, onClose = ::finish,
                onSay = { hear(listOf(it)) }, onRow = { finish(); it.run() },
                onNeed = { n -> if (n.permissions.isNotEmpty()) more.launch(n.permissions.toTypedArray()) else n.open?.let { runCatching { startActivity(it) }.orSay(this) } },
                onTalk = { prefs.edit().putBoolean("talk", it).apply(); if (!it) mouth.hush() },
                onTyping = { prefs.edit().putBoolean("typing", it).apply(); if (it && screen.offerTyping) start() },
                onCarButton = { setCarButton(this, it) }, mood = mood, look = buddyLook, onLook = { Buddy.setLook(this, it); buddyLook = it }, stays = stays, onStay = if (BuildConfig.HAS_ORB) ::stay else null, news = if (stays) Buddy.news.collectAsState().value else 0, onNews = { finish(); OrbService.news(this) }, before = before, brainy = brainy, onChat = { finish(); helper.openChat("") }, sight = sight?.let { s -> { tall -> SightView(s, tall) } }, onSight = if (brainy == true) { { see(sight == null) } } else null, cutIn = open && speaking, flow = flow, onFlow = ::flow, onWrong = { AlfieLog.wrong(this, turn) },
                ais = shelf(), onDress = if (app.tools.any { it.id == "orb" }) ({ finish(); startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, "orb")) }) else null, onAssistant = { runCatching { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }.onFailure { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }.orSay(this) } })
        }
        goOn(); if (savedInstanceState == null) start()
        lifecycleScope.launch { mouth.sounds.collect { on ->
            val may = on && flows && vain < 2 && screen.mode != VoiceMode.Listening && screen.reply?.done != true && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (may) cutIn.start() else cutIn.stop(); open = cutIn.on } }
    }

    private var chosen by mutableStateOf<List<String>?>(null)
    @Composable private fun shelf(): AiShelf {
        val repo = remember { LauncherRepo.shared(this) }; val apps by repo.apps.collectAsState(); val liked by repo.favourites.collectAsState()
        val found = remember(apps) { AiApps.found(apps.map { AiApp(it.pkg, it.label) }) }
        return AiShelf(found, AiApps.row(found, chosen, liked), { repo.loadIcon(it) }, { a -> val words = screen.heard; if (AiApps.open(this, a.pkg, words)) finish() }, { AiApps.choose(this, it); chosen = it })
    }

    // Asked for again while it's open: listen again.
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); again = 0; vain = 0; start() }

    private fun start() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else mic.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** [on]: the talk goes on. His answer stays up until you say something, and if you don't, that's fine too. [lead] is what you already said over him. */
    private fun listen(on: Boolean = false, lead: ShortArray? = null) {
        work?.cancel(); ear?.cancel(); cutIn.stop(); mouth.hush()
        if (prefs.getBoolean("talk", true)) mouth.warm()
        helper.look(); helper.wake()
        audio.requestAudioFocus(hold)
        if (on && screen.reply != null) screen = screen.copy(mode = VoiceMode.Listening) else { moveUp(); screen = VoiceScreen(VoiceMode.Listening) }; level = 0f
        ear = VoiceEar(this, { level = it }, { if (screen.reply != null) { moveUp(); screen = VoiceScreen(VoiceMode.Listening) }; screen = screen.copy(heard = it) }) { r ->
            audio.abandonAudioFocusRequest(hold); level = 0f
            if (cuts) { cuts = false; vain = if (r is VoiceEar.Result.Heard) 0 else vain + 1 }
            if (on && r is VoiceEar.Result.Heard) Fresh.did(this, "talk")
            if (on && r !is VoiceEar.Result.Heard && r !is VoiceEar.Result.Again) { screen = if (screen.reply != null) screen.copy(mode = VoiceMode.Answer) else VoiceScreen(); return@VoiceEar }
            when (r) {
                is VoiceEar.Result.Heard -> hear(r.all)
                VoiceEar.Result.Nothing -> screen = VoiceScreen(note = "I didn't hear anything. Tap to try again.")
                VoiceEar.Result.Again -> if (again++ == 0) { listen(); screen = screen.copy(note = "Say that once more") } else screen = VoiceScreen(note = "I heard you, but this phone couldn't make out the words. Tap to try again.")
                is VoiceEar.Result.Failed -> screen = VoiceScreen(note = r.why, offerTyping = r.why == VoiceEar.NEEDS)
            }
        }.also { e -> e.onHush = { if (screen.mode == VoiceMode.Listening) { window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); screen = screen.copy(mode = VoiceMode.Thinking) } }; e.start(prefs.getBoolean("typing", false), lead, if (on) 5_000 else 6_000) }
    }

    private fun hear(all: List<String>) {
        moveUp()
        screen = VoiceScreen(VoiceMode.Thinking, heard = all.first())
        work?.cancel()
        val said = all.first(); val may = brainy == true && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (sight == null && may && Seeing.starts(said)) { see(true); screen = VoiceScreen(VoiceMode.Listening, note = "I'm looking. What do you want to know?"); return }
        carry(if (sight != null && Seeing.about(said)) Say.Question(said) else helper.understand(all))
    }

    private fun carry(say: Say) {
        lastSay = say
        work = lifecycleScope.launch {
            // The first sentence is said while he is still thinking of the next.
            val aloud = if (prefs.getBoolean("talk", true) && mouth.flows()) Aloud() else null; var flow: VoiceMouth.Flow? = null
            fun out(l: List<String>) = l.map(VoiceWords::plain).filter { it.isNotBlank() }.forEach { s -> (flow ?: mouth.flow().also { flow = it }).add(s) }
            val began = android.os.SystemClock.elapsedRealtime(); var shown = 0L; fun seen() { if (shown == 0L) shown = android.os.SystemClock.elapsedRealtime() - began }; AlfieLog.brain = null; helper.found.value = emptyList()
            val grows = launch { helper.growing.collect { g -> aloud?.grown(g)?.let(::out); if (g.isNotBlank() && screen.mode == VoiceMode.Thinking) { seen(); screen = screen.copy(note = g) } } }
            val finds = launch { helper.found.collect { f -> if (f.isNotEmpty() && screen.mode == VoiceMode.Thinking) { seen(); screen = screen.copy(facts = f) } } }
            val heard = screen.heard
            val r = try { helper.run(say) } finally { grows.cancel(); finds.cancel() }
            seen(); turn = System.currentTimeMillis()
            val locked = getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true; val words = BuildConfig.HAS_LOCAL_AI && !locked && ChatStore.saves(this@VoiceActivity)
            AlfieTurn(turn, helper.took, shown, android.os.SystemClock.elapsedRealtime() - began, AlfieLog.brain, if (words) heard.take(300) else "", if (words) listOf(r.title, r.detail).filter { it.isNotBlank() }.joinToString(". ").take(500) else "").let { t -> launch(kotlinx.coroutines.Dispatchers.IO) { AlfieLog.add(this@VoiceActivity, t) } }
            if (r.done && r.title.isEmpty()) { finish(); return@launch }
            screen = screen.copy(mode = VoiceMode.Answer, reply = r, note = null)
            val say_ = r.spoken ?: VoiceWords.of(r.title, r.detail)
            if (prefs.getBoolean("talk", true)) { val f = flow; if (f != null) { out(aloud!!.rest(r.spoken ?: r.detail)); f.end(::yourTurn) } else if (say_.isNotBlank()) mouth.say(say_, then = ::yourTurn) }
            if (r.done) { delay(if (r.act != null) 500 else 1_300); r.act?.invoke(); if (r.act != null) delay(400); finish() }
        }
    }

    // Leaving stops the listening at once. A sentence being said may finish when the thing was done; otherwise it stops too.
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        cutIn.stop(); see(false)
        if (ear != null) { ear?.cancel(); ear = null; audio.abandonAudioFocusRequest(hold) }
        if (screen.reply?.done != true) mouth.hush()
        if (!isFinishing && screen.mode == VoiceMode.Listening) finish()
    }
    override fun onDestroy() { Buddy.voice.value = null; ear?.cancel(); audio.abandonAudioFocusRequest(hold); super.onDestroy() }

    companion object {
        fun intent(c: Context) = Intent(c, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        /** The helper is only in the editions that have the launcher. */
        fun here(c: Context) = runCatching { c.packageManager.getActivityInfo(ComponentName(c, VoiceActivity::class.java), 0) }.isSuccess
        fun open(c: Context) { runCatching { c.startActivity(intent(c)) }.orSay(c) }

        private fun alias(c: Context) = ComponentName(c, "app.ultimate.voice.CarButton")
        fun carButton(c: Context) = runCatching { c.packageManager.getComponentEnabledSetting(alias(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }.getOrDefault(false)
        fun setCarButton(c: Context, on: Boolean) { runCatching { c.packageManager.setComponentEnabledSetting(alias(c), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) } }
    }
}

private val Ink = Color(0xF2101620); private val Fg = Color(0xFFF3F6FB); private val Dim = Color(0xFFA9B4C4); private val Teal = Color(0xFF4DE0D0); private val Violet = Color(0xFF9B8CFF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceCard(
    s: VoiceScreen, level: () -> Float, talk: Boolean, typing: Boolean, carButton: Boolean, onMic: () -> Unit, onClose: () -> Unit, onSay: (String) -> Unit, onRow: (app.ultimate.ask.AskRow) -> Unit,
    onNeed: (app.ultimate.ask.AskNeed) -> Unit, onTalk: (Boolean) -> Unit, onTyping: (Boolean) -> Unit, onCarButton: (Boolean) -> Unit, onAssistant: () -> Unit,
    mood: Mood = moodOf(s, false), look: BuddyLook = BuddyLook.Dots, onLook: (BuddyLook) -> Unit = {}, stays: Boolean = false, onStay: ((Boolean) -> Unit)? = null, news: Int = 0, onNews: () -> Unit = {}, ais: AiShelf? = null,
    /** The chat so far, and whether he has his brain; null where there is no chat. */
    before: List<Said> = emptyList(), brainy: Boolean? = null, onChat: () -> Unit = {},
    /** What his camera sees, while it is open, and the button for it. */
    sight: (@Composable (Boolean) -> Unit)? = null, onSight: (() -> Unit)? = null,
    /** Whether it hears you if you talk over him now, and whether the talk goes on by itself. */
    cutIn: Boolean = false, flow: Boolean = true, onFlow: (Boolean) -> Unit = {},
    /** To his wardrobe; null where he has none. */ onDress: (() -> Unit)? = null,
    /** You say that wasn't it: the report will tell. */ onWrong: (() -> Unit)? = null,
) {
    var options by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))).clickable(remember { MutableInteractionSource() }, null, onClick = onClose).safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        // A phone held sideways has no height to spare: the microphone goes beside the words.
        val flat = maxHeight < 480.dp && maxWidth > maxHeight
        Column(Modifier.widthIn(max = if (flat) 720.dp else 520.dp).fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Ink).border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(32.dp))
            // It grows and shrinks with what he says instead of jumping.
            .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 380f))
            .clickable(remember { MutableInteractionSource() }, null) {}.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Round(Icons.Rounded.Settings, "Voice settings") { options = !options }
                val dress = onDress?.takeIf { look != BuddyLook.Plain }; if (dress != null) Round(Icons.Rounded.Checkroom, "Dress ${app.ultimate.orb.Called.now} up", dress)
                Text(if (options) "Voice" else when (s.mode) { VoiceMode.Listening -> "Listening"; VoiceMode.Thinking -> "Thinking"; else -> if (cutIn) "Just cut in" else if (!flow && s.reply != null) "Tap me to talk" else "" }, color = Dim, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                // The words stay in the middle.
                if (dress != null) Spacer(Modifier.size(48.dp)); Round(Icons.Rounded.Close, "Close", onClose)
            }
            if (options) { Options(talk, flow, onFlow, typing, carButton, onTalk, onTyping, onCarButton, onAssistant, look, onLook, stays, onStay, ais, onDress); return@Column }
            val scroll = rememberScrollState(); var now by remember { mutableStateOf(0) }
            // A long answer is read from its beginning; a short one sits under what came before.
            LaunchedEffect(before.size, s.heard, s.reply, scroll.maxValue) { scroll.animateScrollTo(now.coerceAtMost(scroll.maxValue)) }
            val words: @Composable (Modifier) -> Unit = { m -> Column(m.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                before.forEach { Earlier(it) }
                Column(Modifier.fillMaxWidth().onGloballyPositioned { now = it.positionInParent().y.toInt() }.padding(top = if (before.isEmpty()) 0.dp else 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // Your words step back as soon as his begin, once, and softly.
                val quiet = s.reply != null || s.mode == VoiceMode.Thinking && s.note != null; val size by androidx.compose.animation.core.animateFloatAsState(if (quiet) 16f else 26f, label = "heard"); val tone by androidx.compose.animation.animateColorAsState(if (quiet) Dim else Fg, label = "tone")
                if (s.heard.isNotBlank()) Big(s.heard, size, tone)
                s.reply?.let { r ->
                    if (r.title.isNotBlank()) Big(r.title, 26, Fg)
                    if (r.detail.isNotBlank()) Big(r.detail, if (r.title.isBlank()) 20 else 16, if (r.title.isBlank()) Fg else Dim)
                    r.need?.let { n -> Wide(n.label, "", true) { onNeed(n) } }
                    r.rows.filterNot { row -> r.pass && ais != null && ais.shown.any { it.pkg == row.pkg } || brainy == true && row.title == "Keep talking" }.take(6).forEach { row -> if (row.title in VoiceHelper.EXAMPLES) Wide(row.title, "", false) { onSay(row.title) } else Wide(row.title, row.sub, false) { onRow(row) } }
                    if (onWrong != null && s.mode != VoiceMode.Thinking && s.heard.isNotBlank() && !r.done) { var told by remember(r) { mutableStateOf(false) }
                        Text(if (told) "Thanks. It's in your report." else "Not what I meant", color = Dim, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(enabled = !told) { told = true; onWrong() }.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 14.dp)) }
                }
                // Where his answer will be, from the moment you stop talking.
                if (s.mode == VoiceMode.Thinking && s.reply == null && s.note == null) Pondering()
                s.note?.let { Big(it, if (s.mode == VoiceMode.Thinking) 20 else 18, Fg) }
                if (s.reply == null) s.facts.forEach { f -> Wide(f.title, f.sub, false) { onRow(f) } }
                if (s.offerTyping) Wide("Use the phone's voice typing", "It may use the internet", true) { onTyping(true) }
                if (s.offerMic) Wide("Allow the microphone", "", true, onMic)
                if (news > 0 && before.isEmpty() && s.reply == null && s.heard.isBlank()) Wide(if (news == 1) "1 new notification" else "$news new notifications", "Tap to see what they are", false, onNews)
                if (before.isEmpty() && s.reply == null && s.heard.isBlank() && s.note == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceHelper.EXAMPLES.take(4).forEach { e -> Text(e, color = Fg, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { onSay(e) }.padding(horizontal = 16.dp, vertical = 14.dp)) }
                }
            } } }
            sight?.invoke(!flat)
            if (flat) Row(Modifier.fillMaxWidth().weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { Orb(s.mode, level, look, mood, onMic); words(Modifier.weight(1f)) }
            // Whatever is left after the microphone: a long answer scrolls, and never pushes it away.
            else { words(Modifier.weight(1f, fill = false).heightIn(max = 380.dp).fillMaxWidth()); Orb(s.mode, level, look, mood, onMic) }
            // He comes first: his chat is right here, and the other AIs are under it.
            brainy?.let { has -> val name by app.ultimate.orb.Called.flow.collectAsState()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Brush.linearGradient(listOf(Teal.copy(alpha = 0.7f), Violet.copy(alpha = 0.7f))), RoundedCornerShape(27.dp)).clickable(onClickLabel = "Open the chat", onClick = onChat).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (has) "Message $name" else "Give $name a brain", color = Fg, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)); Icon(if (has) Icons.Rounded.Keyboard else Icons.Rounded.AutoAwesome, null, tint = Teal, modifier = Modifier.size(24.dp)) }
                Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).clickable { onFlow(!flow) }, contentAlignment = Alignment.Center) {
                    Icon(if (flow) Icons.Rounded.Hearing else Icons.Rounded.HearingDisabled, if (flow) "Stop listening after each answer" else "Listen again after each answer", tint = if (flow) Teal else Dim, modifier = Modifier.size(24.dp)) }
                onSight?.let { f -> Box(Modifier.size(54.dp).clip(CircleShape).background(if (sight != null) Teal else Color.White.copy(alpha = 0.08f)).clickable(onClick = f), contentAlignment = Alignment.Center) {
                    Icon(if (sight != null) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (sight != null) "Stop looking" else "Let $name see", tint = if (sight != null) Color(0xFF06201D) else Teal, modifier = Modifier.size(24.dp)) } }
                } }
            ais?.let { AiRow(it, s.heard.isNotBlank(), s.reply?.pass == true) { options = true } }
        }
    }
}

/** He heard you and is working on it. When it takes longer he says so, so it never looks stuck. */
@Composable private fun Pondering() {
    var long by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(5_000); long = true }
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 20.dp, vertical = 14.dp).semantics { contentDescription = "Thinking" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        app.ultimate.orb.ThinkingDots(Teal, 9.dp); if (long) Text("Still thinking", color = Dim, fontSize = 16.sp)
    }
}

/** Something said earlier in the chat, yours on the right. */
@Composable private fun Earlier(l: Said) = Box(Modifier.fillMaxWidth(), if (l.mine) Alignment.CenterEnd else Alignment.CenterStart) {
    Text(l.text, color = if (l.mine) Fg else Fg.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = if (l.mine) 44.dp else 0.dp, end = if (l.mine) 0.dp else 44.dp).clip(RoundedCornerShape(18.dp, 18.dp, if (l.mine) 5.dp else 18.dp, if (l.mine) 18.dp else 5.dp)).background(if (l.mine) Violet.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f)).padding(horizontal = 14.dp, vertical = 9.dp))
}

@Composable private fun Big(t: String, size: Int, c: Color) = Big(t, size.toFloat(), c)
@Composable private fun Big(t: String, size: Float, c: Color) = Text(t, color = c, fontSize = size.sp, lineHeight = (size * 1.25f).sp, fontWeight = if (size > 20) FontWeight.Medium else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())

@Composable private fun Round(i: androidx.compose.ui.graphics.vector.ImageVector, what: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(i, what, tint = Dim, modifier = Modifier.size(24.dp)) }

/** A row big enough to hit in a moving car. */
@Composable private fun Wide(t: String, sub: String, strong: Boolean, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp)).background(if (strong) Teal else Color.White.copy(alpha = 0.08f)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
        val c = if (strong) Color(0xFF06201D) else Fg
        Text(t, color = c, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub, color = c.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }

@Composable private fun Options(talk: Boolean, flow: Boolean, onFlow: (Boolean) -> Unit, typing: Boolean, carButton: Boolean, onTalk: (Boolean) -> Unit, onTyping: (Boolean) -> Unit, onCarButton: (Boolean) -> Unit, onAssistant: () -> Unit, look: BuddyLook, onLook: (BuddyLook) -> Unit, stays: Boolean, onStay: ((Boolean) -> Unit)?, ais: AiShelf?, onDress: (() -> Unit)? = null) {
    var a by remember { mutableStateOf(talk) }; var b by remember { mutableStateOf(typing) }; var c by remember { mutableStateOf(carButton) }
    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onStay != null) Toggle("Keep me on your screen", "Tap to talk, hold for tools. Push me into the side and I'll peek, or say \"hide\"", stays) { onStay(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { BuddyLook.entries.forEach { l -> LookTile(l, l == look, Modifier.weight(1f)) { onLook(l) } } }
        if (onDress != null && look != BuddyLook.Plain) Wide("Dress ${app.ultimate.orb.Called.now} up", "Outfits, colors, name and personality", false, onDress)
        ais?.let { AiPicker(it) }
        Toggle("Answer out loud", "In the voice you choose", a) { a = it; onTalk(it) }
        if (a) app.ultimate.voice.say.VoicePick(Fg, Dim, Teal, Color(0xFF06201D), Color.White.copy(alpha = 0.06f))
        if (a) { var f by remember { mutableStateOf(flow) }; Toggle("Keep the talk going", "I listen again after I answer, and you can cut in while I talk. The microphone is on only while this card is open", f) { f = it; onFlow(it) } }
        Toggle("Phone's voice typing as a backup", "Only when this phone can't recognise speech by itself. It may use the internet", b) { b = it; onTyping(it) }
        Toggle("Car or headset talk button", "Offers this when you hold the talk button. Not every car sends it", c) { c = it; onCarButton(it) }
        Wide("Open it with the side button", "Choose Ultimate as the phone's assistant app", false, onAssistant)
        Text("It listens only while this card is open. What you say isn't kept.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
    }
}
@Composable private fun Toggle(t: String, sub: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { set(!on) }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(t, color = Fg, fontSize = 17.sp); Text(sub, color = Dim, fontSize = 14.sp) }
    Switch(on, set)
}

/** What the helper's face shows for what the card is doing. */
internal fun moodOf(s: VoiceScreen, speaking: Boolean): Mood = when {
    s.mode == VoiceMode.Listening -> Mood.Listening
    speaking -> Mood.Talking
    s.mode == VoiceMode.Thinking -> Mood.Thinking
    s.reply?.done == true -> Mood.Happy
    s.note != null -> Mood.Puzzled
    else -> Mood.Calm
}

@Composable private fun LookTile(l: BuddyLook, on: Boolean, m: Modifier, onClick: () -> Unit) = Column(m.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = if (on) 0.16f else 0.06f)).border(2.dp, if (on) Teal else Color.Transparent, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (l == BuddyLook.Plain) Box(Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Teal, Violet))), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Mic, null, tint = Color(0xFF07131C)) } else BuddyFace(l, if (on) Mood.Happy else Mood.Calm, Modifier.size(48.dp))
    Text(l.label, color = Fg, fontSize = 13.sp, maxLines = 1)
}

/** The microphone: a living ring that moves with your voice, so you can tell from the corner of your eye that it hears you. */
@Composable private fun Orb(mode: VoiceMode, level: () -> Float, look: BuddyLook, mood: Mood, onClick: () -> Unit) {
    var time by remember { mutableFloatStateOf(0f) }
    val live = mode == VoiceMode.Listening || mode == VoiceMode.Thinking
    LaunchedEffect(live) { if (live) { val t0 = withFrameNanos { it }; val from = time; while (true) withFrameNanos { time = from + (it - t0) / 1e9f } } }
    val loud by animateFloatAsState(if (mode == VoiceMode.Listening) level() else 0f, spring(stiffness = 300f), label = "loud")
    Box(Modifier.size(116.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = when (mode) { VoiceMode.Listening -> "Done talking"; else -> "Talk" } }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2); val r = size.minDimension * 0.34f
            for (layer in 2 downTo 0) {
                val p = Path(); val n = 72; val amp = size.minDimension * (0.012f + 0.10f * loud) * (1 + layer * 0.35f); val turn = time * (0.9f + layer * 0.45f) * if (layer % 2 == 0) 1 else -1
                for (k in 0..n) { val a = 2 * PI * k / n; val w = r + amp * (sin(3 * a + turn * 2) + 0.6 * sin(5 * a - turn * 3)).toFloat() + layer * size.minDimension * 0.03f; val x = c.x + w * cos(a).toFloat(); val y = c.y + w * sin(a).toFloat(); if (k == 0) p.moveTo(x, y) else p.lineTo(x, y) }
                drawPath(p, Brush.linearGradient(listOf(Teal, Violet), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), alpha = if (layer == 0) (if (mode == VoiceMode.Idle || mode == VoiceMode.Answer) 0.85f else 1f) else 0.22f)
            }
        }
        // A comet runs around him while he thinks.
        if (mode == VoiceMode.Thinking) Canvas(Modifier.size(104.dp)) { val w = 4.dp.toPx(); for (k in 0 until 14) drawArc(if (k % 2 == 0) Teal else Violet, time * 260f - k * 9f, 10f, false, Offset(w, w), androidx.compose.ui.geometry.Size(size.width - 2 * w, size.height - 2 * w), alpha = 1f - k / 14f, style = androidx.compose.ui.graphics.drawscope.Stroke(w * (1f - k / 20f), cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
        if (look == BuddyLook.Plain) Icon(Icons.Rounded.Mic, null, tint = Color(0xFF07131C), modifier = Modifier.size(38.dp)) else BuddyFace(look, mood, Modifier.size(84.dp), level = level)
    }
}

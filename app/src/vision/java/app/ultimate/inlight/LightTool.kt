package app.ultimate.inlight

import android.content.Context
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.health.LiveHeart
import app.ultimate.journal.JournalPage
import app.ultimate.journal.JournalStore
import app.ultimate.orb.Fresh
import app.ultimate.voice.VoiceMouth
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Light on closed eyes that makes you see patterns, with music made on the spot. After it you tell Alfie what you saw, and it becomes a picture and a page. */
class LightTool : Tool {
    override val id = "inner-light"
    override val title = "Inner light"
    override val tagline = "Close your eyes: light, music and what you see. Then tell Alfie about it"
    override val icon = Icons.Rounded.Flare
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("See with your eyes closed")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = LightPage(onExit)
}

internal val Night = Color(0xFF070611); internal val Pale = Color(0xFFEDE9FF); internal val Dim = Color(0xFFB4AFCF); internal val Gold = Color(0xFFFFC978)
internal enum class Sound(val label: String) { Music("Music"), Ears("Music and low tone"), Quiet("Quiet") }

/** What this phone remembers. The answers stay here and go nowhere. */
private class LightMemory(c: Context) { private val p = c.getSharedPreferences("inner-light", Context.MODE_PRIVATE); private fun day() = System.currentTimeMillis() / 86_400_000
    fun may() = LightRules.mayFlash(p.getString("ever", "").orEmpty().map { if (it == '0') false else if (it == '1') true else null }, day() - p.getLong("asked", 0))
    val asked get() = p.contains("asked") && day() - p.getLong("asked", 0) in 0..LightRules.ASK_AGAIN_DAYS && p.getString("ever", "")?.length == LightRules.ever.size
    fun answer(any: Boolean) = p.edit().putString("ever", (if (any) "1" else "0").repeat(LightRules.ever.size)).putLong("asked", day()).apply()
    var tried: Boolean get() = p.getBoolean("tried", false); set(v) = p.edit().putBoolean("tried", v).apply()
    var sound: Sound get() = Sound.entries.getOrElse(p.getInt("sound", 0)) { Sound.Music }; set(v) = p.edit().putInt("sound", v.ordinal).apply()
    var talks: Boolean get() = p.getBoolean("talks", true); set(v) = p.edit().putBoolean("talks", v).apply()
    var taste: LightTaste get() = LightTaste.of(p.getString("taste", null)); set(v) = p.edit().putString("taste", v.save()).apply() }

private enum class Step { Pick, Ask, Ready, On, Short, Tell }

@Composable
private fun LightPage(onExit: () -> Unit) { val c = LocalContext.current; val view = LocalView.current; val scope = rememberCoroutineScope(); val memory = remember { LightMemory(c) }; val torch = remember { Torch.of(c) }; var taste by remember { mutableStateOf(memory.taste) }
    var may by remember { mutableStateOf(memory.may()) }; var asked by remember { mutableStateOf(memory.asked) }; var step by remember { mutableStateOf(Step.Pick) }; var trip by remember { mutableStateOf(Trip.Space) }; var minutes by remember { mutableIntStateOf(8) }; var sound by remember { mutableStateOf(memory.sound) }; var talks by remember { mutableStateOf(memory.talks) }; var tried by remember { mutableStateOf(memory.tried) }
    var engine by remember { mutableStateOf<LightEngine?>(null) }; var end by remember { mutableStateOf(LightEngine.End.Done) }; var before by remember { mutableStateOf<Int?>(null) }; var after by remember { mutableStateOf<Int?>(null) }; var said by remember { mutableStateOf<String?>(null) }; var slowed by remember { mutableStateOf(false) }
    val store = remember { JournalStore.get(c) }; var past by remember { mutableStateOf<List<JournalPage>>(emptyList()) }
    LaunchedEffect(step) { if (step == Step.Pick || step == Step.Tell) past = withContext(Dispatchers.IO) { store.load().filter { "innerlight" in it.tags } } }
    fun heart() = LiveHeart.bpm.value?.takeIf { System.currentTimeMillis() - it.second < 120_000 }?.first
    fun say(t: String) { if (talks) VoiceMouth.get(c).say(t, 0.6f) }
    fun back() { VoiceMouth.get(c).hush(); said = null; step = Step.Pick }
    BackHandler { when (step) { Step.On -> engine?.stop(); Step.Pick -> onExit(); else -> back() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { engine?.stop() }; DisposableEffect(Unit) { onDispose { engine?.stop() } }
    DisposableEffect(step) { val w = (c as? ComponentActivity)?.window; if (step == Step.On) { view.keepScreenOn = true; w?.attributes = w?.attributes?.apply { screenBrightness = 0.02f } }; onDispose { view.keepScreenOn = false; w?.attributes = w?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
    val first = trip.flashes && !tried
    fun begin() { if (trip.flashes && !memory.may()) { may = false; asked = memory.asked; step = Step.Ask; return }; val plan = if (first) LightPlan.first else trip.plan(taste.best, minutes); before = heart(); lateinit var e: LightEngine
        e = LightEngine(c, plan, torch, if (sound == Sound.Quiet) null else trip.score, sound == Sound.Ears, taste, ::say) { why -> view.post { if (engine === e) { engine = null; end = why; after = heart(); slowed = plan.flashes && e.seconds > 20 && e.flashed < 5
            if (plan.flashes) { memory.taste = taste; taste = memory.taste; if (e.flashed > 20) { memory.tried = true; tried = true } }; if (e.seconds >= 45) Fresh.did(c, "inner-light")
            when (why) { LightEngine.End.Done -> say("Welcome back."); LightEngine.End.You -> VoiceMouth.get(c).hush(); else -> say(why.title + ". " + why.more) }
            step = if (e.seconds >= 45 && why != LightEngine.End.Busy && trip != Trip.Rain && trip != Trip.Ember) Step.Tell else Step.Short } } }
        engine = e; step = Step.On; e.start() }
    fun choose(t: Trip) { trip = t; minutes = t.minutes; step = if (t.flashes && !may) Step.Ask else Step.Ready }
    Box(Modifier.fillMaxSize().background(Night)) { when (step) {
        Step.Pick -> PickFace(may || !asked, torch != null, taste, past, store, onExit, { step = Step.Ask }, ::choose)
        Step.Ask -> AskFace(::back) { any -> memory.answer(any); asked = true; may = memory.may(); step = if (may && trip.flashes) Step.Ready else Step.Pick }
        Step.Ready -> ReadyFace(trip, first, minutes, { minutes = it }, sound, { sound = it; memory.sound = it }, talks, { talks = it; memory.talks = it }, (torch?.steps ?: 0) > 1, ::back, ::begin)
        Step.On -> OnFace(trip.flashes, { engine?.tap() }) { engine?.stop() }
        Step.Short -> ShortFace(end, slowed, ::back) { step = Step.Ready }
        Step.Tell -> TellFace(trip, end, listOfNotNull(if (before != null && after != null) "Your heart: $before before, $after now" else null, if (trip == Trip.Speed && end == LightEngine.End.Done && !first) (if (taste.known) "Your speed is ${taste.best.toInt()} flashes a second. The others use it now." else "Not enough taps to know your speed yet") else null, if (slowed) "Your flashlight couldn't blink evenly, so it breathed instead" else null).joinToString("\n"), past.map { told(it) }, said, ::say, { memory.answer(true); may = false; asked = true }, ::back) { mood, words, alfie, art, voice -> scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { val pic = art?.let { b -> store.keep { f -> f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 92, it)) } } }; val clip = voice?.takeIf { it.exists() }?.let(store::keepVoice).orEmpty()
                store.put(store.blank().copy(text = page(trip.title, words, alfie, if (before != null && after != null) "Heart rate before $before, after $after." else ""), mood = mood, photos = listOfNotNull(pic), voice = clip)) }.getOrNull() != null }
            if (ok) { Fresh.did(c, "inner-light-draw"); if (voice != null) Fresh.did(c, "inner-light-tell"); back() } else said = "It couldn't be saved. Is the phone full?" } } } } }

private const val REPLY = "Alfie: "
internal fun page(title: String, words: String, alfie: String?, heart: String) = listOfNotNull("Inner light: $title", words.trim().ifEmpty { null }, alfie?.let { REPLY + it.replace('\n', ' ') }, heart.ifEmpty { null }, "#innerlight").joinToString("\n\n")
/** What you said that time, without the title and without what Alfie answered. */
internal fun words(p: JournalPage) = p.text.lines().drop(1).filterNot { it.startsWith(REPLY) || it.startsWith("Heart rate before") || it.trim() == "#innerlight" }.joinToString("\n").trim()
internal fun told(p: JournalPage) = Told.of(words(p))

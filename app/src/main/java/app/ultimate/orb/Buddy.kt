package app.ultimate.orb

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.core.motionOn
import kotlinx.coroutines.flow.MutableStateFlow

object Buddy {
    private fun prefs(c: Context) = c.getSharedPreferences("orb", Context.MODE_PRIVATE)
    fun look(c: Context): BuddyLook = runCatching { BuddyLook.valueOf(prefs(c).getString("look", null)!!) }.getOrDefault(BuddyLook.Dots)
    fun setLook(c: Context, l: BuddyLook) { prefs(c).edit().putString("look", l.name).apply(); looks.value = l }
    /** A tap talks, and holding opens the tools; or the other way round. */
    fun tapTalks(c: Context) = prefs(c).getBoolean("tapTalks", true)
    fun setTapTalks(c: Context, on: Boolean) { prefs(c).edit().putBoolean("tapTalks", on).apply() }

    /** It bumped into something, at this place on the screen: home makes ripples there. */
    data class Bump(val x: Float, val y: Float, val strength: Float)
    val bumps = kotlinx.coroutines.flow.MutableSharedFlow<Bump>(extraBufferCapacity = 8)

    /** What it wears because of the light and the day. */
    val outfit = MutableStateFlow(Outfit())
    /** Whether it dresses up on the days people do. */
    fun dresses(c: Context) = prefs(c).getBoolean("dresses", true)
    fun setDresses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("dresses", on).apply(); dress(c) }
    fun dress(c: Context) { outfit.value = outfit.value.copy(hat = if (dresses(c)) Hat.of(java.time.LocalDate.now()) else Hat.None) }

    /** What you dressed him in, and how he talks. */
    val style = MutableStateFlow<Style?>(null)
    fun style(c: Context): Style = style.value ?: Style.decode(prefs(c).getString("style", null)).also { style.value = it }
    fun setStyle(c: Context, s: Style) { prefs(c).edit().putString("style", s.encode()).apply(); style.value = s }

    /** Outfits you put together and kept, the newest first. */
    fun mine(c: Context): List<Style> = prefs(c).getString("mine", null).orEmpty().split('|').filter { it.isNotBlank() }.map(Style::decode)
    fun setMine(c: Context, l: List<Style>) { prefs(c).edit().putString("mine", l.take(MINE).joinToString("|") { it.encode() }).apply() }
    const val MINE = 12
    /** The trick he does on the screen, when you are nice to him. */
    val act = Act()

    /** He waved back just now. */
    val waved = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** What the voice card is doing right now, for the one floating outside it. */
    val voice = MutableStateFlow<Mood?>(null)
    /** His camera is open: he is in it, so not over it as well. */
    val looking = MutableStateFlow(false)
    /** Whether letting go fast throws it. */
    /** A game is on screen, and he is in it: then he isn't over it as well. */
    val playing = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Ultimate's shade is down, with his face in it. */
    val shade = MutableStateFlow(false)
    private var over = 0
    /** Something he would sit on top of opens or closes. The last one to close lets him back. */
    fun aside(on: Boolean) { over = (over + if (on) 1 else -1).coerceAtLeast(0); shade.value = over > 0 }
    /** Offers a game when you keep throwing him. */
    fun games(c: Context) = prefs(c).getBoolean("games", true)
    fun setGames(c: Context, on: Boolean) { prefs(c).edit().putBoolean("games", on).apply() }
    fun tosses(c: Context) = prefs(c).getBoolean("toss", true)
    fun setTosses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("toss", on).apply() }
    /** Whether it has something to say when you play with it, and whether it says it out loud too. */
    fun banter(c: Context) = prefs(c).getBoolean("banter", true)
    fun setBanter(c: Context, on: Boolean) { prefs(c).edit().putBoolean("banter", on).apply() }
    fun aloud(c: Context) = prefs(c).getBoolean("aloud", true)
    fun setAloud(c: Context, on: Boolean) { prefs(c).edit().putBoolean("aloud", on).apply() }
    /** Whether it feels the phone move: jerks, turns and falls. */
    fun senses(c: Context) = prefs(c).getBoolean("senses", true)
    fun setSenses(c: Context, on: Boolean) { prefs(c).edit().putBoolean("senses", on).apply(); sensing.value = on }
    val sensing = MutableStateFlow<Boolean?>(null)
    /** Whether it keeps looking at you when the phone tilts. */
    fun watches(c: Context) = prefs(c).getBoolean("watches", true)
    fun setWatches(c: Context, on: Boolean) { prefs(c).edit().putBoolean("watches", on).apply(); watching.value = on }
    val watching = MutableStateFlow<Boolean?>(null)
    /** Whether he is the cursor when you steer this phone from your watch or with your hand. */
    fun steers(c: Context) = prefs(c).getBoolean("steers", true)
    fun setSteers(c: Context, on: Boolean) { prefs(c).edit().putBoolean("steers", on).apply() }
    /** You are steering him as the cursor: then he isn't floating as well. */
    val driven = MutableStateFlow(false)
    /** The middle of the floating one right now, in pixels, or null while he isn't out. */
    @Volatile var where: (() -> Pair<Float, Float>?)? = null
    /** False while the floating one is out of sight. */
    val shown = MutableStateFlow(true)
    /** Whether it has a word about the phone: plugged in, running low, Wi-Fi. */
    fun vibes(c: Context) = prefs(c).getBoolean("vibes", true)
    fun setVibes(c: Context, on: Boolean) { prefs(c).edit().putBoolean("vibes", on).apply() }
    /** The battery, which is how much life is in it. */
    val pep = MutableStateFlow(Pep())
    /** False while the screen is off: then nothing moves. */
    val awake = MutableStateFlow(true)
    /** Up to when you have seen what is waiting; the number counts from here. */
    fun seen(c: Context) = prefs(c).getLong("seen", 0L).let { if (it > 0) it else System.currentTimeMillis().also { t -> prefs(c).edit().putLong("seen", t).apply() } }
    fun see(c: Context) { prefs(c).edit().putLong("seen", System.currentTimeMillis()).apply(); news.value = 0 }
    /** How many notifications are waiting that you haven't looked at. */
    val news = MutableStateFlow(0)
    /** Set when the look is changed, so a floating one changes with it. */
    val looks = MutableStateFlow<BuddyLook?>(null)
}

/** His face as he is on this phone: in the clothes you chose, looking at you. [follows] false when nobody sees it. See [AlfieFace]. */
@Composable
fun BuddyFace(look: BuddyLook, mood: Mood, modifier: Modifier = Modifier, body: Boolean = true, move: BuddyMove? = null, pep: Pep = Pep(), turned: Turned = Gaze.now, follows: Boolean = true, outfit: Outfit = Outfit(), style: Style? = null, act: Act? = null, dressing: Boolean = true, sky: Heaven? = null, level: () -> Float = { 0f }) {
    val chosen by Buddy.style.collectAsState(); val context = LocalContext.current; val awake by Buddy.awake.collectAsState(); val moves = motionOn()
    if (moves && body && follows && turned === Gaze.now) Follow(awake)
    AlfieFace(look, mood, modifier, body, move, pep, turned, outfit, style ?: chosen ?: remember { Buddy.style(context) }, awake, moves, act, dressing, sky, level)
}

/** The phone's motion is only listened to while this is on the screen, the screen is on, and you want it. */
@Composable
private fun Follow(awake: Boolean) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val set by Buddy.watching.collectAsState(); val on = awake && (set ?: Buddy.watches(c))
    DisposableEffect(on, owner) {
        var held = false
        fun hold(want: Boolean) { if (want != held) { held = want; if (want) Gaze.hold(c) else Gaze.drop() } }
        val eye = LifecycleEventObserver { _, _ -> hold(on && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
        owner.lifecycle.addObserver(eye); onDispose { owner.lifecycle.removeObserver(eye); hold(false) }
    }
}

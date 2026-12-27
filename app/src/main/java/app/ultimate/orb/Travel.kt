package app.ultimate.orb

import android.app.PendingIntent
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.ultimate.mesh.DeviceFling
import app.ultimate.mesh.home.DeviceNames
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** The other phone he is on, and the hole he left through: [wall] is a side, [y] how far down it, 0..1. */
data class Away(val id: String, val name: String, val since: Long, val wall: Wall, val y: Float)

/** How he crosses: he comes in through [wall], [y] of the way along it, after [wait] ms. [awake]: only onto a screen that is on. */
data class Trip(val wall: Wall, val y: Float, val wait: Long = 0, val awake: Boolean = false) {
    fun encode() = mapOf("do" to Travel.COME, "wall" to wall.name, "y" to "%.3f".format(java.util.Locale.ROOT, y), "wait" to "$wait", "awake" to if (awake) "1" else "0")
    companion object {
        /** Whatever another phone says, he lands somewhere that is on the screen, and soon. */
        fun decode(a: Map<String, String>) = Trip(Wall.entries.firstOrNull { it.name == a["wall"] } ?: Wall.Left, (a["y"]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0.4f).coerceIn(0f, 1f), (a["wait"]?.toLongOrNull() ?: 0L).coerceIn(0L, 2_000L), a["awake"] == "1")
        /** Out through the right side of one phone is in through the left side of the other, at the same height. */
        fun through(out: Wall) = when (out) { Wall.Left -> Wall.Right; Wall.Right -> Wall.Left; Wall.Ceiling -> Wall.Floor; Wall.Floor -> Wall.Ceiling }
    }
}

/**
 * One helper, more phones: thrown through the edge of one, he comes out on the other, and leaves a hole you can call him back through. It goes
 * over the connection your own phones already have (see [DeviceFling]), so only between phones you paired yourself. Only who and where is sent.
 */
object Travel {
    const val COME = "come"; const val CALL = "call"; /** Tapped against something just now, this hard. */ const val FIVE = "five"
    /** After this long he has found his own way home. */
    const val HOME_MS = 12 * 3_600_000L

    /** Somewhere he can go that isn't a phone: the watch, a page in a browser. [open]: it is in front of you right now, so a throw can land there. */
    interface Place { val id: String; val label: String; val known: Boolean; val open: Boolean; suspend fun ask(args: Map<String, String>): String?; /** Something he has to say while he is there. */ fun say(t: Thought) }
    const val WATCH = "watch"; const val WEB = "browser"
    private val places = java.util.concurrent.ConcurrentHashMap<String, Place>()
    fun place(p: Place) { places[p.id] = p }
    fun at(id: String?): Place? = id?.let { places[it] }
    fun isPlace(id: String) = places.containsKey(id)

    /** In from [id] through [wall]: home if this is where he came from, else as a visitor. Null when he is in, else why not. */
    fun hop(c: Context, id: String, name: String, wall: String?, y: String?): String? =
        if (away.value?.id == id && OrbService.running) { events.tryEmit(Event.Home(id)); null }
        else runCatching { receive(c, id, name, mapOf("do" to COME, "wall" to (wall ?: "Left"), "y" to (y ?: "0.4"), "awake" to "1")) }.exceptionOrNull()?.let { it.message ?: "he can't" }
    /** A place opened: he goes there if he is on this phone and free. */
    fun calledTo(c: Context, id: String, name: String) { if (on(c) && OrbService.running && away.value == null) events.tryEmit(Event.Go(name, id)) }
    /** A place closed: he goes home. */
    fun closed(c: Context, id: String) { if (away.value?.id == id) { if (OrbService.running) events.tryEmit(Event.Home(id)) else gone(c, null) } }

    sealed interface Event {
        /** He comes in here, from [from]. */ data class Come(val trip: Trip, val from: String, val fromId: String) : Event
        /** The other phone calls him: he goes. */ data class Go(val to: String, val toId: String) : Event
        /** The other phone felt a tap, [hard] in m/s². */ data class Five(val id: String, val name: String, val hard: Float) : Event
        /** He left the watch by himself: its screen went off. */ data class Home(val fromId: String) : Event
        /** Something arrived from another phone. */ data class Parcel(val text: String, val open: PendingIntent) : Event
    }
    val events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    /** For a helper that had to be started first. */
    @Volatile private var waiting: Event.Come? = null
    fun waiting() = waiting.also { waiting = null }

    private fun prefs(c: Context) = c.getSharedPreferences("orb", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("travels", true)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("travels", on).apply() }

    /** Where he is, when that isn't here. */
    val away = MutableStateFlow<Away?>(null)
    fun load(c: Context, now: Long = System.currentTimeMillis()) { away.value = decode(prefs(c).getString("away", null))?.takeIf { now - it.since in 0..HOME_MS } }
    fun gone(c: Context, a: Away?) { away.value = a; prefs(c).edit().apply { if (a == null) remove("away") else putString("away", encode(a)) }.apply() }
    fun encode(a: Away) = listOf(a.id, a.since, a.wall.name, a.y, a.name).joinToString("\t")
    fun decode(s: String?): Away? { val p = s?.split('\t', limit = 5) ?: return null; if (p.size < 5) return null
        return Away(p[0], p[4], p[1].toLongOrNull() ?: return null, Wall.entries.firstOrNull { it.name == p[2] } ?: return null, p[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null) }

    /** Phones he can go to now, the nearest first. Screens in a browser and computers have no place for him. */
    fun phones(): List<DeviceFling.Target> { val p = places.values.filter { it.known }.map { it to DeviceFling.Target(it.id, it.label, it.id, it.open) }; return p.filter { it.first.open }.map { it.second } + others() + p.filter { !it.first.open }.map { it.second } }
    private fun others(): List<DeviceFling.Target> = DeviceFling.targets().filter { !it.id.startsWith("web:") && it.kind != "pc" && it.kind != "other" }.map { it.copy(name = DeviceNames.friendly(it.name)) }
    /** The one you mean by "my Flip", "the fold" or a name you gave it. "My other phone" is the nearest. */
    fun match(said: String, all: List<DeviceFling.Target>): DeviceFling.Target? {
        val t = words(said); if (t.isEmpty() || t.all { it in ANY }) return all.firstOrNull()
        val mean = t.filter { it !in ANY }
        return all.map { d -> val w = words(d.name); d to mean.count { m -> w.any { it == m || it.trimEnd { c -> c.isDigit() } == m } } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }
    private val ANY = setOf("my", "the", "other", "phone", "device", "one", "galaxy", "z", "another", "to")
    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Asks phone [id]; null when it said yes, else why not. */
    suspend fun ask(id: String, args: Map<String, String>): String? = runCatching { at(id)?.let { return@runCatching it.ask(args) }; val p = DeviceFling.provider; if (p == null) "not connected" else p.buddy(id, args) }.getOrElse { it.message ?: "it didn't answer" }

    /** Another of your phones asks. Throws, in words for its screen, when he can't come in. Any thread. */
    fun receive(c: Context, fromId: String, fromName: String, args: Map<String, String>): Map<String, String> {
        val name = DeviceNames.friendly(fromName)
        when (args["do"]) {
            COME -> {
                val trip = Trip.decode(args)
                check(on(c)) { "he stays on his own phone there" }
                check(Settings.canDrawOverlays(c)) { "he may not float over apps there yet" }
                check(Buddy.look(c) != BuddyLook.Plain) { "he has no face there" }
                check(!trip.awake || c.getSystemService(android.os.PowerManager::class.java).isInteractive) { "its screen is off" }
                check(!DayReader.hushed(c)) { "it's busy" }
                val e = Event.Come(trip, name, fromId)
                if (OrbService.running) check(events.tryEmit(e)) { "it's busy" }
                else { waiting = e; check(OrbService.visit(c)) { waiting = null; "he couldn't get in" } }
            }
            CALL -> if (OrbService.running && away.value == null) events.tryEmit(Event.Go(name, fromId))
            // Said on every tap it feels, so mostly it is about something else; OrbService knows whether this phone felt it too.
            FIVE -> if (OrbService.running && on(c)) args["hard"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { events.tryEmit(Event.Five(fromId, name, it.coerceIn(0f, 100f))) }
            else -> throw IllegalStateException("unknown command")
        }
        return mapOf("ok" to "1")
    }
}

object TravelTalk {
    val home = listOf("Home sweet home!", "I'm back! Missed me?", "Back again. What did I miss?", "That tunnel is cold!")
    fun came(from: String) = listOf("Whoa, I made it! Hi from your $from", "So this is where $from sent me!", "Knock knock! I came over from your $from").random()
}

/** What he leaves behind: a hole in the edge of the screen with a glow in it. Drawn once and then still, so it costs nothing. */
@Composable
internal fun HoleFace(modifier: Modifier = Modifier, name: String = "") = Canvas(modifier.semantics { contentDescription = "Helper is on $name. Tap to call it back." }) {
    val d = size.minDimension; val c = center
    drawCircle(Brush.radialGradient(0f to Color(0xFF8E7CFF).copy(alpha = 0.75f), 0.62f to Color(0xFF4FC3F7).copy(alpha = 0.42f), 1f to Color.Transparent, center = c, radius = d * 0.5f), d * 0.5f, c)
    fun ring(k: Float) = Path().apply { for (i in 0 until 17) { val a = i / 17f * 6.2832f; val r = d * 0.36f * k * (if (i % 2 == 0) 1.1f else 0.88f); val p = c + Offset(cos(a), sin(a)) * r; if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
    drawPath(ring(1.08f), Brush.linearGradient(listOf(Color(0xFFF4FAFF), Color(0xFF7DF3E6)), Offset.Zero, Offset(d, d)))
    drawPath(ring(1f), Brush.radialGradient(listOf(Color(0xFF3A2C8C), Color(0xFF0B0D18), Color(0xFF020308)), c, d * 0.42f))
    // Light from the other side.
    for (k in 0..2) drawCircle(Color(0xFF7DF3E6), d * (0.07f + 0.075f * k), c, alpha = 0.55f - 0.17f * k, style = Stroke(d * 0.018f))
}

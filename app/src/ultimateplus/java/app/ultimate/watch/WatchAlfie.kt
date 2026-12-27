package app.ultimate.watch

import android.content.Context
import app.ultimate.UltimateApp
import app.ultimate.orb.Away
import app.ultimate.orb.Buddy
import app.ultimate.orb.Called
import app.ultimate.orb.Mood
import app.ultimate.orb.OrbService
import app.ultimate.orb.Travel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Him, between the phone and the watch: one of him, so he leaves the one to be on the other. Only who he is (clothes, look, name, temper), where he
 * goes and what he says is sent, over the watch's own link.
 */
object WatchAlfie : Travel.Wrist {
    private var app: UltimateApp? = null
    @Volatile override var known = false; private set
    @Volatile override var open = false; private set
    @Volatile private var answer: CompletableDeferred<String?>? = null

    /** Once, when the app starts. */
    fun start(a: UltimateApp) { app = a; known = a.getSharedPreferences("watch_link", Context.MODE_PRIVATE).getBoolean("alfie", false); Travel.watch = this }

    /** Who he is: "alfie:me:<look>:<style>:<name>". */
    fun me(c: Context) = "alfie:me:${Buddy.look(c).name}:${Buddy.style(c).encode()}:${Called.name(c)}"

    override suspend fun ask(args: Map<String, String>): String? {
        val a = app ?: return "no watch in reach"
        when (args["do"]) {
            Travel.CALL -> { WatchLink.sendToWatch(a, "alfie:back"); return null }
            Travel.COME -> {
                val wait = CompletableDeferred<String?>(); answer = wait
                WatchLink.sendToWatch(a, me(a)); WatchLink.sendToWatch(a, "alfie:come:${args["wall"]}:${args["y"]}:${args["awake"]}")
                return withTimeoutOrNull(1_800) { wait.await() ?: "" }.let { if (it == null) { open = false; "it didn't answer" } else it.ifEmpty { null } }
            }
            else -> return "not there"
        }
    }
    override fun say(text: String, mood: Mood) { app?.let { WatchLink.sendToWatch(it, "alfie:say:${mood.name}:${text.take(160)}") } }

    /** True when it was about him. */
    fun receive(a: UltimateApp, text: String): Boolean {
        if (!text.startsWith("alfie:")) return false
        if (app == null) start(a)
        if (!known) { known = true; a.getSharedPreferences("watch_link", Context.MODE_PRIVATE).edit().putBoolean("alfie", true).apply() }
        val p = text.split(':', limit = 4)
        when (p[1]) {
            // His page opened there: he comes over, if he is free to.
            "open" -> { open = true; WatchLink.sendToWatch(a, me(a)); if (Travel.on(a) && OrbService.running && Travel.away.value == null) Travel.events.tryEmit(Travel.Event.Go(NAME, Travel.WATCH)) }
            "home" -> { open = false; if (Travel.away.value?.id == Travel.WATCH) { if (OrbService.running) Travel.events.tryEmit(Travel.Event.Home(Travel.WATCH)) else Travel.gone(a, null) } }
            // Thrown through the edge of the watch: in here, or word back why not.
            "hop" -> {
                val why = if (Travel.away.value?.id == Travel.WATCH && OrbService.running) { Travel.events.tryEmit(Travel.Event.Home(Travel.WATCH)); null }
                    else runCatching { Travel.receive(a, Travel.WATCH, NAME, mapOf("do" to Travel.COME, "wall" to (p.getOrNull(2) ?: "Left"), "y" to (p.getOrNull(3) ?: "0.4"), "awake" to "1")) }.exceptionOrNull()?.let { it.message ?: "he can't" }
                WatchLink.sendToWatch(a, if (why == null) "alfie:there" else "alfie:stay:$why")
            }
            "in" -> { open = true; answer?.complete(null) }
            "no" -> { open = false; answer?.complete(text.removePrefix("alfie:no:").ifEmpty { "it can't" }) }
        }
        return true
    }
    private const val NAME = "watch"
}

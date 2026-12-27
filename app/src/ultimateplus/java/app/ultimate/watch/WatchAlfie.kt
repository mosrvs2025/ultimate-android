package app.ultimate.watch

import android.content.Context
import app.ultimate.UltimateApp
import app.ultimate.orb.Buddy
import app.ultimate.orb.Called
import app.ultimate.orb.Thought
import app.ultimate.orb.Travel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Him, between the phone and the watch: one of him, so he leaves the one to be on the other. Only who he is (clothes, look, name, temper), where he
 * goes and what he says is sent, over the watch's own link.
 */
object WatchAlfie : Travel.Place {
    override val id = Travel.WATCH; override val label = "watch"
    private var app: UltimateApp? = null
    @Volatile override var known = false; private set
    @Volatile override var open = false; private set
    @Volatile private var answer: CompletableDeferred<String?>? = null

    /** Once, when the app starts. */
    fun start(a: UltimateApp) { app = a; known = a.getSharedPreferences("watch_link", Context.MODE_PRIVATE).getBoolean("alfie", false); Travel.place(this) }

    /** Who he is: "alfie:me:<look>:<style>:<name>". */
    fun me(c: Context) = "alfie:me:${Buddy.look(c).name}:${Buddy.style(c).encode()}:${Called.now}"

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
    override fun say(t: Thought) { app?.let { WatchLink.sendToWatch(it, "alfie:say:${t.mood.name}:${t.text.take(160)}") } }

    /** True when it was about him. */
    fun receive(a: UltimateApp, text: String): Boolean {
        if (!text.startsWith("alfie:")) return false
        if (app == null) start(a)
        if (!known) { known = true; a.getSharedPreferences("watch_link", Context.MODE_PRIVATE).edit().putBoolean("alfie", true).apply() }
        val p = text.split(':', limit = 4)
        when (p[1]) {
            // His page opened there: he comes over, if he is free to.
            "open" -> { open = true; WatchLink.sendToWatch(a, me(a)); Travel.calledTo(a, id, label) }
            "home" -> { open = false; Travel.closed(a, id) }
            // Thrown through the edge of the watch: in here, or word back why not.
            "hop" -> Travel.hop(a, id, label, p.getOrNull(2), p.getOrNull(3)).let { WatchLink.sendToWatch(a, if (it == null) "alfie:there" else "alfie:stay:$it") }
            "in" -> { open = true; answer?.complete(null) }
            "no" -> { open = false; answer?.complete(text.removePrefix("alfie:no:").ifEmpty { "it can't" }) }
        }
        return true
    }
}

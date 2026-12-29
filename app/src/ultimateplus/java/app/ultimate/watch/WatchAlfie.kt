package app.ultimate.watch

import app.ultimate.alfie.ChatStore
import app.ultimate.alfie.Often
import android.content.Context
import app.ultimate.UltimateApp
import app.ultimate.orb.Fresh
import app.ultimate.launcher.LauncherRepo
import app.ultimate.make.Maker
import app.ultimate.voice.FromAfar
import app.ultimate.voice.VoiceHelper
import app.ultimate.orb.Buddy
import app.ultimate.orb.Called
import app.ultimate.orb.Thought
import app.ultimate.orb.Travel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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
    fun start(a: UltimateApp) { app = a; known = a.getSharedPreferences("watch_link", Context.MODE_PRIVATE).getBoolean("alfie", false); Travel.place(this)
        // What you asked for from the watch, finished: the watch taps your wrist with it.
        scope.launch { Maker.made.collect { m -> if (m.afar) { Fresh.did(a, "wrist-made"); WatchLink.sendToWatch(a, "alfie:made:" + FromAfar.short("", m.said, 420)) } } } }

    private fun often(a: UltimateApp) = if (ChatStore.saves(a)) Often.now(ChatStore.load(a), System.currentTimeMillis(), java.time.ZoneId.systemDefault(), 1).firstOrNull() else null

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
    // ---- You talk with him on your wrist: the watch hears you, he thinks here, and only the answer goes back.
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main); private var job: kotlinx.coroutines.Job? = null; private var helper: VoiceHelper? = null
    private fun asked(a: UltimateApp, said: String) {
        if (said.isEmpty()) return
        WatchLink.sendToWatch(a, "alfie:hm"); Fresh.did(a, "wrist"); job?.cancel()
        job = scope.launch {
            val awake = a.getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "ultimate:alfie-wrist").apply { acquire(60_000) }
            try {
                val h = helper ?: VoiceHelper(a, LauncherRepo.shared(a)).also { it.afar = true; it.mayStep = { WatchLink.enabled(a) }; helper = it }; h.look()
                val told = withTimeoutOrNull(50_000) { try { h.run(h.understand(listOf(said))).let { FromAfar.short(it.title, it.detail, 420) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null } }
                WatchLink.sendToWatch(a, "alfie:told:" + (told?.ifBlank { null } ?: "I lost my train of thought. Ask me again?"))
            } finally { if (awake.isHeld) awake.release() }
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
            "open" -> { open = true; WatchLink.sendToWatch(a, me(a)); Travel.calledTo(a, id, label)
                // What you often ask around this time, ready to tap.
                scope.launch { val q = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { often(a) }.getOrNull() }; if (q != null && open) WatchLink.sendToWatch(a, "alfie:often:$q") } }
            "home" -> { open = false; Travel.closed(a, id) }
            // Thrown through the edge of the watch: in here, or word back why not.
            "hop" -> Travel.hop(a, id, label, p.getOrNull(2), p.getOrNull(3)).let { WatchLink.sendToWatch(a, if (it == null) "alfie:there" else "alfie:stay:$it") }
            // You started talking to your wrist: he gets ready while you do.
            "hear" -> scope.launch { (helper ?: VoiceHelper(a, LauncherRepo.shared(a)).also { it.afar = true; it.mayStep = { WatchLink.enabled(a) }; helper = it }).wake() }
            "ask" -> asked(a, text.removePrefix("alfie:ask:").trim().take(400))
            "in" -> { open = true; answer?.complete(null) }
            "no" -> { open = false; answer?.complete(text.removePrefix("alfie:no:").ifEmpty { "it can't" }) }
        }
        return true
    }
}

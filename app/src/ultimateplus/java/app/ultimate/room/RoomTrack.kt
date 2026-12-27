package app.ultimate.room

import android.content.Context
import app.ultimate.UltimateApp
import app.ultimate.mesh.MeshManager
import app.ultimate.orb.Fresh
import app.ultimate.watch.WatchWand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** This phone helping another of yours: it shares the joints it sees while its own page is open, and only then. */
object EyeHelp {
    /** Turned on by the page, off when it goes. */ @Volatile var on = false; private set
    /** Who is asking, and when last. */ val asked = MutableStateFlow<Pair<String, Long>?>(null)
    private val looks = ArrayDeque<EyeLook>()
    fun set(to: Boolean) { on = to; synchronized(looks) { looks.clear() }; if (!to) asked.value = null }
    fun saw(l: EyeLook) { if (on) synchronized(looks) { looks.addLast(l); while (looks.size > 40) looks.removeFirst() } }
    /** The newest looks after [args]' "since", few enough for one answer. */
    fun answer(from: String, args: Map<String, String>): Map<String, String> {
        check(on) { "Room tracking isn't open on that phone" }; asked.value = from to System.currentTimeMillis(); val since = args["since"]?.toLongOrNull() ?: 0L
        return mapOf("now" to "${System.currentTimeMillis()}", "looks" to EyeWire.write(synchronized(looks) { looks.filter { it.at > since }.takeLast(6) }))
    }
}

/** The main phone: gathers what its own camera and the helpers see, works out where they stand, and follows you. */
class RoomTrack(private val app: UltimateApp) {
    enum class Phase { Alone, Walk, On }
    data class Helper(val id: String, val name: String, val seesYou: Boolean)
    data class State(val phase: Phase = Phase.Alone, val helpers: List<Helper> = emptyList(), val others: List<String> = emptyList(), val mesh: Boolean = true, val walk: WalkSoFar = WalkSoFar(0f, 0f, 0f), val places: Map<String, EyePlace> = emptyMap(), val seesYou: Boolean = false,
        val body: RoomBody? = null, val floor: Double = -1.0, val spots: List<AirSpot> = emptyList(), val near: String? = null, val filling: Float = 0f, val pointing: String? = null, val said: String? = null, val moved: Boolean = false, val hand: P3? = null)
    val state = MutableStateFlow(State())
    private val prefs = app.getSharedPreferences("room_eyes", Context.MODE_PRIVATE)
    private val mesh = MeshManager.get(app); private var scope: CoroutineScope? = null
    private val mine = ArrayDeque<EyeLook>(); private val theirs = HashMap<String, ArrayDeque<EyeLook>>(); private val drift = HashMap<String, EyeDrift>(); private val fits = HashMap<String, EyeFit>()
    private val touch = SpotTouch(); private val point = PointAt(); private var saidAt = 0L; private var smooth: List<P3?> = emptyList(); private var smoothAt = 0L; private val lows = ArrayDeque<Double>(); private var hold: Triple<Long, ArrayList<P3>, (P3?) -> Unit>? = null

    fun start() {
        if (scope != null) return; val s = CoroutineScope(SupervisorJob() + Dispatchers.Main); scope = s; here = this
        state.value = State(spots = SpotStore.read(prefs.getString("spots", "").orEmpty()), floor = prefs.getFloat("floor", -1f).toDouble()); mesh.resumeIfWasOn()
        val asking = HashMap<String, Job>()
        s.launch { while (isActive) { val m = mesh.state.value; val near = m.peers.filter { it.id in m.alive }; asking.filter { it.value.isCompleted }.keys.toList().forEach { asking.remove(it) }
            for (p in near) if (p.id !in asking) asking[p.id] = launch { follow(p.id, mesh.label(p)) }
            state.update { st -> st.copy(mesh = m.running, others = near.map { mesh.label(it) }) }; delay(1_500) } }
        s.launch { while (isActive) { delay(1_500); if (state.value.phase == Phase.Walk) learn() } }
    }
    fun stop() { scope?.let { it.coroutineContext[Job]?.cancel() }; scope = null; if (here === this) here = null; mine.clear(); theirs.clear(); smooth = emptyList() }

    /** Asks one phone again and again while it helps; when it doesn't, looks in on it now and then. */
    private suspend fun follow(id: String, name: String) {
        var since = 0L; var shift: Long? = null; var fails = 0
        while (true) { val sent = System.currentTimeMillis(); val r = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { mesh.eyes(id, since) }.getOrNull() }; val back = System.currentTimeMillis()
            if (r == null) { if (++fails > 3 || since == 0L) { gone(id); delay(2_500); return }; delay(200); continue }; fails = 0
            // Their clock against ours, from the quickest answers.
            val now = r["now"]?.toLongOrNull() ?: return; val s = (sent + back) / 2 - now; val old = shift; val used = if (old == null || kotlin.math.abs(s - old) > 1_500) s else if (back - sent < 80) old + (s - old) / 10 else old; shift = used
            val got = EyeWire.readAll(r["looks"].orEmpty()); if (got.isNotEmpty()) { since = got.last().at; theirs.getOrPut(id) { ArrayDeque() }.let { q -> got.forEach { q.addLast(EyeLook(it.at + used, it.up, it.joints)) }; while (q.size > 700) q.removeFirst() } }
            val sees = theirs[id]?.lastOrNull()?.let { back - it.at < 900 } == true
            state.update { st -> val h = Helper(id, name, sees); st.copy(helpers = st.helpers.filter { it.id != id } + h, phase = if (st.phase == Phase.Alone) begin(id) else st.phase) }
            delay((110 - (back - sent)).coerceAtLeast(25)) }
    }
    /** A phone that comes back is first believed to stand where it stood. If it was moved, the views say so. */
    private fun begin(id: String): Phase { val p = SpotStore.place(prefs.getString("place.$id", null)) ?: return Phase.Walk; state.update { it.copy(places = it.places + (id to p)) }; drift[id] = EyeDrift(1.0); return Phase.On }
    private fun gone(id: String) { theirs.remove(id); if (state.value.helpers.any { it.id == id }) state.update { st -> val left = st.helpers.filter { it.id != id }; st.copy(helpers = left, body = if (left.isEmpty()) null else st.body, phase = if (left.isEmpty()) Phase.Alone else st.phase) } }

    fun walkAgain() { mine.clear(); theirs.values.forEach { it.clear() }; fits.clear(); drift.clear(); smooth = emptyList(); state.update { it.copy(phase = Phase.Walk, places = emptyMap(), body = null, moved = false, walk = WalkSoFar(0f, 0f, 0f)) } }

    private suspend fun learn() {
        val a = mine.toList(); for (h in state.value.helpers) { if (h.id in fits) continue; val b = theirs[h.id]?.toList() ?: continue
            val (walk, fit) = kotlinx.coroutines.withContext(Dispatchers.Default) { val w = WalkSoFar.of(RoomFit.pairs(a, b, 0)); w to (if (w.part > 0.75f) RoomFit.solve(a, b) else null) }
            state.update { it.copy(walk = walk) }
            if (fit != null && fit.good && walk.part >= 0.95f) { fits[h.id] = fit; drift[h.id] = EyeDrift(fit.miss); prefs.edit().putString("place.${h.id}", SpotStore.write(fit.place)).apply(); state.update { it.copy(places = it.places + (h.id to fit.place)) } } }
        val st = state.value; if (st.helpers.isNotEmpty() && st.helpers.all { it.id in fits }) { lows.clear(); state.update { it.copy(phase = Phase.On, moved = false) }; say("Done. I can see you in the room now."); Fresh.did(app, "roomeyes"); WatchWand.perform(app, "none") }
    }

    /** A look from this phone's own camera; everything else follows from it. */
    fun saw(l: EyeLook?) {
        state.update { it.copy(seesYou = l != null) }; if (scope == null || l == null) return; mine.addLast(l); while (mine.size > 700) mine.removeFirst()
        val st = state.value; if (st.phase != Phase.On) return
        // The others' newest look is a little older than ours, so all are matched to the time the slowest has reached.
        val fresh = st.places.mapNotNull { (id, p) -> val off = fits[id]?.offset ?: 0L; theirs[id]?.lastOrNull()?.let { EyeLook(it.at + off, it.up, it.joints) }?.takeIf { l.at - it.at < 600 }?.let { Triple(id, p, it) } }; val at = (fresh.map { it.third.at } + l.at).min(); val own = mine.minByOrNull { kotlin.math.abs(it.at - at) } ?: l
        val b = RoomMeet.body(at, listOf(EyePlace.FIRST to own) + fresh.map { (_, p, k) -> p to k }) ?: return
        if (fresh.size == 1 && drift[fresh[0].first]?.update(b) == true && !st.moved) { state.update { it.copy(moved = true) }; say("One of the phones was moved. Walk around again so I know where it is.") }
        follow(b)
    }

    private fun follow(b: RoomBody) {
        // Calm when you are still, quick when you move.
        val gap = b.at - smoothAt; smoothAt = b.at; smooth = b.joints.mapIndexed { i, p -> val o = smooth.getOrNull(i); if (p == null) null else if (o == null || gap > 600) p else { val d = (p - o).length; o + (p - o) * (0.25 + d * 3).coerceAtMost(0.85) } }
        val low = smooth.slice(27..32).filterNotNull().minOfOrNull { it.y }; if (low != null) { lows.addLast(low); while (lows.size > 300) lows.removeFirst() }; val floor = if (lows.size < 20) state.value.floor else lows.sorted()[lows.size / 2]
        val hands = listOf(listOf(15, 19, 17), listOf(16, 20, 18)).mapNotNull { h -> h.mapNotNull { smooth[it] }.takeIf { it.size == 3 }?.let { (it[0] + it[1] + it[2]) * (1 / 3.0) } }
        val eyes = listOf(2, 5).mapNotNull { smooth[it] }.takeIf { it.size == 2 }?.let { (it[0] + it[1]) * 0.5 }
        // The hand that is out furthest from the body is the one that means something.
        val out = listOf(11 to 0, 12 to 1).mapNotNull { (s, h) -> val a = smooth[s]; val q = hands.getOrNull(h); if (a == null || q == null) null else a to q }.maxByOrNull { (a, q) -> (q - a).length }
        val st = state.value; val held = hold
        if (held != null) { out?.second?.let { if (b.at >= held.first) held.second += it }; if (b.at > held.first + 1_200) { hold = null; val v = held.second; val mid = if (v.size < 5) null else P3(v.map { it.x }.sorted()[v.size / 2], v.map { it.y }.sorted()[v.size / 2], v.map { it.z }.sorted()[v.size / 2]); held.third(mid?.takeIf { m -> v.count { (it - m).length < 0.12 } > v.size * 0.7 }) } }
        else if (!st.moved) {
            touch.update(hands, st.spots, b.at)?.let { act(it) }
            val phones = mapOf(ME to P3.ZERO) + st.places.mapValues { it.value.at }
            if (touch.near == null) point.update(eyes, out?.first, out?.second, phones, b.at)?.let { id -> say("${name(id)} it is"); if (id == ME) WatchWand.perform(app, "none") else mesh.wand(id, "none") { } } }
        state.update { it.copy(body = RoomBody(b.at, smooth, b.shared, b.miss), floor = floor, near = touch.near, filling = touch.filling, pointing = point.chosen, hand = out?.second) }
    }
    private fun name(id: String) = if (id == ME) "This phone" else state.value.helpers.firstOrNull { it.id == id }?.name ?: "That phone"
    private fun act(s: AirSpot) { say(s.name); val to = point.chosen; if (to == null || to == ME) WatchWand.perform(app, s.action) else mesh.wand(to, s.action) { ok -> if (!ok) app.mainExecutor.execute { say("${name(to)} didn't take it") } } }
    private fun say(t: String) { state.update { it.copy(said = t) }; val now = System.currentTimeMillis(); saidAt = now; scope?.launch { delay(3_500); if (saidAt == now) state.update { it.copy(said = null) } } }

    /** Where you hold your hand, [after] a few seconds to get there. Null when it wasn't held still or wasn't seen. */
    fun holdHere(after: Long, done: (P3?) -> Unit) { val from = System.currentTimeMillis() + after; hold = Triple(from, ArrayList(), done); scope?.launch { delay(after + 4_000); if (hold?.first == from) { hold = null; done(null) } } }
    fun spots(l: List<AirSpot>) { prefs.edit().putString("spots", SpotStore.write(l)).putFloat("floor", state.value.floor.toFloat()).apply(); state.update { it.copy(spots = l) } }

    companion object { const val ME = "me"
        private var here: RoomTrack? = null
        /** The other phone you point at right now, for the wand; null for this one or none. */
        fun pointed(): String? = here?.state?.value?.pointing?.takeIf { it != ME }
    }
}

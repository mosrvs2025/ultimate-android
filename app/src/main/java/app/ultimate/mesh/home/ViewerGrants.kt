package app.ultimate.mesh.home

import java.util.Base64

/**
 * The camera's own list of who may watch: only the owner, on the camera phone, moves a viewer from [State.PENDING] to [State.APPROVED],
 * and only the owner can [State.REVOKED] it again. Nothing a viewer sends can approve itself.
 *
 *  - A device that signs a request but is not on the list is recorded as pending (so the owner sees "Z Flip 6 wants to watch") and refused.
 *  - A revoked device stays recorded as revoked: it gets no frames, and the same key cannot ask its way back in.
 *  - At most [MAX_PENDING] unknown devices are remembered at once, so a device that makes up keys cannot fill the screen or the disk.
 */
class ViewerGrants(initial: String = "", private val clock: () -> Long = System::currentTimeMillis, private val persist: (String) -> Unit = {}) {
    enum class State { PENDING, APPROVED, REVOKED }
    data class Grant(val fingerprint: String, val name: String, val publicKeyB64: String, val state: State, val firstSeenMs: Long, val lastSeenMs: Long)

    sealed interface Decision {
        data class Allow(val fingerprint: String, val name: String) : Decision
        data class Pending(val fingerprint: String) : Decision
        data class Revoked(val fingerprint: String) : Decision
    }

    private val grants = LinkedHashMap<String, Grant>()
    private val usedNonces = LinkedHashMap<String, Long>()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** Called (outside any lock) after a viewer is revoked, so the camera can close that viewer's live session at once. */
    @Volatile var onRevoked: (String) -> Unit = {}

    init { decode(initial).forEach { grants[it.fingerprint] = it } }

    @Synchronized fun all(): List<Grant> = grants.values.sortedByDescending { it.lastSeenMs }
    @Synchronized fun get(fingerprint: String): Grant? = grants[fingerprint]
    fun addListener(l: () -> Unit) { listeners += l }

    /** One-time use: false if this (viewer, nonce) was already used, so a captured request cannot be sent again. */
    @Synchronized fun firstUse(fingerprint: String, nonce: String): Boolean {
        val now = clock()
        val it = usedNonces.entries.iterator()
        while (it.hasNext()) { if (now - it.next().value > NONCE_KEEP_MS) it.remove() else break }   // insertion order = age order
        if (usedNonces.size >= MAX_NONCES) return false                                              // fail closed rather than forget and allow a replay
        return usedNonces.putIfAbsent("$fingerprint#$nonce", now) == null
    }

    /** Looks up (and records) a viewer whose request has already been verified. Does not approve anything. */
    fun decide(v: VerifiedViewer): Decision {
        val decision: Decision
        synchronized(this) {
            val now = clock()
            val g = grants[v.fingerprint]
            decision = when {
                g == null -> {
                    if (grants.values.count { it.state == State.PENDING } >= MAX_PENDING) grants.values.filter { it.state == State.PENDING }.minByOrNull { it.lastSeenMs }?.let { grants.remove(it.fingerprint) }
                    grants[v.fingerprint] = Grant(v.fingerprint, v.claimedName.ifBlank { "Unnamed device" }, v.publicKeyB64, State.PENDING, now, now)
                    Decision.Pending(v.fingerprint)
                }
                g.state == State.APPROVED -> { grants[v.fingerprint] = g.copy(lastSeenMs = now, name = v.claimedName.ifBlank { g.name }); Decision.Allow(g.fingerprint, g.name) }
                g.state == State.REVOKED -> Decision.Revoked(g.fingerprint)
                else -> { grants[v.fingerprint] = g.copy(lastSeenMs = now); Decision.Pending(g.fingerprint) }
            }
            if (g == null) save()
        }
        if (decision is Decision.Pending) changed()
        return decision
    }

    /** The owner approved this device, on the camera phone. */
    fun approve(fingerprint: String): Boolean = set(fingerprint, State.APPROVED, setOf(State.PENDING, State.REVOKED))

    /** The owner removed this device. Its live session is closed through [onRevoked]; from now on it gets nothing. */
    fun revoke(fingerprint: String): Boolean {
        val changed = set(fingerprint, State.REVOKED, setOf(State.PENDING, State.APPROVED))
        if (changed) onRevoked(fingerprint)
        return changed
    }

    /** Forgets a device altogether (a revoked one that the owner no longer wants to see listed). It would come back as pending if it asked again. */
    fun forget(fingerprint: String): Boolean {
        val removed = synchronized(this) { (grants.remove(fingerprint) != null).also { if (it) save() } }
        if (removed) changed(); return removed
    }

    private fun set(fingerprint: String, to: State, from: Set<State>): Boolean {
        val ok = synchronized(this) {
            val g = grants[fingerprint] ?: return false
            if (g.state !in from) return false
            grants[fingerprint] = g.copy(state = to); save(); true
        }
        if (ok) changed()
        return ok
    }

    private fun changed() = listeners.forEach { runCatching { it() } }
    private fun save() = persist(encode())

    @Synchronized fun encode(): String = grants.values.joinToString("\n") {
        listOf(it.fingerprint, it.state.name, it.firstSeenMs, it.lastSeenMs, b64(it.name), it.publicKeyB64).joinToString("|")
    }

    private fun decode(text: String): List<Grant> = text.lineSequence().mapNotNull { line ->
        val f = line.split('|')
        if (f.size != 6) return@mapNotNull null
        val state = State.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
        val name = runCatching { String(Base64.getUrlDecoder().decode(f[4])) }.getOrNull() ?: return@mapNotNull null
        Grant(f[0], name, f[5], state, f[2].toLongOrNull() ?: return@mapNotNull null, f[3].toLongOrNull() ?: return@mapNotNull null)
    }.toList()

    private fun b64(s: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray())

    companion object {
        const val MAX_PENDING = 8
        const val MAX_NONCES = 20_000
        const val NONCE_KEEP_MS = 2 * ViewerAuth.MAX_SKEW_MS + 1_000
    }
}

/**
 * The one door every camera request (a picture, a live-video call) goes through. Pure, so the rules are tested exactly:
 * the camera must be armed here; the asker must be on an allowed network; the request must carry a fresh, single-use signature from
 * a device key; and that key must be approved by this camera's owner. Anything else is refused with a reason fit to show.
 * A refusal never starts, wakes or opens anything.
 */
class ViewerGate(
    private val grants: ViewerGrants,
    private val armed: () -> Boolean,
    private val policy: () -> NetworkPolicy,
    private val cameraId: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface Result {
        data class Allow(val viewer: ViewerGrants.Decision.Allow, val args: Map<String, String>) : Result
        data class Refuse(val reason: String, val code: Code) : Result
    }
    enum class Code { NOT_ARMED, NETWORK, NO_PROOF, PENDING, REVOKED, REPLAY }

    fun check(peerHost: String?, cmd: String, args: Map<String, String>): Result {
        if (!armed()) return Result.Refuse("this camera is not on: the owner has to arm it on that phone", Code.NOT_ARMED)
        if (!policy().allowsPeer(peerHost)) return Result.Refuse("this camera only answers devices on its own Wi-Fi network", Code.NETWORK)
        val v = ViewerAuth.verify(cameraId(), cmd, args, clock()) ?: return Result.Refuse("this device is not signed in as a viewer: update Ultimate+ on it to 2.48.0 or later", Code.NO_PROOF)
        if (!grants.firstUse(v.fingerprint, ViewerAuth.nonceOf(args).orEmpty())) return Result.Refuse("repeated request", Code.REPLAY)
        return when (val d = grants.decide(v)) {
            is ViewerGrants.Decision.Allow -> Result.Allow(d, ViewerAuth.strip(args))
            is ViewerGrants.Decision.Pending -> Result.Refuse("$PENDING_PREFIX on the camera phone, approve this device (code ${d.fingerprint})", Code.PENDING)
            is ViewerGrants.Decision.Revoked -> Result.Refuse("the owner of this camera removed this device", Code.REVOKED)
        }
    }

    companion object { const val PENDING_PREFIX = "waiting for approval:" }
}

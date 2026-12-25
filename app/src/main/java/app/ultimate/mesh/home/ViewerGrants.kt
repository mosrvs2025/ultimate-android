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
class ViewerGrants(initial: String = "", private val clock: () -> Long = System::currentTimeMillis, private val persist: (String) -> Unit = {}, private val maxNonces: Int = MAX_NONCES) {
    enum class State { PENDING, APPROVED, REVOKED }
    data class Grant(val fingerprint: String, val name: String, val publicKeyB64: String, val state: State, val firstSeenMs: Long, val lastSeenMs: Long)

    sealed interface Decision {
        data class Allow(val fingerprint: String, val name: String) : Decision
        data class Pending(val fingerprint: String) : Decision
        data class Revoked(val fingerprint: String) : Decision
        /** A different key has the same short code as a listed device. Never allowed, never listed: a short code is only for showing. */
        data class Mismatch(val fingerprint: String) : Decision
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
        if (usedNonces.size >= maxNonces) return false                                              // fail closed rather than forget and allow a replay
        return usedNonces.putIfAbsent("$fingerprint#$nonce", now) == null
    }

    /** Looks up (and records) a viewer whose request has already been verified. Does not approve anything. */
    fun decide(v: VerifiedViewer): Decision {
        val decision: Decision
        synchronized(this) {
            val now = clock()
            val g = grants[v.fingerprint]
            decision = when {
                // The 32-bit code is for people to compare; the key itself decides who is who.
                g != null && g.publicKeyB64 != v.publicKeyB64 -> Decision.Mismatch(v.fingerprint)
                g == null -> {
                    if (grants.values.count { it.state == State.PENDING } >= MAX_PENDING) grants.values.filter { it.state == State.PENDING }.minByOrNull { it.lastSeenMs }?.let { grants.remove(it.fingerprint) }
                    grants[v.fingerprint] = Grant(v.fingerprint, v.claimedName.ifBlank { "Unnamed device" }, v.publicKeyB64, State.PENDING, now, now)
                    Decision.Pending(v.fingerprint)
                }
                // The name is the one the owner saw when approving: a viewer cannot rename itself afterwards.
                g.state == State.APPROVED -> { grants[v.fingerprint] = g.copy(lastSeenMs = now); Decision.Allow(g.fingerprint, g.name) }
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

    /**
     * The owner scanned this viewer's pairing QR on the camera phone (see [CameraPairing]): the scan is the approval. The full key comes
     * from the QR, so this approves exactly that device; one already listed under the same short code with another key is replaced.
     */
    fun preApprove(publicKeyB64: String, name: String): String {
        val fp = ViewerAuth.fingerprint(Base64.getUrlDecoder().decode(publicKeyB64))
        synchronized(this) {
            val now = clock()
            val old = grants[fp]
            grants[fp] = Grant(fp, name.ifBlank { "Unnamed device" }, publicKeyB64, State.APPROVED, old?.takeIf { it.publicKeyB64 == publicKeyB64 }?.firstSeenMs ?: now, now)
            save()
        }
        changed()
        return fp
    }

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
    /** Whether the camera is live right now (armed, capturing and on the network). Viewers and the screen can only be told who is watching then, so nothing is served otherwise. */
    private val serving: () -> Boolean = { true },
) {
    sealed interface Result {
        data class Allow(val viewer: ViewerGrants.Decision.Allow, val args: Map<String, String>) : Result
        data class Refuse(val reason: String, val code: Code) : Result
    }
    enum class Code { NOT_ARMED, NOT_READY, NETWORK, NO_PROOF, PENDING, REVOKED, REPLAY, NO_START }

    fun check(peerHost: String?, cmd: String, args: Map<String, String>): Result {
        if (!armed()) return Result.Refuse(OFF_REASON, Code.NOT_ARMED)
        if (!serving()) return Result.Refuse("this camera is starting or reconnecting: try again in a moment", Code.NOT_READY)
        if (!policy().allowsPeer(peerHost)) return Result.Refuse(WIFI_REASON, Code.NETWORK)
        val v = ViewerAuth.verify(cameraId(), cmd, args, clock()) ?: return Result.Refuse("this device is not signed in as a viewer: update Ultimate+ on it to 2.48.0 or later", Code.NO_PROOF)
        // Approval first: a request that is refused anyway (unknown, pending, removed) must not use up nonce slots that approved viewers need.
        return when (val d = grants.decide(v)) {
            is ViewerGrants.Decision.Allow ->
                if (!grants.firstUse(v.fingerprint, ViewerAuth.nonceOf(args).orEmpty())) Result.Refuse("repeated request", Code.REPLAY) else Result.Allow(d, ViewerAuth.strip(args))
            is ViewerGrants.Decision.Mismatch -> Result.Refuse("this device is not signed in as a viewer: its key does not match the one the owner approved", Code.NO_PROOF)
            is ViewerGrants.Decision.Pending -> Result.Refuse("$PENDING_PREFIX on the camera phone, approve this device (code ${d.fingerprint})", Code.PENDING)
            is ViewerGrants.Decision.Revoked -> Result.Refuse("the owner of this camera removed this device", Code.REVOKED)
        }
    }

    /**
     * The one check for starting a camera that is off: the asker must be an approved viewer, signed and fresh, AND the owner must have
     * switched on "Can start this camera" for that viewer on this phone ([mayStart]). Without that switch nothing starts, however the request
     * is signed. Network policy still applies.
     */
    fun checkStart(peerHost: String?, args: Map<String, String>, mayStart: (String) -> Boolean): Result {
        if (!policy().allowsPeer(peerHost)) return Result.Refuse(WIFI_REASON, Code.NETWORK)
        val v = ViewerAuth.verify(cameraId(), app.ultimate.mesh.Cmd.CAM_START, args, clock()) ?: return Result.Refuse("this device is not signed in as a viewer: update Ultimate+ on it", Code.NO_PROOF)
        return when (val d = grants.decide(v)) {
            is ViewerGrants.Decision.Allow -> when {
                !mayStart(v.fingerprint) -> Result.Refuse(NO_START_REASON, Code.NO_START)
                !grants.firstUse(v.fingerprint, ViewerAuth.nonceOf(args).orEmpty()) -> Result.Refuse("repeated request", Code.REPLAY)
                else -> Result.Allow(d, ViewerAuth.strip(args))
            }
            is ViewerGrants.Decision.Mismatch -> Result.Refuse("this device is not signed in as a viewer: its key does not match the one the owner approved", Code.NO_PROOF)
            is ViewerGrants.Decision.Pending -> Result.Refuse("$PENDING_PREFIX on the camera phone, approve this device (code ${d.fingerprint})", Code.PENDING)
            is ViewerGrants.Decision.Revoked -> Result.Refuse("the owner of this camera removed this device", Code.REVOKED)
        }
    }

    companion object {
        /** Said when a viewer may watch but was not allowed to start the camera. */
        const val NO_START_REASON = "This phone can't start that camera yet. On that phone, open Camera settings and turn on \"Can start this camera\" for this phone once."
        /** Said to a viewer that is not on the camera's Wi-Fi (or reaches it over Tailscale) while the camera is for that Wi-Fi only. */
        const val WIFI_REASON = "This camera only answers devices on its own Wi-Fi network. To watch from anywhere, stop it on that phone and turn on \"Away from home too\" in its Camera settings."
        const val PENDING_PREFIX = "waiting for approval:"
        /** Said to a viewer when the camera is off. Spoken to the person holding the viewer, about the other phone. */
        const val OFF_REASON = "Camera is off on that phone. Tap Start camera there to resume."

        /** Whether [reason] says the camera is off (this version's words, or the older "this camera is not on"). */
        fun isOff(reason: String?): Boolean = reason != null && (reason == OFF_REASON || "is not on" in reason)

        /** Whether a refusal is the owner's answer (not approved yet, removed, camera off, wrong network, not a viewer): waiting will not change it, so a viewer stops asking and says why. */
        fun isFinal(reason: String?): Boolean = reason != null && (reason.startsWith(PENDING_PREFIX) || "removed this device" in reason || "not signed in" in reason ||
            isOff(reason) || "own Wi-Fi network" in reason || "Can start this camera" in reason)
    }
}

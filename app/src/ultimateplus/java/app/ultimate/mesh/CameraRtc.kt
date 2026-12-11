package app.ultimate.mesh

import android.content.Context
import app.ultimate.mesh.LiveRtc.applyLocal
import app.ultimate.mesh.LiveRtc.applyRemote
import app.ultimate.mesh.LiveRtc.awaitGathered
import app.ultimate.mesh.LiveRtc.makeAnswer
import app.ultimate.mesh.home.NetworkPolicy
import app.ultimate.mesh.home.SdpPolicy
import org.webrtc.AudioTrack
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * The camera device's side of live video: one call per approved viewer, each sending the camera (and the microphone, only if the owner
 * turned sound on) to that viewer. Calls are keyed by the viewer's **device key fingerprint**, not by anything the viewer claims, so one
 * viewer cannot fetch, close or take over another's call, and revoking a viewer ([closeViewer]) ends exactly its call. A viewer's offer
 * arrives in pieces over the mesh ([RtcSignal]); this makes the answer, waits for its addresses, and hands it back. Everything here is
 * blocking and runs on its own thread.
 *
 * Setting up a call takes time, on its own thread, while the owner may remove the viewer or stop the camera. Two things keep that safe:
 *  - a [RtcSignal.Tickets] ticket: a setup whose viewer was removed, replaced or whose camera was released registers nothing and answers nothing;
 *  - each call has its own lock around every use of its native connection, and ending a call takes that lock, so a connection is never disposed
 *    while another thread is inside it. Ending never waits for the (slow) wait for addresses, which holds no lock.
 *
 * Under [NetworkPolicy.LOCAL_ONLY] no STUN or relay server is ever contacted, and any public, relayed or overlay address is removed from
 * both descriptions, so media can only flow over the local network.
 */
object CameraRtc {
    val calls = RtcSignal.Calls()
    @Volatile var video: VideoTrack? = null
    /** Switches the running camera between back and front; null while no camera is open. */
    @Volatile var flip: (() -> Unit)? = null
    /** Turns the flashlight on or off through the running camera (null while no camera is open); returns why not, or null when sent. */
    @Volatile var torch: ((Boolean) -> String?)? = null
    /** Whether the flashlight is on through the running camera (the system's flashlight callback doesn't see that). */
    @Volatile var torchLit = false
    @Volatile var audio: AudioTrack? = null

    private class Call(val pc: PeerConnection, val name: String) {
        private val lock = Any()
        private var ended = false
        @Volatile var connected = false
        /** Runs [block] on the connection, or throws [CancellationException] if the call has ended. */
        fun <T> use(block: () -> T): T = synchronized(lock) { if (ended) throw CancellationException("the call ended"); block() }
        fun end() = synchronized(lock) { if (!ended) { ended = true; runCatching { pc.close() }; runCatching { pc.dispose() } } }
    }

    private val connections = ConcurrentHashMap<String, Call>()
    private val tickets = RtcSignal.Tickets()
    private val registry = Any()

    /**
     * Starts answering [offer] from the viewer with key [viewerKey] on a new thread; the outcome is recorded in [calls]. [stillAllowed] is asked again
     * just before the call is registered, so a viewer removed while its call was being set up gets nothing.
     */
    fun accept(context: Context, viewerKey: String, viewerName: String, offer: String, policy: NetworkPolicy, stillAllowed: () -> Boolean = { true }, onConnected: () -> Unit = {}) {
        val v = video ?: run { calls.failed(viewerKey, "the camera is not ready yet"); return }
        val ticket = tickets.begin(viewerKey)   // taken here, on the caller's thread: anything older for this viewer is stale from now on
        Thread {
            var call: Call? = null
            try {
                connections.remove(viewerKey)?.end()   // this viewer's earlier call, if any
                val factory = LiveRtc.factory(context)
                val holder = arrayOfNulls<Call>(1)
                val observer = object : LiveRtc.Observer() {
                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                        val mine = holder[0] ?: return
                        when (state) {
                            PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> mine.connected = true
                            // Only this very call is ended: an older connection of the same viewer reporting CLOSED must not take its successor down with it.
                            PeerConnection.IceConnectionState.FAILED, PeerConnection.IceConnectionState.CLOSED, PeerConnection.IceConnectionState.DISCONNECTED -> Thread { endIfCurrent(viewerKey, mine) }.start()
                            else -> {}
                        }
                    }
                }
                val pc = factory.createPeerConnection(LiveRtc.config(policy.stunAllowed), observer) ?: throw IllegalStateException("could not start a call")
                val c = Call(pc, viewerName); holder[0] = c; call = c
                synchronized(registry) {
                    if (!tickets.valid(ticket) || video !== v || !stillAllowed()) throw CancellationException("the call ended")
                    connections[viewerKey] = c
                }
                c.use { pc.addTrack(v, listOf("ultimate")); audio?.let { pc.addTrack(it, listOf("ultimate")) } }   // audio is null unless the owner turned sound on before arming
                c.use { pc.applyRemote(SessionDescription(SessionDescription.Type.OFFER, SdpPolicy.filter(offer, policy))) }
                c.use { pc.applyLocal(pc.makeAnswer()) }
                observer.awaitGathered()   // no lock held while waiting
                val answer = c.use { SdpPolicy.filter(pc.localDescription.description, policy) }
                synchronized(registry) {
                    if (!tickets.valid(ticket) || connections[viewerKey] !== c) throw CancellationException("the call ended")
                    calls.answered(viewerKey, answer)
                }
                onConnected()
            } catch (e: CancellationException) {
                call?.let { connections.remove(viewerKey, it); it.end() }   // ended on purpose (revoked, replaced, camera released): nothing to report
            } catch (e: Exception) {
                if (tickets.valid(ticket)) calls.failed(viewerKey, e.message ?: "the call could not be set up")
                call?.let { connections.remove(viewerKey, it); it.end() }
            }
        }.start()
    }

    private fun endIfCurrent(viewerKey: String, call: Call) {
        if (connections.remove(viewerKey, call)) { call.end(); calls.bye(viewerKey) }
    }

    /** Ends [viewerKey]'s call (and forgets it unless [keepCall], used while a failure is still to be read). */
    fun close(viewerKey: String, keepCall: Boolean = false) {
        synchronized(registry) { tickets.cancel(viewerKey) }
        connections.remove(viewerKey)?.end()
        if (!keepCall) calls.bye(viewerKey)
    }

    /** The owner revoked this viewer: its call ends now, whatever state it was in. */
    fun closeViewer(viewerKey: String) { close(viewerKey); calls.bye(viewerKey) }

    /** Names of viewers with a live call. */
    fun viewerNames(): List<String> = connections.values.map { it.name }

    /** Ends every call, and every setup still under way: the camera is being switched off (and its tracks are about to be disposed). */
    fun closeAll() {
        synchronized(registry) { tickets.cancelAll() }
        connections.keys.toList().forEach { close(it) }
        calls.active().forEach { calls.bye(it) }
    }

    /** Ends calls that never finished setting up, and answered calls whose media never connected. */
    fun sweep() {
        calls.expired().forEach { close(it) }
        calls.unconnected { connections[it]?.connected == true }.forEach { close(it) }
    }
}

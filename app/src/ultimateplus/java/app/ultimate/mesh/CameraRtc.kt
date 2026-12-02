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
import java.util.concurrent.ConcurrentHashMap

/**
 * The camera device's side of live video: one call per approved viewer, each sending the camera (and the microphone, only if the owner
 * turned sound on) to that viewer. Calls are keyed by the viewer's **device key fingerprint**, not by anything the viewer claims, so one
 * viewer cannot fetch, close or take over another's call, and revoking a viewer ([closeViewer]) ends exactly its call. A viewer's offer
 * arrives in pieces over the mesh ([RtcSignal]); this makes the answer, waits for its addresses, and hands it back. Everything here is
 * blocking and runs on its own thread.
 *
 * Under [NetworkPolicy.LOCAL_ONLY] no STUN or relay server is ever contacted, and any public, relayed or overlay address is removed from
 * both descriptions, so media can only flow over the local network.
 */
object CameraRtc {
    val calls = RtcSignal.Calls()
    @Volatile var video: VideoTrack? = null
    @Volatile var audio: AudioTrack? = null
    private class Call(val pc: PeerConnection, val name: String)
    private val connections = ConcurrentHashMap<String, Call>()

    /** Starts answering [offer] from the viewer with key [viewerKey] on a new thread; the outcome is recorded in [calls]. */
    fun accept(context: Context, viewerKey: String, viewerName: String, offer: String, policy: NetworkPolicy, onConnected: () -> Unit = {}) {
        val v = video ?: run { calls.failed(viewerKey, "the camera is not ready yet"); return }
        Thread {
            try {
                close(viewerKey, keepCall = true)
                val factory = LiveRtc.factory(context)
                val observer = object : LiveRtc.Observer() {
                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                        if (state == PeerConnection.IceConnectionState.FAILED || state == PeerConnection.IceConnectionState.CLOSED || state == PeerConnection.IceConnectionState.DISCONNECTED) {
                            Thread { close(viewerKey) }.start()
                        }
                    }
                }
                val pc = factory.createPeerConnection(LiveRtc.config(policy.stunAllowed), observer) ?: throw IllegalStateException("could not start a call")
                connections[viewerKey] = Call(pc, viewerName)
                pc.addTrack(v, listOf("ultimate"))
                audio?.let { pc.addTrack(it, listOf("ultimate")) }   // null unless the owner turned sound on before arming
                pc.applyRemote(SessionDescription(SessionDescription.Type.OFFER, SdpPolicy.filter(offer, policy)))
                pc.applyLocal(pc.makeAnswer())
                observer.awaitGathered()
                calls.answered(viewerKey, SdpPolicy.filter(pc.localDescription.description, policy))
                onConnected()
            } catch (e: Exception) {
                calls.failed(viewerKey, e.message ?: "the call could not be set up")
                close(viewerKey, keepCall = true)
            }
        }.start()
    }

    /** Ends [viewerKey]'s call (and forgets it unless [keepCall], used while a failure is still to be read). */
    fun close(viewerKey: String, keepCall: Boolean = false) {
        connections.remove(viewerKey)?.let { runCatching { it.pc.close() }; runCatching { it.pc.dispose() } }
        if (!keepCall) calls.bye(viewerKey)
    }

    /** The owner revoked this viewer: its call ends now, whatever state it was in. */
    fun closeViewer(viewerKey: String) { close(viewerKey); calls.bye(viewerKey) }

    /** Names of viewers with a live call. */
    fun viewerNames(): List<String> = connections.values.map { it.name }

    /** Ends every call: the camera is being switched off. */
    fun closeAll() { connections.keys.toList().forEach { close(it) }; calls.active().forEach { calls.bye(it) } }

    /** Ends calls that never finished setting up. */
    fun sweep() { calls.expired().forEach { close(it) } }
}

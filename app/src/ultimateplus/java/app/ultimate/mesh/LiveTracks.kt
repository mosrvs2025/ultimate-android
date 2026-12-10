package app.ultimate.mesh

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.webrtc.AudioTrack
import org.webrtc.VideoSink
import org.webrtc.VideoTrack

/**
 * The live video and sound arriving from each device you are watching, so a screen can draw the video itself, sharp and at its full
 * frame rate (the JPEG pictures are only for the watch and the Cameras page). Screens attach and detach their renderers here; when a
 * call ends every renderer is detached before its track goes away, so nothing ever draws from a disposed track.
 */
object LiveTracks {
    class Live(val video: VideoTrack?, val audio: AudioTrack?)

    val tracks = MutableStateFlow<Map<String, Live>>(emptyMap())
    /** Devices whose sound you muted here (the call keeps running; only this phone stops playing it). */
    val muted = MutableStateFlow<Set<String>>(emptySet())
    private val sinks = HashMap<String, MutableSet<VideoSink>>()

    @Synchronized fun put(peerId: String, video: VideoTrack?, audio: AudioTrack?) {
        val was = tracks.value[peerId]
        val live = Live(video ?: was?.video, audio ?: was?.audio)
        live.audio?.let { runCatching { it.setEnabled(peerId !in muted.value) } }
        tracks.update { it + (peerId to live) }
        // Renderers that were waiting for this call start drawing now.
        if (video != null) sinks[peerId]?.forEach { runCatching { video.addSink(it) } }
    }

    @Synchronized fun drop(peerId: String) {
        val live = tracks.value[peerId]
        sinks[peerId]?.forEach { s -> runCatching { live?.video?.removeSink(s) } }
        tracks.update { it - peerId }
    }

    /** Draws [peerId]'s video into [sink] now, or as soon as its call connects. */
    @Synchronized fun attach(peerId: String, sink: VideoSink) {
        if (sinks.getOrPut(peerId) { mutableSetOf() }.add(sink)) tracks.value[peerId]?.video?.let { runCatching { it.addSink(sink) } }
    }

    @Synchronized fun detach(peerId: String, sink: VideoSink) {
        if (sinks[peerId]?.remove(sink) == true) tracks.value[peerId]?.video?.let { runCatching { it.removeSink(sink) } }
    }

    @Synchronized fun setMuted(peerId: String, mute: Boolean) {
        muted.update { if (mute) it + peerId else it - peerId }
        tracks.value[peerId]?.audio?.let { runCatching { it.setEnabled(!mute) } }
    }
}

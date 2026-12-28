package app.ultimate.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

/** What changes the picture of a clip: everything about it but its volume, which is applied live without reloading, and the joins at its ends. */
private data class PictureKey(val clip: StudioClip, val joins: Pair<Join, Join>, val shape: CanvasShape, val fill: Boolean, val shortSide: Int)

/**
 * Plays the project as one film on a single output clock. [playheadMs] is the position on that clock; while playing, the preview
 * reports progress through [onPlayhead] and steps from clip to clip. A playhead change that did not come from playback is a seek.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StudioPreview(
    project: StudioProject,
    playheadMs: Long,
    playing: Boolean,
    onPlayhead: (Long) -> Unit,
    onEnded: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Read by the player's own thread for every bit of sound, so the switch is heard while it plays.
    val cleaning = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val video = remember { ExoPlayer.Builder(context, CleanSound(context, cleaning)).build() }
    val music = remember { ExoPlayer.Builder(context).build() }
    val located = Timeline.locate(project, playheadMs)
    val clip = located?.first
    val local = located?.second ?: 0L
    val current by rememberUpdatedState(project)
    val playhead by rememberUpdatedState(playheadMs)
    // The live value of "playing": a clip that is still loading must start (or stay stopped) as the person has asked by the time it is ready.
    val playingNow by rememberUpdatedState(playing)
    val report by rememberUpdatedState(onPlayhead)
    val ended by rememberUpdatedState(onEnded)
    val failed by rememberUpdatedState(onError)
    val clock = remember { LiveClock() }
    // The film's own fades, so the preview sounds like the export will.
    fun fade(ms: Long): Float = current.let { Fades.gain(ms, it.fadeInMs, it.fadeOutMs, it.durationMs) }
    var loadedId by remember { mutableStateOf<String?>(null) }
    var reported by remember { mutableLongStateOf(-1L) }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state != Player.STATE_ENDED) return
                // Step to the next clip, or stop at the end of the film.
                val p = current
                val here = Timeline.locate(p, playhead)?.first ?: return
                val next = p.clips.getOrNull(p.clips.indexOfFirst { it.id == here.id } + 1)
                if (next != null) report(Timeline.offset(p, next.id)) else ended()
            }
            override fun onPlayerError(error: PlaybackException) = failed(PreviewError.describe(error.errorCodeName, error))
        }
        video.addListener(listener)
        onDispose { video.removeListener(listener); video.release(); music.release() }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) { video.pause(); music.pause() } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    androidx.compose.runtime.SideEffect { cleaning.set(clip?.clean == true) }
    val key = clip?.let { PictureKey(it.copy(volume = 1f, clean = false), Moves.joins(project, it), project.shape, project.fillCanvas, project.shortSide) }
    LaunchedEffect(key) {
        if (clip == null) { video.stop(); loadedId = null; return@LaunchedEffect }
        // Typing a title changes the picture on every key; wait for a pause before rebuilding it.
        if (loadedId == clip.id) delay(250)
        val at = Timeline.locate(current, playhead)?.second ?: 0L
        // Silence the player while the next clip loads, so the end of the last one and the start of this one never overlap (the echo).
        // The very first clip has nothing before it to overlap with, so it is left alone and plays as soon as it can.
        val switching = loadedId != null && loadedId != clip.id
        if (switching) { video.volume = 0f; video.pause() }
        clock.nowMs = clip.startMs + (at * clip.speed).toLong()
        video.setVideoEffects(StudioEffects.video(clip, current, false, clock))
        video.setMediaItem(StudioEffects.mediaItem(clip), (at * clip.speed).toLong())
        video.prepare()
        loadedId = clip.id
        reported = playhead
        try {
            var waited = 0
            while (switching && video.playbackState != Player.STATE_READY && waited < 1200) { delay(30); waited += 30 }
        } finally {
            // Always give the sound back, even if this load is replaced by another before it finishes.
            video.volume = clip.volume.coerceIn(0f, 1f) * fade(playhead)
        }
        video.playWhenReady = playingNow
    }
    LaunchedEffect(clip?.speed) { clip?.let { video.playbackParameters = PlaybackParameters(it.speed, 1f) } }
    LaunchedEffect(clip?.volume, project.fadeInMs, project.fadeOutMs) { clip?.let { video.volume = it.volume.coerceIn(0f, 1f) * fade(playhead) } }

    // A playhead that moved without playback (scrubbing, a tapped clip, undo) is a seek within the loaded clip.
    LaunchedEffect(playheadMs, loadedId) {
        if (clip != null && loadedId == clip.id && (!playing || abs(playheadMs - reported) > 300)) {
            // While the playhead is being dragged, jump to the nearest keyframe (fast, so the picture follows the finger); once it
            // settles, land on the exact frame.
            clock.nowMs = clip.startMs + (local * clip.speed).toLong()
            video.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            video.seekTo((local * clip.speed).toLong())
            reported = playheadMs
            if (!playing) { delay(180); video.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT); video.seekTo((local * clip.speed).toLong()) }
        }
    }

    LaunchedEffect(playing, loadedId) {
        video.playWhenReady = playing
        if (!playing) { music.pause(); return@LaunchedEffect }
        while (true) {
            val c = clip
            if (c != null && loadedId == c.id && video.playbackState == Player.STATE_READY) {
                val at = Timeline.offset(current, c.id) + (video.currentPosition / c.speed).toLong().coerceIn(0, c.durationMs)
                clock.nowMs = c.startMs + video.currentPosition
                video.volume = (current.clips.firstOrNull { it.id == c.id }?.volume ?: c.volume).coerceIn(0f, 1f) * fade(at)
                reported = at
                report(at)
            }
            delay(33)
        }
    }

    LaunchedEffect(project.music?.uri) {
        val m = project.music
        if (m == null) music.stop() else { music.setMediaItem(MediaItem.fromUri(m.uri)); music.prepare() }
    }
    LaunchedEffect(project.music?.volume) { project.music?.let { music.volume = it.volume.coerceIn(0f, 1f) } }
    LaunchedEffect(playing, project.music) {
        val m = project.music ?: return@LaunchedEffect
        while (playing) {
            val loop = (m.durationMs - m.startMs).coerceAtLeast(1)
            val expected = m.startMs + playhead % loop
            if (abs(music.currentPosition - expected) > 150) music.seekTo(expected)
            music.volume = m.volume.coerceIn(0f, 1f) * fade(playhead)
            music.playWhenReady = video.isPlaying
            delay(100)
        }
        music.pause()
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (clip == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Your next film starts here", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Add videos or photos to begin", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        useController = false
                        player = video
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        // Keep the last frame while the next clip loads, instead of flashing black between clips.
                        setKeepContentOnPlayerReset(true)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * What a preview failure says, on screen and in the usage report: the player's error code and the innermost cause, which is where
 * the useful part is (a bare "Unexpected runtime error" says nothing about which decoder or effect failed). No names or content.
 */
object PreviewError {
    fun describe(code: String, error: Throwable): String {
        var root: Throwable = error
        var depth = 0
        while (root.cause != null && root.cause !== root && depth < 8) { root = root.cause!!; depth++ }
        val why = if (root === error) error.message ?: "no details" else "${root.javaClass.simpleName}: ${root.message ?: "no details"}"
        return "Preview couldn't play this clip ($code): $why"
    }
}

/** The preview's sound goes through the same cleaner as the export, where there is one. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class CleanSound(private val own: android.content.Context, private val on: java.util.concurrent.atomic.AtomicBoolean) : androidx.media3.exoplayer.DefaultRenderersFactory(own) {
    override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink? {
        if (!app.ultimate.audio.engine.HushNets.able()) return super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        val clean = HushProcessor({ app.ultimate.audio.engine.HushNets.open(own) }, sure = false) { on.get() }
        return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(clean)).setEnableFloatOutput(enableFloatOutput).setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams).build()
    }
}

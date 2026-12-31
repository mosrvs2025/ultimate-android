package app.ultimate.launcher

import app.ultimate.player.openFrom
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.inbox.NotificationCatcher
import app.ultimate.orb.keepClear
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

internal data class Track(
    val title: String, val artist: String?, val playing: Boolean,
    val controller: MediaController? = null, val art: Bitmap? = null,
    val duration: Long = 0, val state: PlaybackState? = null,
)

internal fun positionFraction(position: Long, duration: Long, elapsed: Long, speed: Float): Float? {
    if (position < 0 || duration <= 0) return null
    return ((position + elapsed.coerceAtLeast(0) * speed.toDouble()) / duration).toFloat().coerceIn(0f, 1f)
}

// Listen to paused sessions too, so switching players without adding a session updates both screens.
@Composable
internal fun rememberTrack(): Track? {
    val app = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var track by remember { mutableStateOf<Track?>(null) }
    LaunchedEffect(owner, app) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val manager = app.getSystemService(MediaSessionManager::class.java) ?: return@repeatOnLifecycle
            val component = ComponentName(app, NotificationCatcher::class.java)
            val main = Handler(Looper.getMainLooper())
            val watched = mutableListOf<MediaController>()
            var listening = true
            fun refresh() {
                if (!listening) return
                track = runCatching {
                    val c = watched.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                        ?: watched.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED && it.metadata != null }
                        ?: return@runCatching null
                    val state = c.playbackState
                    val meta = c.metadata
                    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                        ?: meta?.description?.title?.toString()
                        ?: runCatching { app.packageManager.getApplicationInfo(c.packageName, 0).loadLabel(app.packageManager).toString() }.getOrDefault("Music")
                    val art = meta?.description?.iconBitmap?.takeIf { !it.isRecycled && it.byteCount <= 16 * 1024 * 1024 }
                    Track(title, meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                        state?.state == PlaybackState.STATE_PLAYING, c, art,
                        meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L, state)
                }.getOrNull()
            }
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
                override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
                override fun onSessionDestroyed() {
                    watched.removeAll { runCatching { it.playbackState }.getOrNull() == null }
                    refresh()
                }
            }
            fun bind(list: List<MediaController>?) {
                if (!listening) return
                watched.forEach { runCatching { it.unregisterCallback(callback) } }
                watched.clear()
                list.orEmpty().forEach { c ->
                    if (runCatching { c.registerCallback(callback, main) }.isSuccess) watched.add(c)
                }
                refresh()
            }
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { bind(it) }
            try {
                manager.addOnActiveSessionsChangedListener(listener, component, main)
                bind(manager.getActiveSessions(component))
                awaitCancellation()
            } catch (_: SecurityException) {
                // Notification access is optional. Drive still has Android media keys.
            } finally {
                listening = false
                runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
                watched.forEach { runCatching { it.unregisterCallback(callback) } }
                track = null
            }
        }
    }
    return track
}

internal enum class Transport(val code: Int) {
    Previous(KeyEvent.KEYCODE_MEDIA_PREVIOUS), Toggle(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), Next(KeyEvent.KEYCODE_MEDIA_NEXT)
}

internal fun sendTransport(context: Context, track: Track?, action: Transport) {
    val sent = runCatching {
        val c = track?.controller
        val state = c?.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val required = when (action) {
            Transport.Previous -> PlaybackState.ACTION_SKIP_TO_PREVIOUS
            Transport.Next -> PlaybackState.ACTION_SKIP_TO_NEXT
            Transport.Toggle -> if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        }
        if (c != null && state != null && (state.actions and required) != 0L) {
            when (action) {
                Transport.Previous -> c.transportControls.skipToPrevious()
                Transport.Next -> c.transportControls.skipToNext()
                Transport.Toggle -> if (playing) c.transportControls.pause() else c.transportControls.play()
            }
            true
        } else {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, action.code)
            val up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP)
            if (c != null) {
                val handled = c.dispatchMediaButtonEvent(down)
                c.dispatchMediaButtonEvent(up)
                handled
            } else {
                val audio = context.getSystemService(AudioManager::class.java) ?: return@runCatching false
                audio.dispatchMediaKeyEvent(down)
                audio.dispatchMediaKeyEvent(up)
                true
            }
        }
    }.getOrDefault(false)
    if (!sent) Toast.makeText(context, "Control unavailable. Tap the title to open the player.", Toast.LENGTH_SHORT).show()
}

internal fun openPlayer(context: Context, track: Track?, fallback: String?, launch: ((String) -> Boolean)? = null) {
    val c = track?.controller
    val pkg = c?.packageName ?: fallback
    val opened = runCatching { c?.sessionActivity?.openFrom(context) ?: false }.getOrDefault(false)
    if (opened) return
    if (pkg != null && runCatching { launch?.invoke(pkg) }.getOrNull() == true) return
    runCatching {
        val intent = if (pkg != null) requireNotNull(context.packageManager.getLaunchIntentForPackage(pkg))
            else Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(context, "Could not open the music app", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun TrackProgress(track: Track, accent: Color) {
    val state = track.state ?: return
    if (track.duration <= 0 || state.position < 0) return
    var now by remember(state) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state) {
        while (track.playing) {
            delay(1000)
            now = SystemClock.elapsedRealtime()
        }
    }
    val elapsed = if (track.playing && state.lastPositionUpdateTime > 0) now - state.lastPositionUpdateTime else 0L
    val progress = positionFraction(state.position, track.duration, elapsed, state.playbackSpeed) ?: return
    Box(Modifier.fillMaxWidth().height(2.dp).background(accent.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(accent))
    }
}

@Composable
internal fun PlayerStrip(
    track: Track?, fallbackLabel: String, foreground: Color, accent: Color, background: Color,
    modifier: Modifier = Modifier, drive: Boolean = false,
    onOpen: () -> Unit, onAction: (Transport) -> Unit,
) {
    val button = if (drive) 56.dp else 48.dp
    BoxWithConstraints(modifier.keepClear().fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(background)) {
        val stacked = maxWidth < button * 3 + 112.dp
        val info: @Composable (Modifier) -> Unit = { area ->
            Row(area.heightIn(min = 48.dp).clickable(onClickLabel = "Open music app", onClick = onOpen)
                .padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val art = track?.art
                if (art != null && !art.isRecycled) {
                    Image(art.asImageBitmap(), null, Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(6.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(track?.title ?: fallbackLabel, color = foreground, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    track?.artist?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = foreground.copy(alpha = 0.76f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (track != null) TrackProgress(track, accent)
                }
            }
        }
        val buttons: @Composable () -> Unit = {
            Row {
                Transport.entries.forEach { action ->
                    val pause = track?.playing == true
                    val icon = when (action) {
                        Transport.Previous -> Icons.Rounded.SkipPrevious
                        Transport.Next -> Icons.Rounded.SkipNext
                        Transport.Toggle -> if (pause) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                    }
                    val label = when (action) {
                        Transport.Previous -> "Previous track"
                        Transport.Next -> "Next track"
                        Transport.Toggle -> if (track == null) "Play or pause" else if (pause) "Pause" else "Play"
                    }
                    IconButton({ onAction(action) }, Modifier.size(button)) {
                        Icon(icon, label, Modifier.size(if (drive) 32.dp else 25.dp), tint = accent)
                    }
                }
            }
        }
        if (stacked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { info(Modifier.fillMaxWidth()); buttons() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) { info(Modifier.weight(1f)); buttons() }
        }
    }
}

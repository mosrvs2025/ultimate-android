package app.ultimate.player

import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import android.net.Uri
import android.app.PendingIntent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Keeps music playing when you leave the player or lock the phone, with the usual controls in the notification,
 * on the lock screen and from headphones or the watch. Pauses when headphones come out and gives way to calls.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).build()
        val made = MediaSession.Builder(this, player).build(); session = made
        // A tap on its card, on Home, in the notification or on the lock screen, comes back to this very song or video.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val uri = item?.localConfiguration?.uri ?: item?.mediaId?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: return
                val type = item?.mediaMetadata?.extras?.getString(TYPE)?.takeIf { it.isNotBlank() } ?: runCatching { contentResolver.getType(uri) }.getOrNull() ?: "audio/*"
                made.setSessionActivity(PendingIntent.getActivity(this@PlaybackService, 0, Reopen.intent(this@PlaybackService, uri, type), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        })
    }

    companion object { const val TYPE = "type" }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    // Swiping the app away while paused stops the service; while playing, music keeps going.
    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { player.release(); release() }; session = null
        super.onDestroy()
    }
}

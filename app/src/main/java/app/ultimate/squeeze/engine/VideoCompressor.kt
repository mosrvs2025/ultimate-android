package app.ultimate.squeeze.engine

import android.content.Context
import android.media.MediaCodecInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.ultimate.squeeze.model.Plan
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What Media3 reports it actually did, for the log. Nulls and zeros mean the value was not reported. */
data class ExportFacts(
    val videoEncoder: String?,
    val audioEncoder: String?,
    val averageVideoBitrate: Int,
    val averageAudioBitrate: Int,
    val width: Int,
    val height: Int,
    val frames: Int,
)

/** Runs one hardware-accelerated transcode according to a [Plan]. Must be called from a coroutine; it hops to the main looper. */
@androidx.annotation.OptIn(UnstableApi::class)
class VideoCompressor(private val context: Context) {

    suspend fun compress(
        input: Uri,
        output: File,
        plan: Plan,
        sourceIsHdr: Boolean,
        muteAudio: Boolean,
        /** Only these parts, as start and end in milliseconds, one after the other. Empty is the whole video. */
        pieces: List<Pair<Long, Long>> = emptyList(),
        onProgress: (Float) -> Unit,
    ): ExportFacts = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            val encoders = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(plan.videoBitrate)
                        .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                        .setiFrameIntervalSeconds(2f)
                        .build(),
                )
                .setEnableFallback(true)
                // The sound, when it is re-encoded (shrunk, or sped up), at the planned rate as AAC: everything plays it.
                .apply { if (plan.audioBitrate > 0) setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(plan.audioBitrate).build()) }
                .build()

            lateinit var poll: Runnable
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(plan.codec.mime)
                .setEncoderFactory(encoders)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacks(poll)
                        val facts = ExportFacts(
                            exportResult.videoEncoderName, exportResult.audioEncoderName,
                            exportResult.averageVideoBitrate, exportResult.averageAudioBitrate,
                            exportResult.width, exportResult.height, exportResult.videoFrameCount,
                        )
                        if (cont.isActive) cont.resume(facts)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        handler.removeCallbacks(poll)
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()

            // Order matters: cut the frame, scale it, change its timing, then drop frames that speeding up would add.
            val effects = buildList<Effect> {
                plan.crop?.let { c -> c.ndc().let { (l, r, b, t) -> add(Crop(l, r, b, t)) } }
                if (plan.resize) add(Presentation.createForWidthAndHeight(plan.width, plan.height, Presentation.LAYOUT_SCALE_TO_FIT))
                if (plan.speed != 1f) add(SpeedChangeEffect(plan.speed))
                plan.fps?.let { add(FrameDropEffect.createDefaultFrameDropEffect(it.toFloat())) }
            }
            // Sound is copied untouched unless it has to change: sped up, or shrunk from a far bigger original. A processor in the list is
            // what makes the transformer re-encode it (at normal speed this one passes the sound through as it is).
            val audio = if (!muteAudio && (plan.speed != 1f || plan.reencodeAudio)) listOf<AudioProcessor>(SonicAudioProcessor().apply { setSpeed(plan.speed); setPitch(1f) }) else emptyList()
            fun item(m: MediaItem) = EditedMediaItem.Builder(m).setRemoveAudio(muteAudio).setEffects(Effects(audio, effects)).build()
            val items = if (pieces.isEmpty()) listOf(item(MediaItem.fromUri(input))) else pieces.map { (a, b) -> item(MediaItem.Builder().setUri(input).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(a).setEndPositionMs(b).build()).build()) }
            val composition = Composition.Builder(EditedMediaItemSequence.Builder(items).build())
                .apply { if (sourceIsHdr) setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL) }
                .build()

            val holder = ProgressHolder()
            poll = Runnable {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                handler.postDelayed(poll, 400)
            }

            transformer.start(composition, output.absolutePath)
            handler.post(poll)
            cont.invokeOnCancellation {
                handler.post {
                    handler.removeCallbacks(poll)
                    transformer.cancel()
                }
            }
        }
    }
}

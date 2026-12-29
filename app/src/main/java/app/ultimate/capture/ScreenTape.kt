package app.ultimate.capture

import android.annotation.SuppressLint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Bundle
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/**
 * Writes the screen, and what you and the phone say, into one mp4. Both sounds are mixed into one track, so every player plays them.
 * Picture and sound carry the phone's own clock, and pauses are taken out of both the same way, so they stay together.
 */
class ScreenTape(
    private val projection: MediaProjection, out: FileDescriptor?, private val width: Int, private val height: Int, private val dpi: Int,
    private val fps: Int, private val hear: Hear, private val onLevel: (Float) -> Unit,
    /** Above 0 nothing is written: the last so many seconds stay in memory for [save]. */ back: Int = 0, private val onBroken: (String) -> Unit,
) {
    private class Piece(val track: Int, val data: ByteBuffer, val at: Long, val flags: Int)

    private val muxer = out?.let { MediaMuxer(it, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }
    private val ring = if (back > 0) Rewind<Piece>(back * 1_000_000L, Rewind.MOST, { it.at }, { it.track == 0 && it.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 }, { it.data.remaining() }) else null
    private val formats = arrayOfNulls<MediaFormat>(2)
    private val lock = Any()
    private val pauses = PauseClock()
    private val held = HoldBack<Piece>(HOLD_US) { it.at }
    private val last = longArrayOf(-1, -1)
    private var tracks = IntArray(2) { -1 }
    private var started = false
    private var wrote = false
    private var needKey = true
    private var t0 = 0L
    @Volatile private var stopping = false
    private var video: MediaCodec? = null
    private var audio: MediaCodec? = null
    private var input: Surface? = null
    private var display: VirtualDisplay? = null
    private var mic: AudioRecord? = null
    private var phone: AudioRecord? = null
    private var pictures: Thread? = null
    private var sounds: Thread? = null

    private fun nowUs() = System.nanoTime() / 1000

    /** How long the recording is so far, without the pauses, in ms. */
    fun length(): Long = if (t0 == 0L) 0 else ((pauses.map(nowUs()) ?: pausedAt) - t0).coerceAtLeast(0) / 1000
    @Volatile private var pausedAt = 0L

    fun start() {
        // The newer format first. A phone that can't do it at this size gets the old one, which needs more room.
        val codec = if (small(width, height)) runCatching { encoder(MediaFormat.MIMETYPE_VIDEO_HEVC) }.getOrNull() ?: encoder(MediaFormat.MIMETYPE_VIDEO_AVC) else encoder(MediaFormat.MIMETYPE_VIDEO_AVC)
        video = codec
        input = codec.createInputSurface(); codec.start()
        if (hear != Hear.Nothing) openSound()
        t0 = nowUs()
        display = projection.createVirtualDisplay("Ultimate capture", width, height, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null)
        pictures = thread(name = "tape-picture") { guard("picture") { drain(codec, 0) { !stopping } } }
        audio?.let { a -> sounds = thread(name = "tape-sound") { guard("sound") { listen(a) } } }
    }

    /** Ready to start. It spends bits only where something moves, when the phone's encoder can. */
    private fun encoder(mime: String): MediaCodec {
        val codec = MediaCodec.createEncoderByType(mime)
        val vary = runCatching { codec.codecInfo.getCapabilitiesForType(mime).encoderCapabilities.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) }.getOrDefault(false)
        try { codec.configure(MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, CaptureMath.bitrate(width, height, fps, mime == MediaFormat.MIMETYPE_VIDEO_HEVC)); setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, if (ring != null) 2 else 5)
            if (vary) setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            // A still screen sends nothing by itself; without this a quiet moment would be a hole in the video.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps.toFloat())
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (t: Throwable) { codec.release(); throw t }
        return codec
    }

    private fun guard(what: String, block: () -> Unit) { try { block() } catch (t: Throwable) { if (!stopping) onBroken("The $what stopped: ${t.message ?: t.javaClass.simpleName}") } }

    /** Asked for on the page before this runs; a source that is refused is left out, and with none left there is no sound track. */
    @SuppressLint("MissingPermission")
    private fun openSound() {
        fun ok(make: () -> AudioRecord) = runCatching { make() }.getOrNull()?.let { r -> if (r.state == AudioRecord.STATE_INITIALIZED && runCatching { r.startRecording() }.isSuccess) r else { r.release(); null } }
        fun format(mask: Int) = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(mask).build()
        if (hear.mic) mic = ok { AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(format(AudioFormat.CHANNEL_IN_MONO)).setBufferSizeInBytes(RATE).build() }
        if (hear.phone) phone = ok {
            AudioRecord.Builder().setAudioFormat(format(AudioFormat.CHANNEL_IN_STEREO)).setBufferSizeInBytes(RATE * 2)
                .setAudioPlaybackCaptureConfig(AudioPlaybackCaptureConfiguration.Builder(projection).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()).build()
        }
        if (mic == null && phone == null) return
        audio = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, CaptureMath.soundRate(hear)); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 4)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }
    }

    /** What is still missing, so the page can say so: asked for, but Android didn't give it. */
    val deaf: Boolean get() = (hear.mic && mic == null) || (hear.phone && phone == null)

    /** Sound runs on the wall clock: a chunk every 21 ms, a little behind, with silence where a source had nothing. */
    private fun listen(codec: MediaCodec) {
        val micQ = mic?.let { SoundQueue(RATE / 3) }; val phoneQ = phone?.let { SoundQueue(RATE / 3 * 2) }
        val raw = ShortArray(CHUNK * 2); val out = ShortArray(CHUNK * 2); var done = 0L; var shown = 0L
        fun pull(r: AudioRecord?, q: SoundQueue?) { if (r == null || q == null) return; while (true) { val n = r.read(raw, 0, raw.size, AudioRecord.READ_NON_BLOCKING); if (n <= 0) return; q.put(raw, n); if (n < raw.size) return } }
        while (!stopping) {
            pull(mic, micQ); pull(phone, phoneQ)
            val due = (nowUs() - t0 - LATE_US) * RATE / 1_000_000
            while (done + CHUNK <= due && !stopping) {
                Mixer.mix(micQ, phoneQ, CHUNK, out)
                val i = codec.dequeueInputBuffer(20_000); if (i < 0) break
                codec.getInputBuffer(i)!!.apply { clear(); asShortBuffer().put(out) }
                codec.queueInputBuffer(i, 0, CHUNK * 4, t0 + done * 1_000_000 / RATE, 0); done += CHUNK
                if (done - shown > RATE / 15) { shown = done; onLevel(if (pauses.paused) 0f else CaptureMath.loud(out)) }
                empty(codec, 1, 0)
            }
            empty(codec, 1, 0); Thread.sleep(8)
        }
        val i = codec.dequeueInputBuffer(100_000); if (i >= 0) codec.queueInputBuffer(i, 0, 0, t0 + done * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        val until = nowUs() + 1_000_000; while (!empty(codec, 1, 20_000) && nowUs() < until) Unit
    }

    private fun drain(codec: MediaCodec, track: Int, on: () -> Boolean) {
        var until = 0L
        while (true) { if (empty(codec, track, 50_000)) return; if (!on()) { if (until == 0L) until = nowUs() + 2_000_000 else if (nowUs() > until) return } }
    }

    /** Takes what the encoder has ready. True once it has reached the end. */
    private fun empty(codec: MediaCodec, track: Int, wait: Long): Boolean {
        val info = MediaCodec.BufferInfo(); var first = wait
        while (true) {
            val i = codec.dequeueOutputBuffer(info, first); first = 0
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(lock) {
                    formats[track] = codec.outputFormat
                    if (muxer != null && !started) { tracks[track] = muxer.addTrack(codec.outputFormat); if (tracks[0] >= 0 && (audio == null || tracks[1] >= 0)) { muxer.start(); started = true } }
                }
                i >= 0 -> {
                    val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) codec.getOutputBuffer(i)?.let { b -> b.position(info.offset); b.limit(info.offset + info.size); take(track, b, info) }
                    codec.releaseOutputBuffer(i, false); if (end) return true
                }
                else -> return false
            }
        }
    }

    private fun take(track: Int, b: ByteBuffer, info: MediaCodec.BufferInfo) = synchronized(lock) {
        val mapped = pauses.map(info.presentationTimeUs)
        if (track == 0) {
            val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
            // After a pause the picture can only go on from a whole frame.
            if (mapped == null) { needKey = true; return@synchronized }
            if (needKey && !key) return@synchronized
            needKey = false
        } else if (mapped == null) return@synchronized
        val at = (mapped - t0).coerceAtLeast(0); if (at <= last[track]) return@synchronized
        last[track] = at
        val piece = Piece(track, ByteBuffer.allocate(info.size).apply { put(b); flip() }, at, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
        if (ring != null) { ring.add(piece); return@synchronized }
        held.add(piece)
        if (started) held.ready().forEach(::write)
    }

    private fun write(p: Piece) { muxer!!.writeSampleData(tracks[p.track], p.data, MediaCodec.BufferInfo().apply { set(0, p.data.remaining(), p.at, p.flags) }); if (p.track == 0) wrote = true }

    /** How much Rewind has right now, in ms. */
    fun held(): Long = synchronized(lock) { ring?.held ?: 0L } / 1000

    /** Writes the last [seconds] into [out] while it goes on. The length in ms, or 0 when there was nothing yet. Slow: never on the main thread. */
    fun save(out: FileDescriptor, seconds: Int, cut: Boolean): Long {
        val (all, f) = synchronized(lock) { (ring?.last(seconds * 1_000_000L, if (cut) HOLD_US else 0L).orEmpty()) to formats.clone() }
        val first = all.firstOrNull { it.track == 0 } ?: return 0; val picture = f[0] ?: return 0; val sound = f[1]?.takeIf { all.any { it.track == 1 } }
        val m = MediaMuxer(out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val to = intArrayOf(m.addTrack(picture), if (sound != null) m.addTrack(sound) else -1); m.start()
            for (p in all) if (to[p.track] >= 0) m.writeSampleData(to[p.track], p.data.duplicate(), MediaCodec.BufferInfo().apply { set(0, p.data.remaining(), p.at - first.at, p.flags) })
            m.stop()
        } finally { m.release() }
        return (all.maxOf { it.at } - first.at) / 1000
    }

    fun pause() { val t = nowUs(); pausedAt = pauses.map(t) ?: pausedAt; pauses.pause(t) }
    fun resume() { pauses.resume(nowUs()); runCatching { video?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } }

    /** Ends it; with [cut] the last moment is left out. True when there is a video. Slow: never on the main thread. */
    fun stop(cut: Boolean): Boolean {
        if (stopping) return false
        runCatching { video?.signalEndOfInputStream() }; stopping = true
        runCatching { pictures?.join(3_000) }; runCatching { sounds?.join(3_000) }
        runCatching { display?.release() }; listOf(mic, phone).forEach { r -> runCatching { r?.stop() }; runCatching { r?.release() } }
        listOf(video, audio).forEach { m -> runCatching { m?.stop() }; runCatching { m?.release() } }; runCatching { input?.release() }
        return synchronized(lock) {
            val muxer = muxer ?: return@synchronized false
            if (started) held.rest(cut).forEach { runCatching { write(it) } }
            val ok = started && runCatching { muxer.stop() }.isSuccess; runCatching { muxer.release() }; ok && wrote
        }
    }

    companion object {
        private const val RATE = 48_000
        private const val CHUNK = 1024
        private const val LATE_US = 120_000L
        const val HOLD_US = 1_800_000L

        /** Whether the phone has a chip for the newer format at this size; doing it in software would be slow and warm. */
        private fun small(w: Int, h: Int) = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.isHardwareAccelerated && MediaFormat.MIMETYPE_VIDEO_HEVC in it.supportedTypes && it.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).videoCapabilities?.isSizeSupported(w, h) == true } }.getOrDefault(false)

        /** The largest size this phone's encoder takes for [w] x [h]. */
        fun fit(w: Int, h: Int, short: Int): Pair<Int, Int> {
            val caps = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder && MediaFormat.MIMETYPE_VIDEO_AVC in it.supportedTypes }.mapNotNull { it.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities } }.getOrDefault(emptyList())
            val tries = listOf(short, 1080, 720, 540).filter { it <= short }.distinct().map { CaptureMath.size(w, h, it) }
            return tries.firstOrNull { (a, b) -> caps.isEmpty() || caps.any { it.isSizeSupported(a, b) } } ?: tries.last()
        }
    }
}

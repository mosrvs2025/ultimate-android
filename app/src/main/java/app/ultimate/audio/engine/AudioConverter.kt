package app.ultimate.audio.engine

import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat as PlatformAudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import app.ultimate.audio.model.AudioPlanner
import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.AudioSource
import app.ultimate.audio.model.Mp3VbrTag
import app.ultimate.audio.model.OutFormat
import app.ultimate.audio.model.PcmMixer
import app.ultimate.audio.model.PeakTracker
import app.ultimate.audio.model.SilenceShortener
import app.ultimate.audio.model.SoundCheck
import app.ultimate.audio.model.SplitPlan
import app.ultimate.audio.model.quietAfterGain
import app.ultimate.audio.model.Stretcher
import app.ultimate.audio.model.ToneShaper
import app.ultimate.core.JobLog
import app.ultimate.core.formatBytes
import app.ultimate.core.formatDuration
import de.sciss.jump3r.lowlevel.LameEncoder
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class Converted(
    val uri: Uri,
    val displayName: String,
    val bytes: Long,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitrate: Int,
    val peaks: List<Float>,
    val format: OutFormat,
)

/** One file to read audio from. */
data class ConvertInput(val uri: Uri, val name: String, val source: AudioSource)

/**
 * Turns the audio of videos or audio files into MP3, M4A (AAC) or WAV, saved to Music/Ultimate. Several inputs can be joined into one
 * file, and the speed can change without changing pitch. Every path decodes with the phone's own decoders into 16-bit PCM, then
 * mixes, stretches and encodes; MP3 uses a Java port of LAME and AAC the phone's encoder. AAC sources are copied untouched when
 * nothing about the sound changes.
 */
class AudioConverter(private val context: Context) {
    private var log: JobLog = JobLog()

    suspend fun convert(
        inputs: List<ConvertInput>,
        settings: AudioSettings,
        log: JobLog,
        onProgress: (fraction: Float, peaks: List<Float>) -> Unit,
    ): Converted = withContext(Dispatchers.IO) {
        require(inputs.isNotEmpty())
        if (settings.format == OutFormat.Opus && !OpusSupport.available) throw IOException("This phone can't make Opus files. Pick MP3 instead.")
        this@AudioConverter.log = log
        // Trim points belong to one file; a join always uses whole files.
        val s = (if (inputs.size == 1) settings else settings.copy(trimStartMs = 0, trimEndMs = -1)).copy(join = inputs.size > 1)
        val format = s.format
        val copy = inputs.size == 1 && AudioPlanner.copies(inputs[0].source, s)
        val base = if (inputs.size == 1) baseName(inputs[0].name) else baseName(AudioPlanner.joinedName(inputs[0].name, inputs.size))
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$base.${format.ext}")
            put(MediaStore.Audio.Media.MIME_TYPE, format.mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Ultimate")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("Could not create the output file")
        try {
            val outMs = inputs.sumOf { AudioPlanner.outputMs(it.source, s) }
            if (outMs <= 0) throw IOException("Nothing left after trimming")
            val pfd = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Could not open the output file")
            val facts = pfd.use { fd -> if (copy) copyAac(inputs[0].uri, inputs[0].source, s, fd, onProgress) else transcode(inputs, s, outMs, fd, onProgress) }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            val bytes = size(uri)
            // Shortened pauses make the file shorter than planned: report what was really written.
            val wroteMs = (outMs - facts.removedMs).coerceAtLeast(1)
            log.detail("  wrote   ${formatBytes(bytes)} · ${bytes * 8 / wroteMs} kbps average · ${facts.sampleRate} Hz · ${if (facts.channels == 1) "mono" else "stereo"}")
            Converted(
                uri, displayName(uri) ?: "$base.${format.ext}", bytes, wroteMs, facts.sampleRate, facts.channels,
                (bytes * 8000 / wroteMs).toInt(), facts.peaks, format,
            )
        } catch (e: Throwable) {
            // Includes cancellation: never leave a half-written file behind.
            withContext(NonCancellable) { runCatching { resolver.delete(uri, null, null) } }
            throw e
        }
    }

    /**
     * Decodes all of [uri]'s audio for the editor. [sink] is handed interleaved 16-bit samples (a count of shorts, not frames) with
     * their sample rate and channel count, as the phone's decoder gives them.
     */
    suspend fun decodeAll(
        uri: Uri, source: AudioSource, onProgress: (Float) -> Unit, startMs: Long = 0, endMs: Long = -1,
        sink: (pcm: ShortArray, shorts: Int, sampleRate: Int, channels: Int) -> Unit,
    ) = withContext(Dispatchers.IO) { decode(uri, source, AudioSettings(trimStartMs = startMs, trimEndMs = endMs), onProgress, sink) }

    /**
     * Saves sound made by [produce] as a new file named [base] in Music/Ultimate. [produce] calls its argument with interleaved
     * 16-bit samples ([channels] at [sourceRate]); they are resampled where the format needs it and encoded. Used by the editor,
     * which never changes the file it opened. A failure or cancellation leaves no half-written file.
     */
    suspend fun savePcm(
        base: String, format: OutFormat, kbps: Int, vbr: Int, sourceRate: Int, channels: Int, frames: Long,
        onProgress: (Float) -> Unit, produce: suspend (emit: (ShortArray, Int) -> Unit) -> Unit,
    ): Converted = withContext(Dispatchers.IO) {
        if (format == OutFormat.Opus && !OpusSupport.available) throw IOException("This phone can't make Opus files. Pick MP3 instead.")
        if (frames <= 0) throw IOException("There's no sound to save")
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$base.${format.ext}")
            put(MediaStore.Audio.Media.MIME_TYPE, format.mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Ultimate")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("Could not create the output file")
        try {
            val rate = AudioPlanner.encoderRate(sourceRate, format)
            val mixer = if (rate != sourceRate) PcmMixer(channels, channels, sourceRate, rate) else null
            val tracker = PeakTracker(totalFrames = frames * rate / sourceRate)
            val pfd = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Could not open the output file")
            val actual = pfd.use { fd ->
                val sink: PcmSink = when (format) {
                    OutFormat.Mp3 -> Mp3Sink(ParcelFileDescriptor.AutoCloseOutputStream(fd), rate, channels, kbps, vbr)
                    OutFormat.Wav -> WavSink(ParcelFileDescriptor.AutoCloseOutputStream(fd), rate, channels)
                    OutFormat.M4a -> CodecSink(fd, AudioSource.AAC, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, rate, channels, AudioPlanner.aacKbps(kbps))
                    OutFormat.Opus -> CodecSink(fd, AudioSource.OPUS, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, rate, channels, AudioPlanner.opusKbps(kbps))
                }
                try {
                    var done = 0L
                    produce { pcm, n ->
                        if (n > 0) {
                            val (o, m) = mixer?.process(pcm, n) ?: (pcm to n)
                            tracker.add(o, m, channels); sink.write(o, m)
                            done += n / channels
                            onProgress((done.toFloat() / frames).coerceIn(0f, 0.99f))
                        }
                    }
                    sink.finish()
                    sink.actualRate() ?: rate
                } finally {
                    sink.close()
                }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            val bytes = size(uri)
            val ms = (frames * 1000 / sourceRate).coerceAtLeast(1)
            onProgress(1f)
            Converted(uri, displayName(uri) ?: "$base.${format.ext}", bytes, ms, actual, channels, (bytes * 8000 / ms).toInt(), tracker.snapshot(), format)
        } catch (e: Throwable) {
            withContext(NonCancellable) { runCatching { resolver.delete(uri, null, null) } }
            throw e
        }
    }

    /** The last whole-file check, so previews with shortened pauses don't listen again each time. */
    @Volatile private var checked: Pair<Uri, SoundCheck.Result>? = null

    private data class Facts(val sampleRate: Int, val channels: Int, val peaks: List<Float>, val removedMs: Long = 0)

    // ─────────────────────────── decode → mix → stretch → encode ───────────────────────────

    private suspend fun transcode(
        inputs: List<ConvertInput>, s: AudioSettings, outMs: Long, fd: ParcelFileDescriptor,
        onProgress: (Float, List<Float>) -> Unit,
    ): Facts {
        val first = inputs[0].source
        val rate = AudioPlanner.encoderRate(first.sampleRate, s.format)
        val channels = AudioPlanner.outputChannels(inputs.map { it.source }, s)
        if (inputs.size > 1) log.detail("  join    ${inputs.size} files, in order, as one")
        if (s.speed != 1f) log.detail("  speed   ${s.speed}× (pitch kept)")
        if (s.pitch != 0) log.detail("  pitch   ${if (s.pitch > 0) "+" else ""}${s.pitch} semitones")
        if (s.bassDb != 0f || s.trebleDb != 0f || s.highCutHz > 0) log.detail("  tone    bass ${s.bassDb} dB · treble ${s.trebleDb} dB · high cut ${if (s.highCutHz > 0) "${s.highCutHz} Hz" else "off"}")
        if (s.clean) log.detail("  clean   wind and noise taken out, on this phone")
        if (s.fadeInMs > 0 || s.fadeOutMs > 0) log.detail("  fades   in ${s.fadeInMs} ms · out ${s.fadeOutMs} ms")
        val totalFrames = outMs * rate / 1000

        /** Decodes every input and runs it through mixing, stretching and shaping, handing finished PCM to [emit]. */
        suspend fun chain(gain: Float, progressShare: Float, progressStart: Float, emit: (ShortArray, Int) -> Unit) {
            val stretcher = if (s.speed != 1f || s.pitch != 0) Stretcher(rate, channels, s.speed, AudioPlanner.pitchFactor(s.pitch)) else null
            val shaper = if (s.shaped || gain != 1f) ToneShaper(rate, channels, s.bassDb, s.trebleDb, s.highCutHz, s.fadeInMs * rate / 1000, s.fadeOutMs * rate / 1000, totalFrames, gain) else null
            fun out(samples: ShortArray, n: Int) { if (n <= 0) return; shaper?.process(samples, n); emit(samples, n) }
            inputs.forEachIndexed { i, input ->
                if (inputs.size > 1 && progressStart > 0f) log.detail("  part ${i + 1}  ${input.name}")
                var mixer: PcmMixer? = null
                var mixedFrom = 0 to 0
                val hush = if (s.clean) Hush(rate, channels, { HushNets.open(context) }) else null
                fun on(mixed: ShortArray, n: Int) { if (n > 0) { if (stretcher == null) out(mixed, n) else { val (st, m) = stretcher.process(mixed, n); out(st, m) } } }
                try {
                decode(input.uri, input.source, s, { f -> onProgress(progressStart + progressShare * (i + f) / inputs.size, emptyList()) }) { pcm, count, srcRate, srcChannels ->
                    if (mixer == null || mixedFrom != (srcRate to srcChannels)) {
                        mixer = PcmMixer(srcChannels, channels, srcRate, rate)
                        mixedFrom = srcRate to srcChannels
                    }
                    val (mixed, n) = mixer!!.process(pcm, count)
                    if (hush == null) on(mixed, n) else hush.process(mixed, n).let { on(it, it.size) }
                }
                hush?.finish()?.let { on(it, it.size) }
                } finally { hush?.close() }
            }
            stretcher?.finish()?.let { (st, m) -> out(st, m) }
        }

        // Normalizing needs the loudest moment of the finished sound before writing, so measure it in a first pass.
        var gain = 1f
        if (s.normalize) {
            var peak = 1
            chain(1f, 0.4f, 0f) { samples, n -> for (k in 0 until n) peak = maxOf(peak, kotlin.math.abs(samples[k].toInt())) }
            gain = (AudioPlanner.NORMALIZE_PEAK.toFloat() / peak).coerceIn(0.1f, 8f)
            log.detail("  level   peak ${String.format(java.util.Locale.US, "%.1f", 20 * kotlin.math.log10(peak / 32768.0))} dBFS → gain ${String.format(java.util.Locale.US, "%.1f", 20 * kotlin.math.log10(gain.toDouble()))} dB")
        }
        // Pauses are shortened last, after the tone and the level, so fades still land at the real start and end. Where quiet starts
        // is heard from a few stretches of the first file (a little above its own noise floor), then moved by the level change.
        val shortener = if (s.shortenPauses) {
            val quiet = runCatching { (checked?.takeIf { it.first == inputs[0].uri }?.second ?: check(inputs[0]).also { r -> checked = inputs[0].uri to r }).quietDb }.getOrDefault(-45f).let { quietAfterGain(it, gain) }
            log.detail("  pauses  shortening those over ${SilenceShortener.MIN_RUN_MS / 1000.0} s to ${SilenceShortener.KEEP_MS / 1000.0} s · quiet below ${String.format(java.util.Locale.US, "%.0f", quiet)} dBFS")
            SilenceShortener(rate, channels, quiet)
        } else null
        val tracker = PeakTracker(totalFrames = totalFrames)
        val sink: PcmSink = when (s.format) {
            OutFormat.Mp3 -> Mp3Sink(ParcelFileDescriptor.AutoCloseOutputStream(fd), rate, channels, s.kbps, s.vbr)
            OutFormat.Wav -> WavSink(ParcelFileDescriptor.AutoCloseOutputStream(fd), rate, channels)
            OutFormat.M4a -> CodecSink(fd, AudioSource.AAC, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, rate, channels, AudioPlanner.aacKbps(s.kbps))
            OutFormat.Opus -> CodecSink(fd, AudioSource.OPUS, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, rate, channels, AudioPlanner.opusKbps(s.kbps))
        }
        log.detail("  encoder ${sink.describe()}")
        try {
            val start = if (s.normalize) 0.4f else 0f
            fun write(samples: ShortArray, n: Int) { if (n > 0) { tracker.add(samples, n, channels); sink.write(samples, n) } }
            chain(gain, 1f - start, start + 1e-6f) { samples, n ->
                if (shortener == null) write(samples, n) else { val (o, m) = shortener.process(samples, n); write(o, m) }
            }
            shortener?.finish()?.let { (o, m) -> write(o, m) }
            shortener?.let { if (it.pauses > 0) log.detail("  pauses  ${it.pauses} shortened · ${formatDuration(it.removedMs)} taken out") }
            sink.finish()
        } finally {
            sink.close()
        }
        onProgress(1f, tracker.snapshot())
        return Facts(sink.actualRate() ?: rate, channels, tracker.snapshot(), shortener?.removedMs ?: 0)
    }

    /**
     * Renders [lengthMs] from the trim start of one input to [out], with [settings] applied, for a quick before/after listen. With
     * [encoded] it is made with the chosen codec (MP3 or AAC) so the compression itself can be heard; otherwise it is a WAV. The
     * file's type is [AudioPlanner.previewFormat] when [encoded]. Nothing is added to the user's music.
     */
    suspend fun preview(input: ConvertInput, settings: AudioSettings, out: java.io.File, lengthMs: Long = 20_000, encoded: Boolean = false): Pair<java.io.File, List<Float>> = withContext(Dispatchers.IO) {
        val start = settings.trimStartMs.coerceAtLeast(0)
        val end = (if (settings.trimEndMs > 0) settings.trimEndMs else input.source.durationMs).coerceAtMost(start + (lengthMs * settings.speed).toLong())
        val format = if (encoded) AudioPlanner.previewFormat(input.source, settings) else OutFormat.Wav
        val s = settings.copy(format = format, trimStartMs = start, trimEndMs = end, join = false, splitMin = 0)
        this@AudioConverter.log = JobLog()
        val outMs = AudioPlanner.outputMs(input.source, s)
        ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use { fd ->
            out to transcode(listOf(input), s, outMs, fd) { _, _ -> }.peaks
        }
    }

    /** The whole of [input] with [settings] into [out], without adding anything to the user's music. Gives the waveform. */
    suspend fun toFile(input: ConvertInput, settings: AudioSettings, out: java.io.File, onProgress: (Float) -> Unit): List<Float> = withContext(Dispatchers.IO) {
        this@AudioConverter.log = JobLog()
        ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use { fd ->
            transcode(listOf(input), settings, AudioPlanner.outputMs(input.source, settings), fd) { p, _ -> onProgress(p) }.peaks
        }
    }

    /**
     * A quick listen ([SoundCheck]): a few 20-second stretches spread through the file are decoded and measured, so even an
     * eight-hour recording is checked in seconds. Within the trim, if there is one.
     */
    suspend fun check(input: ConvertInput, trimStartMs: Long = 0, trimEndMs: Long = -1): SoundCheck.Result = withContext(Dispatchers.IO) {
        val from = trimStartMs.coerceAtLeast(0)
        val to = if (trimEndMs > 0) trimEndMs.coerceAtMost(input.source.durationMs) else input.source.durationMs
        // Measured in the layout the decoder really hands over, which can differ from what the probe said.
        var meter: SoundCheck.Meter? = null
        val saved = log
        log = JobLog()
        try {
            for (start in SoundCheck.sampleStarts(to - from)) {
                val a = from + start
                decode(input.uri, input.source, AudioSettings(trimStartMs = a, trimEndMs = (a + SoundCheck.SAMPLE_MS).coerceAtMost(to)), {}) { pcm, count, rate, channels ->
                    (meter ?: SoundCheck.Meter(rate, channels).also { meter = it }).feed(pcm, count)
                }
                meter?.gap()
            }
        } finally {
            log = saved
        }
        meter?.result() ?: throw IOException("Couldn't hear this file")
    }

    /**
     * The quietest moment within [searchMs] either side of [aroundMs], as a time on the original recording, for cutting a long file
     * between sentences instead of through one. Only that stretch (about a minute) is decoded, so finding a cut costs seconds even
     * in an eight-hour file. Null if the stretch can't be read.
     */
    suspend fun quietMoment(input: ConvertInput, aroundMs: Long, searchMs: Long = SplitPlan.SEARCH_MS): Long? = withContext(Dispatchers.IO) {
        val from = (aroundMs - searchMs).coerceAtLeast(0)
        val to = (aroundMs + searchMs).coerceAtMost(input.source.durationMs)
        if (to - from < 2_000) return@withContext null
        val hop = SplitPlan.HOP_MS
        val power = ArrayList<Double>()
        var sum = 0.0
        var inHop = 0
        val saved = log
        log = JobLog() // each look would otherwise add its decoder lines to the job's details
        try {
            decode(input.uri, input.source, AudioSettings(trimStartMs = from, trimEndMs = to), {}) { pcm, count, rate, channels ->
                val perHop = rate * hop / 1000
                val frames = count / channels
                for (f in 0 until frames) {
                    var v = 0
                    for (c in 0 until channels) v += pcm[f * channels + c]
                    val x = v / channels / 32768.0
                    sum += x * x
                    if (++inHop >= perHop) { power += sum / inHop; sum = 0.0; inHop = 0 }
                }
            }
        } finally {
            log = saved
        }
        SplitPlan.quietestMs(power.toDoubleArray(), hop, aroundMs - from)?.let { from + it }
    }

    /** Where PCM goes to become a file. */
    private interface PcmSink {
        fun describe(): String
        /** The sample rate the file really has, when the encoder chose one other than asked for. */
        fun actualRate(): Int? = null
        fun write(samples: ShortArray, count: Int)
        fun finish()
        /** Releases everything; safe after [finish] and after a failure. */
        fun close()
    }

    /**
     * MP3 by LAME, at a fixed bit rate ([vbr] below zero) or variable ([vbr] 0 to 9, 0 best). A variable-rate file gets a Xing header
     * as its first frame so players know how long it is and can seek: a blank frame is written first and overwritten with the real
     * one (frame count, byte count, seek table) once the encoding is done, which is why the output must be seekable.
     */
    private class Mp3Sink(private val out: java.io.FileOutputStream, rate: Int, channels: Int, private val kbps: Int, private val vbr: Int) : PcmSink {
        private val encoder = LameEncoder(
            AudioFormat(rate.toFloat(), 16, channels, true, false), kbps,
            if (channels == 1) LameEncoder.CHANNEL_MODE_MONO else LameEncoder.CHANNEL_MODE_AUTO,
            if (vbr >= 0) vbr else LameEncoder.QUALITY_MIDDLE, vbr >= 0,
        )
        private val mode = if (channels == 1) "mono" else "joint stereo"
        private val rateHz = rate
        private val pending = ByteArray(encoder.getPCMBufferSize())
        private var pendingLen = 0
        private val mp3 = ByteArray(encoder.getMP3BufferSize())
        private val tag = if (vbr >= 0) Mp3VbrTag.Tracker() else null
        private val held = java.io.ByteArrayOutputStream()
        private var tagged = false

        override fun describe() = "LAME ${encoder.encoderVersion} · ${if (vbr >= 0) "variable bit rate, level $vbr" else "$kbps kbps CBR"} · $mode · $rateHz Hz"

        override fun actualRate(): Int? = tag?.first?.rate

        /** Writes [n] bytes of encoder output; for a variable-rate file, after the blank header frame that goes first. */
        private fun put(n: Int) {
            if (n <= 0) return
            val t = tag
            if (t == null) { out.write(mp3, 0, n); return }
            t.feed(mp3, 0, n)
            if (!tagged) {
                held.write(mp3, 0, n)
                if (t.first == null) return // the first frame isn't complete yet; its header says what the blank frame must look like
                out.write(t.placeholder()); held.writeTo(out); held.reset(); tagged = true
            } else out.write(mp3, 0, n)
        }

        override fun write(samples: ShortArray, count: Int) {
            var i = 0
            while (i < count) {
                if (pendingLen + 2 > pending.size) flush()
                val take = min((pending.size - pendingLen) / 2, count - i)
                for (k in 0 until take) {
                    val v = samples[i + k].toInt()
                    pending[pendingLen++] = v.toByte()
                    pending[pendingLen++] = (v shr 8).toByte()
                }
                i += take
            }
        }

        private fun flush() {
            if (pendingLen > 0) put(encoder.encodeBuffer(pending, 0, pendingLen, mp3))
            pendingLen = 0
        }

        override fun finish() {
            flush()
            put(encoder.encodeFinish(mp3))
            val t = tag
            if (t != null && tagged) {
                val size = out.channel.position()
                out.channel.position(0)
                out.write(t.tag(size))
            }
        }

        override fun close() {
            runCatching { encoder.close() }
            runCatching { out.close() }
        }
    }

    private class WavSink(private val out: ParcelFileDescriptor.AutoCloseOutputStream, private val rate: Int, private val channels: Int) : PcmSink {
        private val bytes = ByteArray(64 * 1024)
        private var dataBytes = 0L

        init {
            out.write(ByteArray(44)) // header is filled in once the length is known
        }

        override fun describe() = "WAV · 16-bit PCM · ${if (channels == 1) "mono" else "stereo"} · $rate Hz"

        override fun write(samples: ShortArray, count: Int) {
            var i = 0
            while (i < count) {
                val take = min(bytes.size / 2, count - i)
                for (k in 0 until take) {
                    val v = samples[i + k].toInt()
                    bytes[2 * k] = v.toByte()
                    bytes[2 * k + 1] = (v shr 8).toByte()
                }
                out.write(bytes, 0, take * 2)
                dataBytes += take * 2
                i += take
            }
        }

        override fun finish() {
            out.channel.position(0)
            out.write(wavHeader(dataBytes, rate, channels))
        }

        override fun close() {
            runCatching { out.close() }
        }
    }

    /**
     * A file made by one of the phone's own encoders and its file writer: AAC-LC in an MP4 (.m4a), or Opus in an Ogg (.opus).
     * [mime] picks the codec and [container] the [MediaMuxer] output.
     */
    private class CodecSink(fd: ParcelFileDescriptor, private val mime: String, container: Int, private val rate: Int, private val channels: Int, private val kbps: Int) : PcmSink {
        private val codec = MediaCodec.createEncoderByType(mime)
        private val muxer = MediaMuxer(fd.fileDescriptor, container)
        private val info = MediaCodec.BufferInfo()
        private var track = -1
        private var muxing = false
        private var frames = 0L

        init {
            val format = MediaFormat.createAudioFormat(mime, rate, channels).apply {
                if (mime == AudioSource.AAC) setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        }

        override fun describe() = "${codec.name} · ${if (mime == AudioSource.AAC) "AAC-LC" else "Opus"} $kbps kbps · ${if (channels == 1) "mono" else "stereo"} · $rate Hz"

        override fun write(samples: ShortArray, count: Int) {
            var i = 0
            while (i < count) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index < 0) { drain(false); continue }
                val buf = codec.getInputBuffer(index)!!.order(ByteOrder.LITTLE_ENDIAN)
                buf.clear()
                val take = min(buf.remaining() / 2 / channels * channels, count - i)
                buf.asShortBuffer().put(samples, i, take)
                codec.queueInputBuffer(index, 0, take * 2, frames * 1_000_000 / rate, 0)
                frames += take / channels
                i += take
                drain(false)
            }
        }

        override fun finish() {
            var queued = false
            var tries = 0
            while (!queued && tries++ < 500) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    codec.queueInputBuffer(index, 0, 0, frames * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    queued = true
                } else drain(false)
            }
            drain(true)
            if (muxing) muxer.stop()
            muxing = false
        }

        private fun drain(untilEnd: Boolean) {
            var idle = 0
            while (true) {
                val o = codec.dequeueOutputBuffer(info, if (untilEnd) 10_000 else 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd || ++idle > 500) return
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxing = true
                    }
                    o >= 0 -> {
                        val buf = codec.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxing) {
                            buf.position(info.offset).limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        override fun close() {
            runCatching { if (muxing) muxer.stop() }
            runCatching { muxer.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }

    // ─────────────────────────── M4A (copy) ────────────────────────────

    /** Draws the waveform from a quick decode, then copies the compressed AAC frames across unchanged. */
    private suspend fun copyAac(
        input: Uri, src: AudioSource, s: AudioSettings, fd: ParcelFileDescriptor,
        onProgress: (Float, List<Float>) -> Unit,
    ): Facts {
        log.detail("  mode    copying AAC frames untouched (no re-encode)")
        val tracker = PeakTracker(totalFrames = AudioPlanner.keptMs(src, s) * src.sampleRate / 1000)
        decode(input, src, s, { f -> onProgress(f * 0.9f, tracker.snapshot()) }) { pcm, n, _, ch -> tracker.add(pcm, n, ch) }
        val peaks = tracker.snapshot()
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(context, input, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val startUs = s.trimStartMs.coerceAtLeast(0) * 1000
            val endUs = if (s.trimEndMs > 0) s.trimEndMs * 1000 else Long.MAX_VALUE
            if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val out = muxer.addTrack(format)
            muxer.start()
            started = true
            val buffer = ByteBuffer.allocate(max(1 shl 16, if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0))
            val info = MediaCodec.BufferInfo()
            var base = -1L
            while (true) {
                coroutineContext.ensureActive()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val t = extractor.sampleTime
                if (t > endUs) break
                if (base < 0) base = t
                info.set(0, size, t - base, if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(out, buffer, info)
                extractor.advance()
            }
            onProgress(1f, peaks)
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
        return Facts(src.sampleRate, src.channels, peaks)
    }

    // ────────────────────────────── decoding ───────────────────────────

    /**
     * Decodes the audio track between the trim points and hands interleaved 16-bit PCM to [sink].
     */
    private suspend fun decode(
        input: Uri,
        src: AudioSource,
        s: AudioSettings,
        onProgress: (Float) -> Unit,
        sink: (pcm: ShortArray, count: Int, sampleRate: Int, channels: Int) -> Unit,
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, input, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val startUs = s.trimStartMs.coerceAtLeast(0) * 1000
            val endUs = if (s.trimEndMs > 0) min(s.trimEndMs, src.durationMs) * 1000 else src.durationMs * 1000
            // Start half a second early: an MP3 frame can lean on the ones before it, so the first frame decoded after a jump can
            // be off. What comes before the start is dropped by its timestamp below.
            if (startUs > 0) extractor.seekTo(max(0L, startUs - 500_000L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            val dec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            dec.configure(format, null, null, 0)
            dec.start()
            log.detail("  decoder ${dec.name} · ${format.getString(MediaFormat.KEY_MIME)} · $rate Hz · $channels ch")
            if (startUs > 0 || s.trimEndMs > 0) log.detail("  trim    ${formatDuration(startUs / 1000)} → ${formatDuration(endUs / 1000)}")

            val info = MediaCodec.BufferInfo()
            var scratch = ShortArray(0)
            var inputDone = false
            var outputDone = false
            var lastReport = 0L
            val span = max(endUs - startUs, 1)
            while (!outputDone) {
                coroutineContext.ensureActive()
                // Keep the decoder fed: hand over every free input buffer at once, rather than one compressed frame per
                // round with a wait in between (which made long files decode only a few times faster than real time).
                var fed = false
                while (!inputDone) {
                    val i = dec.dequeueInputBuffer(0)
                    if (i < 0) break
                    fed = true
                    val n = extractor.readSampleData(dec.getInputBuffer(i)!!, 0)
                    val t = extractor.sampleTime
                    if (n < 0 || t > endUs) {
                        dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        dec.queueInputBuffer(i, 0, n, t, 0)
                        extractor.advance()
                    }
                }
                // Wait for output only when there was nothing new to give the decoder.
                val o = dec.dequeueOutputBuffer(info, if (fed && !inputDone) 0L else 2_000L)
                when {
                    o >= 0 -> {
                        if (info.size > 0) {
                            val buf = dec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN)
                            buf.position(info.offset).limit(info.offset + info.size)
                            val total = if (floatPcm) info.size / 4 else info.size / 2
                            val frames = total / channels
                            // Decoding starts at the previous sync frame, so drop whatever precedes the trim start,
                            // and whatever runs past the trim end.
                            val skip = if (info.presentationTimeUs < startUs) min(frames.toLong(), (startUs - info.presentationTimeUs) * rate / 1_000_000).toInt() else 0
                            val room = ((endUs - info.presentationTimeUs).coerceAtLeast(0) * rate / 1_000_000).toInt()
                            val keep = max(0, min(frames - skip, room))
                            if (keep > 0) {
                                val shorts = keep * channels
                                if (scratch.size < shorts) scratch = ShortArray(shorts)
                                if (floatPcm) {
                                    val fb = buf.asFloatBuffer()
                                    fb.position(skip * channels)
                                    for (k in 0 until shorts) scratch[k] = (fb.get().coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                                } else {
                                    val sb = buf.asShortBuffer()
                                    sb.position(skip * channels)
                                    sb.get(scratch, 0, shorts)
                                }
                                sink(scratch, shorts, rate, channels)
                            }
                            val now = System.nanoTime()
                            if (now - lastReport > 120_000_000L) {
                                lastReport = now
                                onProgress(((info.presentationTimeUs - startUs).toFloat() / span).coerceIn(0f, 1f))
                            }
                        }
                        dec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = dec.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == PlatformAudioFormat.ENCODING_PCM_FLOAT
                        log.detail("  pcm     $rate Hz · $channels ch · ${if (floatPcm) "float" else "16-bit"}")
                    }
                }
            }
            onProgress(1f)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /**
     * Decodes [startMs]..[endMs] of any file with sound to 16 kHz mono 16-bit PCM, the form speech recognisers take.
     * Capped at [maxMs] so a long film cannot exhaust memory.
     */
    suspend fun speechPcm(uri: Uri, source: AudioSource, startMs: Long, endMs: Long, maxMs: Long = 20 * 60_000L, onProgress: (Float) -> Unit = {}): ShortArray = withContext(Dispatchers.IO) {
        val end = minOf(if (endMs > 0) endMs else source.durationMs, startMs + maxMs)
        val out = java.io.ByteArrayOutputStream()
        var mixer: PcmMixer? = null
        var from = 0 to 0
        val bytes = ByteArray(8192 * 2)
        decode(uri, source, AudioSettings(trimStartMs = startMs, trimEndMs = end), onProgress) { pcm, count, rate, channels ->
            if (mixer == null || from != (rate to channels)) { mixer = PcmMixer(channels, 1, rate, 16_000); from = rate to channels }
            val (m, n) = mixer!!.process(pcm, count)
            var k = 0
            while (k < n) {
                val chunk = minOf(n - k, bytes.size / 2)
                for (j in 0 until chunk) { val v = m[k + j].toInt(); bytes[j * 2] = v.toByte(); bytes[j * 2 + 1] = (v shr 8).toByte() }
                out.write(bytes, 0, chunk * 2); k += chunk
            }
        }
        val raw = out.toByteArray()
        ShortArray(raw.size / 2) { i -> ((raw[i * 2].toInt() and 0xFF) or (raw[i * 2 + 1].toInt() shl 8)).toShort() }
    }

    private fun displayName(uri: Uri): String? = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun size(uri: Uri): Long = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L

    companion object {
        fun baseName(original: String): String =
            original.substringBeforeLast('.', original).map { if (it.isLetterOrDigit() || it in " ._-+()") it else '_' }.joinToString("").trim().ifBlank { "audio" }.take(120)
    }
}

private fun wavHeader(dataBytes: Long, rate: Int, channels: Int): ByteArray {
    val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt((36 + dataBytes).toInt()).put("WAVE".toByteArray())
    b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
        .putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
    b.put("data".toByteArray()).putInt(dataBytes.toInt())
    return b.array()
}

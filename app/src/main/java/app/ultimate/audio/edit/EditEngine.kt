package app.ultimate.audio.edit

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import app.ultimate.audio.model.PcmMixer
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The opened file's sound, decoded once into a private cache file of 16-bit samples (one or two channels) so the editor can
 * play and save any part of it straight away, plus the loudest sample in every [block] frames for drawing. The original is only
 * ever read.
 */
class PcmCache private constructor(val file: File, val rate: Int, val channels: Int, val frames: Long, val peaks: FloatArray, val block: Int) {
    private val raf = RandomAccessFile(file, "r")
    private val lock = Any()
    private var bytes = ByteArray(0)

    /** Reads [n] frames from source frame [from] into [into] (interleaved); past the end reads as silence. */
    fun read(from: Long, n: Int, into: ShortArray) {
        // Playing and saving can read at the same time, so the shared buffer and file position are used under one lock.
        val want = n * channels
        val have = (min(frames, from + n) - from).coerceAtLeast(0).toInt() * channels
        synchronized(lock) {
            if (have > 0) {
                if (bytes.size < have * 2) bytes = ByteArray(have * 2)
                raf.seek(from * channels * 2); raf.readFully(bytes, 0, have * 2)
                ByteBuffer.wrap(bytes, 0, have * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(into, 0, have)
            }
        }
        for (i in max(have, 0) until want) into[i] = 0
    }

    fun close() { runCatching { raf.close() }; file.delete() }

    /** Writes decoded sound in, whatever rate or channel count the decoder hands over, fixing both at the first ones seen. */
    class Builder(private val file: File, private val maxChannels: Int) {
        private val out = BufferedOutputStream(FileOutputStream(file), 1 shl 16)
        private var rate = 0; private var channels = 0
        private var mixer: PcmMixer? = null; private var mixedFrom = 0 to 0
        private var frames = 0L
        private val peaks = FloatArrayList()
        private var block = 0; private var inBlock = 0; private var blockPeak = 0
        private var buf = ByteArray(0)

        fun add(pcm: ShortArray, shorts: Int, srcRate: Int, srcChannels: Int) {
            if (rate == 0) { rate = srcRate; channels = min(srcChannels, maxChannels).coerceAtLeast(1); block = max(1, rate / 100) }
            if (mixer == null || mixedFrom != (srcRate to srcChannels)) { mixer = PcmMixer(srcChannels, channels, srcRate, rate); mixedFrom = srcRate to srcChannels }
            val (s, n) = mixer!!.process(pcm, shorts)
            if (buf.size < n * 2) buf = ByteArray(n * 2)
            for (i in 0 until n) { val v = s[i].toInt(); buf[2 * i] = v.toByte(); buf[2 * i + 1] = (v shr 8).toByte() }
            out.write(buf, 0, n * 2)
            var i = 0
            while (i < n) {
                var p = 0
                for (c in 0 until channels) p = max(p, abs(s[i + c].toInt()))
                if (p > blockPeak) blockPeak = p
                if (++inBlock == block) { synchronized(peaks) { peaks.add(blockPeak / 32768f) }; inBlock = 0; blockPeak = 0 }
                i += channels
            }
            frames += n / channels
        }

        fun build(): PcmCache {
            out.close()
            if (inBlock > 0) peaks.add(blockPeak / 32768f)
            if (rate == 0 || frames == 0L) { file.delete(); throw java.io.IOException("No sound found in this file") }
            return PcmCache(file, rate, channels, frames, peaks.toArray(), block)
        }

        fun abandon() { runCatching { out.close() }; file.delete() }

        /** The peaks found so far, for drawing the wave while the file is still being read. */
        fun peaksSoFar(): FloatArray = synchronized(peaks) { peaks.toArray() }

        /** Ends this part of a file read in several parts at once; [merge] joins the parts in order. */
        fun part(): Part {
            out.close()
            if (rate == 0 || frames == 0L) { file.delete(); throw java.io.IOException("No sound found in this file") }
            return Part(file, rate, channels, frames)
        }
    }

    data class Part(val file: File, val rate: Int, val channels: Int, val frames: Long)

    companion object {
        /** Joins parts read side by side into one working copy at [file], finding the peaks on the way. The parts are deleted. */
        fun merge(parts: List<Part>, file: File): PcmCache {
            require(parts.isNotEmpty())
            val rate = parts[0].rate; val channels = parts[0].channels
            if (parts.any { it.rate != rate || it.channels != channels }) throw java.io.IOException("The parts of this file differ")
            val block = max(1, rate / 100)
            val peaks = FloatArrayList()
            var inBlock = 0; var blockPeak = 0; var frames = 0L; var c = 0
            val buf = ByteArray(1 shl 16)
            try {
                BufferedOutputStream(FileOutputStream(file), 1 shl 16).use { out ->
                    for (p in parts) {
                        java.io.FileInputStream(p.file).use { inp ->
                            var carry = -1
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                // Samples are two bytes and a read can end between them; [carry] holds a dangling first byte.
                                var i = 0
                                fun sample(lo: Int, hi: Int) {
                                    val v = abs(((hi shl 8) or (lo and 0xFF)).toShort().toInt())
                                    if (v > blockPeak) blockPeak = v
                                    if (++c == channels) { c = 0; frames++; if (++inBlock == block) { peaks.add(blockPeak / 32768f); inBlock = 0; blockPeak = 0 } }
                                }
                                if (carry >= 0) { sample(carry, buf[0].toInt()); i = 1; carry = -1 }
                                while (i + 1 < n) { sample(buf[i].toInt(), buf[i + 1].toInt()); i += 2 }
                                if (i < n) carry = buf[i].toInt() and 0xFF
                            }
                        }
                    }
                }
            } finally {
                parts.forEach { it.file.delete() }
            }
            if (inBlock > 0) peaks.add(blockPeak / 32768f)
            return PcmCache(file, rate, channels, frames, peaks.toArray(), block)
        }
    }

    private class FloatArrayList {
        private var a = FloatArray(4096); private var n = 0
        fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
        fun toArray() = a.copyOf(n)
    }
}

/**
 * Plays the edit through an [AudioTrack], working the sound out a little at a time so every change is heard at once. [position]
 * is the output frame being heard right now (within a few milliseconds).
 */
class EditPlayer(private val cache: PcmCache) {
    @Volatile private var edit: Edit = Edit.whole(cache.frames)
    @Volatile private var thread: Thread? = null
    @Volatile private var stop = false
    @Volatile var playing = false; private set
    @Volatile private var track: AudioTrack? = null

    /** Frames written to the track and where each chunk began on the timeline, so the heard frame can be found. */
    private val marks = ArrayDeque<LongArray>()
    @Volatile private var lastPos = 0L

    /** Called (on the playback thread) when playing stops by reaching the end. */
    var onEnd: (() -> Unit)? = null

    fun setEdit(e: Edit) { edit = e }

    val position: Long get() {
        val t = track ?: return lastPos
        if (!playing) return lastPos
        val head = (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL)
        synchronized(marks) {
            var best: LongArray? = null
            for (m in marks) if (m[0] <= head) best = m else break
            best?.let { lastPos = it[1] + (head - it[0]) }
        }
        return lastPos
    }

    /** Plays from output frame [from]; with [loop], only the span [loop] over and over. */
    fun play(from: Long, loop: Span? = null) {
        stopNow()
        stop = false
        val ch = cache.channels
        val minBuf = AudioTrack.getMinBufferSize(cache.rate, if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(cache.rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(max(minBuf * 2, cache.rate / 5 * ch * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        synchronized(marks) { marks.clear() }
        lastPos = from
        playing = true
        val chunk = max(256, cache.rate / 50)
        thread = Thread({
            val out = ShortArray(chunk * ch); val scratch = ShortArray(chunk * ch)
            var pos = from; var written = 0L
            var ended = false
            runCatching {
                t.play()
                while (!stop) {
                    val e = edit
                    val end = loop?.end?.coerceAtMost(e.length) ?: e.length
                    if (pos >= end) {
                        if (loop != null && loop.frames > 0) pos = loop.start else { ended = true; break }
                    }
                    val want = min(chunk.toLong(), end - pos).toInt()
                    val n = EditRender.render(e, pos, want, ch, out, scratch) { src, k, into -> cache.read(src, k, into) }
                    if (n <= 0) { ended = loop == null; if (loop == null) break else { pos = loop.start; continue } }
                    synchronized(marks) { marks.addLast(longArrayOf(written, pos)); while (marks.size > 64) marks.removeFirst() }
                    var off = 0
                    while (off < n * ch && !stop) { val w = t.write(out, off, n * ch - off); if (w <= 0) break; off += w }
                    written += n; pos += n
                }
                if (ended) {
                    // Let what is queued finish before stopping, so the very end is heard.
                    val total = written
                    while (!stop && (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < total) Thread.sleep(10)
                    lastPos = pos
                }
            }
            runCatching { t.stop() }; runCatching { t.release() }
            if (track === t) track = null
            playing = false
            if (ended && !stop) onEnd?.invoke()
        }, "edit-player").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    /** Stops and remembers where it got to. */
    fun pause(): Long { val p = position; stopNow(); lastPos = p; return p }

    private fun stopNow() {
        stop = true
        track?.let { runCatching { it.pause(); it.flush() } }
        thread?.let { if (it !== Thread.currentThread()) runCatching { it.join(500) } }
        thread = null
        playing = false
    }

    fun release() { stopNow() }
}

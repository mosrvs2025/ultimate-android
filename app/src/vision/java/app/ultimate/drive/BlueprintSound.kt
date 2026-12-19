package app.ultimate.drive

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.File
import java.nio.ByteOrder

/** Optional local refinement for short clips. Keep recorded peak samples if decoding fails. */
internal fun analyzeSound(file: File, analysis: BlueprintAnalysis, zero: Long) {
    if (!file.isFile || analysis.end-zero !in 1L..120_000_000_000L) return
    val source = MediaExtractor()
    try {
        source.setDataSource(file.path)
        val id = (0 until source.trackCount).firstOrNull {
            source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
        } ?: return
        source.selectTrack(id)
        val format = source.getTrackFormat(id)
        val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            decoder.configure(format,null,null,0)
            decoder.start()
            val track = BlueprintTrack(analysis.start,analysis.end,"dBFS")
            var meter: BlueprintLevel? = null
            val info = MediaCodec.BufferInfo()
            var sentEnd = false
            val deadline = SystemClock.elapsedRealtime()+4000
            while (SystemClock.elapsedRealtime()<deadline) {
                if (!sentEnd) {
                    val slot = decoder.dequeueInputBuffer(1000)
                    if (slot>=0) {
                        val buffer = checkNotNull(decoder.getInputBuffer(slot))
                        buffer.clear()
                        val size = source.readSampleData(buffer,0)
                        if (size<0) {
                            decoder.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sentEnd=true
                        } else {
                            decoder.queueInputBuffer(slot,0,size,source.sampleTime,0)
                            source.advance()
                        }
                    }
                }
                val out = decoder.dequeueOutputBuffer(info,1000)
                if (out<0) continue
                try {
                    if (info.size>0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0) {
                        val decoded = decoder.outputFormat
                        if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            decoded.getInteger(MediaFormat.KEY_PCM_ENCODING)!=AudioFormat.ENCODING_PCM_16BIT) return
                        val levels = meter ?: BlueprintLevel(decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT),zero,track).also { meter=it }
                        val samples = checkNotNull(decoder.getOutputBuffer(out)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        while (samples.hasRemaining()) levels.sample(samples.get())
                    }
                } finally { decoder.releaseOutputBuffer(out,false) }
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0) {
                    if (track.max.isFinite() && track.max > -120f) analysis.tracks["Recorded sound"]=track
                    return
                }
            }
        } finally { decoder.release() }
    } finally { source.release() }
}

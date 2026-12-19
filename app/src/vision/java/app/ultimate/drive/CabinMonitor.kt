package app.ultimate.drive

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.*

/** The Drive foreground service owns this only during an opted-in silent recording. */
internal class CabinMonitor(private val result: (Boolean) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @SuppressLint("MissingPermission")
    fun start() {
        scope.launch {
            val hit = runCatching {
                val rate = 16_000
                val channel = AudioFormat.CHANNEL_IN_MONO
                val format = AudioFormat.ENCODING_PCM_16BIT
                val n = AudioRecord.getMinBufferSize(rate,channel,format)
                check(n > 0)
                val mic = AudioRecord(MediaRecorder.AudioSource.MIC,rate,channel,format,maxOf(n*2,12800))
                val block = ShortArray(1600)
                try {
                    mic.startRecording()
                    check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                    val detector = CabinTone()
                    var used = 0
                    while (isActive) {
                        val read = mic.read(block,used,block.size-used,AudioRecord.READ_NON_BLOCKING)
                        check(read >= 0)
                        used += read
                        if (used == block.size) {
                            if (detector.sample(block)) return@runCatching true
                            used = 0
                        }
                        if (read == 0) delay(25)
                    }
                    false
                } finally {
                    block.fill(0)
                    runCatching { mic.stop() }
                    mic.release()
                }
            }.getOrDefault(false)
            withContext(Dispatchers.Main) { result(hit) }
        }
    }
    fun close() = scope.cancel()
}

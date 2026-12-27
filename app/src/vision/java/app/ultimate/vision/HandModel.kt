package app.ultimate.vision

import android.content.Context
import com.google.mediapipe.tasks.core.BaseOptions
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

/** The model that finds a hand. The one for hand signs carries it inside, so the app doesn't need it a second time. */
internal object HandModel {
    private const val INSIDE = "hand_landmarker.task"
    fun base(c: Context): BaseOptions = BaseOptions.builder().setModelAssetBuffer(read(c)).build()
    fun read(c: Context): ByteBuffer { val b = take(c.assets.open("gesture_recognizer.task").use { it.readBytes() }); return ByteBuffer.allocateDirect(b.size).put(b).apply { rewind() } }
    /** Google puts a few bytes before the first file, so that the models line up in memory. */
    fun take(all: ByteArray): ByteArray {
        val at = (0..64).first { all[it] == 'P'.code.toByte() && all[it + 1] == 'K'.code.toByte() && all[it + 2].toInt() == 3 && all[it + 3].toInt() == 4 }
        return ZipInputStream(ByteArrayInputStream(all, at, all.size - at)).use { z -> generateSequence { z.nextEntry }.first { it.name == INSIDE }; z.readBytes() }
    }
}

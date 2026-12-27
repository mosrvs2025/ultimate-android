package app.ultimate.vision

import android.content.Context
import com.google.mediapipe.tasks.core.BaseOptions
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

/** The model that finds a hand. The one for hand signs carries it inside, so the app doesn't need it a second time. */
internal object HandModel {
    private const val INSIDE = "hand_landmarker.task"
    fun base(c: Context): BaseOptions = BaseOptions.builder().setModelAssetBuffer(read(c)).build()
    fun read(c: Context): ByteBuffer = ZipInputStream(c.assets.open("gesture_recognizer.task").buffered(1 shl 16)).use { z ->
        generateSequence { z.nextEntry }.first { it.name == INSIDE }
        val b = z.readBytes(); ByteBuffer.allocateDirect(b.size).put(b).apply { rewind() }
    }
}

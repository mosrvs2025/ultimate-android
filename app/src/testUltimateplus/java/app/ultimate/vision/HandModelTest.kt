package app.ultimate.vision

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HandModelTest {
    @Test fun theHandModelIsInsideTheSignsModel() {
        val b = HandModel.read(ApplicationProvider.getApplicationContext<Context>())
        assertTrue("MediaPipe only takes a direct buffer", b.isDirect); assertEquals(0, b.position()); assertTrue(b.remaining() > 5_000_000)
        val all = ByteArray(b.remaining()).also { b.get(it) }
        val f = java.io.File.createTempFile("hand", ".zip").apply { writeBytes(all) }
        assertEquals(setOf("hand_detector.tflite", "hand_landmarks_detector.tflite"), java.util.zip.ZipFile(f).use { z -> z.entries().asSequence().map { it.name }.toSet() }); f.delete()
    }
}

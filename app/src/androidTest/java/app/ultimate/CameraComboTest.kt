package app.ultimate

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/** Which camera combinations this device binds (logged, never failing): to see why recording and frames together are refused. */
@RunWith(AndroidJUnit4::class)
class CameraComboTest {
    @Test fun logCombinations() {
        val ins = InstrumentationRegistry.getInstrumentation()
        runCatching { ins.uiAutomation.grantRuntimePermission(ins.targetContext.packageName, android.Manifest.permission.CAMERA) }
        val p = ProcessCameraProvider.getInstance(ins.targetContext).get()
        fun video(q: Quality) = VideoCapture.Builder(Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()).build()
        fun analysis() = ImageAnalysis.Builder().build()
        val cases: List<Pair<String, () -> Pair<List<UseCase>, Boolean>>> = listOf(
            "video HD" to { listOf<UseCase>(video(Quality.HD)) to false },
            "analysis" to { listOf<UseCase>(analysis()) to false },
            "video HD + analysis" to { listOf(video(Quality.HD), analysis()) to false },
            "video SD + analysis" to { listOf(video(Quality.SD), analysis()) to false },
            "video HD + analysis + overlay" to { listOf(video(Quality.HD), analysis()) to true },
            "video HD + preview" to { listOf(video(Quality.HD), Preview.Builder().build()) to false },
            "video HD + preview + overlay" to { listOf(video(Quality.HD), Preview.Builder().build()) to true },
        )
        ins.runOnMainSync {
            val owner = object : LifecycleOwner { val r = LifecycleRegistry(this); override val lifecycle: Lifecycle get() = r }
            owner.r.currentState = Lifecycle.State.RESUMED
            for ((name, make) in cases) {
                p.unbindAll()
                val (ucs, fx) = make()
                val g = UseCaseGroup.Builder().apply { ucs.forEach { addUseCase(it) }; if (fx) addEffect(OverlayEffect(CameraEffect.VIDEO_CAPTURE, 0, Handler(Looper.getMainLooper())) {}) }.build()
                val r = runCatching { p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, g) }
                Log.i("CameraComboTest", "$name: ${if (r.isSuccess) "OK" else "REFUSED ${r.exceptionOrNull()?.cause?.message ?: r.exceptionOrNull()?.message}"}")
            }
            p.unbindAll()
        }
    }
}

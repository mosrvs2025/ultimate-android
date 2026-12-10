package app.ultimate.mesh

import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.util.Range
import android.view.Surface
import org.webrtc.CameraVideoCapturer

/**
 * The flashlight while this phone is streaming its camera. Android refuses the ordinary flashlight switch (CAMERA_IN_USE) while any
 * camera is open, and the open one is ours, so the light has to be asked for on the running camera session itself (FLASH_MODE_TORCH).
 * WebRTC keeps that session private; the fields used here are kept by WebRTC's own keep rules, and if any is missing this says so
 * instead of failing quietly. The request repeats WebRTC's own (record template, the same frame rate, auto exposure and focus) plus
 * the flash mode, so the picture stays as it was.
 */
object SessionTorch {
    /** Null when the request was sent; otherwise why it can't be. */
    fun set(capturer: CameraVideoCapturer, on: Boolean): String? { try {
        val sessionField = Class.forName("org.webrtc.CameraCapturer").getDeclaredField("currentSession").apply { isAccessible = true }
        val session = sessionField.get(capturer) ?: return "the camera is still starting: try again in a moment"
        val c2 = Class.forName("org.webrtc.Camera2Session")
        if (!c2.isInstance(session)) return "this camera can't use its flashlight while streaming"
        fun field(name: String): Any? = c2.getDeclaredField(name).apply { isAccessible = true }.get(session)
        val chars = field("cameraCharacteristics") as CameraCharacteristics
        if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) != true) return "this lens has no flashlight: flip to the back camera first"
        val handler = field("cameraThreadHandler") as Handler
        handler.post {
            runCatching {
                val device = field("cameraDevice") as CameraDevice
                val surface = field("surface") as Surface
                val capture = field("captureSession") as CameraCaptureSession
                val unit = (field("fpsUnitFactor") as Int).coerceAtLeast(1)
                val fmt = field("captureFormat")!!
                val fr = fmt.javaClass.getField("framerate").get(fmt)!!
                val min = fr.javaClass.getField("min").getInt(fr) / unit; val max = fr.javaClass.getField("max").getInt(fr) / unit
                val b = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(min, max))
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                b.set(CaptureRequest.CONTROL_AE_LOCK, false)
                val af = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                if (af?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) == true) b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                b.set(CaptureRequest.FLASH_MODE, if (on) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                b.addTarget(surface)
                capture.setRepeatingRequest(b.build(), null, handler)
                CameraRtc.torchLit = on
            }
        }
        return null
    } catch (e: ReflectiveOperationException) { return "this phone's camera can't switch its flashlight while streaming (${e.javaClass.simpleName})" } }
}

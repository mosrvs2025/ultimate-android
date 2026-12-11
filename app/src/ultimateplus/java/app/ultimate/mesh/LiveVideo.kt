package app.ultimate.mesh

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoSink

/** Whether [peerId]'s live video is arriving (so a screen can draw it instead of pictures). */
@Composable
fun hasLiveVideo(peerId: String): Boolean = LiveTracks.tracks.collectAsState().value[peerId]?.video != null

/**
 * [peerId]'s live video, drawn straight from the call (sharp, full frame rate). [fill] crops to fill the box (cards); otherwise the whole
 * picture is shown at its own shape (full screen). [zoomable] adds pinch to zoom (up to 5×) and drag to pan; double tap is left to the caller.
 */
@Composable
fun LiveVideo(peerId: String, modifier: Modifier = Modifier, fill: Boolean = true, zoomable: Boolean = false) {
    var aspect by remember(peerId) { mutableFloatStateOf(4f / 3f) }
    val renderer = remember(peerId) { EglRenderer("live-$peerId").apply { init(LiveRtc.egl.eglBaseContext, EglBase.CONFIG_PLAIN, GlRectDrawer()) } }
    val sink = remember(peerId) {
        VideoSink { frame ->
            val a = frame.rotatedWidth.toFloat() / frame.rotatedHeight.coerceAtLeast(1)
            if (kotlin.math.abs(a - aspect) > 0.01f) aspect = a
            renderer.onFrame(frame)
        }
    }
    DisposableEffect(peerId) {
        LiveTracks.attach(peerId, sink)
        onDispose { LiveTracks.detach(peerId, sink); renderer.release() }
    }
    var scale by remember(peerId) { mutableFloatStateOf(1f) }
    var pan by remember(peerId) { mutableStateOf(Offset.Zero) }
    val gestures = if (!zoomable) Modifier else Modifier.pointerInput(peerId) {
        detectTransformGestures { _, p, z, _ ->
            scale = (scale * z).coerceIn(1f, 5f)
            pan = if (scale == 1f) Offset.Zero else Offset(
                (pan.x + p.x).coerceIn(-size.width * (scale - 1) / 2, size.width * (scale - 1) / 2),
                (pan.y + p.y).coerceIn(-size.height * (scale - 1) / 2, size.height * (scale - 1) / 2))
        }
    }
    BoxWithConstraints(modifier.then(gestures), contentAlignment = Alignment.Center) {
        val box = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else aspect
        // Fill: the view takes the whole box and the renderer crops the frame to the box's shape. Fit: the view takes the frame's shape.
        val viewModifier = if (fill) Modifier.fillMaxSize() else Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < box)
        renderer.setLayoutAspectRatio(if (fill) box else aspect)
        AndroidView({ ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { renderer.createEglSurface(st) }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        val done = java.util.concurrent.CountDownLatch(1)
                        renderer.releaseEglSurface { done.countDown() }
                        runCatching { done.await(500, java.util.concurrent.TimeUnit.MILLISECONDS) }
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        }, viewModifier.graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y })
    }
}

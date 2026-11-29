package app.ultimate.core

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

/** Reads a QR code out of a camera frame's brightness plane. Plain zxing on bytes, so it is tested without a camera. */
object QrLuma {
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)

    /** The text of a QR code in the [width] by [height] luma plane [y] (rows [rowStride] bytes apart), or null when there is none. */
    fun decode(y: ByteArray, width: Int, height: Int, rowStride: Int = width): String? = runCatching {
        // zxing wants tightly packed rows.
        val packed = if (rowStride == width) y else ByteArray(width * height).also { p -> for (r in 0 until height) System.arraycopy(y, r * rowStride, p, r * width, width) }
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(packed, width, height, 0, 0, width, height, false))), hints).text
    }.getOrNull()
}

/**
 * A camera view that looks for a QR code and hands over the first one [accept] takes (others are shown as not the right kind).
 * The camera is used only while this is on screen; frames are looked at on the phone and never kept. Asks for the camera first.
 */
@Composable
fun QrScanner(hint: String, accept: (String) -> Boolean, wrongKind: String, onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; refused = !ok }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    val acceptNow by rememberUpdatedState(accept)
    val resultNow by rememberUpdatedState(onResult)
    androidx.compose.ui.window.Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(hint, style = MaterialTheme.typography.titleMedium)
            Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                when {
                    refused -> Text("Ultimate needs the camera to read the code. Allow it in Settings, or use Read a QR picture instead.", Modifier.padding(16.dp), color = Color.White)
                    allowed -> {
                        val executor = remember { Executors.newSingleThreadExecutor() }
                        var done by remember { mutableStateOf(false) }
                        var lastWrong by remember { mutableStateOf(0L) }
                        AndroidView({ ctx ->
                            PreviewView(ctx).also { view ->
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                                    analysis.setAnalyzer(executor) { image ->
                                        image.use {
                                            if (done) return@use
                                            val plane = it.planes[0]; val buf = plane.buffer
                                            val bytes = ByteArray(buf.remaining()).also { b -> buf.get(b) }
                                            val text = QrLuma.decode(bytes, it.width, it.height, plane.rowStride) ?: return@use
                                            if (acceptNow(text)) { done = true; view.post { resultNow(text) } }
                                            else if (System.currentTimeMillis() - lastWrong > 2_000) { lastWrong = System.currentTimeMillis(); view.post { note = wrongKind } }
                                        }
                                    }
                                    runCatching { provider.unbindAll(); provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
                                        .onFailure { view.post { note = "The camera couldn't start: ${it.message}" } }
                                }, ContextCompat.getMainExecutor(ctx))
                            }
                        }, Modifier.fillMaxWidth().height(320.dp))
                        DisposableEffect(Unit) { onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }; executor.shutdown() } }
                    }
                    else -> Text("Waiting for the camera…", color = Color.White)
                }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Text("Point the camera at the code. Nothing is photographed or kept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClose) { Text("Close") }
        }
    }
}

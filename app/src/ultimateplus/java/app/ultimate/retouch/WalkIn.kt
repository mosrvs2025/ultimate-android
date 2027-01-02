package app.ultimate.retouch

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.ultimate.alfie.GetRow
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.orb.Fresh
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Look around inside a photo: tilt the phone or drag, then save it as a short video. Everything happens on the phone. */
internal object WalkIn {
    const val CAN = true
    private const val LOOP_MS = 6000

    @Composable
    fun Screen(photo: Bitmap, onClose: () -> Unit) {
        val c = LocalContext.current
        var ready by remember { mutableStateOf(DepthModel.ready(c)) }
        var pictures by remember(photo) { mutableStateOf<Pair<String, String>?>(null) }
        var said by remember { mutableStateOf<String?>(null) }
        var web by remember { mutableStateOf<WebView?>(null) }
        var filming by remember { mutableStateOf(false) }
        var video by remember { mutableStateOf<Uri?>(null) }
        var blur by remember { mutableStateOf(false) }
        var lamp by remember { mutableStateOf(false) }
        BackHandler(onBack = onClose)

        LaunchedEffect(ready, photo) {
            if (!ready) return@LaunchedEffect
            try {
                pictures = withContext(Dispatchers.Default) {
                    val k = (1280f / max(photo.width, photo.height)).coerceAtMost(1f)
                    val small = if (k == 1f) photo else Bitmap.createScaledBitmap(photo, (photo.width * k).roundToInt(), (photo.height * k).roundToInt(), true)
                    val depth = DepthModel.of(DepthFile.file(c), small)
                    (url(small, Bitmap.CompressFormat.JPEG) to url(depth, Bitmap.CompressFormat.PNG)).also { depth.recycle(); if (small !== photo) small.recycle() }
                }
                app.ultimate.ai.ModelUse.mark(c, "depth"); Fresh.did(c, "walkin")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
                android.util.Log.w("Ultimate", "Walk into a photo", e)
                said = if (e is OutOfMemoryError) "That was too much for this phone's memory just now." else "I couldn't work out the depth of this photo."
            }
        }

        fun film() {
            if (filming || pictures == null) return
            filming = true; video = null; said = null
            web?.evaluateJavascript("__walk.film($LOOP_MS)") { if (it != "true") filming = false }
        }
        // The phone turning, and the watch, move the view; a finger on the photo overrides both.
        if (pictures != null) Tilt { x, y -> web?.evaluateJavascript("__walk.tilt($x,$y)", null) }
        LaunchedEffect(Unit) {
            WalkLinks.said.collect { s -> when (s) {
                is WalkLinks.Said.Look -> web?.evaluateJavascript("__walk.tilt(${s.x * 0.35f},${s.y * 0.22f})", null)
                WalkLinks.Said.Save -> film()
            } }
        }

        Column(Modifier.fillMaxSize().background(Color(0xFF07070C)).systemBarsPadding().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
                Text("Walk into a photo", color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val p = pictures
                if (p != null) Page(p, { web = it },
                    saved = { u -> filming = false; video = u; said = if (u == null) "I couldn't save the video." else "Saved in Movies, Ultimate." },
                    failed = { filming = false; said = it })
                else if (ready && said == null) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Working out what's near and far…", color = Color.White); LinearProgressIndicator(Modifier.width(220.dp))
                }
            }
            Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ready) GetRow("Walk into a photo", listOf(DepthFile), "Ready.",
                    "It needs a model that works out what is near and far: a 27 MB download, once, and then it works without internet.") { ready = it }
                said?.let { Text(it, color = Color.White, fontSize = 14.sp) }
                if (pictures != null) {
                    Text("Tilt your phone or drag. Pinch to step in.", color = Color(0xB3FFFFFF), fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(blur, { blur = !blur; web?.evaluateJavascript("__walk.blur($blur)", null) }, { Text("Lens blur") })
                        FilterChip(lamp, { lamp = !lamp; web?.evaluateJavascript("__walk.light($lamp)", null) }, { Text("Lantern") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(::film, enabled = !filming) { Text(if (filming) "Filming 6 seconds…" else "Save as a video") }
                        video?.let { u -> OutlinedButton({ share(c, u) }) { Text("Share") } }
                    }
                }
            }
        }
    }

    private fun url(b: Bitmap, as_: Bitmap.CompressFormat): String {
        val out = ByteArrayOutputStream(); b.compress(as_, 90, out)
        return "data:image/${if (as_ == Bitmap.CompressFormat.PNG) "png" else "jpeg"};base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** The view itself: a page from inside the app, shut off from the network, drawing the photo in 3D. */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    @Composable
    private fun Page(pictures: Pair<String, String>, made: (WebView) -> Unit, saved: (Uri?) -> Unit, failed: (String) -> Unit) {
        val onSaved by rememberUpdatedState(saved); val onFailed by rememberUpdatedState(failed)
        AndroidView({ x -> WebView(x).apply {
            keepScreenOn = true; isVerticalScrollBarEnabled = false; setBackgroundColor(0xFF07070C.toInt())
            settings.javaScriptEnabled = true; settings.blockNetworkLoads = true; settings.allowFileAccess = false; settings.allowContentAccess = false
            addJavascriptInterface(Film(x.applicationContext, { u -> post { onSaved(u) } }, { s -> post { onFailed(s) } }), "UltimateWalk")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { view.evaluateJavascript("__walk.open('${pictures.first}','${pictures.second}')", null) }
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
            }
            loadDataWithBaseURL(null, x.assets.open("walk.html").bufferedReader().use { it.readText() }, "text/html", "utf-8", null)
            made(this)
        } }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
    }

    /** The finished video, arriving from the page in pieces. */
    private class Film(private val c: Context, private val saved: (Uri?) -> Unit, private val failed: (String) -> Unit) {
        private var file: File? = null
        private var mime = ""
        @JavascriptInterface fun start(type: String) {
            mime = if (type == "video/mp4") "video/mp4" else "video/webm"
            file = File(c.cacheDir, "walk.part").apply { delete() }
        }
        @JavascriptInterface fun piece(base64: String) {
            val f = file ?: return
            if (f.length() < 200_000_000) runCatching { f.appendBytes(Base64.decode(base64, Base64.DEFAULT)) }
        }
        @JavascriptInterface fun done() {
            val f = file ?: return; file = null
            saved(runCatching { store(c, f, mime) }.onFailure { android.util.Log.w("Ultimate", "Walk video", it) }.getOrNull())
            f.delete()
        }
        @JavascriptInterface fun failed(why: String) = failed.invoke(why.take(160))
    }

    private fun store(c: Context, f: File, mime: String): Uri {
        require(f.length() > 0)
        val r = c.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Walk-${System.currentTimeMillis()}.${if (mime == "video/mp4") "mp4" else "webm"}")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Ultimate")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val u = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)!!
        try {
            r.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) { r.delete(u, null, null); throw e }
        return u
    }

    private fun share(c: Context, u: Uri) {
        val type = c.contentResolver.getType(u) ?: "video/*"
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** How far the phone has turned since the photo opened. It drifts back to centre, so any way of holding it works. */
    @Composable
    private fun Tilt(look: (Float, Float) -> Unit) {
        val c = LocalContext.current; val say by rememberUpdatedState(look)
        DisposableEffect(Unit) {
            val sensors = c.getSystemService(SensorManager::class.java)
            val listener = object : SensorEventListener {
                private val now = FloatArray(9); private val from = FloatArray(9); private val turned = FloatArray(3); private var have = false
                private var roll = 0f; private var pitch = 0f; private var last = 0L
                override fun onSensorChanged(e: SensorEvent) {
                    if (e.timestamp - last < 33_000_000) return; last = e.timestamp
                    SensorManager.getRotationMatrixFromVector(now, e.values)
                    if (!have) { now.copyInto(from); have = true; return }
                    SensorManager.getAngleChange(turned, now, from)
                    roll += (turned[2] - roll) * 0.6f; pitch += (turned[1] - pitch) * 0.6f
                    // Let the middle follow slowly.
                    for (i in 0..8) from[i] += (now[i] - from[i]) * 0.01f
                    val (x, y) = WalkMath.look(roll, pitch)
                    // Nearly still: leave the page to sway by itself.
                    if (kotlin.math.abs(x) + kotlin.math.abs(y) > 0.015f) say(x, y)
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
            onDispose { sensors.unregisterListener(listener) }
        }
    }
}

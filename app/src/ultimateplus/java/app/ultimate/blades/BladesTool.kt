package app.ultimate.blades

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.OpenableColumns
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.IconButton
import app.ultimate.glass.GlassFiles
import app.ultimate.glass.HandWords
import app.ultimate.health.WindowSecureHelper
import app.ultimate.orb.Fresh
import app.ultimate.strings.TwoHands
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Blocks fly at you with the beat of any song, your own too, and you slice them. */
class BladesTool : Tool {
    override val id = "blades"
    override val title = "Beat Blades"
    override val tagline = "Slice the beat of your own songs"
    override val icon = Icons.Rounded.Bolt
    override val acceptedMimePrefixes = listOf("audio/")
    override val headline = MutableStateFlow("Add a song and it makes the beats")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = BladesApp(onExit, launch)
}

/** The songs you added. The songs themselves stay where they are; only one that was shared, and can't be opened again later, is copied. */
internal class BladeSongs(private val c: Context) {
    data class Song(val id: String, val name: String, val uri: String)
    private val prefs = c.getSharedPreferences("blades", Context.MODE_PRIVATE); private val folder = File(c.filesDir, "blades")
    @Volatile var all: List<Song> = runCatching { JSONArray(prefs.getString("songs", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) }.map { Song(it.getString("id"), it.getString("name"), it.getString("uri")) } } }.getOrDefault(emptyList()); private set
    fun add(uri: Uri): Song? = runCatching { val name = named(uri); val id = "s" + Integer.toHexString((uri.toString() + name).hashCode()); all.firstOrNull { it.id == id }?.let { known -> if (open(known.id) != null) { keep(listOf(known) + (all - known)); return known } }
        val lasting = runCatching { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        val at = if (lasting) uri.toString() else { folder.mkdirs(); val f = File(folder, id); c.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }; Uri.fromFile(f).toString() }
        Song(id, name, at).also { s -> keep((listOf(s) + all.filter { it.id != id }).take(MOST)) } }.getOrNull()
    fun open(id: String): InputStream? = all.firstOrNull { it.id == id }?.let { s -> runCatching { val u = Uri.parse(s.uri); if (u.scheme == "file") File(u.path!!).takeIf { it.parentFile == folder }?.inputStream() else c.contentResolver.openInputStream(u) }.getOrNull() }
    /** Leaves out what was deleted or moved since. */
    fun tidy() { val here = all.filter { s -> open(s.id)?.also { it.close() } != null }; if (here.size != all.size) keep(here) }
    private fun keep(l: List<Song>) { all = l; prefs.edit().putString("songs", JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("uri", it.uri) }).toString()).apply(); folder.listFiles()?.filter { f -> l.none { it.id == f.name } }?.forEach { it.delete() } }
    private fun named(u: Uri): String = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull().orEmpty().ifBlank { u.lastPathSegment.orEmpty() }.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "My song" }.take(60)
    fun list(): String = JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()
    private companion object { const val MOST = 40 }
}

/** The watch, while its Blade page is open. */
object WristBlade { @Volatile var seen = 0L; fun tell(c: Context, cut: BladeWire.Cut) { if (System.currentTimeMillis() - seen < BladeWire.LONG) { app.ultimate.watch.WatchLink.sendToWatch(c, BladeWire.cut(cut)); Fresh.did(c, "blades-wrist") } } }

/** What the page may ask of the phone. */
private class BladesLink(c: Context, private val main: Handler, private val on: (String, String) -> Unit) { private val app = c.applicationContext; private val shaker = c.getSystemService(Vibrator::class.java)
    @JavascriptInterface fun buzz(ms: Int) { runCatching { shaker?.vibrate(VibrationEffect.createOneShot(ms.coerceIn(1, 80).toLong(), if (ms > 30) 220 else 130)) } }
    @JavascriptInterface fun pick() { main.post { on("pick", "") } }
    @JavascriptInterface fun hands(want: Boolean) { main.post { on("hands", want.toString()) } }
    @JavascriptInterface fun playing(now: Boolean) { main.post { on("playing", now.toString()) } }
    @JavascriptInterface fun finished(grade: String) { main.post { on("finished", grade) } }
    @JavascriptInterface fun cut(right: Boolean, good: Int, combo: Int) { WristBlade.tell(app, BladeWire.Cut(right, good, combo)) }
    @JavascriptInterface fun ready() { main.post { on("ready", "") } }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable internal fun BladesApp(onExit: () -> Unit, launch: ToolLaunch) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val songs = remember { BladeSongs(c) }; var web by remember { mutableStateOf<WebView?>(null) }; var ready by remember { mutableStateOf(false) }; var air by remember { mutableStateOf(false) }; var playing by remember { mutableStateOf(false) }; var wrong by remember { mutableStateOf<String?>(null) }; var seen by remember { mutableIntStateOf(0) }
    fun js(s: String) { web?.evaluateJavascript(s, null) }
    fun tell(pick: String? = null) = js("bladesSongs(${songs.list()},${pick?.let { JSONObject.quote(it) } ?: "null"})")
    fun add(u: List<Uri>) { scope.launch { val got = withContext(Dispatchers.IO) { u.take(20).mapNotNull { songs.add(it) } }; if (got.isNotEmpty()) { Fresh.did(c, "blades-own"); tell(got.last().id) } else if (u.isNotEmpty()) wrong = "I can't open that file." } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { air = it; if (!it) { wrong = "Without the camera, your fingers are the blades."; js("bladesWay('finger')") } }
    val link = remember { BladesLink(c, Handler(Looper.getMainLooper())) { what, v -> when (what) {
        "pick" -> picker.launch(arrayOf("audio/*", "video/mp4", "application/ogg"))
        "hands" -> if (v == "false") air = false else if (c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) air = true else ask.launch(Manifest.permission.CAMERA)
        "playing" -> { playing = v == "true"; if (playing) Fresh.did(c, "blades") }
        "finished" -> if (air) Fresh.did(c, "blades-air")
        "ready" -> { ready = true; tell() } } } }
    LaunchedEffect(ready) { if (!ready) return@LaunchedEffect; withContext(Dispatchers.IO) { songs.tidy() }; tell(); if (!launch.consumed && launch.uris.isNotEmpty()) { launch.consumed = true; add(launch.uris) } }
    LaunchedEffect(wrong) { if (wrong != null) { kotlinx.coroutines.delay(5_000); wrong = null } }
    fun back() { val w = web; if (w == null || !ready) onExit() else w.evaluateJavascript("bladesBack()") { if (it != "true") onExit() } }
    BackHandler(onBack = ::back)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { web?.onResume() }; LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { js("bladesPause()"); web?.onPause() }
    DisposableEffect(Unit) { val bars = WindowSecureHelper.findActivity(c)?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }; bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars?.hide(WindowInsetsCompat.Type.systemBars()); onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) } }
    Box(Modifier.fillMaxSize().background(Color(0xFF05040F))) {
        AndroidView({ x -> WebView(x).apply { keepScreenOn = true; isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false; overScrollMode = WebView.OVER_SCROLL_NEVER; setBackgroundColor(0xFF05040F.toInt())
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.mediaPlaybackRequiresUserGesture = false; settings.textZoom = 100
            addJavascriptInterface(link, "BladesPhone"); addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ -> v.systemGestureExclusionRects = listOf(Rect(0, 0, r - l, b - t)) }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse = answer(c, songs, r.url)
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST }
            web = this; loadUrl("https://$HOST/") } }, Modifier.fillMaxSize(), onRelease = { web = null; it.destroy() })
        // A small mirror, so you can see that it sees you. The pictures stay in memory and are gone at once.
        if (air) { Box(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 12.dp, top = if (playing) 4.dp else 66.dp).size(if (playing) 66.dp else 108.dp, if (playing) 88.dp else 144.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black)) { TwoHands(true, { if (it != null) { wrong = "Finding hands didn't start on this phone. Your fingers are the blades."; air = false; js("bladesWay('finger')") } }) { h -> seen = h.hands.size
                val ago = (System.currentTimeMillis() - h.at).coerceIn(0, 400) + CAMERA_LATE; js("bladesHands(${HandWords.of(h.hands.map { p -> floatArrayOf(p[0].x, p[0].y, p[5].x, p[5].y, p[9].x, p[9].y, p[17].x, p[17].y) }, h.wide)},$ago,${h.wide})") } }
            if (!playing) Text(when (seen) { 0 -> "Show me your hands"; 1 -> "One hand. And the other?"; else -> "I see both" }, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 130.dp, top = 128.dp), color = Color.White, fontSize = 15.sp) }
        if (!playing) IconButton(::back, Modifier.safeDrawingPadding().padding(12.dp).background(Color(0xB31E1642), CircleShape)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
        wrong?.let { Text(it, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(66.dp, 18.dp).background(Color(0xE6301440), RoundedCornerShape(18.dp)).padding(16.dp, 10.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
    }
}
/** The page comes from inside the app, under a made-up address that never leaves the phone. */
internal fun answer(c: Context, songs: BladeSongs, u: Uri): WebResourceResponse { val no = WebResourceResponse("text/plain", "utf-8", 404, "Not here", emptyMap(), "".byteInputStream()); if (u.host != HOST) return no
    return when (val p = u.path.orEmpty().trim('/')) { "" -> WebResourceResponse("text/html", "utf-8", c.assets.open("blades.html")); "blades-core.js" -> WebResourceResponse("text/javascript", "utf-8", c.assets.open("blades-core.js")); "song" -> songs.open(u.query.orEmpty())?.let { WebResourceResponse("application/octet-stream", null, it) } ?: no
        else -> if (p.startsWith("alfie/")) GlassFiles.of(c, p)?.let { WebResourceResponse(it.first, null, it.second.inputStream()) } ?: no else no } }
private const val HOST = "blades.ultimate.local"
/** From the light on the sensor until the picture is there; the rest is measured. */
private const val CAMERA_LATE = 45L

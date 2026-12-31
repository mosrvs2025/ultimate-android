package app.ultimate.glass

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.TextButton
import app.ultimate.health.LiveHeart
import app.ultimate.mesh.CarNetwork
import app.ultimate.mesh.carNetPermission
import app.ultimate.mesh.home.CarNet
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Called
import app.ultimate.orb.Fresh
import app.ultimate.send.QrCode
import app.ultimate.strings.TwoHands
import app.ultimate.web.AlfieWeb
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Two phones, or up to four, that are one screen. The others need nothing but a browser. */
class GlassTool : Tool {
    override val id = "glass"
    override val title = "One Glass"
    override val tagline = "Two phones become one screen"
    override val icon = Icons.Rounded.JoinFull
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline = MutableStateFlow("Put two phones together and play across both")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = GlassApp(onExit)
}

private tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

/** What a guest's browser may fetch: the game, and how he looks. Nothing else of this phone. */
internal object GlassFiles {
    fun of(c: Context, path: String): Pair<String, ByteArray>? = runCatching { when (path) {
        "" -> "text/html; charset=utf-8" to c.assets.open("glass.html").use { it.readBytes() }
        "core.js" -> "text/javascript; charset=utf-8" to c.assets.open("glass-core.js").use { it.readBytes() }
        "alfie/me" -> "application/json" to JSONObject().put("name", Called.now).put("look", Buddy.look(c).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it }.name).put("style", Buddy.style(c).encode()).toString().toByteArray()
        "alfie/back.png" -> "image/png" to AlfieWeb.picture(c, true); "alfie/front.png" -> "image/png" to AlfieWeb.picture(c, false)
        else -> null } }.getOrNull()

    /** This phone's address for the others: on the network it made itself if [own], else on the Wi-Fi it is on. */
    fun address(c: Context, own: Boolean): String? = runCatching { val cm = c.getSystemService(ConnectivityManager::class.java); val joined = cm.getLinkProperties(cm.activeNetwork)?.interfaceName
        val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && listOf("wlan", "ap", "swlan").any(it.name::startsWith) }.flatMap { n -> n.inetAddresses.toList().filter { it is Inet4Address && it.isSiteLocalAddress }.map { n.name to it.hostAddress } }
        (if (own) all.firstOrNull { it.first != joined } ?: all.firstOrNull() else all.firstOrNull { it.first == joined } ?: all.firstOrNull())?.second }.getOrNull()
}

/** Carries texts between the game in the page and the guests, and tells the page how the phone is held. */
private class GlassLink(private val c: Context, private val people: (Int) -> Unit) : SensorEventListener {
    /** The one picture you chose to throw. Only while this page is open. */ @Volatile var thing: ByteArray? = null
    private val main = Handler(Looper.getMainLooper()); @Volatile var web: WebView? = null
    val server = GlassServer({ if (it == "thing") thing?.let { t -> "image/jpeg" to t } else GlassFiles.of(c, it) }, { from, text -> run("glassHear($from,${JSONObject.quote(text)})") }, {})
    private val sensors = c.getSystemService(SensorManager::class.java); private var gx = 0f; private var gy = 0f; private var gz = 9.8f; private var told = 0L; private var hit = 0L; private var turned = 0L
    private fun run(js: String) { main.post { web?.evaluateJavascript("window.glassHear&&$js", null) } }

    @JavascriptInterface fun send(to: Int, text: String, moment: Boolean) = server.send(to, text, moment)
    /** Which game is on: some need more of the phone. */ var mode by mutableStateOf("space"); private set
    @JavascriptInterface fun mode(m: String) { main.post { mode = m } }
    fun hand(kind: String, x: Float, y: Float) = run("glassHand('$kind',$x,$y)")
    fun photo(n: Int, shape: Float) = run("glassPhoto($n,$shape)")
    @JavascriptInterface fun people(n: Int) { main.post { people.invoke(n) } }

    fun heart(bpm: Int) = run("glassHeart($bpm)")
    fun listen() { for (t in listOf(Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GAME_ROTATION_VECTOR)) sensors?.getDefaultSensor(t)?.let { sensors.registerListener(this, it, 10_000, main) } }
    fun deaf() { sensors?.unregisterListener(this) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) { val v = e.values; val now = e.timestamp / 1_000_000
        if (e.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) { if (mode == "portal" && now - turned > 14) { turned = now; val q = FloatArray(4); SensorManager.getQuaternionFromVector(q, v); run("glassTurn(${q[1]},${q[2]},${q[3]},${q[0]})") }; return }
        if (e.sensor.type == Sensor.TYPE_GRAVITY) { gx = v[0]; gy = v[1]; gz = v[2]; if (now - told > 50) { told = now; run("glassTilt(${-gx / 7f},${gy / 7f})") } }
        // A fist on the table: a short knock, up or down, on a phone that lies flat.
        else if (abs(gz) > 9f && abs(v[2]) > THUMP && now - hit > 450) { hit = now; run("glassThump(${(abs(v[2]) / 9f).coerceIn(0.3f, 1f)})") } }
    private companion object { const val THUMP = 1.6f }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable internal fun GlassApp(onExit: () -> Unit) {
    val c = LocalContext.current; BackHandler(onBack = onExit); var guests by remember { mutableIntStateOf(0) }; var asking by remember { mutableStateOf(true) }; var here by remember { mutableStateOf(false) }; var mine by remember { mutableStateOf(false) }
    val link = remember { GlassLink(c) { n -> if (n > guests) { asking = false; Fresh.did(c, "glass-two") }; guests = n } }; val net = remember { CarNetwork.get(c) }; val own by net.state.collectAsState(); val hosting = own as? CarNetwork.State.Hosting
    var up by remember { mutableStateOf(false) }; var address by remember { mutableStateOf<String?>(null) }
    // Asked again now and then, for as long as the code is showing: Wi-Fi may come and go.
    LaunchedEffect(asking, here, hosting) { while (asking && here) { address = if (up) GlassFiles.address(c, hosting != null)?.let { "http://$it:${link.server.port}/${link.server.code}/" } else null; kotlinx.coroutines.delay(2_000) } }
    // Your pulse, while the watch has its Heartbeat page open. It stays on this phone and the screens that are playing.
    LaunchedEffect(here) { if (here) LiveHeart.bpm.collect { h -> if (h != null && System.currentTimeMillis() - h.second < 6_000) link.heart(h.first) } }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) { mine = true; net.host() } }
    var sees by remember { mutableStateOf(false) }; var word by remember { mutableStateOf<String?>(null) }; var shown by remember { mutableIntStateOf(0) }; val scope = rememberCoroutineScope()
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { sees = it; if (!it) word = "Without the camera, swipe to throw." }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { val got = withContext(Dispatchers.IO) { Thrown.make(c, u) }; if (got == null) word = "I can't open that picture." else { link.thing = got.first; link.photo(++shown, got.second) } } }
    LaunchedEffect(link.mode) { if (link.mode != "grab") sees = false }; LaunchedEffect(word) { if (word != null) { kotlinx.coroutines.delay(5_000); word = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { here = true; link.listen(); link.web?.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { here = false; link.deaf(); link.web?.onPause() }
    DisposableEffect(Unit) { val a = c.activity(); val was = a?.requestedOrientation; a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED; up = link.server.start(); Fresh.did(c, "glass")
        val bars = a?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }; bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars?.hide(WindowInsetsCompat.Type.systemBars())
        // Without this the phone saves power by letting packets wait, and the other screen stutters.
        val quick = runCatching { c.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ultimate:glass").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        onDispose { link.deaf(); link.server.stop(); link.web = null; runCatching { quick?.release() }; if (mine) net.stop(); bars?.show(WindowInsetsCompat.Type.systemBars()); if (was != null) a.requestedOrientation = was } }
    Box(Modifier.fillMaxSize().background(Color(0xFF05040F))) {
        AndroidView({ x -> WebView(x).apply {
            keepScreenOn = true; isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false; overScrollMode = WebView.OVER_SCROLL_NEVER; setBackgroundColor(0xFF05040F.toInt())
            settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.mediaPlaybackRequiresUserGesture = false; settings.textZoom = 100
            addJavascriptInterface(link, "GlassPhone"); addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ -> v.systemGestureExclusionRects = listOf(Rect(0, 0, r - l, b - t)) }
            webViewClient = object : WebViewClient() {
                // The page comes from inside the app, under a made-up address that never leaves the phone, and can't go anywhere else.
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse { val f = if (r.url.host != HOST) null else if (r.url.path == "/thing") link.thing?.let { "image/jpeg" to it } else GlassFiles.of(c, r.url.path.orEmpty().trim('/')); return if (f == null) WebResourceResponse("text/plain", "utf-8", 404, "Not here", emptyMap(), "".byteInputStream()) else WebResourceResponse(f.first.substringBefore(';'), "utf-8", f.second.inputStream()) }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST }
            link.web = this; loadUrl("https://$HOST/") } }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
        Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(12.dp)) { GlassKey(onExit) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Spacer(Modifier.weight(1f)); if (!asking) GlassKey({ asking = true }) { Icon(Icons.Rounded.GroupAdd, "Invite someone", tint = Color.White) } }
        if (link.mode == "grab" && !asking) { Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 18.dp), Arrangement.spacedBy(10.dp)) { Button({ photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Choose a photo") }; if (!sees) Button({ if (c.checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) sees = true else camera.launch(android.Manifest.permission.CAMERA) }) { Text("Use my hand") } }
            if (sees) { Box(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(12.dp, 70.dp).size(90.dp, 120.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black)) { TwoHands(true, { if (it != null) { sees = false; word = "Finding hands didn't start on this phone. Swipe to throw." } }) { h -> val p = h.hands.firstOrNull(); val f = p?.let { l -> Fist.of(FloatArray(l.size * 2) { i -> if (i % 2 == 0) l[i / 2].x else l[i / 2].y }) }; if (p == null) link.hand("none", 0f, 0f) else if (f != null) { link.hand(if (f) "fist" else "open", p[9].x / h.wide, p[9].y); if (f) Fresh.did(c, "glass-grab") } } }
                Text("Make a fist to take it. Open your hand at the other screen.", Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 112.dp, top = 84.dp, end = 66.dp), color = Color.White, fontSize = 15.sp) } }
        word?.let { Text(it, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(66.dp, 18.dp).background(Color(0xE6301440), RoundedCornerShape(18.dp)).padding(16.dp, 10.dp), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center) }
        if (asking) Invite(address, up, guests, hosting?.join, (own as? CarNetwork.State.Failed)?.why.takeIf { mine }, own is CarNetwork.State.Starting, { if (c.checkSelfPermission(carNetPermission()) == PackageManager.PERMISSION_GRANTED) { mine = true; net.host() } else allow.launch(carNetPermission()) }, Modifier.align(Alignment.Center)) { asking = false }
    }
}
private const val HOST = "glass.ultimate.local"
private val SOFT = Color(0xFFD6CDF2); private val MINT = Color(0xFF7DF3E6)

@Composable private fun GlassKey(onClick: () -> Unit, content: @Composable () -> Unit) = IconButton(onClick, Modifier.background(Color(0xB31E1642), CircleShape)) { content() }

@Composable internal fun Invite(address: String?, up: Boolean, guests: Int, join: CarNet.Join?, wrong: String?, starting: Boolean, onOwn: () -> Unit, modifier: Modifier = Modifier, onDone: () -> Unit) {
    Column(modifier.padding(20.dp).widthIn(max = 420.dp).fillMaxWidth().background(Color(0xE6140D30), RoundedCornerShape(32.dp)).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Text(if (guests > 0) "One more?" else "Play with someone", color = Color.White, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (join != null) { Text("1. They scan this to join your phone's own network", color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center); QrCode(CarNet.qr(join), Modifier.size(136.dp)); Text("2. Then this, to play", color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center) }
        else if (address != null) Text("They scan this with their camera. Any phone works, and they don't need the app.", color = SOFT, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (address != null) { QrCode(address, Modifier.size(if (join != null) 136.dp else 188.dp)); Text(address.removePrefix("http://"), color = MINT, fontSize = 14.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center) }
        else Text(if (up) "This phone isn't on Wi-Fi" else "Couldn't open a door for the other phone. Close this and try again.", color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (wrong != null) Text(wrong, color = Color(0xFFFF9BB5), fontSize = 14.sp, textAlign = TextAlign.Center)
        if (join == null) { Text(if (address != null) "Both on the same Wi-Fi. Nothing goes through the internet." else "Join the same Wi-Fi as the other phone, or make one here.", color = SOFT, fontSize = 13.sp, textAlign = TextAlign.Center); TextButton(onOwn, enabled = !starting) { Text(if (starting) "Making a network…" else "No shared Wi-Fi? Use this phone's own", color = MINT, textAlign = TextAlign.Center) } }
        Button(onDone) { Text(if (guests > 0) "Back to it" else "Try it alone") }
    }
}

/** The picture to throw, made small enough to be there at once; what it says about place and time is left behind. */
internal object Thrown { fun make(c: Context, u: android.net.Uri): Pair<ByteArray, Float>? = runCatching { val b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; val k = 1600f / maxOf(i.size.width, i.size.height); if (k < 1) d.setTargetSize((i.size.width * k).toInt().coerceAtLeast(1), (i.size.height * k).toInt().coerceAtLeast(1)) }
    val o = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, o); o.toByteArray() to b.width / b.height.toFloat() }.getOrNull() }

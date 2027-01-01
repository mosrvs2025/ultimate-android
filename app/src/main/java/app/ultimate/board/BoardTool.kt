package app.ultimate.board

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.BuildConfig
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.glass.GlassServer
import app.ultimate.orb.Fresh
import app.ultimate.send.QrCode
import java.io.ByteArrayInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Board: an endless whiteboard, Lumen (an AI canvas on Excalidraw) running from inside the app. The boards stay on this phone;
 * a computer on the same Wi-Fi can work on one of them in its browser. Built by scripts/fetch-board.sh.
 */
class BoardTool : Tool {
    override val id = "board"
    override val title = "Board"
    override val tagline = "An endless whiteboard that thinks with you, also on your computer's big screen"
    override val icon = Icons.Rounded.Dashboard
    override val headline: StateFlow<String> = MutableStateFlow("Think it out on a board")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override val acceptedMimePrefixes: List<String> = emptyList()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = BoardScreen(onExit)
}

private const val HOST = "board.ultimate.local"

/** Board's files, and the bit that joins it to the phone. A computer may fetch these and nothing else. */
internal fun boardFile(c: Context, path: String): Pair<String, ByteArray>? = runCatching {
    if (path.startsWith("/") || path.split('/').any { it == ".." || it == "." } || '\\' in path) return null
    when (path) {
        "", "index.html" -> "text/html; charset=utf-8" to c.assets.open("board/index.html").use { it.readBytes() }.decodeToString().replace("<head>", "<head><script src=\"bridge.js\"></script>").encodeToByteArray()
        "bridge.js" -> "text/javascript; charset=utf-8" to c.assets.open("board-bridge.js").use { it.readBytes() }
        else -> boardType(path) to c.assets.open("board/" + if (path.endsWith(".gz")) "$path.bin" else path).use { it.readBytes() }
    } }.getOrNull()

internal fun boardType(path: String) = when (path.substringAfterLast('.')) {
    "js" -> "text/javascript; charset=utf-8"; "css" -> "text/css; charset=utf-8"; "svg" -> "image/svg+xml"; "png" -> "image/png"; "woff2" -> "font/woff2"; "wasm" -> "application/wasm"; "json" -> "application/json"; else -> "application/octet-stream" }

/** The only places outside the phone Board may reach, and only once you give it your own key for one of them. */
internal val AI_HOSTS = setOf("api.anthropic.com", "api.openai.com", "generativelanguage.googleapis.com", "openrouter.ai")

internal fun newRoom(): String = SecureRandom().let { r -> String(CharArray(12) { "abcdefghijklmnopqrstuvwxyz234567"[r.nextInt(32)] }) }

/** What "save" in Board hands over, as a file in Downloads. */
internal fun saveToDownloads(c: Context, name: String, dataUrl: String): Boolean = runCatching {
    val bytes = Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT)
    val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name.replace(Regex("[^\\w .()-]"), "").ifBlank { "board" }); put(MediaStore.MediaColumns.MIME_TYPE, dataUrl.substringAfter("data:").substringBefore(';').ifBlank { "application/octet-stream" }); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS) }
    val u = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
    c.contentResolver.openOutputStream(u)!!.use { it.write(bytes) }
}.isSuccess

/** Where a computer finds this phone: on the Wi-Fi, and on a private network of your own such as Tailscale. */
internal fun addresses(c: Context): List<String> = runCatching {
    val cm = c.getSystemService(ConnectivityManager::class.java); val joined = cm.getLinkProperties(cm.activeNetwork)?.interfaceName
    val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().map { n.name to it.hostAddress!! } }
    val wifi = all.filter { (n, _) -> listOf("wlan", "ap", "swlan", "eth").any(n::startsWith) }.sortedBy { if (it.first == joined) 0 else 1 }.map { it.second }
    // 100.64.0.0/10 on a tunnel is what Tailscale gives out.
    val far = all.filter { (n, a) -> n.startsWith("tun") && a.startsWith("100.") && a.split('.')[1].toInt() in 64..127 }.map { it.second }
    (wifi.take(1) + far.take(1)).distinct()
}.getOrDefault(emptyList())

private class Bridge(private val c: Context, private val share: () -> Unit, private val asked: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper()); @Volatile var web: WebView? = null; @Volatile var server: GlassServer? = null
    fun run(js: String) { main.post { web?.evaluateJavascript(js, null) } }
    @JavascriptInterface fun send(text: String) { server?.send(0, text, text.startsWith("{\"t\":\"pointer\"")) }
    @JavascriptInterface fun room(id: String) { main.post { asked(id) } }
    @JavascriptInterface fun sharing() = BuildConfig.HAS_NETWORK
    @JavascriptInterface fun share() { main.post(share) }
    @JavascriptInterface fun file(name: String, dataUrl: String) {
        val ok = saveToDownloads(c, name, dataUrl)
        main.post { Toast.makeText(c, if (ok) "Saved in Downloads" else "It could not be saved", Toast.LENGTH_SHORT).show() }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable
private fun BoardScreen(onExit: () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }; var on by remember { mutableStateOf<GlassServer?>(null) }; var guests by remember { mutableIntStateOf(0) }; var room by remember { mutableStateOf("") }
    val bridge = remember { lateinit var b: Bridge
        b = Bridge(c.applicationContext, { if (room.isNotEmpty() && b.server != null) sharing = true else b.run("window.boardShare&&boardShare('${newRoom()}')") }, { id -> if (id != room) { room = id; sharing = true } }); b }
    // Board saves as it is left, so it is told before the page goes.
    fun leave() { bridge.run("window.dispatchEvent(new Event('pagehide'))"); scope.launch { delay(250); onExit() } }
    BackHandler { if (sharing) sharing = false else leave() }
    var picked by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> picked?.onReceiveValue(u?.let { arrayOf(it) } ?: emptyArray()); picked = null }
    // The door opens only when you ask for it, and shuts when you leave the board.
    fun open() { if (on != null) return
        lateinit var s: GlassServer
        s = GlassServer({ boardFile(c, it) }, { from, text -> if (!text.startsWith("{\"k\":")) { s.send(0, text, text.startsWith("{\"t\":\"pointer\""), except = from); bridge.run("window.boardHear&&boardHear(${JSONObject.quote(text)})") } },
            { n -> Handler(Looper.getMainLooper()).post { guests = n; if (n > 0) Fresh.did(c, "board") } }, most = 4, limit = 8 * 1024 * 1024, wanted = 8689, rooms = true)
        if (s.start()) { on = s; bridge.server = s } }
    fun shut() { on?.stop(); on = null; bridge.server = null; guests = 0; room = ""; bridge.run("window.boardShare&&boardShare('')") }
    DisposableEffect(Unit) { onDispose { on?.stop(); bridge.server = null; bridge.web = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { bridge.run("window.dispatchEvent(new Event('pagehide'))") }
    LaunchedEffect(Unit) { BoardLinks.step.collect { bridge.run("window.boardStep&&boardStep($it)") } }
    Box(Modifier.fillMaxSize().background(Color.White).imePadding()) {
        AndroidView({ x -> WebView(x).apply {
            isVerticalScrollBarEnabled = false
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.textZoom = 100
            addJavascriptInterface(bridge, "BoardPhone")
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(v: WebView, result: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    picked?.onReceiveValue(emptyArray()); picked = result
                    return runCatching { pick.launch(arrayOf("*/*")) }.isSuccess.also { if (!it) { result.onReceiveValue(emptyArray()); picked = null } }
                }
            }
            webViewClient = object : WebViewClient() {
                // The page comes from inside the app, under a made-up address that never leaves the phone.
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                    if (r.url.host in AI_HOSTS && r.url.scheme == "https") return null
                    val f = if (r.url.host != HOST) null else boardFile(x, r.url.path.orEmpty().removePrefix("/"))
                    return if (f == null) WebResourceResponse("text/plain", "utf-8", 404, "Not here", null, ByteArrayInputStream(ByteArray(0))) else WebResourceResponse(f.first.substringBefore(';'), "utf-8", ByteArrayInputStream(f.second))
                }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST
            }
            Fresh.did(x, "board"); bridge.web = this; loadUrl("https://$HOST/") } }, Modifier.fillMaxSize().safeDrawingPadding(), onRelease = { it.destroy() })
        if (sharing) {
            open()
            val found = remember(on, room) { addresses(c).map { "http://$it:${on?.port}/${on?.code}/#room=$room" } }
            var said by remember { mutableStateOf<String?>(null) }
            Column(Modifier.align(Alignment.Center).padding(20.dp).widthIn(max = 420.dp).fillMaxWidth().background(Color(0xF2171A28), RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Text("This board on your computer", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (on == null) Text("I couldn't open a door for the computer. Close this and try again.", color = Color.White, textAlign = TextAlign.Center)
                else if (found.isEmpty()) Text("This phone isn't on Wi-Fi. Join the one your computer is on.", color = Color.White, textAlign = TextAlign.Center)
                else {
                    Text("Type this into the computer's browser. Both on the same Wi-Fi; nothing goes through the internet.", color = Color(0xFFC9CDE6), fontSize = 14.sp, textAlign = TextAlign.Center)
                    found.forEach { Text(it.removePrefix("http://"), color = Color(0xFF7DF3E6), fontSize = 15.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center) }
                    QrCode(found[0], Modifier.size(160.dp))
                    BoardLinks.type?.let { type -> Button({ said = if (type(found[0])) "Typed. Press Enter on the computer." else "Connect the computer in Keyboard & mouse first, then click its address bar." }) { Text("Type it on my computer") } }
                    said?.let { Text(it, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center) }
                    Text(if (guests > 0) "Connected: $guests" else "Waiting for the computer…", color = Color.White, fontSize = 15.sp)
                    Text("Anyone with this address on your network can change this board, until you stop or leave.", color = Color(0xFF9AA0C0), fontSize = 12.sp, textAlign = TextAlign.Center)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ sharing = false }) { Text("Back to the board") }; if (on != null) Button({ sharing = false; shut() }) { Text("Stop sharing") } }
            }
        }
    }
}

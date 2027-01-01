package app.ultimate.board

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material3.Button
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
import app.ultimate.glass.GlassServer
import app.ultimate.orb.Fresh
import app.ultimate.send.QrCode
import java.io.ByteArrayInputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Board: an endless whiteboard. The boards stay on this phone; a computer on the same Wi-Fi can work on the open one in its browser. */
class BoardTool : Tool {
    override val id = "board"
    override val title = "Board"
    override val tagline = "An endless whiteboard: notes, arrows, mind maps, and your computer's big screen"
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

/** The page and its rules. A computer may fetch these two and nothing else. */
internal fun boardFile(c: Context, path: String): Pair<String, ByteArray>? = runCatching { when (path) {
    "" -> "text/html; charset=utf-8" to c.assets.open("board.html").use { it.readBytes() }
    "core.js" -> "text/javascript; charset=utf-8" to c.assets.open("board-core.js").use { it.readBytes() }
    else -> null } }.getOrNull()

/** Where a computer finds this phone: on the Wi-Fi, and on a private network of your own such as Tailscale. */
private fun addresses(c: Context): List<String> = runCatching {
    val cm = c.getSystemService(ConnectivityManager::class.java); val joined = cm.getLinkProperties(cm.activeNetwork)?.interfaceName
    val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().map { n.name to it.hostAddress!! } }
    val wifi = all.filter { (n, _) -> listOf("wlan", "ap", "swlan", "eth").any(n::startsWith) }.sortedBy { if (it.first == joined) 0 else 1 }.map { it.second }
    // 100.64.0.0/10 on a tunnel is what Tailscale gives out.
    val far = all.filter { (n, a) -> n.startsWith("tun") && a.startsWith("100.") && a.split('.')[1].toInt() in 64..127 }.map { it.second }
    (wifi.take(1) + far.take(1)).distinct()
}.getOrDefault(emptyList())

private class Bridge(private val c: Context, private val store: BoardStore, private val exit: () -> Unit, private val share: () -> Unit) {
    private val main = Handler(Looper.getMainLooper()); @Volatile var web: WebView? = null; @Volatile var server: GlassServer? = null
    fun run(js: String) { main.post { web?.evaluateJavascript(js, null) } }
    @JavascriptInterface fun save(json: String) { if (store.save(json)) { if (json.length > 200) Fresh.did(c, "board") } else run("boardSay('This board is too big to keep. Remove a picture.')") }
    @JavascriptInterface fun load(id: String) = store.load(id)
    @JavascriptInterface fun list() = store.list()
    @JavascriptInterface fun current(id: String) = store.current(id)
    @JavascriptInterface fun remove(id: String) = store.remove(id)
    @JavascriptInterface fun send(to: Int, text: String) { server?.send(to, text, false) }
    @JavascriptInterface fun sharing() = BuildConfig.HAS_NETWORK
    @JavascriptInterface fun back() { main.post(exit) }
    @JavascriptInterface fun share() { main.post(share) }
    @JavascriptInterface fun picture(dataUrl: String, name: String) {
        val ok = runCatching {
            val bytes = Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT)
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name.replace(Regex("[^\\w -]"), "").ifBlank { "Board" } + ".png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ultimate") }
            val u = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
            c.contentResolver.openOutputStream(u)!!.use { it.write(bytes) }
        }.isSuccess
        run("boardSay('${if (ok) "Saved in Pictures, Ultimate" else "The picture could not be saved"}')")
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable
private fun BoardScreen(onExit: () -> Unit) {
    val c = LocalContext.current
    var sharing by remember { mutableStateOf(false) }; var on by remember { mutableStateOf<GlassServer?>(null) }; var guests by remember { mutableIntStateOf(0) }
    val bridge = remember { Bridge(c.applicationContext, BoardStore(File(c.filesDir, "boards")), onExit) { sharing = true } }
    BackHandler { if (sharing) sharing = false else { bridge.run("window.boardFlush&&boardFlush()"); onExit() } }
    // The door opens only when you ask for it, and shuts when you leave the board.
    fun open() { if (on != null) return
        val s = GlassServer({ boardFile(c, it) }, { from, text -> bridge.run("window.boardHear&&boardHear($from,${JSONObject.quote(text)})") },
            { n -> Handler(Looper.getMainLooper()).post { guests = n } }, most = 4, limit = 2 * 1024 * 1024, wanted = 8689)
        if (s.start()) { on = s; bridge.server = s } }
    fun shut() { on?.stop(); on = null; bridge.server = null; guests = 0 }
    DisposableEffect(Unit) { onDispose { bridge.run("window.boardFlush&&boardFlush()"); shut(); bridge.web = null } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { bridge.run("window.boardFlush&&boardFlush()") }
    LaunchedEffect(Unit) { BoardLinks.step.collect { bridge.run("window.boardStep&&boardStep($it)") } }
    Box(Modifier.fillMaxSize().background(Color(0xFF0A0B12)).imePadding()) {
        AndroidView({ x -> WebView(x).apply {
            isVerticalScrollBarEnabled = false; setBackgroundColor(0xFF0A0B12.toInt())
            settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.textZoom = 100
            addJavascriptInterface(bridge, "BoardPhone")
            webChromeClient = android.webkit.WebChromeClient() // for "delete this board?"
            webViewClient = object : WebViewClient() {
                // The page comes from inside the app, under a made-up address that never leaves the phone.
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse {
                    val f = if (r.url.host != HOST) null else boardFile(x, r.url.path.orEmpty().trim('/'))
                    return if (f == null) WebResourceResponse("text/plain", "utf-8", 404, "Not here", null, ByteArrayInputStream(ByteArray(0))) else WebResourceResponse(f.first.substringBefore(';'), "utf-8", ByteArrayInputStream(f.second))
                }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST
            }
            bridge.web = this; loadUrl("https://$HOST/") } }, Modifier.fillMaxSize().safeDrawingPadding(), onRelease = { it.destroy() })
        if (sharing) {
            open()
            val found = remember(on) { addresses(c).map { "http://$it:${on?.port}/${on?.code}/" } }
            var said by remember { mutableStateOf<String?>(null) }
            Column(Modifier.align(Alignment.Center).padding(20.dp).widthIn(max = 420.dp).fillMaxWidth().background(Color(0xF2171A28), RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Text("This board on your computer", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (on == null) Text("I couldn't open a door for the computer. Close this and try again.", color = Color.White, textAlign = TextAlign.Center)
                else if (found.isEmpty()) Text("This phone isn't on Wi-Fi. Join the one your computer is on.", color = Color.White, textAlign = TextAlign.Center)
                else {
                    Text("Type this into the computer's browser. Both on the same Wi-Fi; nothing goes through the internet.", color = Color(0xFFC9CDE6), fontSize = 14.sp, textAlign = TextAlign.Center)
                    found.forEach { Text(it.removePrefix("http://"), color = Color(0xFF7DF3E6), fontSize = 16.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center) }
                    QrCode(found[0], Modifier.size(160.dp))
                    BoardLinks.type?.let { type -> Button({ said = if (type(found[0])) "Typed. Press Enter on the computer." else "Connect the computer in Keyboard & mouse first, then click its address bar." }) { Text("Type it on my computer") } }
                    said?.let { Text(it, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center) }
                    Text(if (guests > 0) "Connected: $guests" else "Waiting for the computer…", color = Color.White, fontSize = 15.sp)
                    Text("Anyone with this address on your network can change the open board, until you stop or leave.", color = Color(0xFF9AA0C0), fontSize = 12.sp, textAlign = TextAlign.Center)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ sharing = false }) { Text("Back to the board") }; if (on != null) Button({ shut(); sharing = false }) { Text("Stop sharing") } }
            }
        }
    }
}

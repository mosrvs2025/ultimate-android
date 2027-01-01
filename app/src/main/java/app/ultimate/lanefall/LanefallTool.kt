package app.ultimate.lanefall

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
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
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.ultimate.BuildConfig
import app.ultimate.board.addresses
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.send.QrCode
import app.ultimate.glass.GlassServer
import app.ultimate.orb.Fresh
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val HOST = "lanefall.ultimate.local"

/** The game's own files. A friend's browser may fetch these and nothing else. */
internal fun lanefallFile(c: Context, path: String): Pair<String, ByteArray>? = when (path) {
    "", "lanefall.html" -> "text/html; charset=utf-8" to "lanefall.html"
    "powerclash.html" -> "text/html; charset=utf-8" to path
    "powerclash-core.js", "lanefall-core.js", "lanefall-sound.js", "lanefall-pixel.js", "lanefall-3d.js", "lanefall-three.js" -> "text/javascript; charset=utf-8" to path
    else -> null
}?.let { (type, name) -> runCatching { type to c.assets.open(name).use { it.readBytes() } }.getOrNull() }

/**
 * Lanefall: wall your lane into a maze of towers and send creatures into your neighbour's. Against the computer, or
 * friends on the same network who join in their browser. The rules run in this phone's page (`lanefall-core.js`);
 * friends only send what they tap.
 */
class LanefallTool : Tool {
    override val id = "lanefall"
    override val title = "Lanefall"
    override val tagline = "Tower battles: build a maze, send creatures, outlast the computer or your friends"
    override val icon = Icons.Filled.SportsEsports
    override val headline: StateFlow<String> = MutableStateFlow("Hold your lane")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override val acceptedMimePrefixes: List<String> = emptyList()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = Game(onExit)
}

private class Bridge(private val invited: () -> Unit, private val buzzed: (Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper()); @Volatile var server: GlassServer? = null
    @JavascriptInterface fun send(text: String) { server?.send(0, text, text.startsWith("{\"k\":\"state\"")) }
    @JavascriptInterface fun canInvite() = BuildConfig.HAS_NETWORK
    @JavascriptInterface fun invite() { main.post(invited) }
    @JavascriptInterface fun buzz(ms: Int) { main.post { buzzed(ms.coerceIn(1, 100)) } }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable
private fun Game(onExit: () -> Unit) {
    val c = LocalContext.current; val view = LocalView.current
    var inviting by remember { mutableStateOf(false) }; var on by remember { mutableStateOf<GlassServer?>(null) }; var guests by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val bridge = remember { Bridge({ inviting = true }) { ms -> view.performHapticFeedback(if (ms > 30) android.view.HapticFeedbackConstants.LONG_PRESS else android.view.HapticFeedbackConstants.KEYBOARD_TAP) } }
    BackHandler { if (inviting) inviting = false else onExit() }
    // The door opens only when you invite somebody, and shuts when you leave the game.
    fun open() { if (on != null) return
        val s = GlassServer({ lanefallFile(c, it) }, { _, text -> web?.let { w -> w.post { w.evaluateJavascript("window.lanefallHear&&lanefallHear(${JSONObject.quote(text)})", null) } } },
            { n -> Handler(Looper.getMainLooper()).post { guests = n; if (n > 0) Fresh.did(c, "lanefall") } }, most = 3, limit = 4096, wanted = 8690)
        if (s.start()) { on = s; bridge.server = s } }
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false; on?.stop(); bridge.server = null } }
    LaunchedEffect(Unit) { LanefallLinks.send.collect { what -> web?.evaluateJavascript("window.lanefallWatch&&lanefallWatch('$what')", null) } }
    Box(Modifier.fillMaxSize().background(Color(0xFF0D1020))) {
        AndroidView({ x -> WebView(x).apply {
            settings.javaScriptEnabled = true; settings.mediaPlaybackRequiresUserGesture = true; settings.domStorageEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.textZoom = 100
            setBackgroundColor(0xFF0D1020.toInt())
            addJavascriptInterface(bridge, "LanefallPhone")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse {
                    val f = if (r.url.host != HOST) null else lanefallFile(x, r.url.path.orEmpty().removePrefix("/"))
                    return if (f == null) WebResourceResponse("text/plain", "utf-8", 404, "Not here", null, ByteArrayInputStream(ByteArray(0))) else WebResourceResponse(f.first.substringBefore(';'), "utf-8", ByteArrayInputStream(f.second))
                }
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST
            }
            Fresh.did(x, "lanefall"); web = this; loadUrl("https://$HOST/") } }, Modifier.fillMaxSize().safeDrawingPadding(), onRelease = { web = null; it.destroy() })
        if (inviting) {
            open()
            val found = remember(on) { addresses(c).map { "http://$it:${on?.port}/${on?.code}/" } }
            Column(Modifier.align(Alignment.Center).padding(20.dp).widthIn(max = 420.dp).fillMaxWidth().background(Color(0xF2171A28), RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(22.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Text("Invite friends", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (on == null) Text("I couldn't open a door for them. Close this and try again.", color = Color.White, textAlign = TextAlign.Center)
                else if (found.isEmpty()) Text("This phone isn't on Wi-Fi. Join the one your friends are on, or turn on your hotspot.", color = Color.White, textAlign = TextAlign.Center)
                else {
                    Text("They scan this or type it into a browser, on the same Wi-Fi. No app and no account. Up to three.", color = Color(0xFFC9CDE6), fontSize = 14.sp, textAlign = TextAlign.Center)
                    QrCode(found[0], Modifier.size(170.dp))
                    found.forEach { Text(it.removePrefix("http://"), color = Color(0xFF7DF3E6), fontSize = 15.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center) }
                    Text(if (guests > 0) "Joined: $guests" else "Waiting for them…", color = Color.White, fontSize = 15.sp)
                    Text("Stay on this screen while you play: your phone runs the game.", color = Color(0xFF9AA0C0), fontSize = 12.sp, textAlign = TextAlign.Center)
                }
                Button({ inviting = false }) { Text("Back to the game") }
            }
        }
    }
}

package app.ultimate.qr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.ultimate.BuildConfig
import app.ultimate.core.GooeyTabs
import app.ultimate.core.LibraryItem
import app.ultimate.core.QrScanner
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.orSay
import app.ultimate.cutout.CutWork
import app.ultimate.orb.Fresh
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads codes and says where they go before anything opens, and makes your own. */
class QrTool : Tool {
    override val id = "qr"
    override val title = "QR codes"
    override val tagline = "See where a code really goes before you open it, and make your own. No ads in between"
    override val icon = Icons.Rounded.QrCode2
    override val acceptedMimePrefixes = listOf("image/")
    override val headline = MutableStateFlow("Look before you tap")
    override val library = MutableStateFlow(emptyList<LibraryItem>())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = QrApp(onExit, if (launch.consumed) null else launch.uris.firstOrNull().also { launch.consumed = true })
}

private fun load(c: Context, u: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val s = 2000f / max(i.size.width, i.size.height); if (s < 1) d.setTargetSize(max(1, (i.size.width * s).toInt()), max(1, (i.size.height * s).toInt())) }

@Composable
internal fun QrApp(onExit: () -> Unit, given: Uri? = null, first: Said? = null) { val c = LocalContext.current; val scope = rememberCoroutineScope(); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var tab by remember { mutableIntStateOf(0) }; var said by remember { mutableStateOf(first) }; var camera by remember { mutableStateOf(false) }; var note by remember { mutableStateOf<String?>(null) }
    fun got(t: String) { said = Codes.read(t); note = null; Fresh.did(c, "qr") }
    fun open(u: Uri) { scope.launch { note = "Looking\u2026"; val t = withContext(Dispatchers.Default) { runCatching { Codes.find(load(c, u)) }.getOrNull() }; if (t != null) got(t) else note = "There is no code I can read in that picture." } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::open) }; LaunchedEffect(Unit) { given?.let(::open) }
    BackHandler { if (said != null && tab == 0) said = null else onExit() }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton({ if (said != null && tab == 0) said = null else onExit() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = ink) }; Text("QR codes", color = ink, style = MaterialTheme.typography.titleLarge) }
        GooeyTabs(listOf("Read", "Make"), tab, { tab = it }); Spacer(Modifier.height(12.dp))
        if (tab == 1) Maker() else { Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { val s = said
                if (s != null) SaidCard(s) else Text("Point the camera at a code, or pick a picture or screenshot that has one. You see where it goes first. Nothing opens by itself.", color = dim, fontSize = 16.sp)
                note?.let { Text(it, color = ink, fontSize = 15.sp) } }
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Button({ camera = true }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("Scan a code") }
                OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text("Read a picture") } } } }
    if (camera) QrScanner("Point at the code", { true }, "", { camera = false; got(it) }) { camera = false } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SaidCard(s: Said) { val c = LocalContext.current; val scope = rememberCoroutineScope(); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    fun go(i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(c)
    fun view(u: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    @Composable fun small(t: String) = Text(t, color = dim, fontSize = 14.sp)
    @Composable fun big(t: String) = SelectionContainer { Text(t, color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis) }
    var end by remember(s) { mutableStateOf<Follow.End?>(null) }; var going by remember(s) { mutableStateOf(false) }; var copied by remember(s) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (s) {
            is Said.Link -> { small("This code goes to"); big(s.host); SelectionContainer { Text(s.text, color = dim, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis) }; s.notes.forEach { Text("• $it", color = ink, fontSize = 15.sp) }
                end?.let { e -> val last = Codes.link(e.steps.last(), e.steps.last()); if (e.steps.size > 1) { small(if (e.why == null) "It ends at" else "It got as far as"); big(last?.host ?: e.steps.last()); SelectionContainer { Text(e.steps.last(), color = dim, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis) }; last?.notes?.forEach { Text("• $it", color = ink, fontSize = 15.sp) } } else if (e.why == null) Text("It stays there. It doesn't send you on.", color = ink, fontSize = 15.sp); e.why?.let { Text(it, color = ink, fontSize = 15.sp) } } }
            is Said.Wifi -> { small("Wi-Fi network"); big(s.name); small(if (s.pass.isEmpty()) "No password" else "Password: ${s.pass}") }
            is Said.Person -> { small("Contact"); big(s.name.ifBlank { s.phone.ifBlank { s.mail } }); listOf(s.firm, s.phone, s.mail).filter { it.isNotBlank() }.forEach { small(it) } }
            is Said.Call -> { small("Phone number"); big(s.number) }
            is Said.Message -> { small("Text message to"); big(s.number); if (s.body.isNotBlank()) small(s.body) }
            is Said.Mail -> { small("Email to"); big(s.to); listOf(s.subject, s.body).filter { it.isNotBlank() }.forEach { small(it) } }
            is Said.Place -> { small("A place on the map"); big("${s.lat}, ${s.lon}") }
            is Said.Words -> { small("Text"); SelectionContainer { Text(s.text, color = ink, fontSize = 18.sp) } } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (s) {
                is Said.Link -> { Button({ view(if (s.text.trim().startsWith("www.", true)) "https://" + s.text.trim() else s.text.trim()) }) { Text("Open it") }
                    if (BuildConfig.HAS_NETWORK && end == null) OutlinedButton({ going = true; scope.launch { val u = s.text.trim().let { if (it.startsWith("www.", true)) "https://$it" else it }; end = withContext(Dispatchers.IO) { runCatching { Follow.go(u) }.getOrElse { Follow.End(listOf(u), "I couldn't follow it.") } }; going = false } }, enabled = !going) { Text(if (going) "Following\u2026" else "See where it ends") } }
                is Said.Wifi -> if (Build.VERSION.SDK_INT >= 30 && s.kind.uppercase() in setOf("WPA", "WPA2", "WPA3", "SAE", "NOPASS")) Button({ runCatching { val w = WifiNetworkSuggestion.Builder().setSsid(s.name).setIsHiddenSsid(s.hidden).apply { if (s.pass.isNotEmpty()) { if (s.kind.uppercase() in setOf("WPA3", "SAE")) setWpa3Passphrase(s.pass) else setWpa2Passphrase(s.pass) } }.build(); go(Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(w))) }.orSay(c) }) { Text("Save this network") }
                is Said.Person -> Button({ go(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.NAME, s.name).putExtra(ContactsContract.Intents.Insert.PHONE, s.phone).putExtra(ContactsContract.Intents.Insert.EMAIL, s.mail).putExtra(ContactsContract.Intents.Insert.COMPANY, s.firm)) }) { Text("Add to contacts") }
                is Said.Call -> Button({ go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", s.number, null))) }) { Text("Open the dialer") }
                is Said.Message -> Button({ go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", s.number, null)).putExtra("sms_body", s.body)) }) { Text("Write the message") }
                is Said.Mail -> Button({ go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, arrayOf(s.to)).putExtra(Intent.EXTRA_SUBJECT, s.subject).putExtra(Intent.EXTRA_TEXT, s.body)) }) { Text("Write the email") }
                is Said.Place -> Button({ view("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}") }) { Text("Show on a map") }
                is Said.Words -> Unit }
            val what = if (s is Said.Wifi && s.pass.isNotEmpty()) s.pass else s.text
            OutlinedButton({ c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Code", what)); copied = true }) { Text(if (copied) "Copied" else if (s is Said.Wifi && s.pass.isNotEmpty()) "Copy the password" else "Copy") } }
        if (s is Said.Link && BuildConfig.HAS_NETWORK && end == null) small("Seeing where it ends asks the website where it sends you, without opening the page. The website can tell that somebody asked.") } }

private enum class Make(val label: String) { Text("Link or text"), Wifi("Wi-Fi"), Person("Contact") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.Maker() { val c = LocalContext.current; val scope = rememberCoroutineScope(); val ink = MaterialTheme.colorScheme.onBackground; val dim = MaterialTheme.colorScheme.onSurfaceVariant
    var kind by remember { mutableStateOf(Make.Text) }; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var d by remember { mutableStateOf("") }; var color by remember { mutableIntStateOf(inks[0].second) }
    val text = when (kind) { Make.Text -> a.trim(); Make.Wifi -> if (a.isBlank() || b.isNotEmpty() && b.length < 8) "" else Codes.wifi(a, b, false); Make.Person -> if (a.isBlank()) "" else Codes.person(a.trim(), b, d) }
    var code by remember { mutableStateOf<Bitmap?>(null) }; var made by remember { mutableStateOf("") }; LaunchedEffect(text, color) { delay(200); code = withContext(Dispatchers.Default) { Codes.draw(text, color) }; made = text }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Make.entries.forEach { m -> FilterChip(kind == m, { kind = m; a = ""; b = ""; d = "" }, { Text(m.label) }) } }
        @Composable fun field(v: String, on: (String) -> Unit, label: String, one: Boolean = true) = OutlinedTextField(v, { on(it.take(900)) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = one, maxLines = if (one) 1 else 5, shape = RoundedCornerShape(16.dp))
        when (kind) { Make.Text -> field(a, { a = it }, "Link or text", false); Make.Wifi -> { field(a, { a = it }, "Network name"); field(b, { b = it }, "Password, or empty") }; Make.Person -> { field(a, { a = it }, "Name"); field(b, { b = it }, "Phone"); field(d, { d = it }, "Email") } }
        val x = code; if (x != null && made == text) { Image(x.asImageBitmap(), "Your code", Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { inks.forEach { (n, v) -> FilterChip(color == v, { color = v }, { Text(n) }) } }; Text("Checked: it reads back right. It never expires, and nobody counts who scans it.", color = dim, fontSize = 13.sp)
        } else if (text.isNotEmpty() && made == text) Text("That is too much for one code. Make it shorter.", color = ink, fontSize = 15.sp)
        else if (kind == Make.Wifi) Text("Guests scan it and they're on. Anyone with the code has the password, so mind where you hang it.", color = dim, fontSize = 14.sp) }
    var kept by remember(code) { mutableStateOf(false) }; var wrist by remember(code) { mutableStateOf<String?>(null) }
    if (OnWrist.CAN && code != null && made == text) { val w = remember(text) { Codes.wrist(text, when (kind) { Make.Text -> "Link or text"; Make.Wifi -> "Wi-Fi: ${a.trim()}"; Make.Person -> a.trim() }) }
        OutlinedButton({ if (w == null) wrist = "Too much to scan from a watch. Make it shorter." else OnWrist.send(c, w) { there -> wrist = if (there) { Fresh.did(c, "wrist-code"); "Sent. Open QR code on your watch." } else "No watch is connected right now." } }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Show on my watch") }
        wrist?.let { Text(it, Modifier.padding(top = 4.dp), color = dim, fontSize = 13.sp) } }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ val x = code ?: return@Button; scope.launch { runCatching { withContext(Dispatchers.IO) { CutWork.store(c, x, true, "QR code") }; kept = true; Fresh.did(c, "qr") }.orSay(c) } }, Modifier.weight(1f), enabled = code != null && made == text && !kept) { Text(if (kept) "Saved" else "Save") }
    OutlinedButton({ val x = code ?: return@OutlinedButton; scope.launch { runCatching { val f = withContext(Dispatchers.IO) { File(c.cacheDir, "exports").apply { mkdirs() }.resolve("qr-code.png").also { f -> f.outputStream().use { check(x.compress(Bitmap.CompressFormat.PNG, 100, it)) } } }; val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f); Fresh.did(c, "qr")
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", u) }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(c) } }, Modifier.weight(1f), enabled = code != null && made == text) { Text("Share") } } }

private val inks = listOf("Black" to 0xFF111318.toInt(), "Blue" to 0xFF1B4FD0.toInt(), "Green" to 0xFF0E6B45.toInt(), "Purple" to 0xFF6A2BC0.toInt(), "Red" to 0xFFB3202C.toInt())

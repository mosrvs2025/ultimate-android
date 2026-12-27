package app.ultimate.lens

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.TorchState
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import app.ultimate.core.QrLuma
import app.ultimate.core.UltimateTheme
import app.ultimate.core.orSay
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Called
import app.ultimate.orb.Mood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * A camera that knows what to do next. It takes ordinary photos into the gallery, and what you point it at can be asked about, read, or remembered.
 * It runs only while it is on the screen.
 */
class LensActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val spot = intent.getLongExtra("spot", 0L)
        setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color.Black)) {
            val s = remember { Spots.all(this@LensActivity).firstOrNull { it.at == spot } }
            if (s != null) SpotPage(s) { finish() } else LensHome { finish() }
        } } }
    }
    // He is in the camera himself, on its button and beside his answer.
    override fun onResume() { super.onResume(); Buddy.looking.value = true }
    override fun onPause() { Buddy.looking.value = false; super.onPause() }
}

/** What the held picture is being used for. */
internal data class Held(val said: String? = null, val busy: Boolean = false, val offers: List<Offer> = emptyList(), val note: String? = null)

@Composable
private fun LensHome(onExit: () -> Unit) {
    val c = LocalContext.current; val owner = LocalLifecycleOwner.current; val scope = rememberCoroutineScope()
    var may by remember { mutableStateOf(ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it }
    if (!may) { NeedCamera({ ask.launch(Manifest.permission.CAMERA) }, onExit); return }
    val camera = remember { LifecycleCameraController(c).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS); imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY; imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST } }
    val worker = remember { Executors.newSingleThreadExecutor() }
    var code by remember { mutableStateOf<List<Offer>>(emptyList()) }; var held by remember { mutableStateOf<Bitmap?>(null) }; var state by remember { mutableStateOf(Held()) }
    var torch by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }; var saved by remember { mutableStateOf<Uri?>(null) }; var work by remember { mutableStateOf<Job?>(null) }
    val memory = remember { Conversation() }; val shot = remember { File(c.cacheDir, "lens.jpg") }
    DisposableEffect(owner) {
        camera.bindToLifecycle(owner); var last = 0L; var seen = 0L
        camera.setImageAnalysisAnalyzer(worker) { image -> image.use {
            val now = System.currentTimeMillis(); if (now - last < 300) return@use; last = now
            val p = it.planes[0]; val b = p.buffer; val bytes = ByteArray(b.remaining()).also(b::get); val text = QrLuma.decode(bytes, it.width, it.height, p.rowStride)
            // A code that slips out of view for a moment keeps its button.
            if (text != null) { seen = now; val o = Offers.code(text); c.mainExecutor.execute { code = o } } else if (now - seen > 2_500) c.mainExecutor.execute { if (code.isNotEmpty()) code = emptyList() }
        } }
        val light = androidx.lifecycle.Observer<Int> { torch = it == TorchState.ON }; camera.torchState.observe(owner, light)
        onDispose { camera.torchState.removeObserver(light); camera.clearImageAnalysisAnalyzer(); camera.unbind(); worker.shutdown(); shot.delete() }
    }
    LaunchedEffect(said) { if (said != null) { delay(3_000); said = null } }
    fun let() { work?.cancel(); held = null; state = Held(); memory.clear(); shot.delete() }
    fun use(o: Offer) { said = null; runCatching { doOffer(c, o) }.orSay(c) }
    /** Runs [what] on the held picture, written once for the brain to read. */
    fun think(what: suspend (String) -> Held) { if (state.busy) return; val b = held ?: return; state = state.copy(busy = true, note = null)
        work = scope.launch { try { if (!shot.exists()) withContext(Dispatchers.IO) { shot.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }; state = what(shot.absolutePath) } finally { state = state.copy(busy = false) } } }
    val mind = LocalChat.engine; val ready = remember(held) { mind?.ready(c) == true }
    BackHandler(held != null) { let() }
    AndroidView({ PreviewView(it).apply { controller = camera; scaleType = PreviewView.ScaleType.FILL_CENTER; setOnClickListener(null) } }, Modifier.fillMaxSize().semantics { contentDescription = "What the camera sees" }) { v -> v.tag = v }
    val b = held
    if (b != null) HeldPage(b, state, ready,
        onAsk = { q -> think { p -> Held(mind?.look(c, p, q, memory) { grown -> state = state.copy(said = grown) } ?: "I couldn't make that out. Try again?", offers = state.offers) } },
        onRead = { think { p -> val t = mind?.read(c, p); if (t == null) Held("I don't see any text here.") else Held(t, offers = Offers.text(t, LocalDateTime.now())) } },
        onKeep = { what -> scope.launch { withContext(Dispatchers.IO) { Spots.add(c, what, b) }; let(); said = "I'll remember. Ask me \u201cwhere is ${what.trim()}?\u201d" } },
        onOffer = ::use, onBrain = { c.startActivity(Intent().setClassName(c, "app.ultimate.alfie.ChatActivity")) }, onClose = ::let)
    else Finder(code, torch, said, saved != null, ::use, onTorch = { camera.enableTorch(!torch) },
        onFlip = { camera.cameraSelector = if (camera.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA },
        onShoot = { snap(c, camera) { u -> saved = u; said = if (u != null) "Saved" else "That photo couldn't be saved" } },
        onHold = { app.ultimate.orb.Fresh.did(c, "lens"); hold(c, camera) { pic -> if (pic != null) { held = pic; mind?.wakeEyes(c) } else said = "The camera didn't answer. Try again" } },
        onLast = { saved?.let { u -> runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.orSay(c) } }, onExit)
}

/** An ordinary photo, full size, into the gallery. */
private fun snap(c: Context, camera: LifecycleCameraController, then: (Uri?) -> Unit) {
    val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(System.currentTimeMillis())}"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Ultimate") }
    camera.takePicture(ImageCapture.OutputFileOptions.Builder(c.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v).build(), c.mainExecutor, object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(r: ImageCapture.OutputFileResults) = then(r.savedUri)
        override fun onError(e: ImageCaptureException) = then(null)
    })
}

/** One picture to work with, not saved anywhere: upright and no larger than the brain can use. */
private fun hold(c: Context, camera: LifecycleCameraController, then: (Bitmap?) -> Unit) = camera.takePicture(c.mainExecutor, object : ImageCapture.OnImageCapturedCallback() {
    override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) = then(runCatching { image.use { i -> val raw = i.toBitmap(); val s = (1280f / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postScale(s, s); postRotate(i.imageInfo.rotationDegrees.toFloat()) }, true) } }.getOrNull())
    override fun onError(e: ImageCaptureException) = then(null)
})

/** Every one of these opens Android's own screen, where you still decide. */
private fun doOffer(c: Context, o: Offer) { when (o) {
    is Offer.Wifi -> if (Build.VERSION.SDK_INT >= 30) c.startActivity(Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(WifiNetworkSuggestion.Builder().setSsid(o.name).apply { o.pass?.let(::setWpa2Passphrase) }.build())))
        else { o.pass?.let { copy(c, it) }; c.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
    is Offer.Link -> c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(o.url)).addCategory(Intent.CATEGORY_BROWSABLE))
    is Offer.Call -> c.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", o.number, null)))
    is Offer.Mail -> c.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", o.to, null)))
    is Offer.Date -> { val z = ZoneId.systemDefault(); val from = (o.time?.let { o.day.atTime(it) } ?: o.day.atStartOfDay()).atZone(if (o.time == null) ZoneId.of("UTC") else z).toInstant().toEpochMilli()
        c.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, o.title).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, from + if (o.time == null) 86_400_000L else 3_600_000L).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, o.time == null)) }
    is Offer.Copy -> copy(c, o.text)
} }
private fun copy(c: Context, t: String) { c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Text", t)); if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(c, "Copied", android.widget.Toast.LENGTH_SHORT).show() }

@Composable
private fun NeedCamera(onAsk: () -> Unit, onExit: () -> Unit) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text("The camera runs only while this is on your screen.", color = Color.White, textAlign = TextAlign.Center); Button(onAsk) { Text("Allow the camera") }; TextButton(onExit) { Text("Not now") }
}

private val Shade = Color.Black.copy(alpha = 0.55f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferRow(offers: List<Offer>, onOffer: (Offer) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { offers.forEach { o -> Button({ onOffer(o) }) { Text(o.label, maxLines = 1) } } }

@Composable
internal fun Finder(code: List<Offer>, torch: Boolean, said: String?, last: Boolean, onOffer: (Offer) -> Unit, onTorch: () -> Unit, onFlip: () -> Unit, onShoot: () -> Unit, onHold: () -> Unit, onLast: () -> Unit, onExit: () -> Unit) = Box(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
    val c = LocalContext.current; val name by Called.flow.collectAsState()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        IconButton(onExit, Modifier.background(Shade, CircleShape)) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
        IconButton(onTorch, Modifier.background(Shade, CircleShape)) { Icon(if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, if (torch) "Turn the light off" else "Turn the light on", tint = Color.White) }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        AnimatedVisibility(code.isNotEmpty()) { OfferRow(code, onOffer) }
        said?.let { Text(it, Modifier.clip(RoundedCornerShape(18.dp)).background(Shade).then(if (last && it == "Saved") Modifier.clickable(onClick = onLast) else Modifier).padding(16.dp, 10.dp), color = Color.White) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton(onFlip, Modifier.size(56.dp).background(Shade, CircleShape)) { Icon(Icons.Rounded.Cameraswitch, "Other camera", tint = Color.White) }
            Box(Modifier.size(80.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).clip(CircleShape).background(Color.White).clickable(onClickLabel = "Take a photo", onClick = onShoot).semantics { contentDescription = "Take a photo" })
            // His face is the button: tap him and he looks at what you see.
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Shade).clickable(onClick = onHold).padding(12.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { val look = Buddy.look(c); BuddyFace(if (look == BuddyLook.Plain) BuddyLook.Dots else look, Mood.Curious, Modifier.size(56.dp)); Text("Ask $name", color = Color.White, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeldPage(picture: Bitmap, s: Held, ready: Boolean, onAsk: (String) -> Unit, onRead: () -> Unit, onKeep: (String) -> Unit, onOffer: (Offer) -> Unit, onBrain: () -> Unit, onClose: () -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black)) {
    var keeping by remember { mutableStateOf(false) }; var text by remember { mutableStateOf("") }; val name by Called.flow.collectAsState()
    // From the very top and as wide as the screen, so his panel covers the end of it and not the middle.
    val wide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    // On a tall screen it ends above the panel: a soft, darker copy goes on behind.
    Image(picture.asImageBitmap(), null, Modifier.fillMaxSize().blur(36.dp), contentScale = ContentScale.Crop, alpha = 0.45f)
    Image(picture.asImageBitmap(), "The picture you're asking about", Modifier.fillMaxSize(), alignment = if (wide) Alignment.Center else Alignment.TopCenter, contentScale = if (wide) ContentScale.Fit else ContentScale.FillWidth)
    IconButton(onClose, Modifier.systemBarsPadding().padding(16.dp).background(Shade, CircleShape)) { Icon(Icons.Rounded.Close, "Back to the camera", tint = Color.White) }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)).navigationBarsPadding().padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            val c = LocalContext.current; val look = remember { Buddy.look(c).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it } }
            // He drops in from the picture and lands beside what he says.
            val hop = remember { Animatable(-90f) }; LaunchedEffect(Unit) { hop.animateTo(0f, spring(0.45f, 260f)) }
            BuddyFace(look, if (s.busy) Mood.Thinking else if (s.said != null) Mood.Happy else Mood.Curious, Modifier.size(48.dp).graphicsLayer { translationY = hop.value.dp.toPx() })
            Column(Modifier.weight(1f).align(Alignment.CenterVertically).heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { Text(s.said ?: if (s.busy) "Looking\u2026" else if (ready) "What do you want to know?" else "Got it. What now?", color = MaterialTheme.colorScheme.onSurface) }
        }
        if (s.offers.isNotEmpty()) OfferRow(s.offers, onOffer)
        fun send() { val t = text.trim(); if (t.isEmpty()) return; if (keeping) onKeep(t) else onAsk(t); text = "" }
        if (keeping || ready) OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth(), singleLine = true, enabled = !s.busy, shape = RoundedCornerShape(26.dp), placeholder = { Text(if (keeping) "What is it? Like: charger behind the couch" else "Ask about it") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }))
        if (!s.busy) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (keeping) { Button(::send, enabled = text.isNotBlank()) { Text("Remember it") }; TextButton({ keeping = false; text = "" }) { Text("Cancel") } }
            else { if (ready) { OutlinedButton({ onAsk("What is this?") }) { Text("What is this?") }; OutlinedButton(onRead) { Text("Read it") } } else OutlinedButton(onBrain) { Text("Give $name a brain to ask about it") }; OutlinedButton({ keeping = true; text = "" }) { Text("Remember where this is") } }
        }
        if (ready && s.said != null && !s.busy) Text("He can be wrong. Check anything that matters.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One thing you showed him, found again. */
@Composable
private fun SpotPage(s: Spot, onExit: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val c = LocalContext.current; val pic = remember { BitmapFactory.decodeFile(Spots.picture(c, s).path)?.asImageBitmap() }
    if (pic != null) Image(pic, s.what, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Shade).navigationBarsPadding().padding(24.dp), Arrangement.spacedBy(8.dp)) {
        Text(s.what.replaceFirstChar { it.uppercase() }, color = Color.White, style = MaterialTheme.typography.titleLarge); Text(android.text.format.DateUtils.getRelativeDateTimeString(c, s.at, 60_000L, 604_800_000L, 0).toString(), color = Color.White)
        Row { Button(onExit) { Text("Found it") }; TextButton({ Spots.remove(c, s); onExit() }) { Text("Forget this") } }
    }
}

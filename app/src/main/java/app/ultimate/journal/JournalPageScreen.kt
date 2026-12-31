package app.ultimate.journal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.keeps.KeepArt
import app.ultimate.keeps.Keepsake
import app.ultimate.orb.Fresh
import app.ultimate.voice.VoiceEar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One page while it is open. Every change is written down as you go; there is no Save to forget. */
internal class Draft(private val store: JournalStore, start: JournalPage) {
    private var kept = start
    /** True when what you see is what is written. */
    @Synchronized fun save(now: JournalPage): Boolean { val p = now.copy(id = kept.id, edited = kept.edited)
        if (p == kept) return true; if (p.id == 0L && p.blank) return true
        kept = store.put(p) ?: return false; return true }
    /** On the way out. A page left with nothing on it goes. */
    @Synchronized fun leave(now: JournalPage): Boolean = if (now.blank) { if (kept.id != 0L) store.remove(kept.id); true } else save(now)
    val page: JournalPage @Synchronized get() = kept
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageScreen(store: JournalStore, start: JournalPage, today: LocalDate, zone: ZoneId, live: Boolean, facts: suspend (LocalDate) -> List<String>, onBack: () -> Unit, onDelete: (JournalPage) -> Unit, door: InnerDoor? = null, checks: List<app.ultimate.health.JournalEntry> = emptyList(), about: app.ultimate.health.ChakraCenter? = null) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val draft = remember { Draft(store, start) }; val began = start.id == 0L
    var v by remember { mutableStateOf(TextFieldValue(start.text, TextRange(start.text.length))) }; var feel by remember { mutableStateOf(start.mood) }; var pics by remember { mutableStateOf(start.photos) }; var star by remember { mutableStateOf(start.star) }
    var writing by remember { mutableStateOf(began || start.text.isBlank()) }; var turn by remember { mutableIntStateOf(0) }; var say by remember { mutableStateOf<String?>(null) }; var big by remember { mutableStateOf<String?>(null) }; var gone by remember { mutableStateOf(false) }
    var centers by rememberSaveable { mutableStateOf(false) }; var center by remember { mutableStateOf(about) }; var told by remember { mutableStateOf(start.mood) }
    /** Its mood goes to the rest of the app once the page has a number. */
    fun tell() { val p = draft.page; if (p.id != 0L && p.mood != told) { told = p.mood; door?.mood(p, zone) } }
    val day = start.day(zone); val focus = remember { FocusRequester() }
    fun now() = start.copy(text = v.text, mood = feel, photos = pics, star = star)
    fun put(t: String, at: Int = t.length) { v = TextFieldValue(t, TextRange(at)) }
    /** On a line of its own, at the end. */
    fun add(l: String) { val t = v.text.trimEnd(); put(if (t.isEmpty()) l else "$t\n$l") }
    fun leave() { if (!gone) { if (!draft.leave(now())) { say = FULL; return }; if (!now().blank) tell() else if (told != null) door?.gone(start.copy(id = draft.page.id)); if (draft.page.id != 0L) Fresh.did(c, "journal") }; onBack() }
    LaunchedEffect(v.text, feel, pics, star) { delay(500); if (!gone && !withContext(Dispatchers.IO) { draft.save(now()) }) say = FULL else if (!gone) tell() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!gone) draft.save(now()) }
    BackHandler { if (big != null) big = null else leave() }

    // ---- talking
    var ear by remember { mutableStateOf<VoiceEar?>(null) }; var part by remember { mutableStateOf("") }; var level by remember { mutableFloatStateOf(0f) }
    fun hush() { ear?.cancel(); if (part.isNotBlank()) add(part.replaceFirstChar { it.uppercase() }); ear = null; part = ""; level = 0f }
    fun listen(again: Int = 0) { part = ""; ear = VoiceEar(c, { level = it }, { part = it }) { r -> part = ""; when (r) {
        is VoiceEar.Result.Heard -> { val s = r.text.trim().replaceFirstChar { it.uppercase() }; val t = v.text.trimEnd(); put(if (t.isEmpty()) s else if (t.last() in ".!?") "$t $s" else if (t.last() == '\n') t + s else "$t. $s"); if (ear != null) listen() }
        // A pause to think isn't the end; two of them are.
        VoiceEar.Result.Nothing -> if (ear != null && again < 2) listen(again + 1) else { ear = null }
        VoiceEar.Result.Again -> if (again < 2) listen(again + 1) else { ear = null; say = "This phone couldn't make out the words" }
        is VoiceEar.Result.Failed -> { ear = null; say = r.why } } }.also { it.start(c.getSharedPreferences("voice", Context.MODE_PRIVATE).getBoolean("typing", false)) } }
    DisposableEffect(Unit) { onDispose { ear?.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hush() }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else say = "I need the microphone to write down what you say" }
    fun talk() { if (ear != null) hush() else if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { writing = true; listen() } else mic.launch(Manifest.permission.RECORD_AUDIO) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { l -> scope.launch { val got = l.map { store.addPhoto(c, it) }; pics = pics + got.filterNotNull(); if (null in got) say = "Some photos couldn't be added" } }

    // ---- what the phone knows about that day
    var known by remember { mutableStateOf<List<String>?>(null) }; var asking by remember { mutableStateOf(false) }
    fun mine() { if (known != null) { known = null; return }; asking = true; scope.launch { known = runCatching { facts(day) }.getOrDefault(emptyList()); asking = false } }

    Column(Modifier.fillMaxSize().background(NIGHT).imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // The sky as it really was at that minute.
            Box(Modifier.fillMaxWidth().height(if (writing) 150.dp else 210.dp).animateContentSize()) {
                KeepArt(remember(start.at) { Keepsake(start.at) }, Modifier.fillMaxSize(), live, orb = -1f)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, NIGHT))))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp)) {
                    IconButton(::leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }; Spacer(Modifier.weight(1f))
                    IconButton({ star = !star }) { Icon(if (star) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (star) "Starred" else "Star it", tint = if (star) MOOD[2] else Color.White) }
                    if (!began) IconButton({ hush(); draft.save(now()); gone = true; onDelete(draft.page) }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color.White) }
                    if (writing && v.text.isNotBlank()) IconButton({ hush(); writing = false }) { Icon(Icons.Rounded.Check, "Done", tint = Color.White) } else if (!writing) IconButton({ writing = true }) { Icon(Icons.Rounded.Edit, "Edit", tint = Color.White) }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp, 6.dp)) { Text(Journal.ago(day, today), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOfNotNull(DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(java.time.Instant.ofEpochMilli(start.at).atZone(zone)).takeIf { !began || day == today }, start.place.ifBlank { null }).joinToString(" \u00b7 "), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp) }
            }
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (writing) Moods(feel) { feel = if (feel == it) null else it } else feel?.let { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).clip(CircleShape).background(mood(it))); Text("  " + Journal.MOODS[it - 1], color = SOFT, fontSize = 14.sp) } }
                if (start.voice.isNotEmpty()) HearIt(store.voice(start.voice))
                if (pics.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) { pics.forEach { n -> key(n) { Box { Photo(store, n, 700, Modifier.height(if (pics.size == 1) 230.dp else 190.dp).widthIn(min = 120.dp, max = (LocalConfiguration.current.screenWidthDp - 40).dp.coerceAtMost(if (pics.size == 1) 400.dp else 300.dp)).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "See it big") { big = n })
                    if (writing) IconButton({ pics = pics - n }, Modifier.align(Alignment.TopEnd)) { Icon(Icons.Rounded.Close, "Take this photo off the page", tint = Color.White, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(5.dp).size(16.dp)) } } } } }
                if (writing) {
                    val ask = center?.let { Inner.question(it, day, turn) } ?: Journal.question(day, turn)
                    BasicTextField(v, { n -> v = Journal.entered(v.text, n.text, n.selection.start)?.let { (t, at) -> TextFieldValue(t, TextRange(at)) } ?: n }, Modifier.fillMaxWidth().heightIn(min = 220.dp).focusRequester(focus).semantics { contentDescription = "Your page" }, textStyle = TextStyle(color = Color.White, fontSize = 18.sp, lineHeight = 28.sp), cursorBrush = SolidColor(GLOW),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), visualTransformation = LOOKS, decorationBox = { inner -> Box { if (v.text.isEmpty() && part.isEmpty()) Text(ask, color = SOFT.copy(alpha = 0.5f), fontSize = 18.sp, lineHeight = 28.sp); inner() } })
                    if (began) LaunchedEffect(Unit) { delay(350); if (live && v.text.isEmpty()) runCatching { focus.requestFocus() } }
                    if (v.text.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Answer this", icon = Icons.Rounded.QuestionAnswer) { put("## $ask\n") }; Pill("Another question", icon = Icons.Rounded.Refresh) { turn++ } }
                } else Words(v.text, { put(Journal.tick(v.text, it)) }) { writing = true }
                if (part.isNotEmpty()) Text(part, color = GLOW, fontSize = 18.sp, lineHeight = 28.sp)
                if (centers && door != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PAPER).padding(12.dp)) {
                    if (door.locked) Pill("Your check-ins are locked. Unlock", icon = Icons.Rounded.Lock) { door.unlock() } else SevenLights(remember(checks, day) { app.ultimate.health.ChakraEngine.computeDay(checks, day.toEpochDay()).mapNotNull { r -> r.level?.let { r.center to it } }.toMap() }, center, { Inner.question(it, day, turn) }, { x, n -> door.rate(day, x, n) }) { x -> center = x; writing = true; if (v.text.isNotBlank()) add("\n## ${Inner.question(x, day, turn)}\n") else put("## ${Inner.question(x, day, turn)}\n"); centers = false } }
                known?.let { l -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PAPER).padding(16.dp)) {
                    if (l.isEmpty()) Text("Your phone kept nothing about this day that it can tell.", color = SOFT, fontSize = 14.sp) else {
                        Text("Tap what you want to keep", color = SOFT, fontSize = 13.sp)
                        l.forEach { f -> val has = f in v.text; Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !has, role = Role.Button) { writing = true; add("- $f") }, verticalAlignment = Alignment.CenterVertically) { Icon(if (has) Icons.Rounded.Check else Icons.Rounded.Add, null, tint = if (has) GLOW else SOFT, modifier = Modifier.size(18.dp)); Text(f, color = if (has) SOFT else Color.White, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp)) } } } } }
                say?.let { Text(it, color = MOOD[1], fontSize = 14.sp) }; Spacer(Modifier.height(30.dp))
            }
        }
        Row(Modifier.fillMaxWidth().background(PAPER).navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Bar(if (ear != null) Icons.Rounded.Stop else Icons.Rounded.Mic, if (ear != null) "Stop" else "Talk", ear != null, level) { say = null; talk() }
            Bar(Icons.Rounded.AutoAwesome, if (asking) "Looking\u2026" else "My day", known != null) { if (!asking) mine() }
            if (door != null) Bar(Icons.Rounded.SelfImprovement, "Centers", centers) { centers = !centers }
            Bar(Icons.Rounded.AddPhotoAlternate, "Photo") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            fun mark(w: String) { writing = true; Journal.mark(v.text, v.selection.start, w).let { (t, at) -> put(t, at) } }
            Bar(Icons.Rounded.Checklist, "To do") { mark("- [ ] ") }; Bar(Icons.Rounded.FormatListBulleted, "List") { mark("- ") }; Bar(Icons.Rounded.Title, "Title") { mark("## ") }
        }
    }
    big?.let { n -> Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Close") { big = null }, contentAlignment = Alignment.Center) { Photo(store, n, JournalStore.SIDE, Modifier.fillMaxSize(), ContentScale.Fit) } }
}

@Composable
private fun Bar(icon: ImageVector, label: String, on: Boolean = false, level: Float = 0f, onClick: () -> Unit) = Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).widthIn(min = 60.dp).heightIn(min = 52.dp).padding(8.dp, 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { if (on) Box(Modifier.size((26 + 10 * level).dp).clip(CircleShape).background(GLOW.copy(alpha = 0.22f + 0.3f * level))); Icon(icon, null, tint = if (on) GLOW else Color.White, modifier = Modifier.size(21.dp)) }
    Text(label, color = if (on) GLOW else SOFT, fontSize = 11.sp, maxLines = 1)
}

/** The page to read: lists as lists, boxes to tick, and a tap on the words to go on writing. */
@Composable
private fun Words(text: String, onTick: (Int) -> Unit, onEdit: () -> Unit) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
    Journal.blocks(text).forEach { b -> val t = said(b.text); when (b) {
        is Block.Head -> Text(t, color = Color.White, fontSize = if (b.level == 1) 26.sp else 21.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Edit", onClick = onEdit).padding(top = 6.dp))
        is Block.Todo -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { onTick(b.line) }, verticalAlignment = Alignment.CenterVertically) { Icon(if (b.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (b.done) "Done" else "To do", tint = if (b.done) GLOW else SOFT); Text(t, color = if (b.done) SOFT else Color.White, fontSize = 18.sp, textDecoration = if (b.done) TextDecoration.LineThrough else null, modifier = Modifier.padding(start = 12.dp)) }
        is Block.Dot, is Block.Num -> Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit", onClick = onEdit)) { Text(if (b is Block.Num) "${b.n}." else "\u2022", color = GLOW, fontSize = 18.sp, lineHeight = 28.sp, modifier = Modifier.width(26.dp)); Text(t, color = Color.White, fontSize = 18.sp, lineHeight = 28.sp) }
        is Block.Words -> Text(t, color = Color.White, fontSize = 18.sp, lineHeight = 28.sp, modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Edit", onClick = onEdit)) } }
}
private fun said(s: String): AnnotatedString = buildAnnotatedString { Journal.runs(s).forEach { r -> withStyle(SpanStyle(fontWeight = if (r.bold) FontWeight.Bold else null, fontStyle = if (r.slant) FontStyle.Italic else null, color = if (r.tag) GLOW else Color.Unspecified)) { append(r.text) } } }

/** The marks look like what they mean while you write; not a letter is changed. */
private val BOLD = Regex("\\*\\*\\S(?:.*?\\S)?\\*\\*"); private val TITLE = Regex("(?m)^#{1,3} .+$"); private val BOX = Regex("(?m)^\\s*(?:[-*] \\[[ xX]]|[-*\u2022]|\\d{1,3}[.)]) ")
private val LOOKS = VisualTransformation { t -> TransformedText(buildAnnotatedString { append(t.text); TITLE.findAll(t.text).forEach { addStyle(SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1) }; BOLD.findAll(t.text).forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1) }
    (Journal.TAG.findAll(t.text) + BOX.findAll(t.text)).forEach { addStyle(SpanStyle(color = GLOW), it.range.first, it.range.last + 1) } }, OffsetMapping.Identity) }

/** One of the journal's photos, no bigger in memory than it has to be. */
@Composable
internal fun Photo(store: JournalStore, name: String, side: Int, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    var b by remember(name, side) { mutableStateOf<Bitmap?>(null) }; LaunchedEffect(name, side) { b = withContext(Dispatchers.IO) { runCatching { val p = store.photo(name).path; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(p, o); var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= side) s *= 2; BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = s }) }.getOrNull() } }
    val x = b; if (x != null) Image(x.asImageBitmap(), "Photo", modifier, contentScale = scale) else Box(modifier.background(Color.White.copy(alpha = 0.06f)))
}

/** Plays a recording that belongs to a page. */
@Composable fun HearIt(f: java.io.File, modifier: Modifier = Modifier) { var player by remember(f) { mutableStateOf<android.media.MediaPlayer?>(null) }; var broken by remember(f) { mutableStateOf(!f.exists()) }
    fun stop() { player?.let { runCatching { it.release() } }; player = null }
    DisposableEffect(f) { onDispose { stop() } }; LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { stop() }
    if (broken) Text("The recording is gone", color = SOFT, fontSize = 14.sp)
    else app.ultimate.core.alive.OutlinedButton({ if (player != null) stop() else { val p = android.media.MediaPlayer(); runCatching { p.setDataSource(f.path); p.setOnCompletionListener { stop() }; p.prepare(); p.start(); player = p }.onFailure { p.release(); broken = true } } }, modifier) { Text(if (player != null) "Stop" else "Hear yourself") } }

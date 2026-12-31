package app.ultimate.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ultimate.alfie.LocalChat
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.LinearProgressIndicator
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.Slider
import app.ultimate.core.alive.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.util.UUID
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** What a photo of a meal becomes: the words for it, which you check. Pure. */
object FoodSeen {
    const val SELF = "You name the food in photos for a food diary."
    const val ASK = "List every food and drink you can see that someone would eat, one on each line, each starting with how much of it there is, like \"2 fried eggs\", \"1 slice of toast\", \"1 cup of rice\". " +
        "Plain everyday names, no brands. Include sauces, cheese and dressing you can see. Don't guess what is hidden, don't give calories and don't explain. If there is no food, write only NONE."

    /** The answer as one sentence for the table to read, or null when there was no food in it. */
    fun words(raw: String): String? {
        val l = raw.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)] +"), "").replace("**", "").replace(Regex("\\(.*?\\)"), "").trim().trimEnd('.', ',', ' ') }
            .filter { it.isNotEmpty() && it.length <= 60 && !it.endsWith(":") && it.split(' ').size <= 9 && !it.contains("calorie", true) }.map { it.replace(",", "").replaceFirstChar(Char::lowercase) }.distinct().take(10)
        return l.filterNot { it.equals("none", true) }.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}

/** The table, read once. Null in the small apps that don't carry it. */
object FoodTable {
    private var foods: Foods? = null; private var tried = false
    @Synchronized fun get(c: Context): Foods? { if (!tried) { tried = true; foods = runCatching { c.assets.open("foods.txt").bufferedReader().use { Foods(it.readLines().asSequence()) } }.getOrNull() }; return foods }
}

/** What you changed about one thing on the plate. */
internal data class Nudge(val food: Food? = null, val grams: Double? = null, val weighed: Boolean = false) {
    fun on(b: Bite): Bite { val g = grams ?: b.grams * (food?.let { it.usual / b.food.usual } ?: 1.0); val n = b.copy(food = food ?: b.food); return if (weighed) n.at(g) else if (grams != null) n.copy(grams = g, low = g * 0.8, high = g * 1.2, weighed = false) else n.copy(grams = g, low = b.low * g / b.grams, high = b.high * g / b.grams) }
}

/** Adding a meal: say it or photograph it, look at what was understood, nudge the amounts. */
@Composable
internal fun AddFood(usual: List<FoodEntry>, calories: Boolean, onDismiss: () -> Unit, onAdd: (FoodEntry) -> Unit, start: String = "", table: Foods? = null) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val focus = LocalFocusManager.current
    var meal by remember { mutableStateOf(FoodJournal.mealAt(LocalTime.now().hour)) }; var text by remember { mutableStateOf(start) }; var own by remember { mutableStateOf("") }
    val foods by produceState(table) { if (value == null) value = withContext(Dispatchers.IO) { FoodTable.get(c) } }
    var plate by remember { mutableStateOf(if (table != null && start.isNotBlank()) table.read(start) else null) }; val nudges = remember { mutableStateMapOf<String, Nudge>() }; var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text, foods) { val f = foods ?: return@LaunchedEffect; if (table == null) delay(250); plate = if (text.isBlank()) null else withContext(Dispatchers.Default) { f.read(text) } }
    var looking by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }; val brain = remember { LocalChat.engine?.takeIf { it.ready(c) } }
    val shot = remember { File(File(c.cacheDir, "exports").apply { mkdirs() }, "meal.jpg") }
    // The picture is made small for him, looked at, and deleted.
    fun see(from: Uri) { val b = brain ?: return; looking = true; said = null; scope.launch { val small = File(c.cacheDir, "meal-small.jpg")
        try { val ok = withContext(Dispatchers.IO) { runCatching { val p = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, from)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = maxOf(i.size.width, i.size.height) / 1024f; if (k > 1) d.setTargetSize((i.size.width / k).toInt().coerceAtLeast(1), (i.size.height / k).toInt().coerceAtLeast(1)) }; small.outputStream().use { p.compress(Bitmap.CompressFormat.JPEG, 88, it) }; p.recycle() }.isSuccess }
            val w = if (ok) b.foods(c, small.path)?.let(FoodSeen::words) else null
            if (w == null) said = if (ok) "I couldn't find food in that one. Tell me what it was?" else "That picture didn't open." else { text = listOf(text.trim().trimEnd(','), w).filter { it.isNotEmpty() }.joinToString(", "); said = "That's what I see. Fix anything I got wrong: I can't see oil, butter or sugar inside." }
        } finally { small.delete(); shot.delete(); looking = false } } }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) see(uri(c, shot)) else shot.delete() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::see) }
    fun shoot() { runCatching { take.launch(uri(c, shot)) }.onFailure { said = "No camera app answered." } }
    val may = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) shoot() else said = "Without the camera you can still choose a picture or just say it." }
    val bites = plate?.bites.orEmpty().map { b -> nudges[b.asked]?.on(b) ?: b }; val all = Plate(bites, plate?.unknown.orEmpty()); val number = own.toIntOrNull()
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("What did you have?", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); TextButton(onDismiss) { Text("Close") } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FoodJournal.MEALS.forEach { m -> FilterChip(meal == m, { meal = m }, { Text(m) }) } }
            OutlinedTextField(text, { text = it.take(400) }, Modifier.fillMaxWidth(), placeholder = { Text("Two eggs, toast with butter and a coffee") }, minLines = 2, maxLines = 5, enabled = !looking, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() })
            if (brain != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton({ focus.clearFocus(); if (c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot() else may.launch(Manifest.permission.CAMERA) }, enabled = !looking) { Text("Take a photo") }; TextButton({ focus.clearFocus(); pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !looking) { Text("Choose one") } }
            if (looking) { Text("Having a look…", style = MaterialTheme.typography.bodyMedium); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            said?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (text.isBlank() && usual.isNotEmpty()) { Text("Again?", style = MaterialTheme.typography.titleSmall); usual.forEach { u -> OutlinedButton({ onAdd(u.copy(id = UUID.randomUUID().toString(), at = System.currentTimeMillis(), meal = meal)) }, Modifier.fillMaxWidth()) { Text(u.text + if (calories) u.kcal?.let { " · about $it" }.orEmpty() else "", maxLines = 2) } } }
            bites.forEachIndexed { i, b -> val base = plate!!.bites[i]; BiteRow(b, base, calories, open == b.asked, all.ask?.asked == b.asked, { open = if (open == b.asked) null else b.asked }, { nudges[b.asked] = it }, { nudges[b.asked] ?: Nudge() }, { foods?.find(b.asked, 6).orEmpty() }) }
            if (all.unknown.isNotEmpty()) Text("I don't know ${all.unknown.joinToString(" or ") { "“$it”" }}, so it isn't counted. Try a plainer name.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (calories && text.isNotBlank()) OutlinedTextField(own, { own = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(), label = { Text("I know the calories (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() })
            Spacer(Modifier.height(8.dp)) }
        if (calories && number == null && bites.isNotEmpty()) { val r = all.range; Text("About ${Plate.round(all.kcal)} calories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("Likely ${r.first} to ${r.last} · ${all.protein.roundToInt()} g protein · ${all.fiber.roundToInt()} g fiber", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Button({ val known = bites.isNotEmpty(); val r = if (known && number == null) all.range else null; onAdd(FoodEntry(UUID.randomUUID().toString(), 0, System.currentTimeMillis(), meal, text.trim(), number ?: if (known) Plate.round(all.kcal) else null, r?.first, r?.last, if (known) all.protein.roundToInt() else null)) }, Modifier.fillMaxWidth().padding(vertical = 12.dp), enabled = text.isNotBlank() && !looking) { Text("Add") } } } }
}

private fun uri(c: Context, f: File): Uri = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.files", f)

/** One thing on the plate. Tapped, it opens: how much, from a scale if you have one, and what else it could be. */
@Composable
private fun BiteRow(b: Bite, base: Bite, calories: Boolean, open: Boolean, ask: Boolean, onOpen: () -> Unit, onNudge: (Nudge) -> Unit, now: () -> Nudge, others: () -> List<Food>) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = if (open) "Close" else "Change", onClick = onOpen).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(b.food.shown, style = MaterialTheme.typography.titleSmall); Text("${if (b.weighed) "" else "about "}${b.grams.roundToInt()} g", style = MaterialTheme.typography.bodySmall, color = dim) }; if (calories) Text("${Plate.round(b.kcal)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (ask && !open) Text("This one changes the most. Tap to say how much.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        if (open) { Row(verticalAlignment = Alignment.CenterVertically) { Text("Less", style = MaterialTheme.typography.bodySmall, color = dim); Slider(log2(b.grams / base.grams).toFloat().coerceIn(-2f, 2f), { onNudge(now().copy(grams = base.grams * 2.0.pow(it.toDouble()), weighed = false)) }, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "How much ${b.food.shown}" }, valueRange = -2f..2f); Text("More", style = MaterialTheme.typography.bodySmall, color = dim) }
            var g by remember { mutableStateOf("") }; OutlinedTextField(g, { g = it.filter(Char::isDigit).take(4); g.toDoubleOrNull()?.takeIf { v -> v > 0 }?.let { v -> onNudge(now().copy(grams = v, weighed = true)) } }, Modifier.fillMaxWidth(), label = { Text("Grams, if you weighed it") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            val more = remember(b.asked) { others().distinctBy { it.shown } }; if (more.size > 1) { Text("Or is it", style = MaterialTheme.typography.bodySmall, color = dim); more.forEach { f -> FilterChip(f.shown == b.food.shown, { onNudge(Nudge(food = f)) }, { Text(f.shown) }) } } } }
}

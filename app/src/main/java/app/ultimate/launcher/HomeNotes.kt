package app.ultimate.launcher

import app.ultimate.core.orSay
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.motionOn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One note written on the home screen. [at] is when it was last changed. */
data class HomeNote(val id: Long, val text: String, val at: Long) {
    /** Its first line with anything in it, for the dial and for search. */
    val title: String get() = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}

/**
 * The notes you write on the home screen, newest first. They live in one file inside the app's own storage: nothing else can read them, and
 * they are never sent anywhere. A file that can't be read is set aside, never overwritten.
 */
class HomeNotes internal constructor(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<HomeNote>> = _all

    @Synchronized fun add(text: String): HomeNote? {
        if (text.isBlank()) return null
        val now = clock()
        val n = HomeNote(maxOf(now, (_all.value.maxOfOrNull { it.id } ?: 0L) + 1), text.trimEnd(), now)
        return n.takeIf { put(listOf(n) + _all.value) }
    }

    /** Changes a note; one left with nothing in it goes. */
    @Synchronized fun edit(id: Long, text: String): Boolean {
        val was = _all.value.firstOrNull { it.id == id } ?: return false
        if (was.text == text.trimEnd()) return true
        val rest = _all.value - was
        return put(if (text.isBlank()) rest else listOf(was.copy(text = text.trimEnd(), at = clock())) + rest)
    }

    @Synchronized fun remove(id: Long): HomeNote? = _all.value.firstOrNull { it.id == id }?.takeIf { put(_all.value - it) }
    /** Undo of [remove]: back where it was in time. */
    @Synchronized fun restore(n: HomeNote) { if (_all.value.none { it.id == n.id }) put((_all.value + n).sortedByDescending { it.at }) }

    fun search(q: String): List<HomeNote> {
        val words = q.lowercase().split(' ').filter { it.isNotBlank() }
        return if (words.isEmpty()) emptyList() else _all.value.filter { n -> val t = n.text.lowercase(); words.all { it in t } }
    }

    private fun put(list: List<HomeNote>): Boolean = runCatching {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(encode(list))
        check(tmp.renameTo(file))
        _all.value = list
    }.isSuccess

    private fun load(): List<HomeNote> {
        if (!file.exists()) return emptyList()
        return runCatching { decode(file.readText()) }.getOrElse { file.renameTo(File(file.path + ".unreadable-" + clock())); emptyList() }
    }

    companion object {
        @Volatile private var one: Pair<Context, HomeNotes>? = null
        fun get(context: Context): HomeNotes = synchronized(this) {
            val app = context.applicationContext
            one?.takeIf { it.first === app }?.second ?: HomeNotes(File(app.filesDir, "home_notes.json")).also { one = app to it }
        }

        /** A note picked in search, waiting for the home screen to open it. */
        val open = MutableStateFlow<Long?>(null)

        internal fun encode(list: List<HomeNote>): String = JSONArray().apply { list.forEach { put(JSONObject().put("id", it.id).put("at", it.at).put("text", it.text)) } }.toString()
        internal fun decode(text: String): List<HomeNote> = JSONArray(text).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { HomeNote(it.getLong("id"), it.getString("text"), it.getLong("at")) } } }
    }
}

/**
 * Your notes, over the home screen: a box to write in with the keyboard already up, and what you wrote before under it. It saves as you type,
 * and when you leave. [first]: a note to open straight away.
 */
@Composable
internal fun NotesPanel(notes: HomeNotes, first: Long?, onClose: () -> Unit) {
    val context = LocalContext.current
    val th = LocalLauncherTheme.current
    val ink = readableOnDark(th.a)
    val list by notes.all.collectAsState()
    var editing by remember { mutableStateOf(first?.takeIf { id -> notes.all.value.any { it.id == id } }) }
    var text by remember { mutableStateOf(notes.all.value.firstOrNull { it.id == editing }?.text.orEmpty()) }
    var gone by remember { mutableStateOf<HomeNote?>(null) }
    fun keep() { val id = editing; if (id != null) { if (text.isNotBlank()) notes.edit(id, text) } else editing = notes.add(text)?.id }
    fun done() { val id = editing; if (id != null && text.isBlank()) gone = notes.remove(id) else keep(); editing = null; text = "" }
    fun close() { done(); onClose() }
    BackHandler { if (editing != null) done() else close() }
    LaunchedEffect(text) { if (text.isNotBlank()) { delay(500); keep() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keep() }
    LaunchedEffect(gone) { if (gone != null) { delay(6_000); gone = null } }
    val motion = motionOn()
    val rise = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.78f, Spring.StiffnessMediumLow)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(180); runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        .graphicsLayer { translationY = (1f - rise.value) * size.height * 0.35f; alpha = (rise.value * 1.6f).coerceIn(0f, 1f) }
        .background(Color(0xFF0A0E14)).statusBarsPadding().imePadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Notes", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
                Text("Only on this phone. Search finds them.", color = Color(0xFF8B98A8), fontSize = 13.sp)
            }
            Key(Icons.Rounded.Close, "Close notes") { close() }
        }
        Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF141B24)).border(1.dp, ink.copy(alpha = 0.45f), RoundedCornerShape(22.dp)).padding(16.dp)) {
            BasicTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 84.dp, max = 240.dp).focusRequester(focus).semantics { contentDescription = "Write a note" },
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp, lineHeight = 24.sp), cursorBrush = SolidColor(ink),
                decorationBox = { inner -> Box { if (text.isEmpty()) Text("Write something…", color = Color(0xFF8B98A8), fontSize = 17.sp); inner() } })
            if (text.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing != null) "Saved as you type" else "", Modifier.weight(1f), color = Color(0xFF8B98A8), fontSize = 13.sp)
                Box(Modifier.clip(RoundedCornerShape(50)).background(ink).clickable { done() }.padding(horizontal = 22.dp, vertical = 12.dp)) { Text("Done", color = Color(0xFF0A0E14), fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            }
        }
        gone?.let { n ->
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1B2532)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Note deleted", Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
                Box(Modifier.clickable { notes.restore(n); gone = null }.padding(16.dp)) { Text("Undo", color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.filter { it.id != editing }, key = { it.id }) { n ->
                Row(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF111820))
                    .clickable(onClickLabel = "Edit this note") { done(); editing = n.id; text = n.text; runCatching { focus.requestFocus() } }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(n.text, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                        Text(remember(n.at) { android.text.format.DateUtils.getRelativeTimeSpanString(n.at, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString() },
                            color = Color(0xFF8B98A8), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    Key(Icons.Rounded.Share, "Share this note") {
                        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, n.text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context)
                    }
                    Key(Icons.Rounded.Delete, "Delete this note") { gone = notes.remove(n.id) }
                }
            }
        }
    }
}

@Composable
private fun Key(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color(0xFFB8C2CF), modifier = Modifier.size(22.dp)) }

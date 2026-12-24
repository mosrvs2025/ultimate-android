package app.ultimate.voice

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.launcher.AI_APPS

data class AiApp(val pkg: String, val label: String)

/** The AI apps you have, one tap away in the voice card. Which ones, and in which order, is yours to choose. */
object AiApps {
    private val names = Regex("\\b(claude|chatgpt|gemini|grok\\w*|perplexity|copilot|deepseek|meta ai|le chat|mistral|poe|kimi|qwen)\\b", RegexOption.IGNORE_CASE)
    private val known = AI_APPS.map { it.first }

    /** Of [apps], the ones that are an AI to talk to: known by their package or their name. */
    fun found(apps: List<AiApp>): List<AiApp> = apps.filter { it.pkg in known || names.containsMatchIn(it.label) }.distinctBy { it.pkg }
        .sortedWith(compareBy({ known.indexOf(it.pkg).let { i -> if (i < 0) known.size else i } }, { it.label.lowercase() }))

    /** Before you choose: the ones among your [favourites] in your own order, then the best known, four at most. */
    fun first(found: List<AiApp>, favourites: List<String>): List<String> =
        (favourites.filter { f -> found.any { it.pkg == f } } + found.map { it.pkg }.filter { it in known }).distinct().take(4)

    /** What to show: what was [chosen], without what is no longer on the phone. */
    fun row(found: List<AiApp>, chosen: List<String>?, favourites: List<String>): List<AiApp> = (chosen ?: first(found, favourites)).mapNotNull { p -> found.firstOrNull { it.pkg == p } }

    /** Tapped in settings: taken out, or put at the end. */
    fun toggle(shown: List<String>, pkg: String) = if (pkg in shown) shown - pkg else shown + pkg

    /** Null until you chose; an empty list is a choice too. */
    fun chosen(c: Context): List<String>? = c.getSharedPreferences("voice", Context.MODE_PRIVATE).getString("ais", null)?.split(',')?.filter(String::isNotBlank)
    fun choose(c: Context, pkgs: List<String>) = c.getSharedPreferences("voice", Context.MODE_PRIVATE).edit().putString("ais", pkgs.joinToString(",")).apply()

    /** Opens it, with [words] ready in it when it takes them. Nothing is sent until you send it there. */
    fun open(c: Context, pkg: String, words: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, words)
        val i = send.takeIf { words.isNotBlank() && c.packageManager.resolveActivity(it, 0) != null } ?: c.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

/** What the card needs for its row. [icon] is asked for off the main thread. */
class AiShelf(val found: List<AiApp>, val shown: List<AiApp>, val icon: suspend (String) -> ImageBitmap?, val onOpen: (AiApp) -> Unit, val onChoose: (List<String>) -> Unit)

private val Fg = Color(0xFFF3F6FB); private val Dim = Color(0xFFA9B4C4); private val Teal = Color(0xFF4DE0D0)

@Composable private fun Face(a: AiApp, shelf: AiShelf, size: Int) {
    var icon by remember(a.pkg) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(a.pkg) { icon = shelf.icon(a.pkg) }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
        icon?.let { Image(it, null, Modifier.size(size.dp)) } ?: Text(a.label.take(1), color = Fg, fontSize = (size * 0.45f).sp)
    }
}

/** The row under the helper: small and quiet while it listens, bigger with names when [strong], because the phone itself had no answer. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun AiRow(shelf: AiShelf, words: Boolean, strong: Boolean, onHold: () -> Unit) {
    if (shelf.shown.isEmpty()) return
    // Scrolls when you choose more than fit.
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(if (strong) 8.dp else 4.dp)) {
        shelf.shown.forEach { a ->
            Column(Modifier.widthIn(min = if (strong) 72.dp else 52.dp).clip(RoundedCornerShape(18.dp)).combinedClickable(onLongClickLabel = "Choose which", onLongClick = onHold) { shelf.onOpen(a) }
                .semantics(mergeDescendants = true) { contentDescription = (if (words) "Ask " else "Open ") + a.label; role = androidx.compose.ui.semantics.Role.Button }.padding(if (strong) 6.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Face(a, shelf, if (strong) 52 else 36)
                if (strong) Text(a.label, color = Fg, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 76.dp).clearAndSetSemantics {})
            }
        }
    }
}

/** In the card's settings: tap to put one in the row or take it out. The number is its place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun AiPicker(shelf: AiShelf) {
    if (shelf.found.isEmpty()) return
    val shown = shelf.shown.map { it.pkg }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Your AIs", color = Fg, fontSize = 17.sp)
        Text("Tap the ones you want under me, in the order you want them", color = Dim, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shelf.found.forEach { a ->
                val at = shown.indexOf(a.pkg); val on = at >= 0
                Column(Modifier.size(width = 78.dp, height = 88.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (on) 0.14f else 0.03f)).border(2.dp, if (on) Teal else Color.Transparent, RoundedCornerShape(18.dp))
                    .clickable { shelf.onChoose(AiApps.toggle(shown, a.pkg)) }.semantics(mergeDescendants = true) { selected = on }.padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box { Face(a, shelf, 44)
                        if (on) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Teal), contentAlignment = Alignment.Center) { Text("${at + 1}", color = Color(0xFF06201D), fontSize = 11.sp, lineHeight = 11.sp) } }
                    Text(a.label, color = if (on) Fg else Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
    }
}

package app.ultimate.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What you can do in the overview. */
internal class SpaceActs(val go: (String) -> Unit, val add: (String) -> Unit, val rename: (String, String) -> Unit, val comes: (String, Comes) -> Unit, val remove: (String) -> Unit, val close: () -> Unit)

private val dim = Color(0xFFB8C0CC)

/** Every home screen you have, on the sides of something you turn with your finger. Tap the one in front to step into it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpacesView(repo: LauncherRepo, apps: List<HomeApp>, favs: List<String>, settings: LauncherSettings, cards: CardData, book: SpaceBook, places: List<Pair<String, String>>, clock: (Int) -> String, motion: Boolean, acts: SpaceActs) {
    val ink = settings.ink; val all = book.all.ifEmpty { listOf(HomeSpace(SpaceMath.FIRST, "Home", emptyMap())) }; val more = all.size < SpaceMath.MOST
    val pager = rememberPagerState(all.indexOfFirst { it.id == book.now }.coerceAtLeast(0)) { all.size + if (more) 1 else 0 }
    var editing by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(Color(0xF7080B12)).clickable(onClickLabel = "Close", onClick = acts.close)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 20.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Your spaces", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
            Text(if (book.all.size < 2) "A space is a whole home screen of its own: its apps, its look, its widgets." else "Turn them with your finger. Tap one to step in.", color = dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                // As big as fits, with the sides of the next ones showing.
                val scale = minOf((maxHeight.value - 24f) / 760f, (maxWidth.value * 0.62f) / 360f).coerceIn(0.2f, 0.9f); val w = (360 * scale).dp; val h = (760 * scale).dp
                HorizontalPager(pager, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = (maxWidth - w) / 2), pageSize = PageSize.Fixed(w), beyondViewportPageCount = 1) { i ->
                    val s = all.getOrNull(i)
                    Box(Modifier.size(w, h).graphicsLayer {
                        // Sides of one solid thing: each turns away round the edge it shares with the one in front.
                        val off = (i - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(-1.6f, 1.6f)
                        if (motion) { cameraDistance = 14f * density; transformOrigin = TransformOrigin(if (off > 0f) 0f else 1f, 0.5f); rotationY = off * 52f }
                        alpha = 1f - 0.45f * kotlin.math.abs(off).coerceAtMost(1f)
                    }.clip(RoundedCornerShape(24.dp)).border(if (s?.id == book.now) 2.dp else 1.dp, if (s?.id == book.now) ink else dim.copy(alpha = 0.35f), RoundedCornerShape(24.dp))) {
                        if (s == null) NewSpace(ink) { editing = NEW }
                        else { val here = s.id == book.now
                            HomePreview(repo, apps, if (here) favs else remember(s, apps) { repo.favouritesOf(s.state) }, if (here) settings else remember(s) { repo.settingsOf(s.state) }, cards, emptyList(), scale, description = if (here) "${s.name}, where you are" else "Go to ${s.name}") { if (here) acts.close() else acts.go(s.id) } }
                    }
                }
            }
            val front = all.getOrNull(pager.currentPage)
            Text(front?.name ?: "New space", color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(top = 10.dp))
            Text(when { front == null -> "Starts as a copy of this home, without its widgets"; book.all.isEmpty() -> "The home you have now"; else -> SpaceMath.words(front.comes, clock) }, color = dim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (front == null) Chip("Make one", true, ink) { editing = NEW }
                else if (book.all.isNotEmpty()) { if (front.id != book.now) Chip("Step in", true, ink) { acts.go(front.id) }; Chip("Change", false, ink) { editing = front.id } }
                Chip("Close", false, ink, acts.close)
            }
        }
        editing?.let { id -> SpaceEdit(all.firstOrNull { it.id == id }, id == book.now, places, clock, ink, { n -> if (id == NEW) acts.add(n) else acts.rename(id, n); editing = null }, { acts.comes(id, it) }, { acts.remove(id); editing = null }) { editing = null } }
    }
}

private const val NEW = "+"

@Composable
private fun NewSpace(ink: Color, onClick: () -> Unit) = Box(Modifier.fillMaxSize().background(Color(0xFF111825)).clickable(onClick = onClick).semantics { contentDescription = "Make a new space" }, Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(56.dp), tint = ink) }

/** Name it, say when it comes, or take it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceEdit(s: HomeSpace?, here: Boolean, places: List<Pair<String, String>>, clock: (Int) -> String, ink: Color, onName: (String) -> Unit, onComes: (Comes) -> Unit, onRemove: () -> Unit, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    var name by remember { mutableStateOf(s?.name.orEmpty()) }; var sure by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClickLabel = "Close", onClick = onClose), Alignment.BottomCenter) {
        Column(Modifier.padding(12.dp).navigationBarsPadding().fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF141B24)).clickable(enabled = false) {}.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text(if (s == null) "What is it for?" else "Name", color = dim, fontSize = 14.sp)
            BasicTextField(name, { name = it.take(SpaceMath.NAME) }, singleLine = true, textStyle = TextStyle(Color.White, 20.sp), cursorBrush = SolidColor(ink),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x14FFFFFF)).padding(16.dp).semantics { contentDescription = "Name of the space" })
            if (s == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Work", "Evening", "Car", "Play", "Quiet").forEach { n -> Chip(n, n == name, ink) { name = n } } }
            else {
                Text("When does it come by itself?", color = dim, fontSize = 14.sp)
                val c = s.comes
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Never", c == Comes.Never, ink) { onComes(Comes.Never) }; Chip("In the car", c == Comes.Car, ink) { onComes(Comes.Car) }
                    Chip("At certain hours", c is Comes.Hours, ink) { if (c !is Comes.Hours) onComes(Comes.Hours(18 * 60, 23 * 60)) }
                    places.forEach { (id, label) -> Chip("At $label", c is Comes.At && c.place == id, ink) { onComes(Comes.At(id, label)) } }
                }
                if (c is Comes.Hours) { HourRow("From", c.from, clock, ink) { onComes(c.copy(from = it)) }; HourRow("To", c.to, clock, ink) { onComes(c.copy(to = it)) } }
                Text(if (c == Comes.Never) "It waits until you pick it." else "It comes once and says so, and you go back when that is over. If you pick another meanwhile, you stay there.", color = dim, fontSize = 13.sp, lineHeight = 18.sp)
                if (places.isEmpty()) Text("Name a place in Places and it can come there too.", color = dim, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(if (s == null) "Make it" else "Done", true, ink) { val n = SpaceMath.tidy(name); if (n.isNotEmpty()) onName(n) else if (s != null) onClose() }
                if (s != null && !here) Chip(if (sure) "Really remove it, and its widgets" else "Remove", false, ink) { if (sure) onRemove() else sure = true }
            }
        }
    }
}

@Composable
private fun HourRow(label: String, at: Int, clock: (Int) -> String, ink: Color, onPick: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), color = Color.White, fontSize = 15.sp); Chip("−", false, ink) { onPick((at - 30).mod(LivingLook.DAY)) }; Text(clock(at), color = Color.White, fontSize = 16.sp); Chip("+", false, ink) { onPick((at + 30).mod(LivingLook.DAY)) }
}

/** Which space you are in now, for a few seconds, with the way back. */
@Composable
internal fun SpaceToast(name: String, ink: Color, onBack: (() -> Unit)?, modifier: Modifier = Modifier) = Row(modifier.clip(RoundedCornerShape(50)).background(Color(0xF20A0E14)).border(1.dp, ink.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(start = 18.dp, end = if (onBack == null) 18.dp else 6.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(name, color = Color.White, fontSize = 14.sp); if (onBack != null) Chip("Back", false, ink, onBack)
}

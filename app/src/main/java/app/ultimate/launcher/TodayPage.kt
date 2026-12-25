package app.ultimate.launcher

import app.ultimate.core.orSay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** How a card on the home screen opens a page of Ultimate (the tool, and where in it). No-op where there is nothing to open (previews). */
internal val LocalOpenTool = compositionLocalOf<(String, String?) -> Unit> { { _, _ -> } }

/** What the cards have to show right now. */
internal val LocalCardData = compositionLocalOf { CardData() }

/**
 * The Today page, the first page of Desktop: Android widgets and Ultimate's own cards (your devices, battery, activity…) in one list, in
 * the order you put them. "Add" offers both kinds; "Edit" moves, resizes and removes. Nothing is added unless you pick it.
 */
@Composable
internal fun TodayPage(widgets: HomeWidgets, board: List<BoardItem>, onAddWidget: () -> Unit, modifier: Modifier = Modifier, overview: Boolean = false) {
    val look = LocalLook.current
    val preview = LocalHomePreview.current
    var editingHere by rememberSaveable { mutableStateOf(false) }
    val editing = editingHere || overview
    var adding by remember { mutableStateOf(false) }
    val mesh = HomeCards.meshHere
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), userScrollEnabled = !overview) {
        items(board, key = { it.key }) { item ->
            BoardItemView(item, widgets, page = 0, editing = editing, first = board.firstOrNull() == item, last = board.lastOrNull() == item)
        }
        item("today-actions") {
            if (board.isEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(look.fg.copy(alpha = 0.07f)).clickable { if (!preview) adding = true }.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Your Today page", color = look.fg, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                    Text("Put widgets and Ultimate cards here: your other devices, battery, activity, heart. Tap to add one.", color = look.dim, fontSize = 13.sp, fontFamily = look.face)
                }
            } else if (!overview) Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Pill(Icons.Rounded.Add, "Add") { if (!preview) adding = true }
                Pill(if (editing) Icons.Rounded.Check else Icons.Rounded.Edit, if (editing) "Done" else "Edit", lit = editing) { editingHere = !editingHere }
            }
        }
    }
    if (adding) AddChooser("Add to Today", HomeBoard.addableCards(board, mesh), search = HomeBoard.canAddSearch(board),
        onCard = { widgets.addCard(it); adding = false }, onSearch = { widgets.addSearch(0); adding = false },
        onWidget = { adding = false; widgets.addTo = 0; onAddWidget() }, onClose = { adding = false })
}

/** One thing on a Desktop page, drawn the same on Today and on the pages of apps; while [editing], with its bar to move, resize and remove it. */
@Composable
internal fun BoardItemView(item: BoardItem, widgets: HomeWidgets, page: Int, editing: Boolean, first: Boolean, last: Boolean) {
    val look = LocalLook.current
    val preview = LocalHomePreview.current
    val open = LocalOpenTool.current
    val data = LocalCardData.current
    // The edit bar lies over the item rather than above it, so editing never changes how much room the page's apps have.
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        when (item) {
            is BoardItem.Card -> if (item.card != HomeCard.Devices || HomeCards.meshHere) HomeCardView(item.card, data, data.at, if (editing) { _, _ -> } else open)
            is BoardItem.Widget -> Box(Modifier.fillMaxWidth().height(item.heightDp.dp).clip(RoundedCornerShape(24.dp))) {
                if (preview) Box(Modifier.fillMaxSize().background(look.fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Text("Widget", color = look.dim, fontSize = 12.sp) }
                else WidgetView(widgets, PlacedWidget(item.id, item.heightDp))
            }
            BoardItem.Search -> SearchBarItem(enabled = !editing)
        }
        if (editing && !preview) Box(Modifier.align(Alignment.TopCenter).padding(4.dp)) { EditBar(item, widgets, page, first, last) }
    }
}

@Composable
private fun EditBar(item: BoardItem, widgets: HomeWidgets, page: Int, first: Boolean, last: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    val name = when (item) {
        is BoardItem.Card -> item.card.label
        BoardItem.Search -> "Search bar"
        is BoardItem.Widget -> remember(item.id) { widgets.info(item.id)?.let { runCatching { it.loadLabel(context.packageManager) }.getOrNull() } ?: "Widget" }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xE6101620)).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = Color.White, fontSize = 14.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (!first) SmallButton(Icons.Rounded.KeyboardArrowUp, "Move $name up") { widgets.moveItem(item, -1, page) }
        if (!last) SmallButton(Icons.Rounded.KeyboardArrowDown, "Move $name down") { widgets.moveItem(item, 1, page) }
        if (item is BoardItem.Widget) {
            SmallButton(Icons.Rounded.UnfoldLess, "Make $name shorter") { widgets.resize(item.id, -40) }
            SmallButton(Icons.Rounded.UnfoldMore, "Make $name taller") { widgets.resize(item.id, 40) }
        }
        SmallButton(Icons.Rounded.Close, "Remove $name") { widgets.removeItem(item, page) }
    }
}

@Composable
private fun SmallButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Pill(icon: ImageVector, text: String, lit: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    Row(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (lit) th.a.copy(alpha = 0.3f) else look.fg.copy(alpha = 0.08f)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = look.fg.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        Text(text, color = look.fg.copy(alpha = 0.9f), fontSize = 14.sp, fontFamily = look.face)
    }
}

/** What can go on a page: Ultimate's cards not already there, a search bar, then any app's widget. */
@Composable
internal fun AddChooser(title: String, cards: List<HomeCard>, search: Boolean, onCard: (HomeCard) -> Unit, onSearch: () -> Unit, onWidget: () -> Unit, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    androidx.compose.ui.window.Dialog(onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xF2141A22)).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            Row(Modifier.fillMaxWidth().clickable(onClick = onWidget).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Widgets, null, tint = Color.White)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("A widget from an app", color = Color.White, fontSize = 16.sp)
                    Text("Clock, weather, calendar, music… whatever your apps offer", color = Color(0xFFB8C0CC), fontSize = 13.sp)
                }
            }
            if (search) Row(Modifier.fillMaxWidth().clickable(onClick = onSearch).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = Color.White)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Search bar", color = Color.White, fontSize = 16.sp)
                    Text("Find any app from here; the mic lets you say it", color = Color(0xFFB8C0CC), fontSize = 13.sp)
                }
            }
            if (cards.isNotEmpty()) Text("Ultimate cards", color = Color(0xFFB8C0CC), fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp))
            cards.forEach { c ->
                Column(Modifier.fillMaxWidth().clickable { onCard(c) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(c.label, color = Color.White, fontSize = 16.sp)
                    Text(c.sub, color = Color(0xFFB8C0CC), fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * The search bar you can put on any page: tap it and the A–Z drawer comes up with the keyboard ready; the mic asks the phone's own
 * voice typing (only shown when the phone has one) and searches for what you said. Nothing is listened to until the mic is tapped.
 */
@Composable
internal fun SearchBarItem(enabled: Boolean) {
    val look = LocalLook.current
    val preview = LocalHomePreview.current
    val drawer = LocalDrawer.current
    val context = LocalContext.current
    val speech = remember { android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say an app") }
    val canSpeak = remember { !preview && runCatching { speech.resolveActivity(context.packageManager) != null }.getOrDefault(false) }
    val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == android.app.Activity.RESULT_OK && !said.isNullOrBlank()) drawer.search(said, keyboard = false)
    }
    Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.12f))
        .clickable(enabled = enabled && !preview, onClickLabel = "Search or ask") { drawer.search("", keyboard = true) }.padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search, null, tint = look.dim)
        Text("Search or ask", color = look.dim, fontSize = 16.sp, fontFamily = look.face, modifier = Modifier.weight(1f).padding(start = 12.dp))
        if (canSpeak) Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = "Say an app") { runCatching { listen.launch(speech) }.orSay(context) }
            .semantics { contentDescription = "Search by voice" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Mic, null, tint = look.fg.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
        }
    }
}

package app.ultimate.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** True while a home style is drawn small (the style picker, settings previews): real widgets are drawn as placeholders there. */
internal val LocalHomePreview = compositionLocalOf { false }

/** One widget on the home screen: Android's id for it and how tall it is drawn. */
data class PlacedWidget(val id: Int, val heightDp: Int)

/**
 * Android app widgets on the Desktop home style, hosted the way every launcher does (an [AppWidgetHost]). A widget is only ever added
 * when you pick one; Android asks you before an app's widget is allowed the first time. Which widgets are placed, and how tall, is kept
 * on the phone.
 */
class HomeWidgets private constructor(context: Context) {
    private val app = context.applicationContext
    private val who = People.who(app)
    val manager: AppWidgetManager? = runCatching { AppWidgetManager.getInstance(app) }.getOrNull()
    val host = AppWidgetHost(app, HOST_ID)
    private val prefs = app.getSharedPreferences(PeopleMath.file("launcher_widgets", who), Context.MODE_PRIVATE)
    private val _placed = MutableStateFlow(decode(prefs.getString("placed", null)))
    val placed: StateFlow<List<PlacedWidget>> = _placed

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager?.getAppWidgetInfo(id) }.getOrNull()

    fun providers(): List<AppWidgetProviderInfo> = runCatching { manager?.installedProviders.orEmpty() }.getOrDefault(emptyList())

    /** Which Desktop page the next widget picked goes on: 0 is Today, 1 and on are the pages of apps. */
    var addTo = 0

    fun add(id: Int, heightDp: Int) {
        save(_placed.value.filter { it.id != id } + PlacedWidget(id, heightDp))
        val w = BoardItem.Widget(id, heightDp)
        if (addTo >= 1) saveDesk(DeskPages.edit(_desk.value, addTo) { HomeBoard.add(it, w) })
        else _board.value?.let { saveBoard(HomeBoard.add(it, w)) }
    }

    fun remove(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }; save(_placed.value.filter { it.id != id })
        _board.value?.let { saveBoard(HomeBoard.remove(it, BoardItem.Widget(id, 0).key)) }
        if (id in DeskPages.widgetIds(_desk.value)) saveDesk(DeskPages.dropWidget(_desk.value, id))
    }

    fun resize(id: Int, by: Int) {
        save(_placed.value.map { if (it.id == id) it.copy(heightDp = (it.heightDp + by).coerceIn(72, 420)) else it })
        _board.value?.let { saveBoard(HomeBoard.resize(it, id, by)) }
        if (id in DeskPages.widgetIds(_desk.value)) saveDesk(DeskPages.resizeWidget(_desk.value, id, by))
    }

    private val _desk = MutableStateFlow(DeskPages.decode(prefs.getString("desk", null)))
    /** The pages after Today: what sits on top of each, and which page Home opens. */
    val desk: StateFlow<Desk> = _desk

    private fun saveDesk(d: Desk) { _desk.value = d; prefs.edit().putString("desk", DeskPages.encode(d)).apply() }

    /** What sits on top of [page] (0 is Today). */
    fun boardOf(page: Int): List<BoardItem> = if (page == 0) _board.value.orEmpty() else DeskPages.boardOf(_desk.value, page)

    private fun editPage(page: Int, f: (List<BoardItem>) -> List<BoardItem>) {
        if (page == 0) saveBoard(f(_board.value.orEmpty())) else saveDesk(DeskPages.edit(_desk.value, page, f))
    }

    /** A new empty page after the [shown] pages of apps there are now; returns its number. */
    fun addPage(shown: Int): Int { val (d, n) = DeskPages.addPage(_desk.value, shown); saveDesk(d); return n }

    /** Takes a page of apps away, letting go of its widgets; its apps move on to the pages left. */
    fun removePage(page: Int) {
        DeskPages.boardOf(_desk.value, page).filterIsInstance<BoardItem.Widget>().forEach { w ->
            runCatching { host.deleteAppWidgetId(w.id) }; save(_placed.value.filter { it.id != w.id })
        }
        saveDesk(DeskPages.removePage(_desk.value, page))
    }

    /** Which page Home opens on ([Desk.AUTO] for Today when it has something, else the first page of apps). */
    fun setHome(page: Int) = saveDesk(_desk.value.copy(home = page))

    private val _board = MutableStateFlow(prefs.getString("board", null)?.let { HomeBoard.decode(it) })
    /** The Today page: widgets and cards in your order. Null until [seedBoard] sets it up the first time from what was already placed. */
    val board: StateFlow<List<BoardItem>?> = _board

    /** Sets the Today page up once, from the widgets already placed and the cards already switched on. */
    fun seedBoard(cards: Set<HomeCard>, mesh: Boolean) { if (_board.value == null) saveBoard(HomeBoard.initial(_placed.value, cards, mesh)) }

    fun addCard(card: HomeCard, page: Int = 0) = editPage(page) { HomeBoard.add(it, BoardItem.Card(card)) }

    fun addSearch(page: Int) = editPage(page) { HomeBoard.add(it, BoardItem.Search) }

    /** Takes a card, search bar or widget off a page (a widget is let go of, as with [remove]). */
    fun removeItem(item: BoardItem, page: Int = 0) = when (item) {
        is BoardItem.Widget -> remove(item.id)
        else -> editPage(page) { HomeBoard.remove(it, item.key) }
    }

    fun moveItem(item: BoardItem, by: Int, page: Int = 0) = editPage(page) { HomeBoard.move(it, item.key, by) }

    private fun saveBoard(l: List<BoardItem>) { _board.value = l; prefs.edit().putString("board", HomeBoard.encode(l)).apply() }

    fun move(id: Int, by: Int) {
        val l = _placed.value.toMutableList(); val i = l.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i)); save(l)
    }

    /** The widgets and pages as they are kept, for [HomePast]. "-" is a Today page nobody has seen yet. */
    internal fun pastState() = mapOf("placed" to write(_placed.value), "board" to (_board.value?.let { HomeBoard.encode(it) } ?: "-"), "desk" to DeskPages.encode(_desk.value))
    /** Puts them back. A widget taken off since then is gone, because Android let go of it; returns how many of those there are. */
    internal fun goBack(old: Map<String, String>): Int {
        val placed = decode(old["placed"] ?: return 0); val board = old["board"]?.takeIf { it != "-" }?.let { HomeBoard.decode(it) }; val desk = DeskPages.decode(old["desk"])
        val all = placed.map { it.id }.toSet() + board.orEmpty().filterIsInstance<BoardItem.Widget>().map { it.id } + DeskPages.widgetIds(desk); val gone = all.filter { info(it) == null }.toSet()
        save(placed.filter { it.id !in gone }); saveDesk(gone.fold(desk) { d, id -> DeskPages.dropWidget(d, id) })
        if (board != null) saveBoard(board.filterNot { it is BoardItem.Widget && it.id in gone }) else { _board.value = null; prefs.edit().remove("board").apply() }
        return gone.size
    }
    /** Widgets of a space that was taken away. */
    internal fun letGo(ids: Set<Int>) = ids.forEach { runCatching { host.deleteAppWidgetId(it) } }
    private fun write(l: List<PlacedWidget>) = l.joinToString(",") { "${it.id}:${it.heightDp}" }

    private fun save(l: List<PlacedWidget>) { _placed.value = l; prefs.edit().putString("placed", write(l)).apply() }

    companion object {
        const val HOST_ID = 0x0517
        private var one: HomeWidgets? = null
        /** Lets go of the widgets of somebody who is taken off the phone. */
        internal fun forget(c: Context, who: String) { val a = c.applicationContext
            val ids = decode(a.getSharedPreferences(PeopleMath.file("launcher_widgets", who), Context.MODE_PRIVATE).getString("placed", null)).map { it.id } + HomeSpaces(a, who).book.value.all.flatMap { SpaceMath.widgets(it.state) }
            ids.distinct().forEach { id -> runCatching { AppWidgetHost(a, HOST_ID).deleteAppWidgetId(id) } } }
        fun get(context: Context): HomeWidgets = synchronized(this) { one?.takeIf { it.app === context.applicationContext && it.who == People.who(context) } ?: HomeWidgets(context).also { one = it } }

        /** "12:180,14:96" back into widgets; anything unreadable is dropped. */
        fun decode(s: String?): List<PlacedWidget> = s.orEmpty().split(',').mapNotNull { part ->
            val (a, b) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val id = a.toIntOrNull() ?: return@mapNotNull null
            PlacedWidget(id, b.toIntOrNull()?.coerceIn(72, 420) ?: 160)
        }.distinctBy { it.id }
    }
}

/** The widgets placed on Desktop, each with a small ⋯ for moving, resizing and removing; and "Add a widget" when there are none. */
@Composable
internal fun WidgetStack(widgets: HomeWidgets, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val preview = LocalHomePreview.current
    val placed by widgets.placed.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        placed.forEach { w ->
            Box(Modifier.fillMaxWidth().height(w.heightDp.dp).clip(RoundedCornerShape(24.dp))) {
                if (preview) Box(Modifier.fillMaxSize().background(look.fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Text(widgets.info(w.id)?.let { runCatching { it.loadLabel(LocalContext.current.packageManager) }.getOrNull() } ?: "Widget", color = look.dim, fontSize = 12.sp)
                } else WidgetView(widgets, w)
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color(0x66000000)).clickable { menu = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MoreHoriz, "Widget options", tint = Color.White, modifier = Modifier.size(18.dp))
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Taller") }, { widgets.resize(w.id, 40); menu = false })
                        DropdownMenuItem({ Text("Shorter") }, { widgets.resize(w.id, -40); menu = false })
                        if (placed.firstOrNull() != w) DropdownMenuItem({ Text("Move up") }, { widgets.move(w.id, -1); menu = false })
                        if (placed.lastOrNull() != w) DropdownMenuItem({ Text("Move down") }, { widgets.move(w.id, 1); menu = false })
                        DropdownMenuItem({ Text("Add another widget") }, { menu = false; onAdd() })
                        DropdownMenuItem({ Text("Remove") }, { widgets.remove(w.id); menu = false })
                    }
                }
            }
        }
        if (placed.isEmpty()) Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(look.fg.copy(alpha = 0.08f)).clickable(onClick = onAdd).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Add, null, tint = look.fg.copy(alpha = 0.8f))
            Text("  Add a widget", color = look.fg.copy(alpha = 0.8f), fontSize = 15.sp, fontFamily = look.face)
        }
    }
}

@Composable
internal fun WidgetView(widgets: HomeWidgets, w: PlacedWidget) {
    val info = remember(w.id) { widgets.info(w.id) }
    val density = LocalDensity.current
    if (info == null) {
        // The app that made it was removed or the widget was withdrawn: say so instead of a blank box.
        Box(Modifier.fillMaxSize().background(Color(0x33000000)), contentAlignment = Alignment.Center) { Text("This widget is no longer available", color = Color.White, fontSize = 13.sp) }
        return
    }
    AndroidView(
        factory = { ctx -> widgets.host.createView(ctx, w.id, info).apply { setPadding(0, 0, 0, 0) } },
        modifier = Modifier.fillMaxSize(),
        update = { v ->
            v.post {
                val wDp = v.width / density.density; val hDp = v.height / density.density
                if (wDp > 0 && hDp > 0) runCatching {
                    if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(wDp, hDp)))
                    else @Suppress("DEPRECATION") v.updateAppWidgetSize(null, wDp.toInt(), hDp.toInt(), wDp.toInt(), hDp.toInt())
                }
            }
        },
    )
}

/**
 * Adding a widget: binds it (Android asks you the first time an app's widget is placed), opens the app's own setup if it has one, and
 * places it. Returns the function to call with the chosen widget.
 */
@Composable
internal fun rememberWidgetAdder(widgets: HomeWidgets): (AppWidgetProviderInfo) -> Unit {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var pending by rememberSaveable { mutableStateOf(-1) }
    fun place(id: Int) {
        val info = widgets.info(id)
        val asked = info?.let { (if (Build.VERSION.SDK_INT >= 31 && it.targetCellHeight > 0) it.targetCellHeight * 90 else (it.minHeight / density).toInt()) } ?: 160
        widgets.add(id, DesktopMath.widgetHeight(asked.toFloat(), context.resources.configuration.screenHeightDp.toFloat()).toInt())
        pending = -1
    }
    val configure = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pending
        if (id < 0) return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) place(id) else { runCatching { widgets.host.deleteAppWidgetId(id) }; pending = -1 }
    }
    fun afterBind(id: Int) {
        val info = widgets.info(id) ?: run { runCatching { widgets.host.deleteAppWidgetId(id) }; pending = -1; return }
        val setup = info.configure
        if (setup == null) { place(id); return }
        runCatching { configure.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(setup).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)) }
            .onFailure {
                // A setup screen other apps may not open directly: Android opens it on the host's behalf, and the widget is placed meanwhile.
                (context as? Activity)?.let { a -> runCatching { widgets.host.startAppWidgetConfigureActivityForResult(a, id, 0, 0x5157, null) } }
                place(id)
            }
    }
    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pending
        if (id < 0) return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) afterBind(id) else { runCatching { widgets.host.deleteAppWidgetId(id) }; pending = -1 }
    }
    return { info ->
        val id = widgets.host.allocateAppWidgetId()
        pending = id
        val allowed = runCatching { widgets.manager?.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) == true }.getOrDefault(false)
        if (allowed) afterBind(id)
        else runCatching {
            bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile))
        }.onFailure { runCatching { widgets.host.deleteAppWidgetId(id) }; pending = -1 }
    }
}

/** Every widget the phone's apps offer, grouped by app, with each one's own preview picture. */
@Composable
internal fun WidgetPicker(widgets: HomeWidgets, onPick: (AppWidgetProviderInfo) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    var groups by remember { mutableStateOf<List<Pair<String, List<AppWidgetProviderInfo>>>?>(null) }
    LaunchedEffect(Unit) {
        groups = withContext(Dispatchers.IO) {
            widgets.providers().groupBy { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(it.provider.packageName, 0)).toString() }.getOrDefault(it.provider.packageName) }
                .toList().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.first })
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xF20A0E14)).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Widgets", color = Color.White, fontSize = 26.sp, modifier = Modifier.weight(1f))
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            }
            val list = groups
            when {
                list == null -> Text("Looking for widgets…", color = Color(0xFFB8C0CC), modifier = Modifier.padding(24.dp))
                list.isEmpty() -> Text("No app on this phone offers a widget.", color = Color(0xFFB8C0CC), modifier = Modifier.padding(24.dp))
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list, key = { it.first }) { (app, infos) ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x14FFFFFF)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(app, color = Color.White, fontSize = 16.sp)
                            infos.forEach { info -> WidgetChoice(info) { onPick(info) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetChoice(info: AppWidgetProviderInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    var preview by remember(info.provider) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(info.provider) {
        preview = withContext(Dispatchers.IO) {
            runCatching { (info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0))?.let { d -> d.toBitmap(d.intrinsicWidth.coerceIn(1, 900), d.intrinsicHeight.coerceIn(1, 900)).asImageBitmap() } }.getOrNull()
        }
    }
    val label = remember(info.provider) { runCatching { info.loadLabel(context.packageManager) }.getOrNull() ?: info.provider.shortClassName }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(6.dp)) {
        preview?.let { Image(it, null, Modifier.fillMaxWidth().heightIn(max = 160.dp), contentScale = ContentScale.Fit) }
        Text(label, color = Color(0xFFDDE3EA), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

package app.ultimate.launcher

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.ultimate.core.LiquidInput
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.GlassCard
import app.ultimate.core.GooeySwitch
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidButton
import app.ultimate.core.relativeTime
import app.ultimate.core.rememberLightTick
import app.ultimate.files.FoundUpdate
import app.ultimate.files.UpdateWatcher
import app.ultimate.home.AboutInfo
import app.ultimate.insights.Crash
import app.ultimate.insights.InsightsSheet
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

const val SETTINGS_ROOT_TAG = "unified-settings-root"
const val SETTINGS_TITLE_TAG = "settings-header-title"
const val SETTINGS_TITLE = "Settings"

/**
 * Full-screen unified Settings host for in-app entry points ([app.ultimate.home.UltimateRoot] and [app.ultimate.home.AboutScreen]).
 * Renders the exact same [LauncherSettingsSheet] composable as the home screen, owns [page] and the single [BackHandler]
 * (section -> hub -> closed without finishing the host activity).
 */
@Composable
fun UnifiedSettingsHost(
    app: UltimateApp,
    onClose: () -> Unit,
    initialPage: SettingsPage? = null,
    hasLauncher: Boolean = hasLauncherEdition(app),
    hasUpdates: Boolean = BuildConfig.HAS_FILES,
) {
    val repo = remember(hasLauncher) { if (hasLauncher) app.launcherRepo else null }
    val emptyApps = remember { MutableStateFlow<List<HomeApp>>(emptyList()) }
    val defaultSettings = remember { MutableStateFlow(LauncherSettings()) }
    val allApps by (repo?.apps ?: emptyApps).collectAsState()
    val ownSettings by (repo?.settings ?: defaultSettings).collectAsState()
    LaunchedEffect(repo) { if (repo != null && repo.apps.value.isEmpty()) repo.load() }
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var draft by remember { mutableStateOf<LauncherSettings?>(null) }
    var confirmClose by remember { mutableStateOf(false) }

    fun leave(open: Boolean, nextPage: SettingsPage?) {
        if (!open && hasLauncher && LookStudio.pending(draft, ownSettings)) {
            confirmClose = true
            return
        }
        if (open) {
            page = nextPage
        } else {
            draft = null
            onClose()
        }
    }

    // One Back handler for all of settings: section -> hub -> close back to the caller.
    BackHandler(enabled = true) {
        val next = SettingsBack.next(SettingsBack.State(open = true, page = page))
        leave(next.open, next.page)
    }

    LauncherSettingsSheet(
        repo = repo,
        allApps = allApps,
        s = ownSettings,
        page = page,
        onPage = { page = it },
        onClose = { leave(false, null) },
        draft = draft,
        onDraft = { draft = it },
        onPeek = {},
        app = app,
        hasLauncher = hasLauncher,
        hasUpdates = hasUpdates,
        canPeek = false,
    )

    if (confirmClose) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text("Apply your changes?") },
        text = { Text("You have choices in settings that your home screen doesn't have yet.") },
        confirmButton = {
            androidx.compose.material3.TextButton({
                draft?.let { d -> repo?.update { LookStudio.commit(d, it) } }
                draft = null
                confirmClose = false
                onClose()
            }) { Text("Apply") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton({
                draft = null
                confirmClose = false
                onClose()
            }) { Text("Discard") }
        },
    )
}

/**
 * Ultimate's unified Settings screen, opened from the home-screen gear / edit-home panel AND from in-app About/settings buttons.
 * Built on the launcher settings shell: one hub with a search box, a shortcut to the phone's own settings, launcher customization
 * pages (hidden in single-purpose editions without a launcher), and App & About sections (App & features, About, What's new,
 * Permissions & setup, Updates where supported, Crashes & reports, Open-source notices). Which page is open ([page], null for the hub)
 * is owned by the caller, which also owns the single Back handler (page -> hub -> closed).
 */
@Composable
internal fun LauncherSettingsSheet(
    repo: LauncherRepo?, allApps: List<HomeApp>, s: LauncherSettings, page: SettingsPage?, onPage: (SettingsPage?) -> Unit, onClose: () -> Unit,
    draft: LauncherSettings? = null, onDraft: (LauncherSettings?) -> Unit = {}, onPeek: () -> Unit = {},
    app: UltimateApp? = null,
    hasLauncher: Boolean = repo != null,
    hasUpdates: Boolean = BuildConfig.HAS_FILES,
    canPeek: Boolean = repo != null,
    initialQuery: String = "",
    foundUpdateOverride: FoundUpdate? = null,
) {
    val context = LocalContext.current
    val resolvedApp = app ?: (context.applicationContext as? UltimateApp)
    // Every launcher page edits one draft, held by the caller so it survives moving between pages and peeking: choices change a picture first
    // and the real home screen only when you tap Apply. Living-look rules and saved looks are the exceptions (they act at once).
    val shown = draft?.let { LookStudio.commit(it, s) } ?: s
    val edit: ((LauncherSettings) -> LauncherSettings) -> Unit = { f -> onDraft(f(shown)) }
    val pending = hasLauncher && LookStudio.pending(draft, s)
    val lightTick = rememberLightTick()
    val apply = { lightTick(); draft?.let { d -> repo?.update { LookStudio.commit(d, it) } }; onDraft(null) }

    // Live preview inputs for launcher editions only.
    val emptyFavs = remember { MutableStateFlow<List<String>>(emptyList()) }
    val emptyCards = remember { MutableStateFlow(CardData()) }
    val favs by (repo?.favourites ?: emptyFavs).collectAsState()
    val cardData by (repo?.cards ?: emptyCards).collectAsState()
    var nowItems by remember { mutableStateOf<List<Now>>(emptyList()) }
    LaunchedEffect(repo, allApps.size) {
        nowItems = if (repo != null && hasLauncher) runCatching { repo.now() }.getOrDefault(emptyList()) else emptyList()
    }
    val live = if (repo != null && hasLauncher) LivePreview(repo, allApps, favs, cardData, nowItems) else null

    // About / Setup / Updates / Crashes state, refreshed on ON_RESUME and manual recheck.
    var tick by remember { mutableIntStateOf(0) }
    var checkedCount by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    var showReport by remember { mutableStateOf(false) }
    var showAllReleases by remember { mutableStateOf(false) }
    var scannedUpdate by remember { mutableStateOf<FoundUpdate?>(null) }
    LaunchedEffect(tick, hasUpdates) {
        if (hasUpdates && foundUpdateOverride == null) {
            scannedUpdate = withContext(Dispatchers.IO) { runCatching { UpdateWatcher.find(context) }.getOrNull() }
        }
    }
    val update = foundUpdateOverride ?: scannedUpdate
    val setup = remember(tick) { buildSetupList(context) }
    val crashes = remember(tick, resolvedApp) { resolvedApp?.insights?.crashes()?.asReversed().orEmpty() }
    val packageDates = remember { readPackageDates(context) }
    val edition = remember { AboutInfo.editionName(BuildConfig.FLAVOR) }
    val internet = remember { hasInternetPermission(context) }
    val details = remember(crashes, resolvedApp, internet) {
        AboutInfo.details(
            edition,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE.toLong(),
            BuildConfig.BUILD_TYPE,
            Build.VERSION.RELEASE,
            Build.VERSION.SDK_INT,
            "${Build.MANUFACTURER} ${Build.MODEL}",
            resolvedApp?.tools?.map { it.title }.orEmpty(),
            internet,
            crashes.take(3).map { AboutInfo.crashLine(it, relativeTime(it.at)) },
        )
    }
    val openSystemSettings: () -> Unit = {
        if (repo != null) {
            repo.openSystemSettings()
        } else {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .testTag(SETTINGS_ROOT_TAG)
            .background(Color(0xFF080B10))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (page != null) onPage(null) else onClose() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (page != null) "Back to settings" else "Close settings", tint = Color.White)
            }
            Text(
                page?.title ?: SETTINGS_TITLE,
                color = Color.White,
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(SETTINGS_TITLE_TAG),
            )
        }
        val current = page
        if (current != null && current.launcherOnly && live != null) {
            StudioHeader(
                current,
                shown,
                s,
                live,
                onApply = apply,
                onUndo = { onDraft(null) },
                onShuffle = { onDraft(LookStudio.shuffle(shown, kotlin.random.Random.Default)) },
                onPeek = onPeek,
                edit = edit,
                canPeek = canPeek,
            )
        } else if (current == null && pending) {
            PendingBar(shown.ink, onApply = apply, onUndo = { onDraft(null) }, onPeek = onPeek, canPeek = canPeek)
        }
        if (current == null) {
            SettingsHub(
                s = shown,
                pending = pending,
                live = live,
                hasLauncher = hasLauncher,
                hasUpdates = hasUpdates,
                edition = edition,
                setup = setup,
                crashes = crashes,
                update = update,
                initialQuery = initialQuery,
                onOpenSystemSettings = openSystemSettings,
                open = onPage,
            )
        } else {
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
            ) {
                when (current) {
                    SettingsPage.Colours -> repo?.let { colourItems(it, s, shown, edit) }
                    SettingsPage.Wallpaper -> repo?.let { wallpaperItems(it, shown, edit) }
                    SettingsPage.Home -> repo?.let { homeItems(it, shown, edit) }
                    SettingsPage.Dock -> dockItems(shown, edit)
                    SettingsPage.Drawer -> drawerItems(allApps, shown, edit)
                    SettingsPage.Gestures -> gestureItems(shown, edit)
                    SettingsPage.Search -> searchItems(shown, edit)
                    SettingsPage.App -> resolvedApp?.let { appFeatureItems(it, shown) }
                    SettingsPage.About -> resolvedApp?.let {
                        aboutItems(it, context, shown, internet, packageDates, details) { showReport = true }
                    }
                    SettingsPage.WhatsNew -> whatsNewItems(shown, showAllReleases) { showAllReleases = true }
                    SettingsPage.Permissions -> permissionsItems(context, setup, shown)
                    SettingsPage.Updates -> updatesItems(context, update, shown, checkedCount) { checkedCount++; tick++ }
                    SettingsPage.Crashes -> resolvedApp?.let {
                        crashesItems(it, context, crashes, details, shown, onCleared = { tick++ }) { showReport = true }
                    }
                    SettingsPage.Notices -> noticesItems(shown)
                }
                if (current.launcherOnly || current == SettingsPage.App) {
                    item { Text("These settings are kept on this phone.", color = Liquid.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        }
    }
    if (showReport && resolvedApp != null) InsightsSheet(resolvedApp) { showReport = false }
}

private fun pageIcon(p: SettingsPage) = when (p) {
    SettingsPage.Colours -> Icons.Rounded.Palette
    SettingsPage.Wallpaper -> Icons.Rounded.Image
    SettingsPage.Home -> Icons.Rounded.PhoneAndroid
    SettingsPage.Dock -> Icons.Rounded.Dock
    SettingsPage.Drawer -> Icons.Rounded.Apps
    SettingsPage.Gestures -> Icons.Rounded.Gesture
    SettingsPage.Search -> Icons.Rounded.Search
    SettingsPage.App -> Icons.Rounded.AutoAwesome
    SettingsPage.About -> Icons.Rounded.Info
    SettingsPage.WhatsNew -> Icons.Rounded.NewReleases
    SettingsPage.Permissions -> Icons.Rounded.VerifiedUser
    SettingsPage.Updates -> Icons.Rounded.SystemUpdate
    SettingsPage.Crashes -> Icons.Rounded.BugReport
    SettingsPage.Notices -> Icons.Rounded.Description
}

/** The hub: find any setting by typing, open the phone's own settings, or pick a launcher or app/about page. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SettingsHub(
    s: LauncherSettings,
    pending: Boolean,
    live: LivePreview?,
    hasLauncher: Boolean,
    hasUpdates: Boolean,
    edition: String,
    setup: List<SetupItem>,
    crashes: List<Crash>,
    update: FoundUpdate?,
    initialQuery: String,
    onOpenSystemSettings: () -> Unit,
    open: (SettingsPage) -> Unit,
) {
    var q by remember(initialQuery) { mutableStateOf(initialQuery) }
    val available = remember(hasLauncher, hasUpdates) { SettingsPage.available(hasLauncher, hasUpdates) }
    val found = remember(q, available) { SettingsPage.matching(q, available) }
    fun subtitleFor(p: SettingsPage): String = when (p) {
        SettingsPage.About -> "$edition · Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
        SettingsPage.Permissions -> if (setup.isNotEmpty()) "${setup.count { it.granted }} of ${setup.size} allowed" else p.subtitle
        SettingsPage.Updates -> update?.let { "Version ${it.versionName} ready to install" } ?: p.subtitle
        SettingsPage.Crashes -> if (crashes.isEmpty()) "No recent crashes · usage report" else "${crashes.size} recent · tap to view or copy"
        else -> p.subtitle
    }
    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        LiquidInput(q, { q = it }, "Search settings", { found.firstOrNull()?.let(open) }, Modifier.fillMaxWidth(), sendLabel = "Open")
    }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 28.dp)) {
        if (q.isBlank()) {
            if (hasLauncher && live != null) {
                item(key = "look-hero") { LookHero(s, pending, live) { open(SettingsPage.Colours) } }
            }
            if (hasUpdates && update != null) {
                item(key = "update-banner") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(s.ink.copy(alpha = 0.16f))
                            .border(1.dp, s.ink.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .clickable { open(SettingsPage.Updates) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = s.ink, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Version ${update.versionName} is ready", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Tap to open Updates and install.", color = Liquid.dim, fontSize = 12.sp)
                        }
                    }
                }
            }
            item(key = "system-settings") {
                HubRow(Icons.Rounded.Settings, "System settings", "Tap to open your device settings", s.ink, onOpenSystemSettings)
            }
            val launcherPages = available.filter { it.launcherOnly }
            val appPages = available.filter { !it.launcherOnly }
            if (launcherPages.isNotEmpty()) {
                item(key = "section-launcher") { HubSectionLabel("HOME SCREEN") }
                items(launcherPages, key = { it.name }) { p ->
                    HubRow(pageIcon(p), p.title, subtitleFor(p), if (p.ordinal % 2 == 0) s.ink else s.inkB) { open(p) }
                }
            }
            if (appPages.isNotEmpty()) {
                item(key = "section-app") { HubSectionLabel("APP & ABOUT") }
                items(appPages, key = { it.name }) { p ->
                    HubRow(pageIcon(p), p.title, subtitleFor(p), if (p.ordinal % 2 == 0) s.ink else s.inkB) { open(p) }
                }
            }
        } else {
            items(found, key = { it.name }) { p ->
                HubRow(pageIcon(p), p.title, subtitleFor(p), if (p.ordinal % 2 == 0) s.ink else s.inkB) { open(p) }
            }
            if (found.isEmpty()) item(key = "empty-search") {
                Text("Nothing matches \"$q\".", color = Liquid.dim, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
            }
        }
    }
}

@Composable
private fun HubSectionLabel(title: String) {
    Text(
        title,
        color = Liquid.dim,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun HubRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, tint: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Text(title, color = Color.White, fontSize = 17.sp)
            Text(sub, color = Liquid.dim, fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.colourItems(repo: LauncherRepo, base: LauncherSettings, s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    // Whole looks first: each is a set of parts, shown as a small picture of itself. Tapping one puts it in the preview; Apply wears it.
    item {
        GlassCard(title = "Looks", accent = s.ink) {
            val current = Looks.matching(s)
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Looks.all.forEach { p -> LookCard(p, current == p, s.ink) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); edit { p.apply(it) } } }
            }
            Text(if (current != null) "${current.name}: ${current.blurb}." else "Your own mix. Change any part below, or pick a look to start again from it.", color = Liquid.dim, fontSize = 12.sp)
        }
    }
    item {
        GlassCard(title = "Colours", accent = s.ink) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Accent.values().forEach { ac -> Swatch(ac, ac == s.accent) { edit { it.copy(accent = ac) } } }
            }
            Text(if (s.accent == Accent.Wallpaper) "These two come from your wallpaper and change when it does." else "Used for the glow, the letter rail, the suggestion pods and highlights. \"From wallpaper\" picks its two out of your picture.", color = Liquid.dim, fontSize = 12.sp)
        }
    }
    // Each part on its own, so the looks can be mixed. Every option is a small picture of your look with just that part changed.
    item {
        GlassCard(title = "Make it yours", accent = s.ink) {
            PartTiles("Home style", HomeStyle.entries, s, { l, v -> l.copy(homeStyle = v) }, { it.homeStyle }, { it.label }, edit)
            Text(s.homeStyle.blurb + ".", color = Liquid.dim, fontSize = 12.sp)
            PartTiles("Background", Backdrop.entries, s, { l, v -> l.copy(backdrop = v) }, { it.backdrop }, { it.label }, edit)
            PartTiles("Typeface", Face.entries, s, { l, v -> l.copy(face = v) }, { it.face }, { it.label }, edit) { o, on, ink -> Text("Aa", color = if (on) ink else Color.White, fontSize = 26.sp, fontFamily = o.family) }
            PartTiles("Clock", ClockLayout.entries, s, { l, v -> l.copy(clockLayout = v) }, { it.clockLayout }, { it.label }, edit)
            if (s.homeStyle == HomeStyle.Lists) {
                PartTiles("Favourites", FavLayout.entries, s, { l, v -> l.copy(favLayout = v) }, { it.favLayout }, { it.label }, edit)
                PartTiles("Letter rail", RailStyle.entries, s, { l, v -> l.copy(rail = v) }, { it.rail }, { it.label }, edit)
                Text("A hidden rail still works: put your thumb on the right edge and slide.", color = Liquid.dim, fontSize = 12.sp)
            } else Text("Favourites and the letter rail are part of the Lists style. In ${s.homeStyle.label} the apps are held the way the picture shows.", color = Liquid.dim, fontSize = 12.sp)
            PartTiles("Icon shape", IconShape.entries, s, { l, v -> l.copy(iconShape = v) }, { it.iconShape }, { it.label }, edit) { o, on, ink ->
                // A home style hides the shape in a tiny picture, so these tiles show the icons themselves.
                val shape = if (o == IconShape.AsIs) RoundedCornerShape(3.dp) else o.shape
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(2) {
                                Box(
                                    Modifier.size(20.dp).clip(shape)
                                        .background(if (o.desaturated) Color(0xFF15202B) else if (on) ink else Color(0xFFB8C2D0))
                                        .then(if (o.ringed) Modifier.border(1.dp, if (on) ink else Color(0xFF7CF4FF), shape) else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    item { LivingLooksCard(repo, base) }
    item { YourLooksCard(repo, s, edit) }
    // A look as a line of text: copy yours to share it, paste one to wear it.
    item {
        var pasted by remember { mutableStateOf("") }
        var note by remember { mutableStateOf<String?>(null) }
        val clipboard = LocalClipboardManager.current
        GlassCard(title = "Share a look", accent = s.ink) {
            val code = LookCode.encode(s)
            Text(code, color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Chip("Copy this look", false, s.ink) { clipboard.setText(AnnotatedString(code)); note = "Copied. Paste it to a friend, or into another phone's Share a look box." }
            LiquidInput(pasted, { pasted = it }, "Paste a look code", {
                val applied = LookCode.apply(pasted, s)
                if (applied == null) note = "That isn't a look code. It starts with ULOOK1:" else { edit { LookCode.apply(pasted, it) ?: it }; note = "Showing it in the preview at the top. Tap Apply to wear it."; pasted = "" }
            }, sendLabel = "Use")
            val scope = rememberCoroutineScope()
            val context = androidx.compose.ui.platform.LocalContext.current
            var qr by remember { mutableStateOf(false) }
            var scanning by remember { mutableStateOf(false) }
            val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) scope.launch {
                    val found = withContext(kotlinx.coroutines.Dispatchers.IO) { readLookFromPicture(context, uri) }
                    if (found == null) note = "No look QR found in that picture." else { edit { LookCode.apply(found, it) ?: it }; note = "Showing the look from the picture in the preview at the top. Tap Apply to wear it." }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Show as a QR", false, s.ink) { qr = true }
                Chip("Scan with the camera", false, s.ink) { scanning = true }
                Chip("Read a QR picture", false, s.ink) { picker.launch("image/*") }
            }
            if (qr) LookQrDialog("Your look", code) { qr = false }
            if (scanning) app.ultimate.core.QrScanner("Scan a look's QR", accept = { LookCode.apply(it, s) != null }, wrongKind = "That QR isn't a look. A look's QR comes from Share a look, Show as a QR.",
                onResult = { found -> scanning = false; edit { LookCode.apply(found, it) ?: it }; note = "Showing the scanned look in the preview at the top. Tap Apply to wear it." }) { scanning = false }
            note?.let { Text(it, color = Liquid.dim, fontSize = 12.sp) }
            Text("Only the look is in the code: colours, type and layout. Never your apps. To pass a look on, show the QR: they scan it with their camera, or photograph or screenshot it and pick that picture.", color = Liquid.dim, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PartRow(title: String, options: List<T>, selected: T, label: (T) -> String, accent: Color, onPick: (T) -> Unit) {
    Text(title, color = Liquid.dim, fontSize = 12.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> Chip(label(o), o == selected, accent) { onPick(o) } }
    }
}

/** A look drawn small, from its own parts: the clock, three favourites and the rail, on its own background. */
@Composable
internal fun LookCard(p: LookPreset, selected: Boolean, accent: Color, onClick: () -> Unit) = LookPreview(p.name, p.apply(LauncherSettings()), selected, accent, onClick)

/** Any look (a preset, one you saved, or the one you are wearing) drawn small from its own parts. */
@Composable
private fun LookPreview(name: String, s: LauncherSettings, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LookThumb(s, selected, accent, name, 1f, onClick)
        Text(name, color = if (selected) Color.White else Liquid.dim, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

/** The shared frame of the small phone pictures in settings: the look's background, a border, and a size that follows [scale] (see [LookThumb]). */
@Composable
private fun ThumbFrame(s: LauncherSettings, selected: Boolean, accent: Color, description: String, scale: Float, onClick: (() -> Unit)?, content: @Composable androidx.compose.foundation.layout.BoxScope.(LookTokens) -> Unit) {
    val t = s.tokens()
    val outer = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(outer.density * scale, outer.fontScale)) {
        Box(
            Modifier.width(104.dp).height(164.dp).clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(
                    // The wallpaper itself isn't known here; its picked colours stand in for it.
                    if (s.backdrop == Backdrop.Wallpaper) listOf(s.accent.a.copy(alpha = 0.55f).compositeOver(Color(0xFF0A0E14)), s.accent.b.copy(alpha = 0.45f).compositeOver(Color(0xFF0A0E14))) else s.backdrop.colors))
                .border(if (selected) BorderStroke(3.dp, accent) else BorderStroke(1.dp, Color(0x33FFFFFF)), RoundedCornerShape(18.dp))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).semantics { contentDescription = description + if (selected) ", selected" else "" },
        ) { content(t) }
    }
}

/**
 * A look as a small phone screen drawn from its own parts, and from the home screen's other choices too: how many favourites show, their
 * size and names, the clock's format and date, the suggestions and the cards. [scale] draws the same picture bigger or smaller (the whole
 * subtree is laid out at a scaled density, so text and shapes stay sharp and the layout size follows); [onClick] null makes it a plain picture.
 */
@Composable
internal fun LookThumb(s: LauncherSettings, selected: Boolean, accent: Color, name: String, scale: Float = 1f, onClick: (() -> Unit)? = null) =
    ThumbFrame(s, selected, accent, "$name look", scale, onClick) { t ->
        val sample = listOf("Mail", "Phone", "Maps", "Music", "Notes", "Photos", "Clock", "Camera")
        val count = if (s.cards.isEmpty()) s.favouritesShown.coerceIn(2, 6) else minOf(s.favouritesShown, maxOf(1, 4 - s.cards.size))
        val names = sample.take(count)
        // Icons "as they are" have no shape of their own; the preview draws them as softly rounded dots.
        val dot = if (s.iconShape == IconShape.AsIs) RoundedCornerShape(3.dp) else t.iconShape
        val dotSize = (9 * s.dockIcons.scale).dp
        val time = if (s.clock == ClockStyle.H12) "2:05" else "14:05"
        Column(Modifier.padding(start = 10.dp, top = 12.dp, end = 24.dp)) {
            when (s.clockLayout) {
                ClockLayout.Day -> Text("THU", style = TextStyle(brush = Brush.linearGradient(listOf(t.fg, s.accent.a, s.accent.b)), fontSize = 24.sp, fontWeight = FontWeight.Thin, letterSpacing = 3.sp, fontFamily = t.face))
                ClockLayout.Digital -> { Text(time, color = t.fg, fontSize = 26.sp, fontWeight = FontWeight.ExtraLight, fontFamily = t.face); if (s.showDate) Text("Thu 27 Nov", color = t.dim, fontSize = 7.sp, fontFamily = t.face) }
                ClockLayout.Terminal -> { Text("\$ date", color = s.accent.a, fontSize = 8.sp, fontFamily = t.face); Text(time, color = t.fg, fontSize = 14.sp, fontFamily = t.face) }
                ClockLayout.Editorial -> { Text("THURSDAY", color = t.dim, fontSize = 6.sp, letterSpacing = 1.5.sp, fontFamily = t.face); Text("27", color = t.fg, fontSize = 32.sp, fontWeight = FontWeight.Light, fontFamily = t.face) }
                ClockLayout.Pulse -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(time, color = t.fg, fontSize = 22.sp, fontWeight = FontWeight.ExtraLight, fontFamily = t.face)
                        Spacer(Modifier.width(4.dp))
                        androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
                            drawCircle(t.grid, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                            drawArc(t.pulse, -90f, 220f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                        }
                    }
                    Box(Modifier.padding(top = 3.dp, bottom = 2.dp).width(38.dp).height(1.dp).background(t.pulse.copy(alpha = 0.7f)))
                    if (s.showDate) Text("THU · 27 NOV", color = t.dim, fontSize = 6.sp, letterSpacing = 1.sp, fontFamily = t.face)
                }
                ClockLayout.Hidden -> Unit
            }
            if (s.clockLayout == ClockLayout.Day && s.showDate) Text("27 Nov", color = t.dim, fontSize = 7.sp, fontFamily = t.face)
            Spacer(Modifier.height(6.dp))
            // The cards you switched on, under the clock.
            s.cards.forEach { _ -> Box(Modifier.padding(bottom = 3.dp).fillMaxWidth().height(11.dp).clip(RoundedCornerShape(4.dp)).background(t.fg.copy(alpha = 0.10f)).border(BorderStroke(0.5.dp, s.accent.a.copy(alpha = 0.45f)), RoundedCornerShape(4.dp))) }
            // The "Now" suggestions.
            if (s.suggestions) Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(2) { Box(Modifier.size(width = 22.dp, height = 7.dp).clip(RoundedCornerShape(50)).background(s.accent.a.copy(alpha = 0.35f))) } }
            if (s.homeStyle != HomeStyle.Lists) MiniStyle(s) else when (s.favLayout) {
                FavLayout.List -> if (s.dockLabels) names.forEach { n ->
                    Row(Modifier.padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(dotSize).clip(dot)
                                .background(if (t.desaturatedIcons) t.grid else s.accent.a.copy(alpha = 0.75f))
                                .then(if (t.iconRing) Modifier.border(0.75.dp, t.pulse.copy(alpha = 0.8f), dot) else Modifier),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(n, color = t.fg, fontSize = 10.sp, fontFamily = t.face)
                    }
                } else Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    names.take(4).forEach { _ ->
                        Box(
                            Modifier.size(dotSize + 2.dp).clip(dot)
                                .background(if (t.desaturatedIcons) t.grid else s.accent.a.copy(alpha = 0.75f))
                                .then(if (t.iconRing) Modifier.border(0.75.dp, t.pulse.copy(alpha = 0.8f), dot) else Modifier),
                        )
                    }
                }
                FavLayout.Numbered -> names.forEachIndexed { i, n -> Text("[${i + 1}] $n", color = t.fg, fontSize = 10.sp, fontFamily = t.face) }
                FavLayout.Grid -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { names.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { _ -> Box(Modifier.size(dotSize + 11.dp).clip(dot).background(s.accent.a.copy(alpha = 0.6f))) } } } }
                FavLayout.Pills -> names.forEach { n -> Text(n, color = t.fg, fontSize = 9.sp, fontFamily = t.face, modifier = Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(50)).background(s.accent.a.copy(alpha = 0.28f)).padding(horizontal = 9.dp, vertical = 2.dp)) }
                FavLayout.Centered -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { names.forEach { n -> Text(n, color = t.fg, fontSize = 11.sp, fontWeight = FontWeight.Light, fontFamily = t.face) } }
            }
        }
        if (s.rail == RailStyle.Slim && s.homeStyle == HomeStyle.Lists) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).width(1.5.dp).height(88.dp).background(Brush.verticalGradient(listOf(t.grid, t.pulse, t.grid))))
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                listOf("A", "B", "C", "D", "E", "F").forEach { l -> Text(l, color = t.dim, fontSize = 6.sp, fontFamily = t.face) }
            }
        } else if (s.rail != RailStyle.Hidden && s.homeStyle == HomeStyle.Lists) Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf("A", "B", "C", "D", "E", "F").forEach { l -> Text(l, color = t.fg.copy(alpha = 0.5f), fontSize = 7.sp, fontFamily = t.face) }
        }
    }

/** The app list as a small picture: the order, whether icons show and how big, in the look's type. */
@Composable
internal fun AppListThumb(s: LauncherSettings, scale: Float = 1f, apps: List<HomeApp> = emptyList()) = ThumbFrame(s, false, s.ink, "App list", scale, null) { t ->
    // Your own apps when they are known (hidden ones left out, in the order chosen); a few sample names otherwise.
    val sample = listOf("Camera" to 4, "Maps" to 1, "Mail" to 3, "Music" to 2, "Notes" to 5, "Phone" to 0)
    val sorted = if (apps.isNotEmpty()) LauncherMath.sorted(LauncherMath.visible(apps, s.hidden), s.drawerSort).map { it.label to 0 }
        else when (s.drawerSort) { AppSort.AZ -> sample.sortedBy { it.first }; AppSort.ZA -> sample.sortedByDescending { it.first }; AppSort.Newest -> sample.sortedByDescending { it.second } }
    val dot = if (s.iconShape == IconShape.AsIs) RoundedCornerShape(3.dp) else t.iconShape
    val icon = (10 * s.drawerIcons.scale).dp
    Column(Modifier.padding(start = 10.dp, top = 12.dp, end = 10.dp)) {
        Text(s.drawerSort.label.uppercase(), color = t.dim, fontSize = 6.sp, letterSpacing = 1.5.sp, fontFamily = t.face, modifier = Modifier.padding(bottom = 5.dp))
        sorted.take(6).forEachIndexed { i, (n, _) ->
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (s.drawerShowIcons) { Box(Modifier.size(icon).clip(dot).background((if (i % 2 == 0) s.accent.a else s.accent.b).copy(alpha = 0.7f))); Spacer(Modifier.width(6.dp)) }
                Text(n, color = t.fg, fontSize = 10.sp, fontFamily = t.face, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        if (apps.isNotEmpty() && s.hidden.isNotEmpty()) Text("${s.hidden.size} hidden", color = t.dim, fontSize = 7.sp, fontFamily = t.face)
    }
}

/** Search as a small picture: the box, the list before you type (or a hint), and the web row with the engine it would use. */
@Composable
internal fun SearchThumb(s: LauncherSettings, scale: Float = 1f) = ThumbFrame(s, false, s.ink, "Search", scale, null) { t ->
    Column(Modifier.padding(start = 10.dp, top = 12.dp, end = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(50)).background(t.fg.copy(alpha = 0.12f)).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) { Text("Search apps", color = t.dim, fontSize = 7.sp, fontFamily = t.face) }
        Spacer(Modifier.height(8.dp))
        if (s.searchShowsAll) listOf("Calendar", "Camera", "Chrome", "Clock", "Contacts").forEach { n ->
            Row(Modifier.padding(bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (s.drawerShowIcons) { Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(s.accent.a.copy(alpha = 0.6f))); Spacer(Modifier.width(5.dp)) }
                Text(n, color = t.fg, fontSize = 9.sp, fontFamily = t.face)
            }
        } else Text("Start typing to find an app", color = t.dim, fontSize = 8.sp, fontFamily = t.face)
        if (s.searchWeb) {
            Spacer(Modifier.height(4.dp))
            Text("Web: ${s.searchEngine.label}", color = Color(0xFF0A0E14), fontSize = 7.sp, fontFamily = t.face, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(s.accent.a).padding(horizontal = 7.dp, vertical = 3.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.wallpaperItems(repo: LauncherRepo, s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "Background", accent = s.inkB) {
            PartTiles("Pick one to see it in the preview", Backdrop.entries, s, { l, v -> l.copy(backdrop = v) }, { it.backdrop }, { it.label }, edit)
            Text(if (s.backdrop == Backdrop.Wallpaper) "Your phone's wallpaper shows through, under a dark veil so the text stays easy to read. The picture above stands in for it with the colours picked out of it." else "Black saves battery on OLED screens. Pick Phone's wallpaper to see your own picture.", color = Liquid.dim, fontSize = 12.sp)
            LiquidButton("Change wallpaper", { repo.changeWallpaper() }, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.homeItems(repo: LauncherRepo, s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "Clock", accent = s.inkB) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClockStyle.values().forEach { c -> Chip(c.label, c == s.clock, s.ink) { edit { it.copy(clock = c) } } }
            }
            Toggle("Show the date", null, s.showDate) { v -> edit { it.copy(showDate = v) } }
        }
    }
    item {
        GlassCard(title = "Cards", accent = s.ink) {
            HomeCard.entries.forEach { c -> Toggle(c.label, c.sub, c in s.cards) { on -> edit { it.copy(cards = if (on) it.cards + c else it.cards - c) } } }
            Text("Cards sit under the clock in the look you are wearing, and a tap opens the matching page of Ultimate. Heart and Activity read only what Ultimate already may read from Health Connect: the launcher never asks. The cameras card lists only your own devices that chose to share a camera and never shows video.", color = Liquid.dim, fontSize = 12.sp)
        }
    }
    item {
        var reset by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        GlassCard(title = "Home screen", accent = s.ink) {
            Toggle("Suggestions", "Apps and actions offered for this moment, above your favourites.", s.suggestions) { v -> edit { it.copy(suggestions = v) } }
            Toggle("Tick on each letter", "A light tick under your thumb while you slide the letters.", s.railTicks) { v -> edit { it.copy(railTicks = v) } }
            Text("Press and hold any app to add it to your favourites or remove it.", color = Liquid.dim, fontSize = 12.sp)
            LiquidButton(if (reset) "Start over? Tap again" else "Start favourites over", {
                if (!reset) reset = true else { reset = false; scope.launch { repo.resetFavourites() } }
            }, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.dockItems(s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "Favourites", accent = s.ink) {
            PartTiles("How many show", listOf(3, 4, 5, 6, 8), s, { l, v -> l.copy(favouritesShown = v) }, { it.favouritesShown }, { it.toString() }, edit)
            PartTiles("Icon size", IconSize.entries, s, { l, v -> l.copy(dockIcons = v) }, { it.dockIcons }, { it.label }, edit)
            Toggle("Show names", "Off gives a row of icons only.", s.dockLabels) { v -> edit { it.copy(dockLabels = v) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.drawerItems(allApps: List<HomeApp>, s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "App list", accent = s.inkB) {
            Text("Order inside each letter", color = Color.White, fontSize = 15.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSort.values().forEach { o -> Chip(o.label, o == s.drawerSort, s.ink) { edit { it.copy(drawerSort = o) } } }
            }
            Toggle("Show icons", null, s.drawerShowIcons) { v -> edit { it.copy(drawerShowIcons = v) } }
            if (s.drawerShowIcons) {
                Text("Icon size", color = Color.White, fontSize = 15.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconSize.values().forEach { z -> Chip(z.label, z == s.drawerIcons, s.ink) { edit { it.copy(drawerIcons = z) } } }
                }
            }
        }
    }
    item {
        var hiding by remember { mutableStateOf(false) }
        GlassCard(title = "Hidden apps", accent = s.ink) {
            Text(if (s.hidden.isEmpty()) "Nothing hidden." else "${s.hidden.size} hidden from the letters, lists and search. They stay installed.", color = Liquid.dim, fontSize = 13.sp)
            LiquidButton(if (hiding) "Done" else "Choose apps to hide", { hiding = !hiding }, Modifier.fillMaxWidth())
            if (hiding) allApps.forEach { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, color = Color.White, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    GooeySwitch(a.pkg in s.hidden, { v -> edit { it.copy(hidden = if (v) it.hidden + a.pkg else it.hidden - a.pkg) } })
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.gestureItems(s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "On an empty part of the home screen", accent = s.ink) {
            GesturePicker("Swipe up", s.swipeUp, s.ink) { g -> edit { it.copy(swipeUp = g) } }
            GesturePicker("Swipe down", s.swipeDown, s.ink) { g -> edit { it.copy(swipeDown = g) } }
            GesturePicker("Double tap", s.doubleTap, s.ink) { g -> edit { it.copy(doubleTap = g) } }
            GesturePicker("Press and hold", s.longPress, s.ink) { g -> edit { it.copy(longPress = g) } }
            Text("The letter rail, the apps and the buttons keep their own touches.", color = Liquid.dim, fontSize = 12.sp)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.searchItems(s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    item {
        GlassCard(title = "Search", accent = s.inkB) {
            Toggle("List every app first", "Off shows an empty list until you start typing.", s.searchShowsAll) { v -> edit { it.copy(searchShowsAll = v) } }
            Toggle("Offer a web search", "A row under the results sends what you typed to the web, and Enter does the same when no app matches.", s.searchWeb) { v -> edit { it.copy(searchWeb = v) } }
            if (s.searchWeb) PartRow("Search with", SearchEngine.entries, s.searchEngine, { it.label }, s.ink) { v -> edit { it.copy(searchEngine = v) } }
        }
    }
}

/** A gesture's name with a small menu of what it can do. */
@Composable
private fun GesturePicker(title: String, value: GestureAction, accent: Color, onPick: (GestureAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Box {
            Text(value.label, color = accent, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable { open = true }.padding(horizontal = 14.dp, vertical = 8.dp))
            DropdownMenu(open, { open = false }) {
                GestureAction.values().forEach { g -> DropdownMenuItem({ Text(g.label) }, { onPick(g); open = false }) }
            }
        }
    }
}

@Composable
internal fun Toggle(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (sub != null) Text(sub, color = Liquid.dim, fontSize = 12.sp)
        }
        GooeySwitch(on, onChange)
    }
}

@Composable
internal fun Chip(text: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    Text(text, color = if (on) Color(0xFF0A0E14) else Color.White, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) accent else Color(0x22FFFFFF)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

/** One colour choice: the two colours as a small drop, ringed when it is the one in use. */
@Composable
private fun Swatch(accent: Accent, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent.a, accent.b)))
            .border(if (selected) BorderStroke(3.dp, Color.White) else BorderStroke(1.dp, Color(0x33FFFFFF)), CircleShape)
            .clickable(onClick = onClick).semantics { contentDescription = accent.label + if (selected) ", selected" else "" })
        Text(accent.label, color = if (selected) Color.White else Liquid.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Living looks: rules that change the look by themselves, with a one-tap start and a small builder for your own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivingLooksCard(repo: LauncherRepo, s: LauncherSettings) {
    val living by repo.living.collectAsState()
    var adding by remember { mutableStateOf(false) }
    val accent = s.ink
    GlassCard(title = "Living looks", accent = accent) {
        Text("Let the launcher change its look by itself. The look you pick stays your everyday one; a rule borrows another while it applies. The first rule from the top that applies wins.", color = Liquid.dim, fontSize = 12.sp)
        LivingLook.status(living)?.let { Text(it, color = accent, fontSize = 14.sp) }
        s.rules.forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(LivingLook.describe(r.whenever), color = Color.White, fontSize = 15.sp)
                    Text("wears ${LivingLook.lookName(r.look, s.slots)}", color = Liquid.dim, fontSize = 12.sp)
                }
                RuleButton("Move up", "\u2191", i > 0) { repo.update { it.copy(rules = LivingLook.move(it.rules, i, -1)) } }
                RuleButton("Move down", "\u2193", i < s.rules.lastIndex) { repo.update { it.copy(rules = LivingLook.move(it.rules, i, 1)) } }
                RuleButton("Remove rule", "\u2715", true) { repo.update { it.copy(rules = it.rules.filterIndexed { j, _ -> j != i }) } }
            }
        }
        val fresh = LivingLook.suggestions.filter { it.second !in s.rules }
        if (s.rules.size < LivingLook.MAX_RULES && fresh.isNotEmpty()) {
            Text("Start with one", color = Liquid.dim, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fresh.forEach { (label, rule) -> Chip(label, false, accent) { repo.update { it.copy(rules = LivingLook.add(it.rules, rule)) }; repo.tick() } }
            }
        }
        if (s.rules.size < LivingLook.MAX_RULES) Chip(if (adding) "Close" else "Make your own rule", adding, accent) { adding = !adding }
        if (adding) RuleBuilder(accent, current = s) { rule -> repo.update { it.copy(rules = LivingLook.add(it.rules, rule)) }; repo.tick(); adding = false }
        if (s.rules.any { it.whenever == When.GoalReached }) Text("The step goal is read from Health Connect, only if you already allowed it in Ultimate's Activity.", color = Liquid.dim, fontSize = 12.sp)
    }
}

@Composable
private fun RuleButton(description: String, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Text(glyph, color = if (enabled) Color.White else Color(0x33FFFFFF), fontSize = 18.sp,
        modifier = Modifier.clip(CircleShape).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = description }.padding(horizontal = 11.dp, vertical = 6.dp))
}

/** Pick when (a time window, while focusing, or once the step goal is reached) and which look to wear, then add it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleBuilder(accent: Color, current: LauncherSettings, onAdd: (LookRule) -> Unit) {
    var kind by remember { mutableStateOf(0) }
    var from by remember { mutableStateOf(22 * 60) }
    var to by remember { mutableStateOf(6 * 60) }
    var look by remember { mutableStateOf(Looks.zen.id) }
    Text("When", color = Liquid.dim, fontSize = 12.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("A time of day", "While focusing", "Step goal reached").forEachIndexed { i, t -> Chip(t, kind == i, accent) { kind = i } }
    }
    if (kind == 0) {
        TimeStepper("From", from, accent) { from = it }
        TimeStepper("Until", to, accent) { to = it }
    }
    Text("Wear", color = Liquid.dim, fontSize = 12.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Looks.all.forEach { p -> Chip(p.name, look == p.id, accent) { look = p.id } }
        current.slots.forEach { slot -> Chip(slot.name, look == slot.code, accent) { look = slot.code } }
    }
    val rule = LookRule(when (kind) { 0 -> When.Between(from, to); 1 -> When.Focusing; else -> When.GoalReached }, look)
    val problem = if (kind == 0 && from == to) "Pick two different times." else null
    problem?.let { Text(it, color = Liquid.dim, fontSize = 12.sp) }
    LiquidButton("Add this rule", { if (problem == null) onAdd(rule) }, Modifier.fillMaxWidth())
}

@Composable
private fun TimeStepper(label: String, minutes: Int, accent: Color, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        RuleButton("$label earlier", "\u2212", true) { onChange((minutes - 30).mod(LivingLook.DAY)) }
        Text(LivingLook.clock(minutes), color = accent, fontSize = 17.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 6.dp))
        RuleButton("$label later", "+", true) { onChange((minutes + 30).mod(LivingLook.DAY)) }
    }
}

/** The looks you saved: wear one, show its QR, delete it, or save the one you are wearing under a name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YourLooksCard(repo: LauncherRepo, s: LauncherSettings, edit: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var qrFor by remember { mutableStateOf<LookSlot?>(null) }
    val accent = s.ink
    val suggestion = LookSlots.suggestName(s, s.slots)
    GlassCard(title = "Your looks", accent = accent) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            LookPreview(LookStudio.name(s), s, false, accent) {}
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Save what you are wearing so you can come back to it, give it to a rule, or share it.", color = Liquid.dim, fontSize = 12.sp)
                LiquidInput(name, { name = it.take(LookSlots.MAX_NAME) }, suggestion, {
                    saveSlot(repo, s, name.ifBlank { suggestion }) { note = it; if (it.startsWith("Saved")) name = "" }
                }, Modifier.fillMaxWidth(), sendLabel = "Save")
            }
        }
        note?.let { Text(it, color = Liquid.dim, fontSize = 12.sp) }
        if (s.slots.isEmpty()) Text("Nothing saved yet.", color = Liquid.dim, fontSize = 13.sp)
        s.slots.forEachIndexed { i, slot ->
            val look = LookCode.apply(slot.code, LauncherSettings())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Brush.linearGradient(listOf(look?.accent?.a ?: Color.Gray, look?.accent?.b ?: Color.DarkGray))))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(slot.name, color = Color.White, fontSize = 15.sp, maxLines = 1)
                    Text(Looks.matching(look ?: LauncherSettings())?.name ?: "A mix of your own", color = Liquid.dim, fontSize = 12.sp)
                }
                RuleButton("Preview ${slot.name}", "\u2713", true) { edit { LookCode.apply(slot.code, it) ?: it }; note = "Showing ${slot.name} in the preview at the top. Tap Apply to wear it." }
                RuleButton("QR for ${slot.name}", "\u25A6", true) { qrFor = slot }
                RuleButton("Delete ${slot.name}", "\u2715", true) { repo.update { it.copy(slots = LookSlots.delete(it.slots, i)) } }
            }
        }
        Text("\u2713 previews it, \u25A6 shows its QR, \u2715 deletes it. Up to ${LookSlots.MAX} looks. A rule under Living looks can wear any of them.", color = Liquid.dim, fontSize = 12.sp)
    }
    qrFor?.let { LookQrDialog(it.name, it.code) { qrFor = null } }
}

private fun saveSlot(repo: LauncherRepo, s: LauncherSettings, name: String, report: (String) -> Unit) {
    when (val r = LookSlots.save(s.slots, name, LookCode.encode(s))) {
        is LookSlots.Saved.Ok -> { repo.update { it.copy(slots = r.slots) }; report("Saved as ${LookSlots.cleanName(name)}.") }
        LookSlots.Saved.Full -> report("You have ${LookSlots.MAX} saved looks. Delete one first, or save under an existing name to replace it.")
        LookSlots.Saved.NoName -> report("Give it a name first.")
    }
}

/** A look's QR on white, big enough to photograph, with what it is and what it contains. */
@Composable
private fun LookQrDialog(name: String, code: String, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onClose) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF101620)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(name, color = Color.White, fontSize = 18.sp)
            app.ultimate.send.QrCode(code, Modifier.size(260.dp))
            Text("Let a friend photograph or screenshot this, then in their Themes page choose Read a QR picture. Only the look is in it: never your apps.", color = Liquid.dim, fontSize = 12.sp)
            LiquidButton("Done", onClose, Modifier.fillMaxWidth())
        }
    }
}

/** Looks for a look QR in a picture the owner picked. Done here, on the phone: the picture is never sent anywhere. */
private fun readLookFromPicture(context: android.content.Context, uri: android.net.Uri): String? = runCatching {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = maxOf(info.size.width, info.size.height) / 2048.0
        if (scale > 1) decoder.setTargetSize((info.size.width / scale).toInt(), (info.size.height / scale).toInt())
    }
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        LookQr.decode(pixels, bitmap.width, bitmap.height)
    } finally { bitmap.recycle() }
}.getOrNull()

/** A home style drawn tiny, for the look cards: pages of squares and a dock, a honeycomb, a ring of dots, a wall of tiles, a prompt. */
@Composable
private fun MiniStyle(s: LauncherSettings) {
    val t = s.tokens()
    val a = s.accent.a; val b = s.accent.b
    when (s.homeStyle) {
        HomeStyle.Lists -> Unit
        HomeStyle.Pages -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(3) { Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(a.copy(alpha = 0.6f))) } } }
            Box(Modifier.padding(top = 4.dp).width(66.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(t.fg.copy(alpha = 0.14f)))
        }
        HomeStyle.Hive -> Column(verticalArrangement = Arrangement.spacedBy((-3).dp)) {
            repeat(4) { r -> Row(Modifier.padding(start = if (r % 2 == 1) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) { repeat(3) { i -> Box(Modifier.size(width = 18.dp, height = 21.dp).clip(HexShape).background((if ((r + i) % 2 == 0) a else b).copy(alpha = 0.6f))) } } }
        }
        HomeStyle.Dial -> androidx.compose.foundation.Canvas(Modifier.width(72.dp).height(96.dp)) {
            val c = androidx.compose.ui.geometry.Offset(size.width + 24.dp.toPx(), size.height)
            repeat(6) { k ->
                val ang = Math.toRadians((180.0 + k * 18.0))
                drawCircle(if (k == 2) a else a.copy(alpha = 0.45f), if (k == 2) 6.dp.toPx() else 4.5.dp.toPx(), androidx.compose.ui.geometry.Offset(c.x + 84.dp.toPx() * kotlin.math.cos(ang).toFloat(), c.y + 84.dp.toPx() * kotlin.math.sin(ang).toFloat()))
            }
        }
        HomeStyle.Tiles -> Column(Modifier.width(72.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(5.dp)).background(a.copy(alpha = 0.85f)))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(2) { Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(4.dp)).background(b.copy(alpha = 0.7f))) } }
            Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(4.dp)).background(a.copy(alpha = 0.6f)))
        }
        HomeStyle.Prompt -> Column {
            listOf("[1] Mail", "[2] Phone").forEach { Text(it, color = t.fg, fontSize = 8.sp, fontFamily = t.face) }
            Text("> ma_", color = a, fontSize = 9.sp, fontFamily = t.face, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---- The look studio: a live picture of the look you are building, and tiles that preview every choice before you apply it.

/**
 * The top of every settings page: a live picture of the home screen (or of the list, search or gestures, for those pages) that changes the
 * moment you tap anything below, with whether it is only a preview and Apply, Undo, Peek (the real home screen with your choices, then back)
 * and, for looks, Shuffle. The real home screen changes only on Apply.
 */
@Composable
internal fun StudioHeader(
    page: SettingsPage,
    shown: LauncherSettings,
    base: LauncherSettings,
    live: LivePreview,
    onApply: () -> Unit,
    onUndo: () -> Unit,
    onShuffle: () -> Unit,
    onPeek: () -> Unit,
    edit: ((LauncherSettings) -> LauncherSettings) -> Unit,
    canPeek: Boolean = true,
) {
    val pending = LookStudio.pending(shown, base)
    val accent = shown.ink
    val looks = page == SettingsPage.Colours || page == SettingsPage.Wallpaper
    val onHome = looks || page == SettingsPage.Home || page == SettingsPage.Dock
    // The picture takes a bit over a third of the screen's height, so there is room left below it for the choices.
    val previewH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.34f).coerceIn(210f, 320f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        when (page) {
            SettingsPage.Drawer -> AppListThumb(shown, 1.3f, live.apps)
            SettingsPage.Search -> SearchThumb(shown, 1.3f)
            SettingsPage.Gestures -> GesturePad(shown, 1.3f)
            // Your real home screen, with your apps, drawn small and changing as you tap; tapping it is a Peek at the full size.
            else -> Box(Modifier.border(if (pending) BorderStroke(3.dp, accent) else BorderStroke(1.dp, Color(0x33FFFFFF)), RoundedCornerShape(18.dp))) {
                HomePreview(
                    live.repo,
                    live.apps,
                    live.favs,
                    shown,
                    live.cards,
                    live.now,
                    previewH / 760f,
                    description = if (canPeek) "Preview of your home screen. Tap to see it full size" else "Preview of your home screen",
                    onClick = if (canPeek) onPeek else null,
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (looks) LookStudio.name(shown) else page.title, color = Color.White, fontSize = 20.sp, maxLines = 1)
            Text(when {
                pending -> "A preview. Your home screen hasn't changed yet."
                page == SettingsPage.Gestures -> "Try the swipes, double tap and hold on the picture. It says what each would do."
                page == SettingsPage.Drawer || page == SettingsPage.Search -> "This is how it works now. Tap anything below to try it here first."
                else -> "This is your home screen right now. Tap anything below to try it here first."
            }, color = if (pending) accent else Liquid.dim, fontSize = 13.sp)
            if (onHome && canPeek) Text("Tap the picture to see it full size.", color = Liquid.dim, fontSize = 12.sp)
            Text(if (pending) "Apply" else "Applied \u2713", color = if (pending) Color(0xFF0A0E14) else Liquid.dim, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (pending) accent else Color(0x14FFFFFF)).clickable(enabled = pending, onClick = onApply).padding(horizontal = 16.dp, vertical = 11.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onHome && canPeek) Chip("Peek", false, accent, onPeek)
                if (looks) Chip("Shuffle", false, accent, onShuffle)
                if (pending) Chip("Undo", false, accent, onUndo)
            }
        }
    }
}

/** What the live preview of the home screen is drawn from. */
internal class LivePreview(val repo: LauncherRepo, val apps: List<HomeApp>, val favs: List<String>, val cards: CardData, val now: List<Now>)

/** On the settings list, when choices are waiting: apply them, undo them, or peek at the real home screen with them. */
@Composable
private fun PendingBar(accent: Color, onApply: () -> Unit, onUndo: () -> Unit, onPeek: () -> Unit, canPeek: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Changes waiting. Your home screen hasn't changed yet.", color = Color.White, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canPeek) Chip("Peek", false, accent, onPeek)
            Chip("Undo", false, accent, onUndo)
            Text("Apply", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(50)).background(accent).clickable(onClick = onApply).padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
}

/**
 * A small phone to try the gestures on: swipe up or down, double tap, or press and hold, and it says what that would do with the choices
 * on this page, without doing it.
 */
@Composable
internal fun GesturePad(s: LauncherSettings, scale: Float = 1f) {
    var said by remember { mutableStateOf<String?>(null) }
    val now by androidx.compose.runtime.rememberUpdatedState(s)
    fun say(gesture: String, action: GestureAction) { said = if (action == GestureAction.None) "$gesture: nothing happens" else "$gesture: ${action.label}" }
    ThumbFrame(s, false, s.ink, "Gesture pad. Try a swipe, double tap or hold", scale, null) { t ->
        Box(Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { say("Double tap", now.doubleTap) }, onLongPress = { say("Press and hold", now.longPress) }) }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { when (Gestures.swipe(total, 48f)) { Gestures.Swipe.Up -> say("Swipe up", now.swipeUp); Gestures.Swipe.Down -> say("Swipe down", now.swipeDown); null -> Unit } },
                    onVerticalDrag = { _, d -> total += d },
                )
            }.padding(10.dp)) {
            Column(Modifier.align(Alignment.TopStart)) {
                Text("TRY IT HERE", color = t.dim, fontSize = 6.sp, letterSpacing = 1.5.sp, fontFamily = t.face)
                Text("Swipe up, swipe down, double tap, or hold", color = t.fg.copy(alpha = 0.7f), fontSize = 8.sp, fontFamily = t.face, modifier = Modifier.padding(top = 4.dp))
            }
            Text(said ?: "\u2195  \u25CE", color = if (said == null) t.dim else s.accent.a, fontSize = if (said == null) 22.sp else 11.sp, fontFamily = t.face, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp))
        }
    }
}

/** The first thing on the settings list: the look you are wearing, as a picture, which opens Themes. */
@Composable
private fun LookHero(s: LauncherSettings, pending: Boolean, live: LivePreview, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        HomePreview(live.repo, live.apps, live.favs, s, live.cards, live.now, 0.2f, description = "Your home screen")
        Column(Modifier.weight(1f)) {
            Text(if (pending) "Your look, as previewed" else "Your look", color = Liquid.dim, fontSize = 12.sp)
            Text(LookStudio.name(s), color = Color.White, fontSize = 20.sp)
            Text("Try other looks, colours and home styles, and see them before you apply", color = s.ink, fontSize = 13.sp)
        }
    }
}

/**
 * One part of a look as a row of small pictures. Each tile is your look with only that option changed, so you see what a choice does
 * before you make it; tapping puts it in the studio's preview. [sample] draws a tile's own picture where a whole screen says little (the type itself for typefaces, the shapes for icons).
 */
@Composable
private fun <T> PartTiles(title: String, options: List<T>, look: LauncherSettings, with: (LauncherSettings, T) -> LauncherSettings, get: (LauncherSettings) -> T, label: (T) -> String,
                          edit: ((LauncherSettings) -> LauncherSettings) -> Unit, sample: (@Composable (T, Boolean, Color) -> Unit)? = null) {
    val selected = get(look)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Text(title, color = Liquid.dim, fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { o ->
            val on = o == selected
            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); edit { l -> with(l, o) } }
                .semantics(mergeDescendants = true) { contentDescription = "$title ${label(o)}" + if (on) ", selected" else "" }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (sample != null) Box(Modifier.size(width = 64.dp, height = 82.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF))
                    .border(if (on) BorderStroke(2.dp, look.ink) else BorderStroke(1.dp, Color(0x33FFFFFF)), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    sample(o, on, look.ink)
                } else LookThumb(with(look, o), on, look.ink, label(o), 0.5f)
                Text(label(o), color = if (on) Color.White else Liquid.dim, fontSize = 11.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp).width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

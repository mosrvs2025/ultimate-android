package app.ultimate.home

import app.ultimate.core.orSay
import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import app.ultimate.core.alive.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.ultimate.core.LiquidInput
import app.ultimate.launcher.HomeActivity
import app.ultimate.orb.Fresh
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.health.YouExportScreen
import app.ultimate.ai.LocalAi
import app.ultimate.checkup.engine.Collector
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidButton
import app.ultimate.core.copyText
import app.ultimate.core.relativeTime
import app.ultimate.files.UpdateInstallActivity
import app.ultimate.files.UpdateWatcher
import app.ultimate.files.allFilesIntent
import app.ultimate.files.hasAllFiles
import app.ultimate.insights.AlfieLog
import app.ultimate.insights.InsightsSheet
import app.ultimate.launcher.Chip
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.Toggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The app's own pages of the one Settings screen (see app.ultimate.launcher.LauncherSettingsSheet): everything the old "About and
 * settings" screen held, split into pages and drawn in the same look as the home screen's pages (dark glass cards, the look's ink).
 * About: edition, version, build and install dates; under it what's new, each thing with its own Try it, and every version before; then this
 * phone, internet yes or no, what the app is, privacy, its tools. Permissions & setup: what the edition may do and where to allow it. Updates: a downloaded build to
 * install (editions with Files). App and AI: the bottom bar, habit learning and local AI. Crashes & reports: recent crashes to read, copy
 * or clear, Copy details and the usage report. Open-source notices: the parts inside and their licences.
 */

/** The cards of one of the app's pages, added to the settings page's list. [ink] and [inkB] are the look's two colours, made readable on the dark sheet. */
internal fun LazyListScope.appSectionItems(page: SettingsPage, app: UltimateApp, ink: Color, inkB: Color, news: NewsState, onPage: (SettingsPage) -> Unit) {
    when (page) {
        SettingsPage.About -> {
            item(key = "version") { AboutHero(app, ink) }
            if (BuildConfig.HAS_ORB) item(key = "try") { TryPanel(app, ink, onPage) }
            // What's new, right under the version it is about; then every version before it.
            news.news.forEach { e -> item(key = "new" + e.version) { NewsCard(app, e, ink, onPage) } }
            item(key = "history") { HistoryHead(news, ink) }
            items(news.shown(), key = { "v" + it.version }) { e -> HistoryRow(app, e, e.version in news.open || news.words.isNotBlank(), ink, onPage) { news.toggle(e.version) } }
            item(key = "history-end") { HistoryEnd(news, ink) }
            item(key = "this-phone") { ThisPhoneCard(app, ink) }
            item { PrivacyCard(ink) }
            item { WhatItIsCard(app, inkB) }
            item { ToolsCard(app, ink) }
        }
        SettingsPage.Setup -> item { SetupCard(ink) }
        SettingsPage.Updates -> item { UpdatesCard(ink) }
        SettingsPage.App -> {
            item { AppLookCard(ink) }
            if (app.tools.any { it.id == "models" }) item { ModelsLink(ink) }
            app.localAi?.let { ai -> item { LocalAiCard(ai, ink) } }
            item { HabitsCard(app.habits, inkB) }
            if (app.tools.size > 1) item { BottomBarCard(app, ink) }
        }
        SettingsPage.Export -> item { YouExportScreen(app = app, embedded = true) }
        SettingsPage.Crashes -> {
            item { CrashesCard(app, ink) }
            item { ReportCard(app, inkB) }
        }
        SettingsPage.Licences -> item { LicencesCard(ink) }
        else -> Unit // the home screen's pages are drawn by the launcher's settings
    }
}

/** How the whole app looks. The home screen has its own themes; this is every tool and page. */
@Composable
private fun AppLookCard(ink: Color) {
    val context = LocalContext.current; val look by app.ultimate.core.AppLook.flow(context).collectAsState()
    GlassCard(title = "Look of the app", accent = ink) {
        Text((look ?: app.ultimate.core.AppLook.Alive).sub, color = Liquid.dim, fontSize = 13.sp)
        app.ultimate.core.SuggestionPills(app.ultimate.core.AppLook.entries.map { it.label }, { l -> app.ultimate.core.AppLook.entries.firstOrNull { it.label == l }?.let { app.ultimate.core.AppLook.set(context, it) } }, selected = look?.label)
    }
}

/** Everything needed to know which build this is and what it runs on, as shown and as copied. */
private class BuildFacts(val edition: String, val internet: Boolean, val device: String, val details: String, val installed: Pair<Long, Long>?)

@Composable
private fun rememberBuildFacts(app: UltimateApp): BuildFacts {
    val context = LocalContext.current
    return remember {
        val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
        val internet = context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName) == PackageManager.PERMISSION_GRANTED
        val device = AboutInfo.deviceLine(Build.MANUFACTURER, Build.MODEL)
        val crashes = app.insights.crashes().asReversed()
        val details = AboutInfo.details(edition, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong(), BuildConfig.BUILD_TYPE, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
            device, app.tools.map { it.title }, internet, crashes.take(3).map { AboutInfo.crashLine(it, relativeTime(it.at)) })
        BuildFacts(edition, internet, device, details, packageInfo(context))
    }
}

private fun copyDetails(context: Context, details: String) {
    copy(context, "Ultimate details", details)
    Toast.makeText(context, "Copied. Paste it into a message.", Toast.LENGTH_SHORT).show()
}

/** The edition, version and build, install dates, and quick actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutHero(app: UltimateApp, ink: Color) {
    val context = LocalContext.current
    val f = rememberBuildFacts(app)
    var showReport by remember { mutableStateOf(false) }
    // Asked for by voice: it opens by itself.
    val door by AlfieLog.door.collectAsState(); LaunchedEffect(door) { if (door) { AlfieLog.door.value = false; showReport = true } }
    GlassCard(accent = ink) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(ink.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = ink, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(f.edition, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Version ${BuildConfig.VERSION_NAME}", color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text("Build ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE}", color = Liquid.dim, fontSize = 13.sp)
        f.installed?.let {
            Text(
                "Installed ${relativeTime(it.first)}" + if (it.second > it.first + 60_000) " · updated ${relativeTime(it.second)}" else "",
                color = Liquid.dim, fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Copy details", true, ink) { copyDetails(context, f.details) }
            Chip("Report for Claude", false, ink) { showReport = true }
        }
    }
    if (showReport) InsightsSheet(app) { showReport = false }
}

@Composable
private fun ThisPhoneCard(app: UltimateApp, ink: Color) {
    val f = rememberBuildFacts(app)
    GlassCard(title = "This phone", accent = ink) {
        AboutFactRow("Device", f.device)
        AboutFactRow("System", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        AboutFactRow("Internet permission", if (f.internet) "Yes" else "No (offline)", valueColor = if (f.internet) Color.White else ink)
    }
}

@Composable
private fun AboutFactRow(label: String, value: String, valueColor: Color = Color.White) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, color = Liquid.dim, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

/** What the app is for, in words to show or send someone. */
@Composable
private fun WhatItIsCard(app: UltimateApp, accent: Color) {
    val context = LocalContext.current
    val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
    GlassCard(title = "What is $edition?", accent = accent) {
        Text(Pitch.text(edition, app.tools.size), color = Color.White, fontSize = 14.sp)
        Chip("Share what it is", false, accent) { shareWhatItIs(context, edition, app.tools.size) }
    }
}

@Composable
private fun PrivacyCard(accent: Color) {
    val context = LocalContext.current
    val internet = remember { context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName) == PackageManager.PERMISSION_GRANTED }
    GlassCard(title = "Privacy", accent = accent) {
        Text(
            if (internet) "This edition is allowed to use the internet, only for what you turn on: sharing with your computer, SSH, network tools and AI with your own key. No ads, no analytics, no accounts."
            else "This edition has no internet permission, so it cannot send anything anywhere. Everything stays on this phone. No ads, no analytics, no accounts.",
            color = Liquid.dim, fontSize = 13.sp,
        )
        // Opened in the browser, so no edition needs the internet for it.
        TryPill("Privacy policy", null, accent) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://mauricegarcia.com/ultimate/privacy"))) }
                .onFailure { Toast.makeText(context, "No browser to open it with. It is at mauricegarcia.com/ultimate/privacy", Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
private fun ToolsCard(app: UltimateApp, accent: Color) {
    GlassCard(title = "Tools in this edition · ${app.tools.size}", accent = accent) {
        Text(app.tools.joinToString(" · ") { it.title }, color = Liquid.dim, fontSize = 13.sp)
    }
}

/** What one version brought. */
@Composable
private fun NewsCard(app: UltimateApp, e: Changelog.Entry, ink: Color, onPage: (SettingsPage) -> Unit) = GlassCard(title = "New in ${e.version}", accent = ink) { Notes(app, e, ink, onPage) }

/** Each note, with a button that takes you to it where there is something to try. Older versions only know which tools they were about. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun Notes(app: UltimateApp, e: Changelog.Entry, ink: Color, onPage: (SettingsPage) -> Unit) {
    val context = LocalContext.current; val tools = remember { app.tools.mapTo(HashSet()) { it.id } }; val home = remember { HomeActivity.inThisEdition(context) }
    val pages = remember { SettingsPage.available(home, BuildConfig.HAS_FILES, BuildConfig.HAS_EDGE_GESTURES, BuildConfig.HAS_ORB) }
    var tick by remember { mutableIntStateOf(0) }; LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val done = remember(tick) { if (BuildConfig.HAS_ORB) Fresh.memory(context).done else emptySet() }
    val links = remember(e) { TryIt.of(e) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        e.notes.forEachIndexed { i, note ->
            val go = links.getOrNull(i)?.takeIf { TryIt.can(it, tools, pages, home) }
            Column {
                Text(note, color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp, lineHeight = 20.sp)
                if (go != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    TryPill("Try it", note, ink) { app.insights.count("news.try"); TryIt.open(context, app, go, onPage) }
                    if (go.fresh != null && go.fresh in done) { Spacer(Modifier.width(10.dp)); Icon(Icons.Rounded.CheckCircle, null, tint = ink, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text("You've done this", color = Liquid.dim, fontSize = 12.sp) }
                }
            }
        }
        if (links.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.tries.mapNotNull { id -> app.tools.firstOrNull { it.id == id } }.forEach { t -> TryPill("Try ${t.title}", null, ink) { TryIt.open(context, app, TryIt.Go(t.id), onPage) } }
        }
    }
}

@Composable
private fun TryPill(text: String, about: String?, ink: Color, onClick: () -> Unit) {
    // A bigger touch than it looks, so a list of them stays light.
    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick).semantics { if (about != null) contentDescription = "$text: ${about.substringBefore(". ").trimEnd('.')}" }, contentAlignment = Alignment.Center) {
        Text(text, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 7.dp))
    }
}

@Composable
private fun HistoryHead(news: NewsState, ink: Color) {
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Before this", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (news.all) LiquidInput(news.words, { news.words = it }, "Search every version", {}, Modifier.fillMaxWidth(), sendLabel = "Search")
        if (news.all && news.shown().isEmpty()) Text("No version mentions that.", color = Liquid.dim, fontSize = 13.sp)
    }
}

/** One older version: its number and what it was mostly about. A tap opens all of it. */
@Composable
private fun HistoryRow(app: UltimateApp, e: Changelog.Entry, open: Boolean, ink: Color, onPage: (SettingsPage) -> Unit, onTap: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "open")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.05f)).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Close" else "Open", onClick = onTap).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.version, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (!open) Text(e.notes.first().substringBefore(". "), color = Liquid.dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Liquid.dim, modifier = Modifier.padding(start = 8.dp).rotate(turn))
        }
        if (open) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { Notes(app, e, ink, onPage) }
    }
}

@Composable
private fun HistoryEnd(news: NewsState, ink: Color) {
    if (!news.all && news.older.size > NewsState.FEW) Chip("All ${news.older.size} earlier versions", false, ink) { news.all = true }
    else if (news.all) Chip("Show fewer", false, ink) { news.all = false; news.words = "" }
}

private class Setup(val title: String, val why: String, val granted: Boolean, val open: Intent)

/** The permissions this edition can use, whether each is allowed now (read again on coming back), and where to allow it. */
@Composable
private fun SetupCard(accent: Color) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val setup = remember(tick) { setupList(context) }
    fun open(s: Setup) { runCatching { context.startActivity(s.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(context) }
    GlassCard(title = if (setup.isEmpty()) "Setup" else "Setup · ${setup.count { it.granted }} of ${setup.size} allowed", accent = accent) {
        if (setup.isEmpty()) Text("This edition needs nothing allowed beyond what Android asks for as you use it.", color = Liquid.dim, fontSize = 13.sp)
        setup.forEach { s ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = !s.granted) { open(s) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (s.granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (s.granted) "Allowed" else "Not allowed", tint = if (s.granted) accent else Liquid.dim)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(s.title, color = Color.White, fontSize = 15.sp); Text(s.why, color = Liquid.dim, fontSize = 12.sp) }
                if (!s.granted) { Spacer(Modifier.width(8.dp)); Chip("Allow", false, accent) { open(s) } }
            }
        }
    }
}

/** A newer build you downloaded, ready to install over this one; or what this page is for when there is none. */
@Composable
private fun UpdatesCard(accent: Color) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    var update by remember { mutableStateOf<app.ultimate.files.FoundUpdate?>(null) }
    LaunchedEffect(tick) { if (BuildConfig.HAS_FILES) update = withContext(Dispatchers.IO) { runCatching { UpdateWatcher.find(context) }.getOrNull() } }
    GlassCard(title = "Updates", accent = accent) {
        val u = update
        if (u != null) {
            Text("Version ${u.versionName} is downloaded", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Ready to install over this one. Your data stays.", color = Liquid.dim, fontSize = 13.sp)
            LiquidButton("Install", { context.startActivity(Intent(context, UpdateInstallActivity::class.java).putExtra("path", u.file.path)) }, Modifier.fillMaxWidth())
        } else {
            Text("This is version ${BuildConfig.VERSION_NAME}. Nothing newer is downloaded.", color = Color.White, fontSize = 14.sp)
            Text("I look for newer builds you've downloaded and offer to install them here and in a notification.", color = Liquid.dim, fontSize = 13.sp)
            Chip("Look again", false, accent) { tick++ }
        }
    }
}

/** Opt-in habit learning for Home: what it keeps, how to turn it off, and how to wipe it. Off by default. */
@Composable
private fun HabitsCard(habits: app.ultimate.context.HabitStore, accent: Color) {
    val on by habits.enabled.collectAsStateWithLifecycle()
    val count by habits.count.collectAsStateWithLifecycle()
    GlassCard(title = "Habits", accent = accent) {
        Toggle("Learn my habits", null, on, habits::setEnabled)
        Text(
            "When on, Ultimate notes which tool you open and a few plain facts at that moment (time of day, charging, headphones, the tool before). From that it puts the one tool you most likely want first on Home, and says why. It stays on this phone, never guesses without enough evidence, and turning it off deletes what it learned.",
            color = Liquid.dim, fontSize = 12.sp,
        )
        if (on) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Learned from $count opens", Modifier.weight(1f), color = accent, fontSize = 14.sp)
            if (count > 0) Chip("Forget", false, accent) { habits.forget() }
        }
    }
}

/** To the page with every model on the phone. */
@Composable
private fun ModelsLink(accent: Color) {
    val c = LocalContext.current
    GlassCard(title = "AI models", accent = accent) {
        Text("Everything you downloaded: what it is for, how much space it takes, and removing it.", color = Liquid.dim, fontSize = 12.sp)
        Chip("Manage models", true, accent) { c.startActivity(Intent(c, app.ultimate.MainActivity::class.java).putExtra(app.ultimate.MainActivity.EXTRA_TOOL, "models")) }
    }
}

/** Local AI: what it is, whether it is ready, and how to get the model. Nothing it does leaves the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalAiCard(ai: LocalAi, accent: Color) {
    val state by ai.state.collectAsStateWithLifecycle()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(ai::import) }
    GlassCard(title = "Local AI", accent = accent) {
        Text(
            "Needle, a small AI model by Cactus, runs on this phone and turns what you type on Home into actions, like \"turn the volume down to 20\". It only suggests; you tap to do it. Nothing you type leaves the phone.",
            color = Liquid.dim, fontSize = 12.sp,
        )
        when (val s = state) {
            LocalAi.State.Unsupported -> Text("Not available on this phone's processor.", color = Color.White, fontSize = 14.sp)
            LocalAi.State.Missing -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.canDownload) Chip("Download the model (35 MB)", true, accent, ai::download)
                Chip(if (ai.canDownload) "Import a file" else "Import needle3.cact", false, accent) { pick.launch(arrayOf("*/*")) }
            }
            is LocalAi.State.Downloading -> Column {
                Text("Downloading… %.0f%%".format(s.fraction * 100), color = Color.White, fontSize = 14.sp)
                LinearProgressIndicator(progress = { s.fraction }, Modifier.fillMaxWidth(), color = accent)
            }
            LocalAi.State.Loading -> Text("Loading the model…", color = Color.White, fontSize = 14.sp)
            LocalAi.State.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ready. Try typing on Home.", Modifier.weight(1f), color = accent, fontSize = 14.sp)
                Chip("Remove", false, accent, ai::remove)
            }
            is LocalAi.State.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.why, color = Liquid.red, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ai.canDownload) Chip("Try again", true, accent, ai::download)
                    Chip("Import a file", false, accent) { pick.launch(arrayOf("*/*")) }
                }
            }
        }
        if (!ai.canDownload) Text("This edition never goes online. Get needle3.cact from huggingface.co/Cactus-Compute/needle3 on a computer and copy it to the phone.", color = Liquid.dim, fontSize = 11.sp)
    }
}

/** Which two tools sit on the bottom bar beside Home. Library and Activity open from Home and from every tool's top bar. */
@Composable
private fun BottomBarCard(app: UltimateApp, accent: Color) {
    val tabs by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    GlassCard(title = "Bottom bar", accent = accent) {
        Text("Home, then two tools of your choice. Library and Activity are always one tap away: \"See all\" on Home, and the two icons at the top of every tool.", color = Liquid.dim, fontSize = 12.sp)
        tabs.forEachIndexed { slot, id ->
            var open by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Place ${slot + 2}", color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Box {
                    Text(app.tools.firstOrNull { it.id == id }?.let { tabLabel(it) } ?: id, color = accent, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable { open = true }.padding(horizontal = 14.dp, vertical = 8.dp))
                    DropdownMenu(open, { open = false }) {
                        app.tools.sortedBy { it.title }.forEach { t -> DropdownMenuItem({ Text(t.title) }, { app.bottomTabs.choose(slot, t.id); open = false }) }
                    }
                }
            }
        }
    }
}

/** Recent crashes: tap one to see where it happened and copy it to send; or clear the list. */
@Composable
private fun CrashesCard(app: UltimateApp, accent: Color) {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val crashes = remember(tick) { app.insights.crashes().asReversed() }
    val ctx = LocalContext.current
    GlassCard(title = if (crashes.isEmpty()) "Crashes · none" else "Recent crashes", accent = accent) {
        if (crashes.isEmpty()) Text("Nothing has gone wrong that the app noticed. If something does, it is kept here, on this phone, for you to read and send.", color = Liquid.dim, fontSize = 13.sp)
        crashes.take(5).forEach { c ->
            var open by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open = !open }.padding(vertical = 4.dp)) {
                Text(AboutInfo.crashLine(c, relativeTime(c.at)) + "  (v${c.version})", color = Liquid.red, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                if (open) {
                    Text(c.frames.joinToString("\n") { "  at $it" }.ifBlank { "  (no stack kept for this one)" }, color = Liquid.dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Chip("Copy to send", false, accent) { copyText(ctx, "Crash", "Ultimate ${c.version}\n${c.type}: ${c.message.orEmpty()}\n" + c.frames.joinToString("\n") { "  at $it" }) }
                }
            }
        }
        if (crashes.isNotEmpty()) Chip("Clear the list", false, accent) { app.insights.clearCrashes(); tick++ }
    }
}

/** Sending a report: the build's details (with the last crashes) to paste into a message, and the usage report. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportCard(app: UltimateApp, accent: Color) {
    val context = LocalContext.current
    val f = rememberBuildFacts(app)
    var showReport by remember { mutableStateOf(false) }
    GlassCard(title = "Send a report", accent = accent) {
        Text("Copy details puts the version, this phone and the last crashes in one block to paste into a message. The report for Claude tests Alfie and shows what the app has counted on this phone, to read, copy or send.", color = Liquid.dim, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Copy details", false, accent) { copyDetails(context, f.details) }
            Chip("Report for Claude", false, accent) { showReport = true }
        }
    }
    if (showReport) InsightsSheet(app) { showReport = false }
}

@Composable
private fun LicencesCard(accent: Color) {
    GlassCard(title = "Open-source parts", accent = accent) {
        Text(
            "Food table: FoodData Central by the U.S. Department of Agriculture (public domain, Ultimate editions) · Town names by GeoNames.org (CC BY 4.0, Ultimate editions) · Walk into a photo: Depth Anything V2 Small (Apache 2.0) · Lanefall: three.js (MIT) · Board: Lumen on Excalidraw (MIT) with Tesseract (Apache 2.0) · TinyASR by Telegram (Apache 2.0, Ultimate editions) · Silero VAD (MIT) · PDFBox by the Apache Software Foundation, for Android by Tom Roush (Apache 2.0, Ultimate editions) · Kokoro 82M voice by hexgrad and the misaki word list (Apache 2.0) · ONNX Runtime (MIT, Ultimate+) · GTCRN speech cleaning by Xiaobin Rong and others (MIT, Ultimate+) · LaMa eraser by Roman Suvorov and others, packed by OpenCV (Apache 2.0, a download in Ultimate+) · Spleeter by Deezer, packed by sherpa-onnx (MIT, a download in Ultimate+) · Real-ESRGAN general x4v3 by Xintao Wang and others (BSD 3-Clause, Copyright 2021 Xintao Wang, Ultimate+) · pyannote segmentation 3.0 (MIT, a download in Ultimate+) · WeSpeaker ResNet34-LM voice model (CC BY 4.0, a download in Ultimate+), packed by sherpa-onnx · MediaPipe Magic Touch by Google (Apache 2.0, Ultimate editions) · PP-OCRv3 sign reading by PaddlePaddle (Apache 2.0, Ultimate+) · Outfit typeface (SIL Open Font License 1.1) · Jetpack Compose, AndroidX, Media3 and CameraX (Apache 2.0) · Termux terminal view and emulator (Apache 2.0) · Apache MINA SSHD (Apache 2.0, Ultimate+) · ZXing (Apache 2.0) · MediaPipe hand landmarker and gesture recognizer (Apache 2.0, Ultimate editions) · Cactus Needle local AI (Apache 2.0, Ultimate editions) · LiteRT-LM by Google, which runs the optional Gemma 4 model you download yourself (both Apache 2.0, Ultimate editions) · jump3r (LGPL) · libadb-android (Apache 2.0), spake2-java (LGPL-3.0), Conscrypt (Apache 2.0) and Bouncy Castle (MIT), for installing the watch app, Ultimate+ · Google Play services Wearable (Google APIs terms, Ultimate+)",
            color = Liquid.dim, fontSize = 12.sp,
        )
    }
}

private fun copy(context: Context, label: String, text: String) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text)) }

/** When Ultimate was first installed and last updated, in milliseconds; null if Android won't say (or says 0, which is no time at all). */
private fun packageInfo(context: Context): Pair<Long, Long>? = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime to it.lastUpdateTime } }
    .getOrNull()?.takeIf { it.first > 0 }

/** How many permissions this edition can use are currently allowed, and how many apply in total. */
internal fun setupCounts(context: Context): Pair<Int, Int> {
    val list = setupList(context)
    return list.count { it.granted } to list.size
}

/** The permissions this edition can use, whether each is allowed now, and where to allow it. Only what the edition's tools need. */
private fun setupList(c: Context): List<Setup> = buildList {
    val pkg = c.packageName
    val nm = c.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 33) add(Setup("Notifications", "So finished jobs and reminders can tell you.", c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)))
    if (BuildConfig.HAS_FILES) {
        add(Setup("All files access", "Storage map, Clean up, Files and the terminal need to see your folders.", hasAllFiles(c), allFilesIntent(c)))
        add(Setup("Install apps", "To install an update you downloaded.", c.packageManager.canRequestPackageInstalls(), Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg"))))
    }
    if (BuildConfig.HAS_INBOX) add(Setup("Notification access", "To keep your notification history, including deleted messages.", NotificationManagerCompat.getEnabledListenerPackages(c).contains(pkg), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
    if (BuildConfig.HAS_SCREENTIME || BuildConfig.HAS_CHECKUP) add(Setup("Usage access", "Screen time, app sizes and the phone checkup.", Collector(c).hasUsageAccess(), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
    if (BuildConfig.HAS_ORB) add(Setup("Display over other apps", "The floating orb and opening things by themselves.", Settings.canDrawOverlays(c), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))))
    if (BuildConfig.HAS_RULES) add(Setup("Do Not Disturb access", "So rules can silence the phone.", nm.isNotificationPolicyAccessGranted, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
    if (BuildConfig.HAS_INBOX || BuildConfig.HAS_SEND || BuildConfig.HAS_RULES) add(Setup("Keep running in the background", "So notifications, rules and sharing aren't stopped to save battery.",
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg), Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))))
}

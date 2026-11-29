package app.ultimate.launcher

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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.ai.LocalAi
import app.ultimate.checkup.engine.Collector
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidButton
import app.ultimate.core.copyText
import app.ultimate.core.relativeTime
import app.ultimate.files.FoundUpdate
import app.ultimate.files.UpdateInstallActivity
import app.ultimate.files.allFilesIntent
import app.ultimate.files.hasAllFiles
import app.ultimate.home.AboutInfo
import app.ultimate.home.Changelog
import app.ultimate.home.Pitch
import app.ultimate.home.shareWhatItIs
import app.ultimate.home.tabLabel
import app.ultimate.insights.Crash

internal data class SetupItem(val title: String, val why: String, val granted: Boolean, val open: Intent)

/** The permissions this edition can use, whether each is allowed now, and where to allow it. Only what the edition's tools need. */
internal fun buildSetupList(c: Context): List<SetupItem> = buildList {
    val pkg = c.packageName
    val nm = c.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 33) add(
        SetupItem(
            "Notifications",
            "So finished jobs and reminders can tell you.",
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
        ),
    )
    if (BuildConfig.HAS_FILES) {
        add(SetupItem("All files access", "Storage map, Clean up, Files and the terminal need to see your folders.", hasAllFiles(c), allFilesIntent(c)))
        add(
            SetupItem(
                "Install apps",
                "To install an update you downloaded.",
                c.packageManager.canRequestPackageInstalls(),
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg")),
            ),
        )
    }
    if (BuildConfig.HAS_INBOX) add(
        SetupItem(
            "Notification access",
            "To keep your notification history, including deleted messages.",
            NotificationManagerCompat.getEnabledListenerPackages(c).contains(pkg),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        ),
    )
    if (BuildConfig.HAS_SCREENTIME || BuildConfig.HAS_CHECKUP) add(
        SetupItem(
            "Usage access",
            "Screen time, app sizes and the phone checkup.",
            Collector(c).hasUsageAccess(),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
        ),
    )
    if (BuildConfig.HAS_ORB) add(
        SetupItem(
            "Display over other apps",
            "The floating orb and opening things by themselves.",
            Settings.canDrawOverlays(c),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg")),
        ),
    )
    if (BuildConfig.HAS_RULES) add(
        SetupItem(
            "Do Not Disturb access",
            "So rules can silence the phone.",
            nm.isNotificationPolicyAccessGranted,
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        ),
    )
    if (BuildConfig.HAS_INBOX || BuildConfig.HAS_SEND || BuildConfig.HAS_RULES) add(
        SetupItem(
            "Keep running in the background",
            "So notifications, rules and sharing aren't stopped to save battery.",
            c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg),
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
        ),
    )
}

/** When Ultimate was first installed and last updated, in milliseconds; null if Android won't say. */
internal fun readPackageDates(context: Context): Pair<Long, Long>? = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime to it.lastUpdateTime }
}.getOrNull()

internal fun hasInternetPermission(context: Context): Boolean =
    context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName) == PackageManager.PERMISSION_GRANTED

internal fun copyDetailsText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Ultimate details", text))
    Toast.makeText(context, "Copied. Paste it into a message.", Toast.LENGTH_SHORT).show()
}

internal val OPEN_SOURCE_NOTICES: List<Pair<String, String>> = listOf(
    "Jetpack Compose, AndroidX, Media3 and CameraX" to "Apache 2.0",
    "Termux terminal view and emulator" to "Apache 2.0",
    "Apache MINA SSHD" to "Apache 2.0, Ultimate+",
    "ZXing" to "Apache 2.0",
    "MediaPipe hand landmarker and gesture recognizer" to "Apache 2.0, Ultimate editions",
    "Cactus Needle local AI" to "Apache 2.0, Ultimate editions",
    "jump3r" to "LGPL",
    "libadb-android, spake2-java, Conscrypt and Bouncy Castle" to "Apache 2.0 / LGPL-3.0 / MIT — watch installer, Ultimate+",
    "Google Play services Wearable" to "Google APIs terms, Ultimate+",
)

// ---- App & features (Local AI, habit learning, bottom bar)

internal fun LazyListScope.appFeatureItems(app: UltimateApp, s: LauncherSettings) {
    app.localAi?.let { ai -> item(key = "local-ai") { UnifiedLocalAiCard(ai, s) } }
    item(key = "habits") { UnifiedHabitsCard(app.habits, s) }
    if (app.tools.size > 1) item(key = "bottom-bar") { UnifiedBottomBarCard(app, s) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnifiedLocalAiCard(ai: LocalAi, s: LauncherSettings) {
    val state by ai.state.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(ai::import) }
    GlassCard(title = "Local AI", accent = s.ink) {
        Text(
            "Needle, a small AI model by Cactus, runs on this phone and turns what you type on Home into actions, like \"turn the volume down to 20\". It only suggests; you tap to do it. Nothing you type leaves the phone.",
            color = Liquid.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        when (val st = state) {
            LocalAi.State.Unsupported -> Text("Not available on this phone's processor.", color = Color.White, fontSize = 14.sp)
            LocalAi.State.Missing -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.canDownload) Chip("Download the model (35 MB)", true, s.ink, ai::download)
                Chip(if (ai.canDownload) "Import a file" else "Import needle3.cact", false, s.ink) { pick.launch(arrayOf("*/*")) }
            }
            is LocalAi.State.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Downloading… %.0f%%".format(st.fraction * 100), color = Color.White, fontSize = 14.sp)
                LinearProgressIndicator(
                    progress = { st.fraction },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                    color = s.ink,
                    trackColor = Liquid.line,
                )
            }
            LocalAi.State.Loading -> Text("Loading the model…", color = Color.White, fontSize = 14.sp)
            LocalAi.State.Ready -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ready. Try typing on Home.", color = s.ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Chip("Remove", false, s.ink, ai::remove)
            }
            is LocalAi.State.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(st.why, color = Liquid.red, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ai.canDownload) Chip("Try again", true, s.ink, ai::download)
                    Chip("Import a file", false, s.ink) { pick.launch(arrayOf("*/*")) }
                }
            }
        }
        if (!ai.canDownload) Text(
            "This edition never goes online. Get needle3.cact from huggingface.co/Cactus-Compute/needle3 on a computer and copy it to the phone.",
            color = Liquid.dim,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
    }
}

@Composable
private fun UnifiedHabitsCard(habits: app.ultimate.context.HabitStore, s: LauncherSettings) {
    val on by habits.enabled.collectAsStateWithLifecycle()
    val count by habits.count.collectAsStateWithLifecycle()
    GlassCard(title = "Learn my habits", accent = s.inkB) {
        Toggle("Learn my habits", null, on, habits::setEnabled)
        Text(
            "When on, Ultimate notes which tool you open and a few plain facts at that moment (time of day, charging, headphones, the tool before). From that it puts the one tool you most likely want first on Home, and says why. It stays on this phone, never guesses without enough evidence, and turning it off deletes what it learned.",
            color = Liquid.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        if (on) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Learned from $count opens", color = s.ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(
                "Forget",
                color = if (count > 0) Color.White else Liquid.dim,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (count > 0) Color(0x22FFFFFF) else Color(0x0EFFFFFF))
                    .clickable(enabled = count > 0) { habits.forget() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun UnifiedBottomBarCard(app: UltimateApp, s: LauncherSettings) {
    val tabs by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    GlassCard(title = "Bottom bar", accent = s.ink) {
        Text(
            "Home, then two tools of your choice. Library and Activity are always one tap away: \"See all\" on Home, and the two icons at the top of every tool.",
            color = Liquid.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        tabs.forEachIndexed { slot, id ->
            var open by remember { mutableStateOf(false) }
            val chosen = app.tools.firstOrNull { it.id == id }?.let { tabLabel(it) } ?: id
            Box(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x18FFFFFF))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                        .clickable { open = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Place ${slot + 2}: $chosen", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ExpandMore, null, tint = s.ink, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(open, { open = false }) {
                    app.tools.sortedBy { it.title }.forEach { t ->
                        DropdownMenuItem({ Text(t.title) }, { app.bottomTabs.choose(slot, t.id); open = false })
                    }
                }
            }
        }
    }
}

// ---- About (version, build, edition, device, internet yes/no, details copy, privacy, pitch, tools)

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.aboutItems(
    app: UltimateApp,
    context: Context,
    s: LauncherSettings,
    internet: Boolean,
    packageDates: Pair<Long, Long>?,
    details: String,
    onOpenReport: () -> Unit,
) {
    val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
    item(key = "about-hero") {
        GlassCard(accent = s.ink) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(s.ink.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = s.ink, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(edition, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Version ${BuildConfig.VERSION_NAME}", color = s.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
            Text("Build ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE}", color = Liquid.dim, fontSize = 13.sp)
            packageDates?.let { (first, updated) ->
                val dateText = "Installed ${relativeTime(first)}" + if (updated > first + 60_000) " · updated ${relativeTime(updated)}" else ""
                Text(dateText, color = Liquid.dim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(2.dp))
            AboutFactRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
            AboutFactRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            AboutFactRow("Internet permission", if (internet) "Yes (on demand)" else "No (offline)", valueColor = if (internet) s.ink else Liquid.green)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(s.ink)
                        .clickable { copyDetailsText(context, details) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = Color(0xFF0A0E14), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy details", color = Color(0xFF0A0E14), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Chip("Usage report", false, s.ink, onOpenReport)
            }
        }
    }
    item(key = "about-privacy") {
        GlassCard(title = "Privacy", accent = s.inkB) {
            Text(
                if (internet) "This edition is allowed to use the internet, only for what you turn on: sharing with your computer, SSH, network tools and AI with your own key. No ads, no analytics, no accounts."
                else "This edition has no internet permission, so it cannot send anything anywhere. Everything stays on this phone. No ads, no analytics, no accounts.",
                color = Liquid.dim,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
    item(key = "about-pitch") {
        GlassCard(title = "What is $edition?", accent = s.ink) {
            Text(Pitch.text(edition, app.tools.size), color = Color(0xFFDCE5F0), fontSize = 13.sp, lineHeight = 19.sp)
            Chip("Share what it is", false, s.ink) { shareWhatItIs(context, edition, app.tools.size) }
        }
    }
    item(key = "about-tools") {
        GlassCard(title = "Tools in this edition · ${app.tools.size}", accent = s.inkB) {
            Text(app.tools.joinToString(" · ") { it.title }, color = Liquid.dim, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun AboutFactRow(label: String, value: String, valueColor: Color = Color.White) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Liquid.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// ---- What's new (changelog)

internal fun LazyListScope.whatsNewItems(s: LauncherSettings, showAll: Boolean, onShowAll: () -> Unit) {
    val entries = Changelog.recent(BuildConfig.VERSION_NAME, count = if (showAll) Changelog.entries.size else 6)
    items(entries, key = { "cl-${it.version}" }) { e ->
        val current = e.version == BuildConfig.VERSION_NAME
        GlassCard(
            title = if (current) "${e.version} · this one" else e.version,
            accent = if (current) s.ink else s.inkB,
        ) {
            e.notes.forEach { note ->
                Text("• $note", color = Color(0xFFDCE5F0), fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }
    if (!showAll && Changelog.entries.size > entries.size) {
        item(key = "cl-more") {
            Chip("Show all ${Changelog.entries.size} releases", false, s.ink, onShowAll)
        }
    }
}

// ---- Permissions & setup

internal fun LazyListScope.permissionsItems(context: Context, setup: List<SetupItem>, s: LauncherSettings) {
    val allowed = setup.count { it.granted }
    item(key = "perm-summary") {
        GlassCard(title = "Setup · $allowed of ${setup.size} allowed", accent = s.ink) {
            if (setup.isEmpty()) {
                Text("No extra system permissions are needed for this edition.", color = Liquid.dim, fontSize = 13.sp)
            } else {
                Text(
                    "Each permission is optional and used only by the tool that asks for it. Return here after allowing one to see it updated.",
                    color = Liquid.dim,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
    items(setup, key = { "perm-${it.title}" }) { item ->
        GlassCard(accent = if (item.granted) Liquid.green else s.inkB) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !item.granted) { runCatching { context.startActivity(item.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (item.granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (item.granted) "Allowed" else "Not allowed",
                    tint = if (item.granted) Liquid.green else Liquid.dim,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(item.why, color = Liquid.dim, fontSize = 12.sp, lineHeight = 17.sp)
                }
                if (!item.granted) {
                    Spacer(Modifier.width(8.dp))
                    Chip("Allow", false, s.ink) { runCatching { context.startActivity(item.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                }
            }
        }
    }
}

// ---- Updates (where edition has HAS_FILES)

internal fun LazyListScope.updatesItems(
    context: Context,
    update: FoundUpdate?,
    s: LauncherSettings,
    checkedCount: Int,
    onRecheck: () -> Unit,
) {
    item(key = "updates-card") {
        GlassCard(title = "App updates", accent = s.ink, live = update != null) {
            if (update != null) {
                Text("Version ${update.versionName} is downloaded", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Ready to install over this one. Your data stays.", color = Liquid.dim, fontSize = 13.sp)
                LiquidButton(
                    "Install",
                    { context.startActivity(Intent(context, UpdateInstallActivity::class.java).putExtra("path", update.file.path)) },
                    Modifier.fillMaxWidth(),
                )
            } else {
                Text("No newer build found in Downloads.", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    "I look for newer builds you've downloaded and offer to install them here and in a notification.",
                    color = Liquid.dim,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
            Chip("Check Downloads again", false, s.ink, onRecheck)
            if (checkedCount > 0 && update == null) {
                Text("Checked Downloads — no newer signed APK found.", color = Liquid.dim, fontSize = 12.sp)
            }
            Text(
                "Only APKs signed with the same key as this installed build are offered.",
                color = Liquid.dim,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
    }
}

// ---- Crashes & reports

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.crashesItems(
    app: UltimateApp,
    context: Context,
    crashes: List<Crash>,
    details: String,
    s: LauncherSettings,
    onCleared: () -> Unit,
    onOpenReport: () -> Unit,
) {
    item(key = "crashes-card") {
        GlassCard(
            title = if (crashes.isEmpty()) "Crashes · none" else "Recent crashes · ${crashes.size}",
            accent = if (crashes.isEmpty()) s.ink else Liquid.red,
        ) {
            if (crashes.isEmpty()) {
                Text("No crashes recorded on this phone.", color = Liquid.dim, fontSize = 13.sp)
            } else {
                Text("Tap a crash to inspect its stack trace and copy it to send.", color = Liquid.dim, fontSize = 12.sp)
                crashes.take(5).forEach { c ->
                    var open by remember(c.at, c.type) { mutableStateOf(false) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x14FFFFFF))
                            .clickable { open = !open }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            AboutInfo.crashLine(c, relativeTime(c.at)) + "  (v${c.version})",
                            color = Liquid.red,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (open) {
                            Text(
                                c.frames.joinToString("\n") { "  at $it" }.ifBlank { "  (no stack kept for this one)" },
                                color = Liquid.dim,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Chip("Copy to send", false, s.ink) {
                                copyText(
                                    context,
                                    "Crash",
                                    "Ultimate ${c.version}\n${c.type}: ${c.message.orEmpty()}\n" + c.frames.joinToString("\n") { "  at $it" },
                                )
                            }
                        }
                    }
                }
                Chip("Clear the list", false, Liquid.red) {
                    app.insights.clearCrashes()
                    onCleared()
                }
            }
        }
    }
    item(key = "send-report-card") {
        GlassCard(title = "Send a report", accent = s.inkB) {
            Text(
                "Export a usage and crash report to copy, save or share, or copy build details for a message. Nothing leaves this phone unless you share it.",
                color = Liquid.dim,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Usage report", true, s.ink, onOpenReport)
                Chip("Copy details", false, s.ink) { copyDetailsText(context, details) }
            }
        }
    }
}

// ---- Open-source notices

internal fun LazyListScope.noticesItems(s: LauncherSettings) {
    item(key = "notices-card") {
        GlassCard(title = "Open-source parts", accent = s.ink) {
            OPEN_SOURCE_NOTICES.forEach { (name, license) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(license, color = Liquid.dim, fontSize = 12.sp)
                }
            }
        }
    }
}

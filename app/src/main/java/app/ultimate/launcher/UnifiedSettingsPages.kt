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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.ai.LocalAi
import app.ultimate.checkup.engine.Collector
import app.ultimate.core.GooeySwitch
import app.ultimate.core.Liquid
import app.ultimate.core.copyText
import app.ultimate.core.openAppSettings
import app.ultimate.core.relativeTime
import app.ultimate.core.rememberLightTick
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

/** Test tag attached to the root of the one unified Settings composable regardless of entry point. */
const val SETTINGS_ROOT_TAG = "unified_settings_root"

/** Test tag attached to the scrollable hub list inside unified Settings. */
const val SETTINGS_HUB_LIST_TAG = "unified_settings_hub_list"

/** True only in editions whose manifest declares [HomeActivity] (Ultimate and Ultimate+). Single-tool editions return false. */
fun hasLauncher(context: Context): Boolean {
    val home = Intent().setClassName(context.packageName, HomeActivity::class.java.name)
    return runCatching { context.packageManager.resolveActivity(home, 0) != null }.getOrDefault(false)
}

/** Palette derived from the active [LookTokens] and [LauncherSettings] so unified Settings renders cleanly in Aurora, Pulse and Paper. */
@Immutable
internal data class SettingsPalette(
    val light: Boolean,
    val bgColors: List<Color>,
    val fg: Color,
    val dim: Color,
    val accent: Color,
    val accentB: Color,
    val onAccent: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val cardBorder: Color,
    val chipBg: Color,
    val inputBg: Color,
    val inputBorder: Color,
    val ok: Color,
    val hazard: Color,
    val face: FontFamily,
    val subtleBg: Color,
)

internal fun settingsPalette(look: LookTokens, s: LauncherSettings): SettingsPalette {
    if (look.light) {
        return SettingsPalette(
            light = true,
            bgColors = Backdrop.Paper.colors,
            fg = look.fg,
            dim = look.dim,
            accent = Accent.Ink.a,
            accentB = Accent.Ink.b,
            onAccent = Color(0xFFF7F2E8),
            cardTop = Color(0xFFFAF6EE),
            cardBottom = Color(0xFFF0E9DB),
            cardBorder = Color(0xFF1E1B16).copy(alpha = 0.14f),
            chipBg = Color(0x161E1B16),
            inputBg = Color(0xFFFAF6EE),
            inputBorder = Color(0xFF1E1B16).copy(alpha = 0.22f),
            ok = look.ok,
            hazard = look.hazard,
            face = look.face,
            subtleBg = Color(0x121E1B16),
        )
    }
    val pulse = look == LookTokens.Pulse || s.backdrop == Backdrop.Pulse
    return SettingsPalette(
        light = false,
        bgColors = if (pulse) Backdrop.Pulse.colors else listOf(Color(0xFF080B10), Color(0xFF080B10)),
        fg = if (pulse) look.fg else Color.White,
        dim = if (pulse) look.dim else Liquid.dim,
        accent = if (pulse) look.pulse else s.ink,
        accentB = if (pulse) Accent.Ice.b else s.inkB,
        onAccent = Color(0xFF0A0E14),
        cardTop = if (pulse) Color(0xFF0B141E) else Liquid.glassTop,
        cardBottom = if (pulse) Color(0xFF070D15) else Liquid.glass,
        cardBorder = if (pulse) look.grid else Color.White.copy(alpha = 0.10f),
        chipBg = Color(0x22FFFFFF),
        inputBg = if (pulse) Color(0xFF09121B) else Color(0xFF0F151D),
        inputBorder = if (pulse) look.grid else Liquid.line,
        ok = look.ok,
        hazard = look.hazard,
        face = look.face,
        subtleBg = Color(0x14FFFFFF),
    )
}

/** Card surface matching the active Settings palette (dark Liquid glass, Pulse HUD frame, or warm Paper card). */
@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color,
    palette: SettingsPalette,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardTop, palette.cardBottom)))
            .border(BorderStroke(1.dp, palette.cardBorder), shape)
            .padding(horizontal = if (Liquid.compact()) 14.dp else 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(title, color = palette.fg, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, fontFamily = palette.face)
            }
        }
        content()
    }
}

/** Rounded pill button that respects the active dark/Pulse/Paper palette. */
@Composable
internal fun SettingsActionButton(
    text: String,
    onClick: () -> Unit,
    palette: SettingsPalette,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(24.dp)
    val bg = when {
        !enabled -> SolidColor(palette.subtleBg)
        primary -> Brush.horizontalGradient(listOf(palette.accent, palette.accentB))
        else -> SolidColor(palette.chipBg)
    }
    val fg = when {
        !enabled -> palette.dim
        primary -> palette.onAccent
        else -> palette.fg
    }
    val border = if (primary || !enabled) null else BorderStroke(1.dp, palette.cardBorder)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFamily = palette.face)
    }
}

/** Search / single-line input styled for both dark/Pulse and light Paper sheets. */
@Composable
internal fun SettingsInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSend: () -> Unit,
    palette: SettingsPalette,
    modifier: Modifier = Modifier,
    sendLabel: String = "Open",
    sendEnabled: Boolean = value.isNotBlank(),
    showClear: Boolean = false,
) {
    val focus = LocalFocusManager.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(28.dp)
    fun send() { if (sendEnabled) { focus.clearFocus(); onSend() } }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(palette.inputBg)
            .border(BorderStroke(if (focused) 1.5.dp else 1.dp, if (focused) palette.accent else palette.inputBorder), shape)
            .padding(start = 20.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = palette.dim, fontSize = 15.sp, maxLines = 1, fontFamily = palette.face)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                interactionSource = source,
                textStyle = TextStyle(color = palette.fg, fontSize = 15.sp, fontFamily = palette.face),
                cursorBrush = SolidColor(palette.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
        }
        if (showClear && value.isNotEmpty()) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onValueChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, null, tint = palette.dim, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (sendEnabled) Brush.linearGradient(listOf(palette.accent, palette.accentB))
                    else SolidColor(palette.subtleBg),
                )
                .clickable(enabled = sendEnabled) { send() }
                .semantics { contentDescription = sendLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = if (sendEnabled) palette.onAccent else palette.dim, modifier = Modifier.size(20.dp))
        }
    }
}

/** One permission or Android setup item that this edition can use. */
internal data class SetupItem(val title: String, val why: String, val granted: Boolean, val open: Intent)

/** The permissions this edition can use, whether each is allowed now, and where to allow it. Only what the edition's tools need. */
internal fun setupList(c: Context): List<SetupItem> = buildList {
    val pkg = c.packageName
    val nm = c.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 33) {
        add(
            SetupItem(
                "Notifications",
                "So finished jobs and reminders can tell you.",
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
            ),
        )
    }
    if (BuildConfig.HAS_FILES) {
        add(SetupItem("All files access", "Storage map, Clean up, Files and the terminal need to see your folders.", hasAllFiles(c), allFilesIntent(c)))
        add(SetupItem("Install apps", "To install an update you downloaded.", c.packageManager.canRequestPackageInstalls(), Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg"))))
    }
    if (BuildConfig.HAS_INBOX) {
        add(SetupItem("Notification access", "To keep your notification history, including deleted messages.", NotificationManagerCompat.getEnabledListenerPackages(c).contains(pkg), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
    }
    if (BuildConfig.HAS_SCREENTIME || BuildConfig.HAS_CHECKUP) {
        add(SetupItem("Usage access", "Screen time, app sizes and the phone checkup.", Collector(c).hasUsageAccess(), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
    }
    if (BuildConfig.HAS_ORB) {
        add(SetupItem("Display over other apps", "The floating orb and opening things by themselves.", Settings.canDrawOverlays(c), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))))
    }
    if (BuildConfig.HAS_RULES) {
        add(SetupItem("Do Not Disturb access", "So rules can silence the phone.", nm.isNotificationPolicyAccessGranted, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
    }
    if (BuildConfig.HAS_INBOX || BuildConfig.HAS_SEND || BuildConfig.HAS_RULES) {
        add(
            SetupItem(
                "Keep running in the background",
                "So notifications, rules and sharing aren't stopped to save battery.",
                c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg),
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
            ),
        )
    }
}

/** When Ultimate was first installed and last updated, in milliseconds; null if Android won't say. */
internal fun installTimestamps(context: Context): Pair<Long, Long>? =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { it.firstInstallTime to it.lastUpdateTime } }.getOrNull()

private fun copyDetailsToClipboard(context: Context, details: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Ultimate details", details))
    Toast.makeText(context, "Copied. Paste it into a message.", Toast.LENGTH_SHORT).show()
}

private const val OPEN_SOURCE_NOTICES_SUMMARY =
    "Jetpack Compose, AndroidX, Media3 and CameraX (Apache 2.0) · " +
        "Termux terminal view and emulator (Apache 2.0) · " +
        "Apache MINA SSHD (Apache 2.0, Ultimate+) · " +
        "ZXing (Apache 2.0) · " +
        "MediaPipe hand landmarker and gesture recognizer (Apache 2.0, Ultimate editions) · " +
        "Cactus Needle local AI (Apache 2.0, Ultimate editions) · " +
        "jump3r (LGPL) · " +
        "libadb-android (Apache 2.0), spake2-java (LGPL-3.0), Conscrypt (Apache 2.0) and Bouncy Castle (MIT), for installing the watch app, Ultimate+ · " +
        "Google Play services Wearable (Google APIs terms, Ultimate+)"

private val OPEN_SOURCE_NOTICE_ITEMS = listOf(
    "Jetpack Compose, AndroidX, Media3 and CameraX" to "Apache 2.0",
    "Termux terminal view and emulator" to "Apache 2.0",
    "Apache MINA SSHD" to "Apache 2.0 · Ultimate+",
    "ZXing" to "Apache 2.0",
    "MediaPipe hand landmarker and gesture recognizer" to "Apache 2.0 · Ultimate editions",
    "Cactus Needle local AI" to "Apache 2.0 · Ultimate editions",
    "jump3r" to "LGPL",
    "libadb-android (Apache 2.0), spake2-java (LGPL-3.0), Conscrypt (Apache 2.0) and Bouncy Castle (MIT)" to "Watch installer · Ultimate+",
    "Google Play services Wearable" to "Google APIs terms · Ultimate+",
)

// ── Unified non-launcher pages ────────────────────────────────────────────────────────────

internal fun LazyListScope.generalItems(app: UltimateApp?, palette: SettingsPalette) {
    if (app == null) {
        item {
            SettingsCard(title = "General", accent = palette.accent, palette = palette) {
                Text("App preferences are available when Ultimate is running.", color = palette.dim, fontSize = 13.sp, fontFamily = palette.face)
            }
        }
        return
    }
    app.localAi?.let { ai ->
        item(key = "general-local-ai") { LocalAiSettingsCard(ai, palette) }
    }
    item(key = "general-habits") { HabitsSettingsCard(app.habits, palette) }
    if (app.tools.size > 1) {
        item(key = "general-bottom-bar") { BottomBarSettingsCard(app, palette) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalAiSettingsCard(ai: LocalAi, palette: SettingsPalette) {
    val state by ai.state.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(ai::import) }
    SettingsCard(title = "Local AI", accent = palette.accent, palette = palette) {
        Text(
            "Needle, a small AI model by Cactus, runs on this phone and turns what you type on Home into actions, like \"turn the volume down to 20\". It only suggests; you tap to do it. Nothing you type leaves the phone.",
            color = palette.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = palette.face,
        )
        when (val s = state) {
            LocalAi.State.Unsupported -> Text("Not available on this phone's processor.", color = palette.fg, fontSize = 14.sp, fontFamily = palette.face)
            LocalAi.State.Missing -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.canDownload) SettingsActionButton("Download the model (35 MB)", ai::download, palette, primary = true)
                SettingsActionButton(if (ai.canDownload) "Import a file" else "Import needle3.cact", { pick.launch(arrayOf("*/*")) }, palette)
            }
            is LocalAi.State.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Downloading… %.0f%%".format(s.fraction * 100), color = palette.fg, fontSize = 14.sp, fontFamily = palette.face)
                LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.subtleBg)
            }
            LocalAi.State.Loading -> Text("Loading the model…", color = palette.fg, fontSize = 14.sp, fontFamily = palette.face)
            LocalAi.State.Ready -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ready. Try typing on Home.", Modifier.weight(1f), color = palette.ok, fontSize = 14.sp, fontFamily = palette.face)
                SettingsActionButton("Remove", ai::remove, palette)
            }
            is LocalAi.State.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.why, color = palette.hazard, fontSize = 13.sp, fontFamily = palette.face)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ai.canDownload) SettingsActionButton("Try again", ai::download, palette, primary = true)
                    SettingsActionButton("Import a file", { pick.launch(arrayOf("*/*")) }, palette)
                }
            }
        }
        if (!ai.canDownload) {
            Text(
                "This edition never goes online. Get needle3.cact from huggingface.co/Cactus-Compute/needle3 on a computer and copy it to the phone.",
                color = palette.dim,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = palette.face,
            )
        }
    }
}

@Composable
private fun HabitsSettingsCard(habits: app.ultimate.context.HabitStore, palette: SettingsPalette) {
    val on by habits.enabled.collectAsStateWithLifecycle()
    val count by habits.count.collectAsStateWithLifecycle()
    SettingsCard(title = "Learn my habits", accent = palette.accentB, palette = palette) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Learn my habits", Modifier.weight(1f), color = palette.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = palette.face)
            GooeySwitch(on, habits::setEnabled)
        }
        Text(
            "When on, Ultimate notes which tool you open and a few plain facts at that moment (time of day, charging, headphones, the tool before). From that it puts the one tool you most likely want first on Home, and says why. It stays on this phone, never guesses without enough evidence, and turning it off deletes what it learned.",
            color = palette.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = palette.face,
        )
        if (on) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Learned from $count opens", Modifier.weight(1f), color = palette.accent, fontSize = 14.sp, fontFamily = palette.face)
                SettingsActionButton("Forget", { habits.forget() }, palette, enabled = count > 0)
            }
        }
    }
}

@Composable
private fun BottomBarSettingsCard(app: UltimateApp, palette: SettingsPalette) {
    val tabs by app.bottomTabs.tabs.collectAsStateWithLifecycle()
    SettingsCard(title = "Bottom bar", accent = palette.accent, palette = palette) {
        Text(
            "Home, then two tools of your choice. Library and Activity are always one tap away: \"See all\" on Home, and the two icons at the top of every tool.",
            color = palette.dim,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = palette.face,
        )
        tabs.forEachIndexed { slot, id ->
            var open by remember { mutableStateOf(false) }
            val chosen = app.tools.firstOrNull { it.id == id }?.let { tabLabel(it) } ?: id
            Box(Modifier.fillMaxWidth()) {
                SettingsActionButton(
                    text = "Place ${slot + 2}: $chosen",
                    onClick = { open = true },
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownMenu(open, { open = false }) {
                    app.tools.sortedBy { it.title }.forEach { t ->
                        DropdownMenuItem(
                            text = { Text(t.title) },
                            onClick = { app.bottomTabs.choose(slot, t.id); open = false },
                        )
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.permissionsItems(context: Context, setup: List<SetupItem>, palette: SettingsPalette) {
    item(key = "permissions-card") {
        val header = if (setup.isNotEmpty()) "Setup · ${setup.count { it.granted }} of ${setup.size} allowed" else "Permissions & setup"
        SettingsCard(title = header, accent = palette.accent, palette = palette) {
            if (setup.isEmpty()) {
                Text("No extra permissions are needed for this edition.", color = palette.dim, fontSize = 13.sp, fontFamily = palette.face)
            } else {
                setup.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !s.granted) { runCatching { context.startActivity(s.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (s.granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            if (s.granted) "Allowed" else "Not allowed",
                            tint = if (s.granted) palette.ok else palette.dim,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = palette.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = palette.face)
                            Text(s.why, color = palette.dim, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = palette.face)
                        }
                        if (!s.granted) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Allow",
                                color = palette.onAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = palette.face,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.accent)
                                    .clickable { runCatching { context.startActivity(s.open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            SettingsActionButton(
                text = "App info in Android settings",
                onClick = { runCatching { openAppSettings(context, context.packageName) } },
                palette = palette,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal fun LazyListScope.updatesItems(
    context: Context,
    update: FoundUpdate?,
    palette: SettingsPalette,
    onRecheck: () -> Unit,
) {
    item(key = "updates-card") {
        SettingsCard(title = "Downloaded builds", accent = palette.accent, palette = palette) {
            if (update != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accent.copy(alpha = if (palette.light) 0.10f else 0.14f))
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Version ${update.versionName} is downloaded",
                        color = palette.fg,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = palette.face,
                    )
                    Text(
                        "Ready to install over this one. Your data stays.",
                        color = palette.dim,
                        fontSize = 13.sp,
                        fontFamily = palette.face,
                    )
                    SettingsActionButton(
                        text = "Install",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(context, UpdateInstallActivity::class.java)
                                        .putExtra("path", update.file.path)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        palette = palette,
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Text(
                    "Installed: Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    color = palette.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = palette.face,
                )
                Text(
                    "I look for newer builds you've downloaded and offer to install them here and in a notification.",
                    color = palette.dim,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontFamily = palette.face,
                )
            }
            SettingsActionButton("Check Downloads again", onRecheck, palette, modifier = Modifier.fillMaxWidth())
        }
    }
}

internal fun LazyListScope.whatsNewItems(
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    palette: SettingsPalette,
) {
    val entries = if (showAll) Changelog.entries else Changelog.recent(BuildConfig.VERSION_NAME)
    items(entries, key = { "changelog-${it.version}" }) { e ->
        val isCurrent = e.version == BuildConfig.VERSION_NAME
        SettingsCard(
            title = e.version + if (isCurrent) " · this one" else "",
            accent = if (isCurrent) palette.accent else palette.accentB,
            palette = palette,
        ) {
            e.notes.forEach { note ->
                Text(
                    "• $note",
                    color = palette.fg.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontFamily = palette.face,
                )
            }
        }
    }
    if (Changelog.entries.size > Changelog.recent(BuildConfig.VERSION_NAME).size) {
        item(key = "changelog-more") {
            SettingsActionButton(
                text = if (showAll) "Show recent only" else "Show all ${Changelog.entries.size} releases",
                onClick = onToggleShowAll,
                palette = palette,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.crashesItems(
    context: Context,
    app: UltimateApp?,
    crashes: List<Crash>,
    details: String,
    palette: SettingsPalette,
    onClearCrashes: () -> Unit,
    onOpenReport: () -> Unit,
) {
    item(key = "crashes-list") {
        SettingsCard(
            title = if (crashes.isEmpty()) "Crashes · none" else "Recent crashes (${crashes.size})",
            accent = if (crashes.isEmpty()) palette.ok else palette.hazard,
            palette = palette,
        ) {
            if (crashes.isEmpty()) {
                Text("No crashes recorded on this phone.", color = palette.dim, fontSize = 13.sp, fontFamily = palette.face)
            } else {
                Text("Tap a crash to inspect its stack trace and copy it.", color = palette.dim, fontSize = 12.sp, fontFamily = palette.face)
                crashes.take(5).forEach { c ->
                    var open by remember(c.at, c.type) { mutableStateOf(false) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtleBg)
                            .clickable { open = !open }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            AboutInfo.crashLine(c, relativeTime(c.at)) + "  (v${c.version})",
                            color = palette.hazard,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (open) {
                            Text(
                                c.frames.joinToString("\n") { "  at $it" }.ifBlank { "  (no stack kept for this one)" },
                                color = palette.dim,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            SettingsActionButton(
                                text = "Copy to send",
                                onClick = {
                                    copyText(
                                        context,
                                        "Crash",
                                        "Ultimate ${c.version}\n${c.type}: ${c.message.orEmpty()}\n" + c.frames.joinToString("\n") { "  at $it" },
                                    )
                                },
                                palette = palette,
                                icon = Icons.Rounded.ContentCopy,
                            )
                        }
                    }
                }
                SettingsActionButton("Clear the list", onClearCrashes, palette, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    item(key = "crashes-report") {
        SettingsCard(title = "Send a report", accent = palette.accent, palette = palette) {
            Text(
                "Build a local report of which tools you use, any crashes, and your notes. Nothing leaves this phone unless you share it.",
                color = palette.dim,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = palette.face,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (app != null) {
                    SettingsActionButton("Usage report", onOpenReport, palette, primary = true)
                }
                SettingsActionButton(
                    text = "Copy details",
                    onClick = { copyDetailsToClipboard(context, details) },
                    palette = palette,
                    icon = Icons.Rounded.ContentCopy,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.aboutItems(
    context: Context,
    app: UltimateApp?,
    edition: String,
    installInfo: Pair<Long, Long>?,
    internet: Boolean,
    details: String,
    palette: SettingsPalette,
    onOpenReport: () -> Unit,
) {
    val toolNames = app?.tools?.map { it.title }.orEmpty()
    val deviceLine = run {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val mdl = Build.MODEL.orEmpty().trim()
        when {
            mdl.isEmpty() -> mfg.ifEmpty { "Android device" }
            mfg.isEmpty() || mdl.startsWith(mfg, ignoreCase = true) -> mdl
            else -> "$mfg $mdl"
        }
    }
    val androidLine = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    item(key = "about-hero") {
        SettingsCard(accent = palette.accent, palette = palette) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(palette.accent.copy(alpha = if (palette.light) 0.14f else 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accent, modifier = Modifier.size(26.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(edition, color = palette.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = palette.face)
                    Text("Version ${BuildConfig.VERSION_NAME}", color = palette.accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = palette.face)
                }
            }
            Text("Build ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE}", color = palette.dim, fontSize = 13.sp, fontFamily = palette.face)
            installInfo?.let {
                val installedText = "Installed ${relativeTime(it.first)}" + if (it.second > it.first + 60_000) " · updated ${relativeTime(it.second)}" else ""
                Text(installedText, color = palette.dim, fontSize = 12.sp, fontFamily = palette.face)
            }
            Spacer(Modifier.height(2.dp))
            AboutFactRow("Device", deviceLine, palette)
            AboutFactRow("System", androidLine, palette)
            AboutFactRow("Internet permission", if (internet) "Yes" else "No (offline)", palette, valueColor = if (internet) palette.fg else palette.ok)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsActionButton(
                    text = "Copy details",
                    onClick = { copyDetailsToClipboard(context, details) },
                    palette = palette,
                    primary = true,
                    icon = Icons.Rounded.ContentCopy,
                )
                if (app != null) {
                    SettingsActionButton("Usage report", onOpenReport, palette)
                }
            }
        }
    }
    item(key = "about-privacy") {
        SettingsCard(title = "Privacy", accent = palette.ok, palette = palette) {
            Text(
                if (internet) "This edition is allowed to use the internet, only for what you turn on: sharing with your computer, SSH, network tools and AI with your own key. No ads, no analytics, no accounts."
                else "This edition has no internet permission, so it cannot send anything anywhere. Everything stays on this phone. No ads, no analytics, no accounts.",
                color = palette.dim,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = palette.face,
            )
        }
    }
    item(key = "about-pitch") {
        SettingsCard(title = "What is $edition?", accent = palette.accentB, palette = palette) {
            Text(Pitch.text(edition, toolNames.size), color = palette.dim, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = palette.face)
            SettingsActionButton(
                text = "Share what it is",
                onClick = { runCatching { shareWhatItIs(context, edition, toolNames.size) } },
                palette = palette,
                icon = Icons.Rounded.Share,
            )
        }
    }
    if (toolNames.isNotEmpty()) {
        item(key = "about-tools") {
            SettingsCard(title = "Tools in this edition · ${toolNames.size}", accent = palette.accent, palette = palette) {
                Text(toolNames.joinToString(" · "), color = palette.dim, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = palette.face)
            }
        }
    }
}

@Composable
private fun AboutFactRow(label: String, value: String, palette: SettingsPalette, valueColor: Color = palette.fg) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, color = palette.dim, fontSize = 13.sp, fontFamily = palette.face, modifier = Modifier.padding(end = 12.dp))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = palette.face)
    }
}

internal fun LazyListScope.noticesItems(palette: SettingsPalette) {
    item(key = "notices-card") {
        SettingsCard(title = "Open-source parts", accent = palette.accent, palette = palette) {
            OPEN_SOURCE_NOTICE_ITEMS.forEach { (name, licence) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(name, color = palette.fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = palette.face)
                    Text(licence, color = palette.dim, fontSize = 12.sp, fontFamily = palette.face)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                OPEN_SOURCE_NOTICES_SUMMARY,
                color = palette.dim.copy(alpha = 0.8f),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontFamily = palette.face,
            )
        }
    }
}

/**
 * Stateful in-app host for the one unified Settings screen ([LauncherSettingsSheet]).
 * Used by [app.ultimate.home.UltimateRoot] and [app.ultimate.home.AboutScreen], owning a single [BackHandler]
 * (section -> hub -> closed, or peek -> section) and wiring the shared [LauncherRepo] whenever this edition has a launcher.
 */
@Composable
fun UnifiedSettingsHost(
    app: UltimateApp,
    onClose: () -> Unit,
    initialPage: SettingsPage? = null,
    hasLauncherOverride: Boolean? = null,
    hasUpdatesOverride: Boolean? = null,
) {
    val context = LocalContext.current
    val launcherPresent = remember(hasLauncherOverride) { hasLauncherOverride ?: hasLauncher(context) }
    val updatesPresent = hasUpdatesOverride ?: BuildConfig.HAS_FILES
    val repo = remember(launcherPresent) { if (launcherPresent) app.launcherRepo else null }
    val allApps by (repo?.apps ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
    val ownSettings by (repo?.settings ?: remember { kotlinx.coroutines.flow.MutableStateFlow(LauncherSettings()) }).collectAsState()
    val living by (repo?.living ?: remember { kotlinx.coroutines.flow.MutableStateFlow(Living(LauncherSettings(), null)) }).collectAsState()
    val favs by (repo?.favourites ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
    val cardData by (repo?.cards ?: remember { kotlinx.coroutines.flow.MutableStateFlow(CardData()) }).collectAsState()

    LaunchedEffect(repo) { if (repo != null && repo.apps.value.isEmpty()) repo.load() }

    val startPage = remember(initialPage, launcherPresent, updatesPresent) {
        if (initialPage != null && initialPage in SettingsPage.available(launcherPresent, updatesPresent)) initialPage else null
    }
    var page by remember { mutableStateOf(startPage) }
    var draft by remember { mutableStateOf<LauncherSettings?>(null) }
    var peeking by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    val lightTick = rememberLightTick()

    fun leave(open: Boolean, nextPage: SettingsPage?) {
        if (!open && launcherPresent && LookStudio.pending(draft, ownSettings)) {
            confirmClose = true
            return
        }
        if (!open) {
            draft = null
            onClose()
        } else {
            page = nextPage
        }
    }

    // One Back handler for the entire in-app Settings overlay: Peek -> Settings, page -> hub -> closed.
    BackHandler(enabled = true) {
        if (peeking) {
            peeking = false
        } else {
            val next = SettingsBack.next(SettingsBack.State(open = true, page = page))
            leave(next.open, next.page)
        }
    }

    val inheritedLook = LocalLook.current
    val effectiveLook = if (inheritedLook != LookTokens.Default) inheritedLook else if (launcherPresent) living.settings.tokens() else LookTokens.Default
    val shown = if (launcherPresent) draft?.let { LookStudio.commit(it, ownSettings) } ?: ownSettings else LauncherSettings()

    CompositionLocalProvider(LocalLook provides effectiveLook) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures {} },
        ) {
            if (peeking && repo != null) {
                Box(Modifier.fillMaxSize().clickable { peeking = false }) {
                    HomePreview(
                        repo = repo,
                        apps = allApps,
                        favs = favs,
                        settings = shown,
                        cards = cardData,
                        now = emptyList(),
                        scale = 1f,
                        modifier = Modifier.fillMaxSize(),
                        description = "Preview of your home screen. Tap to keep editing",
                        onClick = { peeking = false },
                    )
                    PeekBar(
                        name = LookStudio.name(shown),
                        accent = shown.ink,
                        onApply = {
                            lightTick()
                            draft?.let { d -> repo.update { LookStudio.commit(d, it) } }
                            draft = null
                            peeking = false
                        },
                        onKeepEditing = { peeking = false },
                    )
                }
            } else {
                LauncherSettingsSheet(
                    repo = repo,
                    allApps = allApps,
                    s = ownSettings,
                    page = page,
                    onPage = { page = it },
                    onClose = { leave(false, null) },
                    draft = draft,
                    onDraft = { draft = it },
                    onPeek = { if (launcherPresent) peeking = true },
                    app = app,
                    hasLauncher = launcherPresent,
                    hasUpdates = updatesPresent,
                )
            }
            if (confirmClose && repo != null) {
                AlertDialog(
                    onDismissRequest = { confirmClose = false },
                    title = { Text("Apply your changes?") },
                    text = { Text("You have choices in settings that your home screen doesn't have yet.") },
                    confirmButton = {
                        TextButton({
                            draft?.let { d -> repo.update { LookStudio.commit(d, it) } }
                            draft = null
                            confirmClose = false
                            onClose()
                        }) { Text("Apply") }
                    },
                    dismissButton = {
                        TextButton({
                            draft = null
                            confirmClose = false
                            onClose()
                        }) { Text("Discard") }
                    },
                )
            }
        }
    }
}

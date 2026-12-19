package app.ultimate.health

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Delivery channel chosen by the user for an export action. */
enum class ExportDelivery {
    ShareFile,
    SaveDocument,
    CopyForAi,
}

/** Pure immutable UI state for [YouExportContent], directly renderable in Roborazzi screenshot tests. */
data class YouExportUiState(
    val loading: Boolean = false,
    val busyLabel: String? = null,
    val summaries: List<ExportSectionSummary> = ExportSection.entries.map {
        ExportSectionSummary(it, "Ready")
    },
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val warnings: List<String> = emptyList(),
    val showPlainTextWarning: Boolean = false,
    val pendingActionDescription: String? = null,
)

private data class PendingExportRequest(
    val sections: Set<ExportSection>,
    val delivery: ExportDelivery,
    val label: String,
)

/**
 * Full-screen or Settings-embedded JSON export surface.
 * Handles the one-time plain-text warning acknowledgement, off-main-thread collection, FileProvider share,
 * SAF `ACTION_CREATE_DOCUMENT` save, and "Copy for AI" clipboard output.
 */
@Composable
fun YouExportScreen(
    app: UltimateApp,
    embedded: Boolean = false,
    onClose: () -> Unit = {},
) {
    SecureWindowEffect()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportPrefs = remember(context) { ExportPrefs(context) }

    var loading by remember { mutableStateOf(true) }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var summaries by remember { mutableStateOf<List<ExportSectionSummary>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var warnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingWarningRequest by remember { mutableStateOf<PendingExportRequest?>(null) }
    var pendingSavePayload by remember { mutableStateOf<Pair<String, ExportResult>?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pending = pendingSavePayload
        pendingSavePayload = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (pending == null) {
            errorMessage = "Export was interrupted. Choose Save file again."
            return@rememberLauncherForActivityResult
        }
        val (label, result) = pending
        scope.launch {
            busyLabel = "Saving $label…"
            errorMessage = null
            runCatching {
                YouExportCollector.writeToDocumentUri(context, uri, result.prettyJson)
            }.onSuccess {
                warnings = result.warnings
                statusMessage = if (result.warnings.isEmpty()) {
                    "Saved $label as JSON."
                } else {
                    "Saved $label with warnings — see notice below."
                }
            }.onFailure { e ->
                errorMessage = "Could not save file: ${e.message ?: "I/O error"}"
            }
            busyLabel = null
        }
    }

    if (app.youLock.locked) {
        YouLockScreen(app.youLock, if (embedded) null else onClose)
        return
    }

    LaunchedEffect(Unit) {
        loading = true
        summaries = runCatching { YouExportCollector.loadSummaries(app) }.getOrElse {
            errorMessage = "Could not inspect local data: ${it.message ?: "unknown error"}"
            emptyList()
        }
        loading = false
    }

    fun executeRequest(req: PendingExportRequest) {
        if (busyLabel != null) return
        scope.launch {
            busyLabel = when (req.delivery) {
                ExportDelivery.ShareFile -> "Preparing ${req.label}…"
                ExportDelivery.SaveDocument -> "Preparing ${req.label}…"
                ExportDelivery.CopyForAi -> "Building ${req.label} for AI…"
            }
            errorMessage = null
            statusMessage = null
            warnings = emptyList()
            val built = runCatching {
                YouExportCollector.collect(app, req.sections)
            }
            if (built.isFailure) {
                errorMessage = "Export failed: ${built.exceptionOrNull()?.message ?: "unexpected error"}"
                busyLabel = null
                return@launch
            }
            val result = built.getOrThrow()
            warnings = result.warnings
            val nowMs = System.currentTimeMillis()
            val fileName = YouExportBuilder.suggestedFileName(req.sections, nowMs)

            when (req.delivery) {
                ExportDelivery.CopyForAi -> {
                    runCatching {
                        val aiText = withContext(Dispatchers.Default) { YouExportBuilder.buildAiText(result) }
                        val clip = ClipData.newPlainText(req.label, aiText)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    }.onSuccess {
                        statusMessage = if (result.warnings.isEmpty()) {
                            "Copied ${req.label} with AI guide to clipboard."
                        } else {
                            "Copied ${req.label} for AI (with warnings — see below)."
                        }
                    }.onFailure { e ->
                        errorMessage = "Could not copy to clipboard: ${e.message ?: "unknown error"}"
                    }
                    busyLabel = null
                }
                ExportDelivery.ShareFile -> {
                    runCatching {
                        val uri = YouExportCollector.writeShareFile(context, fileName, result.prettyJson)
                        YouExportCollector.launchShareIntent(context, uri, req.label)
                    }.onSuccess {
                        statusMessage = "Opened share sheet for $fileName."
                    }.onFailure { e ->
                        errorMessage = "Could not share file: ${e.message ?: "no compatible app"}"
                    }
                    busyLabel = null
                }
                ExportDelivery.SaveDocument -> {
                    pendingSavePayload = req.label to result
                    busyLabel = null
                    runCatching {
                        saveLauncher.launch(fileName)
                    }.onFailure { e ->
                        pendingSavePayload = null
                        errorMessage = "Could not open file picker: ${e.message ?: "unavailable"}"
                    }
                }
            }
        }
    }

    fun requestExport(sections: Set<ExportSection>, delivery: ExportDelivery, label: String) {
        val req = PendingExportRequest(sections, delivery, label)
        if (!exportPrefs.hasAcknowledgedPlainTextWarning()) {
            pendingWarningRequest = req
        } else {
            executeRequest(req)
        }
    }

    val allSections = remember { ExportSection.entries.toSet() }
    val state = YouExportUiState(
        loading = loading,
        busyLabel = busyLabel,
        summaries = summaries,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
        warnings = warnings,
        showPlainTextWarning = pendingWarningRequest != null,
        pendingActionDescription = pendingWarningRequest?.label,
    )

    YouExportContent(
        state = state,
        embedded = embedded,
        onClose = onClose,
        onExportAll = { delivery -> requestExport(allSections, delivery, "Ultimate You & settings") },
        onExportSection = { section, delivery -> requestExport(setOf(section), delivery, section.title) },
        onConfirmWarning = {
            exportPrefs.acknowledgePlainTextWarning()
            val req = pendingWarningRequest
            pendingWarningRequest = null
            if (req != null) executeRequest(req)
        },
        onDismissWarning = { pendingWarningRequest = null },
    )
}

/**
 * Pure stateless JSON export screen rendered in Ultimate's Pulse/Paper Ink visual language.
 * Directly renderable in Roborazzi screenshot tests (both full screen and warning dialog).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouExportContent(
    state: YouExportUiState,
    embedded: Boolean = false,
    inlineDialogOverlay: Boolean = false,
    onClose: () -> Unit = {},
    onExportAll: (ExportDelivery) -> Unit = {},
    onExportSection: (ExportSection, ExportDelivery) -> Unit = { _, _ -> },
    onConfirmWarning: () -> Unit = {},
    onDismissWarning: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val look = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it }
    CompositionLocalProvider(LocalLook provides look) {
        val body: @Composable (Modifier) -> Unit = { bodyMod ->
            YouExportBody(
                state = state,
                look = look,
                onExportAll = onExportAll,
                onExportSection = onExportSection,
                modifier = bodyMod,
            )
        }

        Box(if (embedded) modifier.fillMaxWidth() else modifier.fillMaxSize()) {
            if (embedded) {
                body(Modifier.fillMaxWidth())
            } else {
                val bgColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = bgColors.first(),
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    "Export You & settings (JSON)",
                                    color = look.fg,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = look.face,
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = onClose) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = look.fg)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = bgColors.first(),
                                titleContentColor = look.fg,
                            ),
                        )
                    },
                ) { pad ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(pad)
                            .background(Brush.verticalGradient(bgColors)),
                    ) {
                        body(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            if (state.showPlainTextWarning) {
                if (inlineDialogOverlay) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        YouExportWarningCard(
                            pendingLabel = state.pendingActionDescription,
                            look = look,
                            onConfirm = onConfirmWarning,
                            onDismiss = onDismissWarning,
                        )
                    }
                } else {
                    YouExportWarningDialog(
                        pendingLabel = state.pendingActionDescription,
                        look = look,
                        onConfirm = onConfirmWarning,
                        onDismiss = onDismissWarning,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YouExportBody(
    state: YouExportUiState,
    look: LookTokens,
    onExportAll: (ExportDelivery) -> Unit,
    onExportSection: (ExportSection, ExportDelivery) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tick = rememberLightTick()
    val enabled = !state.loading && state.busyLabel == null
    val cardBg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val cardBorder = look.grid.copy(alpha = if (look.light) 0.55f else 0.7f)
    val amber = Color(if (look.light) 0xFF9C6500 else 0xFFFFC857)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Hero: Export You & settings (JSON) card
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(BorderStroke(1.dp, look.pulse.copy(alpha = 0.45f)), RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Export You & settings (JSON)",
                    color = look.fg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = look.face,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "v${YouExportBuilder.SCHEMA_VERSION}",
                    color = look.pulse,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(look.pulse.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            Text(
                "One versioned JSON file with your journal, chakra reflections, granted Health Connect summaries, Declutter decisions, Rules and non-secret settings. Built on-device; nothing is sent unless you share or paste it.",
                color = look.dim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = look.face,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { tick(); onExportAll(ExportDelivery.ShareFile) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = look.pulse,
                        contentColor = if (look.light) Color.White else Color(0xFF07111A),
                    ),
                ) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share JSON", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                }
                OutlinedButton(
                    onClick = { tick(); onExportAll(ExportDelivery.SaveDocument) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, look.pulse.copy(alpha = 0.6f)),
                ) {
                    Icon(Icons.Rounded.SaveAlt, null, tint = look.fg, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save file", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                }
            }

            OutlinedButton(
                onClick = { tick(); onExportAll(ExportDelivery.CopyForAi) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, look.grid.copy(alpha = 0.7f)),
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = look.pulse, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy for AI (with field guide)", color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
            }

            if (state.busyLabel != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = look.pulse)
                    Text(state.busyLabel, color = look.pulse, fontSize = 12.sp, fontFamily = look.face)
                }
            }
        }

        // Status / Error / Honest Corruption Warnings
        state.errorMessage?.let { err ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(look.hazard.copy(alpha = 0.14f))
                    .border(BorderStroke(1.dp, look.hazard.copy(alpha = 0.55f)), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Export error", color = look.hazard, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(err, color = look.fg, fontSize = 12.sp, fontFamily = look.face)
            }
        }

        if (state.warnings.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(amber.copy(alpha = if (look.light) 0.12f else 0.16f))
                    .border(BorderStroke(1.dp, amber.copy(alpha = 0.55f)), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Warning, null, tint = amber, modifier = Modifier.size(16.dp))
                    Text("Export notice", color = amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                }
                state.warnings.forEach { w ->
                    Text("• $w", color = look.fg, fontSize = 12.sp, fontFamily = look.face)
                }
            }
        }

        state.statusMessage?.let { msg ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(look.ok.copy(alpha = if (look.light) 0.12f else 0.16f))
                    .border(BorderStroke(1.dp, look.ok.copy(alpha = 0.5f)), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(msg, color = look.fg, fontSize = 12.sp, fontFamily = look.face)
            }
        }

        // Individual section exports
        Text(
            "EXPORT ONE SECTION",
            color = look.dim,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = look.face,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
        )

        val items = if (state.summaries.isNotEmpty()) {
            state.summaries
        } else {
            ExportSection.entries.map { ExportSectionSummary(it, if (state.loading) "Checking…" else "Ready") }
        }

        items.forEach { summary ->
            val section = summary.section
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .border(
                        BorderStroke(1.dp, if (summary.hasWarning) amber.copy(alpha = 0.6f) else cardBorder),
                        RoundedCornerShape(18.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        section.title,
                        color = look.fg,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = look.face,
                        maxLines = 1,
                    )
                    Text(
                        summary.detail,
                        color = if (summary.hasWarning) amber else look.pulse,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    section.subtitle,
                    color = look.dim,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFamily = look.face,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionActionPill(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        a11y = "Share ${section.title} as JSON",
                        enabled = enabled,
                        look = look,
                        onClick = { tick(); onExportSection(section, ExportDelivery.ShareFile) },
                    )
                    SectionActionPill(
                        icon = Icons.Rounded.SaveAlt,
                        label = "Save",
                        a11y = "Save ${section.title} JSON file",
                        enabled = enabled,
                        look = look,
                        onClick = { tick(); onExportSection(section, ExportDelivery.SaveDocument) },
                    )
                    SectionActionPill(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy for AI",
                        a11y = "Copy ${section.title} JSON with AI header",
                        enabled = enabled,
                        look = look,
                        accent = true,
                        onClick = { tick(); onExportSection(section, ExportDelivery.CopyForAi) },
                    )
                }
            }
        }

        // Security note footer
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(look.fg.copy(alpha = 0.045f))
                .border(BorderStroke(1.dp, cardBorder), RoundedCornerShape(16.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Rounded.LockOpen, null, tint = look.dim, modifier = Modifier.size(18.dp))
            Text(
                "Your journal stays encrypted on this phone with Android Keystore. Only user-initiated exports decrypt it into plain-text JSON. API keys, tokens, Keystore material and ciphertexts are never exported.",
                color = look.dim,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontFamily = look.face,
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SectionActionPill(
    icon: ImageVector,
    label: String,
    a11y: String,
    enabled: Boolean,
    look: LookTokens,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (accent) look.pulse else look.fg
    val bg = if (accent) look.pulse.copy(alpha = if (look.light) 0.12f else 0.16f) else look.fg.copy(alpha = 0.06f)
    val border = if (accent) look.pulse.copy(alpha = 0.5f) else look.grid.copy(alpha = 0.5f)
    Row(
        Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .border(BorderStroke(1.dp, border), RoundedCornerShape(11.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = a11y, onClick = onClick)
            .semantics { contentDescription = a11y }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = tint.copy(alpha = if (enabled) 1f else 0.45f), modifier = Modifier.size(14.dp))
        Text(
            label,
            color = tint.copy(alpha = if (enabled) 1f else 0.45f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = look.face,
        )
    }
}

/**
 * Visual card matching [YouExportWarningDialog] for deterministic single-window Roborazzi screenshots.
 */
@Composable
internal fun YouExportWarningCard(
    pendingLabel: String?,
    look: LookTokens,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val amber = Color(if (look.light) 0xFF9C6500 else 0xFFFFC857)
    val cardBg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF121C29)
    val target = pendingLabel?.let { " ($it)" }.orEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
            .border(BorderStroke(1.dp, amber.copy(alpha = 0.55f)), RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.LockOpen, null, tint = amber, modifier = Modifier.size(28.dp))
        }
        Text(
            "Unencrypted plain-text export",
            color = look.fg,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = look.face,
        )
        Text(
            "This export$target creates unencrypted plain-text JSON. Anyone who gets the file or clipboard text can read your journal notes and personal records.\n\nOnly share or paste it with people or AI tools you trust. Review free text for private details before sharing.",
            color = look.fg.copy(alpha = 0.86f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = look.face,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("Cancel", color = look.dim) }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = look.pulse,
                    contentColor = if (look.light) Color.White else Color(0xFF07111A),
                ),
            ) {
                Text("I understand, export", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * One-time plain-text warning shown before the user's very first JSON export or Copy for AI.
 * Remembered in [ExportPrefs] once acknowledged.
 */
@Composable
fun YouExportWarningDialog(
    pendingLabel: String?,
    look: LookTokens = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it },
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val amber = Color(if (look.light) 0xFF9C6500 else 0xFFFFC857)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.LockOpen, null, tint = amber) },
        title = {
            Text(
                "Unencrypted plain-text export",
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
            )
        },
        text = {
            val target = pendingLabel?.let { " ($it)" }.orEmpty()
            Text(
                "This export$target creates unencrypted plain-text JSON. Anyone who gets the file or clipboard text can read your journal notes and personal records.\n\nOnly share or paste it with people or AI tools you trust. Review free text for private details before sharing.",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = look.face,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = look.pulse,
                    contentColor = if (look.light) Color.White else Color(0xFF07111A),
                ),
            ) {
                Text("I understand, export", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

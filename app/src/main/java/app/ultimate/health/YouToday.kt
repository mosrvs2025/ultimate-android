package app.ultimate.health

import app.ultimate.core.alive.houseBackdrop
import app.ultimate.core.alive.houseContainer
import app.ultimate.core.alive.houseLook
import app.ultimate.core.orSay
import app.ultimate.core.glassFill
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.AlertDialog
import app.ultimate.core.alive.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import app.ultimate.UltimateApp
import app.ultimate.core.motionOn
import app.ultimate.core.rememberLightTick
import app.ultimate.core.rememberToday
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Active lens on You > Today. Today is the default unless a shortcut selects another lens; Chakra, Weekly Constellation, and Trends are one tap away. */
enum class YouTodayLens {
    Today,
    Chakra,
    Constellation,
    Trends,
}

/** Quick-logging mode inside the check-in card. */
enum class YouCheckInPanelMode {
    JustMood,
    FullCheckIn,
}

/** Pure, immutable UI state for [YouTodayContent], making rendering and Roborazzi screenshot tests deterministic. */
data class YouTodayUiState(
    val today: Long,
    val lens: YouTodayLens = YouTodayLens.Today,
    val checkInMode: YouCheckInPanelMode = YouCheckInPanelMode.JustMood,
    val entries: List<JournalEntry> = emptyList(),
    val journalReadError: String? = null,
    val journalFileCorrupted: Boolean = false,
    val writeWarning: String? = null,
    val showSupportCard: Boolean = false,
    val healthAvailable: Boolean? = null,
    val healthAllowed: Set<String>? = emptySet(),
    val healthDays: List<HealthDay> = emptyList(),
    val phoneDays: List<PhoneDay> = emptyList(),
    val liveHeartBpm: Pair<Int, Long>? = null,
    val notificationsToday: Int? = null,
    val notificationsNormal: Double? = null,
    val facts: List<NotificationFacts.Fact> = emptyList(),
    val nowMs: Long = System.currentTimeMillis(),
    val draftMental: Int = 3,
    val draftEmotional: Int = 3,
    val draftFeeling: String? = null,
    val draftPhysical: Int = 3,
    val draftSoreness: String? = null,
    val draftSpiritual: Int = 3,
    val draftPractice: String? = null,
    val draftNote: String = "",
    val initialChakraSelected: ChakraCenter? = null,
    val risingLightProgressOverride: Float? = null,
    val chakraRippleOverride: Pair<ChakraCenter, Float>? = null,
    val chakraBreathOverride: Float? = null,
    val initialConstellationMode: ConstellationMode = ConstellationMode.Overall,
    val constellationTimeMsOverride: Long? = null,
    val initialTrendsRange: TrendRange = TrendRange.Month,
    val initialTrendsOverlay: PassiveSignal? = null,
    val trendsDrawProgressOverride: Float? = null,
)

/**
 * Helper to apply `FLAG_SECURE` while a sensitive screen (You) is open and restore the exact prior
 * flag state on exit, so Recents never exposes private journal entries.
 */
object WindowSecureHelper {
    /** Sets `FLAG_SECURE` if not already set; returns true iff this call added the flag (so only it should clear it). */
    fun acquire(window: Window?): Boolean {
        if (window == null) return false
        val alreadySecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (!alreadySecure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            return true
        }
        return false
    }

    /** Clears `FLAG_SECURE` only if [acquiredByUs] is true, preserving any pre-existing secure flag. */
    fun release(window: Window?, acquiredByUs: Boolean) {
        if (window != null && acquiredByUs) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun findActivity(context: Context): Activity? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return null
    }
}

/**
 * Whether You may appear in screenshots and screen recordings. Off until you turn it on. Even then its preview stays out of the recent apps list
 * (Android 13 and later), since that is on show without you choosing it.
 */
object YouCapture {
    private const val KEY = "allowCapture"
    private fun prefs(c: Context) = c.getSharedPreferences("you_privacy", Context.MODE_PRIVATE)
    private var cached by mutableStateOf<Boolean?>(null)
    fun allowed(c: Context): Boolean = cached ?: prefs(c).getBoolean(KEY, false)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean(KEY, on).apply(); cached = on }
}

/** Keeps `FLAG_SECURE` active for the lifetime of this composable (unless [YouCapture] allows capture), restoring the prior state on dispose. */
@Composable
fun SecureWindowEffect() {
    val context = LocalContext.current
    val open = YouCapture.allowed(context)
    DisposableEffect(context, open) {
        val activity = WindowSecureHelper.findActivity(context)
        val window = activity?.window
        val acquired = if (open) false else WindowSecureHelper.acquire(window)
        val hidden = open && android.os.Build.VERSION.SDK_INT >= 33 && activity != null
        if (hidden && android.os.Build.VERSION.SDK_INT >= 33) activity!!.setRecentsScreenshotEnabled(false)
        onDispose {
            WindowSecureHelper.release(window, acquired)
            if (hidden && android.os.Build.VERSION.SDK_INT >= 33) activity!!.setRecentsScreenshotEnabled(true)
        }
    }
}

/**
 * You > Today: fast encrypted health journal check-in (Just mood 1-tap or 4-dial Full check-in),
 * one-tap Chakra day reflection view, MindCheck with notification baseline, passive Health Connect
 * overlays (only where permission is already granted), money alerts, phone life, and privacy controls.
 */
@Composable
fun YouToday(app: UltimateApp, initialFocusFullCheckIn: Boolean = false, initialLens: YouTodayLens = YouTodayLens.Today) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = rememberToday()
    val motion = motionOn()
    val journalVersion by app.youJournal.version.collectAsStateWithLifecycle()
    val live by LiveHeart.bpm.collectAsStateWithLifecycle()

    var saveLightSeq by remember { mutableIntStateOf(0) }
    val saveLightAnim = remember { Animatable(0f) }
    LaunchedEffect(saveLightSeq, motion) {
        if (saveLightSeq == 0 || !motion) {
            saveLightAnim.snapTo(0f)
            return@LaunchedEffect
        }
        saveLightAnim.snapTo(0.01f)
        saveLightAnim.animateTo(1f, tween(durationMillis = RisingLightMath.DURATION_MS, easing = LinearEasing))
        saveLightAnim.snapTo(0f)
    }

    var lens by rememberSaveable(initialLens) { mutableStateOf(initialLens) }
    var checkInMode by rememberSaveable(initialFocusFullCheckIn) {
        mutableStateOf(if (initialFocusFullCheckIn) YouCheckInPanelMode.FullCheckIn else YouCheckInPanelMode.JustMood)
    }

    var retryRead by remember { mutableIntStateOf(0) }
    var readResult by remember { mutableStateOf(JournalReadResult(emptyList())) }
    var writeWarning by remember { mutableStateOf<String?>(null) }
    var supportCooldownUntil by remember { mutableStateOf(app.youSupportPrefs.cooldownUntilMs()) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    var days by remember { mutableStateOf<List<HealthDay>>(emptyList()) }
    var phone by remember { mutableStateOf<List<PhoneDay>>(emptyList()) }
    var healthAvail by remember { mutableStateOf<Boolean?>(null) }
    var allowed by remember { mutableStateOf<Set<String>?>(emptySet()) }
    var notesToday by remember { mutableStateOf<Int?>(null) }
    var notesNormal by remember { mutableStateOf<Double?>(null) }
    var facts by remember { mutableStateOf<List<NotificationFacts.Fact>>(emptyList()) }

    // Draft fields for Full check-in
    var draftMental by remember(today) { mutableIntStateOf(3) }
    var draftEmotional by remember(today) { mutableIntStateOf(3) }
    var draftFeeling by remember(today) { mutableStateOf<String?>(null) }
    var draftPhysical by remember(today) { mutableIntStateOf(3) }
    var draftSoreness by remember(today) { mutableStateOf<String?>(null) }
    var draftSpiritual by remember(today) { mutableIntStateOf(3) }
    var draftPractice by remember(today) { mutableStateOf<String?>(null) }
    var draftNote by remember(today) { mutableStateOf("") }

    // Migrate legacy MoodLog (if any) and read encrypted journal on startup & whenever journal changes.
    LaunchedEffect(today, journalVersion, retryRead) {
        readResult = withContext(Dispatchers.IO) {
            val migration = MoodLogMigration.migrateIfNeeded(c, app.youJournal)
            val journal = app.youJournal.read()
            if (migration is MoodMigrationResult.Failed && !journal.hasCorruption) {
                journal.copy(errorMessage = "Older moods could not be transferred. They are still stored separately.")
            } else journal
        }
    }

    // Discard stale data on pause. Permissions can change in Health Connect while we are away.
    var resumed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        resumed = false
        allowed = emptySet()
        days = emptyList()
    }
    LaunchedEffect(today, resumed) {
        if (!resumed) return@LaunchedEffect
        val perms = withContext(Dispatchers.IO) {
            if (HealthReader.available(c)) HealthReader.allowed(c) else null
        }
        healthAvail = perms != null
        allowed = perms
        if (perms.isNullOrEmpty()) return@LaunchedEffect
        val granted = HealthKind.entries.filter { k -> k.permissions.any { it in perms } }.toSet()
        if (granted.isEmpty()) return@LaunchedEffect
        days = withContext(Dispatchers.IO) {
            runCatching { HealthReader.days(c, granted, 90, grantedPermissions = perms) }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(today) {
        withContext(Dispatchers.IO) {
            phone = phoneDays(c, 30)

            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val todayStartMs = LocalDate.ofEpochDay(today).atStartOfDay(zone).toInstant().toEpochMilli()
            val lookbackStartMs = LocalDate.ofEpochDay(today - 14).atStartOfDay(zone).toInstant().toEpochMilli()
            notesToday = runCatching { app.notificationLog.today(now) }.getOrNull()
                ?.takeIf { it > 0 || app.notificationLog.isConnected }
            val pastTimestamps = runCatching { app.notificationLog.recentTimestamps(lookbackStartMs, todayStartMs) }.getOrDefault(emptyList())
            notesNormal = NotificationBaseline.dailyNormal(pastTimestamps, today, zone)

            val weekAgo = now - 7 * 86_400_000L
            facts = runCatching { app.notificationLog.search("", null, false, limit = 2000) }.getOrDefault(emptyList())
                .filter { it.at >= weekAgo }
                .mapNotNull { NotificationFacts.read(it.pkg, it.app, it.title, it.text, it.at) }
        }
    }

    val nowMs = System.currentTimeMillis()
    val supportAssessment = remember(readResult.entries, today, supportCooldownUntil) {
        SupportCardEngine.assess(readResult.entries, today, nowMs, supportCooldownUntil)
    }

    val uiState = YouTodayUiState(
        today = today,
        lens = lens,
        checkInMode = checkInMode,
        entries = readResult.entries,
        journalReadError = readResult.errorMessage,
        journalFileCorrupted = readResult.fileCorrupted,
        writeWarning = writeWarning,
        showSupportCard = supportAssessment.shouldShow,
        healthAvailable = healthAvail,
        healthAllowed = allowed,
        healthDays = days,
        phoneDays = phone,
        liveHeartBpm = live,
        notificationsToday = notesToday,
        notificationsNormal = notesNormal,
        facts = facts,
        nowMs = nowMs,
        draftMental = draftMental,
        draftEmotional = draftEmotional,
        draftFeeling = draftFeeling,
        draftPhysical = draftPhysical,
        draftSoreness = draftSoreness,
        draftSpiritual = draftSpiritual,
        draftPractice = draftPractice,
        draftNote = draftNote,
    )

    fun persistEntry(entry: JournalEntry, moodIndexForSignal: Int?, resetDraft: Boolean = false, triggerRisingLight: Boolean = false) {
        // Trigger non-blocking rising light immediately without delaying saving or Rules signals,
        // unless the journal is already known to be corrupted; cancel cleanly if the write fails.
        if (triggerRisingLight && motion && !readResult.fileCorrupted) {
            saveLightSeq++
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) { app.youJournal.upsert(entry) }
            // Rules hear the mood the person just gave even if the journal could not save it (as in 2.62.0).
            if (moodIndexForSignal != null) {
                app.senses.publish(YouJournalMath.moodSignal(moodIndexForSignal))
            }
            when (res) {
                JournalWriteResult.Ok -> {
                    writeWarning = null
                    if (resetDraft) {
                        draftFeeling = null
                        draftSoreness = null
                        draftPractice = null
                        draftNote = ""
                        checkInMode = YouCheckInPanelMode.JustMood
                    }
                }
                is JournalWriteResult.BlockedByCorruption -> {
                    if (triggerRisingLight) saveLightSeq = 0
                    writeWarning = res.reason
                }
                is JournalWriteResult.Failed -> {
                    if (triggerRisingLight) saveLightSeq = 0
                    writeWarning = res.reason
                }
            }
        }
    }

    val openHealth = {
        app.tools.firstOrNull { it.id == "health" }?.let { h -> app.shell.open(h) }
        Unit
    }

    YouTodayContent(
        state = uiState,
        risingLightProgress = saveLightAnim.value,
        onSelectLens = { lens = it },
        onSelectCheckInMode = { checkInMode = it },
        onQuickMood = { moodIdx ->
            val now = System.currentTimeMillis()
            val entry = JournalEntry(
                id = app.youJournal.newId(),
                day = today,
                atMs = now,
                mode = CheckInMode.QuickMood,
                legacyMoodIndex = moodIdx,
                emotional = YouJournalMath.moodIndexToEmotional(moodIdx),
            )
            persistEntry(entry, moodIndexForSignal = moodIdx, triggerRisingLight = true)
        },
        onDraftMental = { draftMental = it },
        onDraftEmotional = { draftEmotional = it },
        onDraftFeeling = { draftFeeling = if (draftFeeling == it) null else it },
        onDraftPhysical = { draftPhysical = it },
        onDraftSoreness = { draftSoreness = if (draftSoreness == it) null else it },
        onDraftSpiritual = { draftSpiritual = it },
        onDraftPractice = { draftPractice = if (draftPractice == it) null else it },
        onDraftNote = { draftNote = it.take(CheckInPresets.MAX_NOTE_LENGTH) },
        onSaveFullCheckIn = {
            val now = System.currentTimeMillis()
            val moodIdx = YouJournalMath.emotionalToMoodIndex(draftEmotional)
            val entry = JournalEntry(
                id = app.youJournal.newId(),
                day = today,
                atMs = now,
                mode = CheckInMode.FullCheckIn,
                legacyMoodIndex = moodIdx,
                mental = draftMental,
                emotional = draftEmotional,
                feeling = draftFeeling,
                physical = draftPhysical,
                soreness = draftSoreness,
                spiritual = draftSpiritual,
                practice = draftPractice,
                note = draftNote.trim().takeIf { it.isNotEmpty() },
            )
            persistEntry(entry, moodIndexForSignal = moodIdx, resetDraft = true, triggerRisingLight = true)
        },
        onRateChakra = { center, level ->
            val now = System.currentTimeMillis()
            val entry = YouJournalMath.chakraDirectEntry(today, center, level, now)
            persistEntry(entry, moodIndexForSignal = null)
        },
        onDeleteEntry = { id -> confirmDeleteId = id },
        onRetryRead = {
            writeWarning = null
            retryRead++
        },
        onRequestWipeAll = { confirmWipe = true },
        onSnoozeSupport = {
            val now = System.currentTimeMillis()
            app.youSupportPrefs.snooze(now)
            supportCooldownUntil = app.youSupportPrefs.cooldownUntilMs()
        },
        onDismissSupport = {
            val now = System.currentTimeMillis()
            app.youSupportPrefs.dismiss(now)
            supportCooldownUntil = app.youSupportPrefs.cooldownUntilMs()
        },
        onCallHelpline = {
            runCatching {
                c.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(SupportCardEngine.HELPLINE_TEL_URI)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.orSay(c)
        },
        onOpenHelplineWeb = {
            runCatching {
                c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SupportCardEngine.HELPLINE_WEB_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.orSay(c)
        },
        onOpenHealth = openHealth,
    )

    confirmDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text("Delete this check-in?") },
            text = { Text("It is removed from this phone for good.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteId = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { app.youJournal.delete(id) }
                        writeWarning = when (res) {
                            is JournalWriteResult.BlockedByCorruption -> res.reason
                            is JournalWriteResult.Failed -> res.reason
                            JournalWriteResult.Ok -> null
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text("Keep") }
            },
        )
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Wipe all journal data?") },
            text = {
                Text("This permanently deletes every check-in, note and chakra reflection on this phone, including any older moods awaiting migration. This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmWipe = false
                        scope.launch {
                            val wiped = withContext(Dispatchers.IO) { MoodLogMigration.wipeJournal(c, app.youJournal) }
                            if (wiped) {
                                app.youSupportPrefs.clear()
                                supportCooldownUntil = 0L
                                writeWarning = null
                            } else {
                                writeWarning = "Could not wipe all journal data. Please try again."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Wipe all") }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Pure stateless Today & Chakra surface styled in Ultimate's Pulse/Paper Ink visual language.
 * Directly renderable in Roborazzi screenshot tests at both phone (412dp) and Fold cover (344dp) widths.
 */
@Composable
fun YouTodayContent(
    state: YouTodayUiState,
    risingLightProgress: Float = 0f,
    onSelectLens: (YouTodayLens) -> Unit = {},
    onSelectCheckInMode: (YouCheckInPanelMode) -> Unit = {},
    onQuickMood: (Int) -> Unit = {},
    onDraftMental: (Int) -> Unit = {},
    onDraftEmotional: (Int) -> Unit = {},
    onDraftFeeling: (String) -> Unit = {},
    onDraftPhysical: (Int) -> Unit = {},
    onDraftSoreness: (String) -> Unit = {},
    onDraftSpiritual: (Int) -> Unit = {},
    onDraftPractice: (String) -> Unit = {},
    onDraftNote: (String) -> Unit = {},
    onSaveFullCheckIn: () -> Unit = {},
    onRateChakra: (ChakraCenter, Int) -> Unit = { _, _ -> },
    onDeleteEntry: (String) -> Unit = {},
    onRetryRead: () -> Unit = {},
    onRequestWipeAll: () -> Unit = {},
    onSnoozeSupport: () -> Unit = {},
    onDismissSupport: () -> Unit = {},
    onCallHelpline: () -> Unit = {},
    onOpenHelplineWeb: () -> Unit = {},
    onOpenHealth: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val look = houseLook()
    val motion = motionOn()
    CompositionLocalProvider(LocalLook provides look) {
        val bgColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors
        val ruleColor = look.grid.copy(alpha = if (look.light) 0.30f else 0.35f)
        val todayEntries = remember(state.entries, state.today) { YouJournalMath.forDayNewestFirst(state.entries, state.today) }
        val latestMood = remember(state.entries, state.today) { YouJournalMath.latestMoodForDay(state.entries, state.today) }
        val chakraReadings = remember(state.entries, state.today) { ChakraEngine.computeDay(state.entries, state.today) }
        val atmosphere = remember(chakraReadings, look.light) {
            YouAtmosphere.computeMixFromReadings(chakraReadings, look.light)
        }
        val activeRisingProgress = state.risingLightProgressOverride ?: if (motion) risingLightProgress else 0f
        val risingReducedMotion = !motion && state.risingLightProgressOverride == null

        BoxWithConstraints(
            modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(bgColors))
                .drawBehind {
                    // Restrained, hand-inked background tint wash derived from today's reflective ratings
                    if (atmosphere.hasReadings && atmosphere.washAlpha > 0f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    atmosphere.primary.copy(alpha = atmosphere.washAlpha),
                                    atmosphere.secondary.copy(alpha = atmosphere.washAlpha * 0.52f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = size.height * 0.85f,
                            ),
                        )
                        // Subtle hand-inked meridian arc along the upper margin
                        val arcR = size.width * 0.68f
                        drawArc(
                            color = atmosphere.lineTint.copy(alpha = if (look.light) 0.14f else 0.16f),
                            startAngle = 15f,
                            sweepAngle = 150f,
                            useCenter = false,
                            topLeft = Offset(size.width * 0.5f - arcR, -arcR * 0.82f),
                            size = Size(arcR * 2f, arcR * 1.1f),
                            style = Stroke(
                                width = 0.9.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx()), 0f),
                            ),
                        )
                    }
                    val step = 44.dp.toPx()
                    val tintedRule = if (atmosphere.hasReadings) {
                        atmosphere.lineTint.copy(alpha = ruleColor.alpha * 0.34f)
                    } else {
                        ruleColor.copy(alpha = ruleColor.alpha * 0.4f)
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(tintedRule, Offset(0f, y), Offset(size.width, y), 0.75.dp.toPx())
                        y += step * 2f
                    }
                },
        ) {
            val compact = maxWidth < 370.dp
            val padH = if (compact) 12.dp else 16.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = padH, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Top Lens Switcher: Today (default), Chakra view, and 7-day Constellation sky
                YouLensBar(
                    lens = state.lens,
                    todayCount = todayEntries.size,
                    chakraReadings = chakraReadings,
                    look = look,
                    compact = compact,
                    onSelect = onSelectLens,
                )

                // Honest corruption / write warning banner (never silently wipes data)
                if (state.journalReadError != null || state.writeWarning != null) {
                    JournalNoticeCard(
                        message = state.writeWarning ?: state.journalReadError.orEmpty(),
                        fileCorrupted = state.journalFileCorrupted || state.journalReadError != null,
                        look = look,
                        onRetry = onRetryRead,
                        onWipe = onRequestWipeAll,
                    )
                }

                when (state.lens) {
                    YouTodayLens.Chakra -> {
                        ChakraDayView(
                            readings = chakraReadings,
                            onRateChakra = onRateChakra,
                            onBackToToday = { onSelectLens(YouTodayLens.Today) },
                            onOpenConstellation = { onSelectLens(YouTodayLens.Constellation) },
                            initialSelected = state.initialChakraSelected,
                            risingLightProgress = activeRisingProgress,
                            rippleOverride = state.chakraRippleOverride,
                            breathOverride = state.chakraBreathOverride,
                        )
                    }
                    YouTodayLens.Constellation -> {
                        YouConstellationView(
                            entries = state.entries,
                            today = state.today,
                            onOpenChakras = { onSelectLens(YouTodayLens.Chakra) },
                            onBackToToday = { onSelectLens(YouTodayLens.Today) },
                            initialMode = state.initialConstellationMode,
                            animationTimeMsOverride = state.constellationTimeMsOverride,
                        )
                    }
                    YouTodayLens.Trends -> {
                        YouTrendsView(
                            state = YouTrendsUiState(
                                today = state.today,
                                entries = state.entries,
                                healthAvailable = state.healthAvailable,
                                healthAllowed = state.healthAllowed,
                                healthDays = state.healthDays,
                                initialRange = state.initialTrendsRange,
                                initialOverlay = state.initialTrendsOverlay,
                                drawProgressOverride = state.trendsDrawProgressOverride,
                            ),
                            compact = compact,
                            onBackToToday = { onSelectLens(YouTodayLens.Today) },
                        )
                    }
                    YouTodayLens.Today -> {
                        // Check-in card: 1-tap "Just mood" or 4 glowing orbs "Full check-in"
                        CheckInCard(
                            state = state,
                            latestMood = latestMood,
                            compact = compact,
                            look = look,
                            onSelectMode = onSelectCheckInMode,
                            onQuickMood = onQuickMood,
                            onDraftMental = onDraftMental,
                            onDraftEmotional = onDraftEmotional,
                            onDraftFeeling = onDraftFeeling,
                            onDraftPhysical = onDraftPhysical,
                            onDraftSoreness = onDraftSoreness,
                            onDraftSpiritual = onDraftSpiritual,
                            onDraftPractice = onDraftPractice,
                            onDraftNote = onDraftNote,
                            onSaveFull = onSaveFullCheckIn,
                        )

                        // Optional gentle support card (only after sustained low scores, dismissible/snoozable)
                        if (state.showSupportCard) {
                            SupportCard(
                                look = look,
                                onCall988 = onCallHelpline,
                                onOpenWeb = onOpenHelplineWeb,
                                onSnooze = onSnoozeSupport,
                                onDismiss = onDismissSupport,
                            )
                        }

                        // Today's check-ins list (several per day, with time and single-entry delete)
                        if (todayEntries.isNotEmpty()) {
                            TodayCheckInsCard(
                                entries = todayEntries,
                                look = look,
                                onDelete = onDeleteEntry,
                            )
                        }

                        // MindCheck read (now with notificationsNormal from existing NotificationLog)
                        MindCheckCard(
                            state = state,
                            latestMood = latestMood,
                            look = look,
                        )

                        // Passive Health Connect overlays (visually and mathematically separate from journal/chakras)
                        PassiveBodySignalsCard(
                            state = state,
                            look = look,
                            onOpenHealth = onOpenHealth,
                        )

                        // Money this week (preserved from existing YouToday)
                        val money = remember(state.facts) { NotificationFacts.money(state.facts) }
                        if (money.recent.isNotEmpty()) {
                            YouSurfaceCard("Your money this week", look = look) {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    YouStat("$%,.2f".format(money.spent), "spent (from notifications)", look)
                                    YouStat("$%,.2f".format(money.received), "received", look)
                                }
                                money.declined.firstOrNull()?.let {
                                    Text("⚠️ A payment didn't go through: ${it.text}", color = look.hazard, fontSize = 13.sp, fontFamily = look.face)
                                }
                                money.bills.firstOrNull()?.let {
                                    Text("🧾 ${it.text}", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
                                }
                                money.recent.filter { it.kind == NotificationFacts.Kind.Spent || it.kind == NotificationFacts.Kind.Received }.take(3).forEach {
                                    Text(
                                        "${if (it.kind == NotificationFacts.Kind.Received) "＋" else "－"} ${it.amount?.let { a -> "$%,.2f".format(a) } ?: ""} · ${it.app}",
                                        color = look.fg,
                                        fontSize = 13.sp,
                                        fontFamily = look.face,
                                    )
                                }
                                Text(
                                    "Only what your banking and payment apps already told you in notifications. Nothing is sent anywhere.",
                                    color = look.dim,
                                    fontSize = 11.sp,
                                    fontFamily = look.face,
                                )
                            }
                        }

                        // Phone life card (now shows notification daily normal too)
                        PhoneLifeCard(state = state, look = look)

                        // Patterns & learning card
                        LearningCard(state = state, look = look)

                        // Encrypted privacy footer + Wipe all
                        PrivacyFooterCard(
                            totalEntries = state.entries.size,
                            look = look,
                            onWipeAll = onRequestWipeAll,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
            }

            // Brief, non-blocking rising seven-center light shimmer along the right edge when saving on Today
            if (state.lens == YouTodayLens.Today && activeRisingProgress > 0f && activeRisingProgress < 1f) {
                TodayRisingShimmerOverlay(
                    progress = activeRisingProgress,
                    look = look,
                    reducedMotion = risingReducedMotion,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(340.dp)
                        .padding(end = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun YouLensBar(
    lens: YouTodayLens,
    todayCount: Int,
    chakraReadings: List<ChakraReading>,
    look: LookTokens,
    compact: Boolean,
    onSelect: (YouTodayLens) -> Unit,
) {
    val tick = rememberLightTick()
    val barBg = if (look.light) Color(0xFFEDE6D8) else Color(0xFF0A111A)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(barBg)
            .border(BorderStroke(1.dp, look.grid.copy(alpha = 0.6f)), RoundedCornerShape(18.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val todaySelected = lens == YouTodayLens.Today
        Row(
            Modifier
                .weight(0.95f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (todaySelected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else Color.Transparent)
                .border(
                    BorderStroke(1.dp, if (todaySelected) look.pulse.copy(alpha = 0.65f) else Color.Transparent),
                    RoundedCornerShape(14.dp),
                )
                .clickable(role = Role.Tab, onClickLabel = "Today check-in view") { tick(); onSelect(YouTodayLens.Today) }
                .semantics { selected = todaySelected }
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (todayCount > 0 && !compact) "Today · $todayCount" else "Today",
                color = if (todaySelected) look.fg else look.dim,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = if (todaySelected) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val chakraSelected = lens == YouTodayLens.Chakra
        Row(
            Modifier
                .weight(1.08f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (chakraSelected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else Color.Transparent)
                .border(
                    BorderStroke(1.dp, if (chakraSelected) look.pulse.copy(alpha = 0.65f) else Color.Transparent),
                    RoundedCornerShape(14.dp),
                )
                .clickable(role = Role.Tab, onClickLabel = "Chakra day reflection view") { tick(); onSelect(YouTodayLens.Chakra) }
                .semantics { selected = chakraSelected }
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                // Tiny 7-light preview bar
                Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp), verticalAlignment = Alignment.CenterVertically) {
                    chakraReadings.forEach { r ->
                        Box(
                            Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(chakraColor(r.center, look).copy(alpha = if (r.level != null) r.brightness else 0.35f)),
                        )
                    }
                }
            }
            Text(
                "Chakras",
                color = if (chakraSelected) look.fg else look.dim,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = if (chakraSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val skySelected = lens == YouTodayLens.Constellation
        Row(
            Modifier
                .weight(0.85f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (skySelected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else Color.Transparent)
                .border(
                    BorderStroke(1.dp, if (skySelected) look.pulse.copy(alpha = 0.65f) else Color.Transparent),
                    RoundedCornerShape(14.dp),
                )
                .clickable(role = Role.Tab, onClickLabel = "Weekly constellation sky view") { tick(); onSelect(YouTodayLens.Constellation) }
                .semantics { selected = skySelected }
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "✦",
                color = if (skySelected) look.pulse else look.dim,
                fontSize = 10.sp,
                // Decorative; keep TalkBack from reading the glyph name before "Sky".
                modifier = Modifier.clearAndSetSemantics {},
            )
            Text(
                "Sky",
                color = if (skySelected) look.fg else look.dim,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = if (skySelected) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val trendsSelected = lens == YouTodayLens.Trends
        Row(
            Modifier
                .weight(1.02f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (trendsSelected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else Color.Transparent)
                .border(
                    BorderStroke(1.dp, if (trendsSelected) look.pulse.copy(alpha = 0.65f) else Color.Transparent),
                    RoundedCornerShape(14.dp),
                )
                .clickable(role = Role.Tab, onClickLabel = "Trends and insights view") { tick(); onSelect(YouTodayLens.Trends) }
                .semantics { selected = trendsSelected }
                .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Trends",
                color = if (trendsSelected) look.fg else look.dim,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = if (trendsSelected) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TodayCheckInsCard(
    entries: List<JournalEntry>,
    look: LookTokens,
    onDelete: (String) -> Unit,
) {
    val timeFmt = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val zone = remember { ZoneId.systemDefault() }
    YouSurfaceCard("Today's check-ins", look = look) {
        entries.forEach { entry ->
            val timeText = if (entry.mode == CheckInMode.MigratedMood) "Earlier" else runCatching { Instant.ofEpochMilli(entry.atMs).atZone(zone).format(timeFmt) }.getOrDefault("")
            val tags = listOfNotNull(entry.feeling, entry.soreness?.let { "Body: $it" }, entry.practice).joinToString(" · ")
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(look.fg.copy(alpha = 0.045f))
                    .border(BorderStroke(1.dp, look.grid.copy(alpha = 0.4f)), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(timeText, color = look.pulse, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        Text(
                            YouJournalMath.entrySummary(entry),
                            color = look.fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = look.face,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (tags.isNotEmpty()) {
                        Text(tags, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
                    }
                    entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(note, color = look.fg.copy(alpha = 0.88f), fontSize = 12.sp, fontFamily = look.face)
                    }
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Delete check-in from $timeText") { onDelete(entry.id) }
                        .semantics { contentDescription = "Delete check-in from $timeText" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = look.dim, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun SupportCard(
    look: LookTokens,
    onCall988: () -> Unit,
    onOpenWeb: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    val calmAccent = Color(if (look.light) 0xFF0F766E else 0xFF5EEAD4)
    val bg = if (look.light) Color(0xFFF0F9F8) else Color(0xFF0E2026)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(BorderStroke(1.dp, calmAccent.copy(alpha = 0.45f)), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.SelfImprovement, null, tint = calmAccent, modifier = Modifier.size(20.dp))
            Text(
                "Want to talk?",
                color = look.fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
            )
        }
        Text(
            "In the U.S. or Canada, you can call 988. You can also find a helpline near you.",
            color = look.fg.copy(alpha = 0.86f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFamily = look.face,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onCall988,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Rounded.Phone, null, modifier = Modifier.size(16.dp))
                Text("  Call 988", fontSize = 13.sp, fontFamily = look.face)
            }
            OutlinedButton(
                onClick = onOpenWeb,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, calmAccent.copy(alpha = 0.55f)),
            ) {
                Icon(Icons.Rounded.Public, null, tint = calmAccent, modifier = Modifier.size(16.dp))
                Text("  Helplines", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSnooze) { Text("Remind later", color = look.dim, fontSize = 12.sp) }
            TextButton(onClick = onDismiss) { Text("Dismiss", color = look.dim, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun JournalNoticeCard(
    message: String,
    fileCorrupted: Boolean,
    look: LookTokens,
    onRetry: () -> Unit,
    onWipe: () -> Unit,
) {
    val amber = Color(if (look.light) 0xFF9C6500 else 0xFFFFC857)
    val bg = if (look.light) Color(0xFFFFF8E8) else Color(0xFF1F1A10)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(BorderStroke(1.dp, amber.copy(alpha = 0.55f)), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Journal storage notice", color = amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Text(message, color = look.fg, fontSize = 13.sp, fontFamily = look.face)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) { Text("Retry read", color = look.fg, fontSize = 12.sp) }
            if (fileCorrupted) {
                TextButton(onClick = onWipe) { Text("Wipe & start fresh", color = look.hazard, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun PrivacyFooterCard(
    totalEntries: Int,
    look: LookTokens,
    onWipeAll: () -> Unit,
) {
    YouSurfaceCard("Journal privacy", look = look) {
        Text(
            "Check-ins, notes and chakra reflections are encrypted on this phone with Android Keystore, excluded from backups and left out of \"For your AI\" summaries. Food, workouts and quick notes are stored separately.",
            color = look.dim,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = look.face,
        )
        val context = LocalContext.current
        val shown = YouCapture.allowed(context)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(shown, role = androidx.compose.ui.semantics.Role.Switch) { YouCapture.set(context, it) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Show You in screenshots and recordings", color = look.fg, fontSize = 14.sp, fontFamily = look.face)
                Text(if (shown) "On. Anyone you share a recording with can see what's on this page." else "Off. This page comes out black.", color = look.dim, fontSize = 12.sp, fontFamily = look.face)
            }
            Spacer(Modifier.width(12.dp))
            app.ultimate.core.GooeySwitch(shown, null)
        }
        if (totalEntries > 0) {
            OutlinedButton(
                onClick = onWipeAll,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, look.grid),
            ) {
                Text("Wipe all journal data ($totalEntries)", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
            }
        }
    }
}

@Composable
internal fun YouSurfaceCard(
    title: String,
    look: LookTokens,
    trailing: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val bg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val borderColor = look.grid.copy(alpha = if (look.light) 0.55f else 0.7f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = look.pulse,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = look.face,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        body()
    }
}

@Composable
internal fun RowScope.YouStat(
    value: String,
    label: String,
    look: LookTokens,
    onClick: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .weight(1f)
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick) else Modifier),
    ) {
        Text(
            value,
            color = look.fg,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
        Text(label, color = look.dim, fontSize = 11.sp, lineHeight = 14.sp, fontFamily = look.face)
    }
}

/**
 * The body pulse at the top of Home: your watch's heart rate right now and how you said you feel, with a one-tap mood
 * check-in when you haven't given one today. Logs to the encrypted journal and keeps firing `Signal("body", "mood_*")`
 * so Rules continue working identically. Tap it for You → Today.
 */
@Composable
fun BodyPulse(app: UltimateApp) {
    if (app.youLock.locked) {
        TextButton(onClick = { app.tools.firstOrNull { it.id == "timeline" }?.let { app.shell.open(it) } }) {
            Text("Unlock You")
        }
        return
    }
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = rememberToday()
    val journalVersion by app.youJournal.version.collectAsStateWithLifecycle()
    var mood by remember(today) { mutableStateOf<Int?>(null) }
    LaunchedEffect(today, journalVersion) {
        mood = withContext(Dispatchers.IO) {
            MoodLogMigration.migrateIfNeeded(c, app.youJournal)
            YouJournalMath.latestMoodForDay(app.youJournal.read().entries, today)
        }
    }
    val live by LiveHeart.bpm.collectAsStateWithLifecycle()
    val beat = live?.takeIf { System.currentTimeMillis() - it.second < 60_000 }
    val you = app.tools.firstOrNull { it.id == "timeline" }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .glassFill(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { you?.let { app.shell.open(it) } }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (beat != null) {
            Text("❤️ ${beat.first}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(" bpm  ", style = MaterialTheme.typography.labelSmall)
        }
        val m = mood
        if (m != null) {
            Text("${MindCheck.MOODS[m].first} ${MindCheck.MOODS[m].second} today", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("How do you feel?", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            MindCheck.MOODS.forEachIndexed { i, (e, name) ->
                Text(
                    e,
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Log mood $name") {
                            mood = i
                            scope.launch {
                                val entry = JournalEntry(
                                    id = app.youJournal.newId(),
                                    day = today,
                                    atMs = System.currentTimeMillis(),
                                    mode = CheckInMode.QuickMood,
                                    legacyMoodIndex = i,
                                    emotional = YouJournalMath.moodIndexToEmotional(i),
                                )
                                val res = withContext(Dispatchers.IO) { app.youJournal.upsert(entry) }
                                // Rules still hear the mood even if the journal could not save it (as in 2.62.0).
                                app.senses.publish(YouJournalMath.moodSignal(i))
                                if (res !is JournalWriteResult.Ok) {
                                    mood = withContext(Dispatchers.IO) { YouJournalMath.latestMoodForDay(app.youJournal.read().entries, today) }
                                }
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    fontSize = 24.sp,
                )
            }
        }
        if (m != null) Text("You →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

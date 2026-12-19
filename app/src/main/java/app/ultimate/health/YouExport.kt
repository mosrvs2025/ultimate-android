package app.ultimate.health

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.declutter.DeckDecision
import app.ultimate.declutter.DeclutterTool
import app.ultimate.declutter.KeptRecord
import app.ultimate.declutter.KeptRules
import app.ultimate.pluck.model.Replacement
import app.ultimate.rules.Describe
import app.ultimate.rules.Rule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Exportable data sections for Ultimate's versioned JSON export. */
enum class ExportSection(
    val key: String,
    val title: String,
    val subtitle: String,
) {
    Journal(
        key = "journal",
        title = "Journal",
        subtitle = "Decrypted check-ins, moods, feelings, practices, notes, direct chakra ratings & trends",
    ),
    Chakra(
        key = "chakra",
        title = "Chakra reflections",
        subtitle = "Per-day computed seven-center levels & direct ratings from ChakraEngine",
    ),
    HealthConnect(
        key = "health_connect",
        title = "Health Connect",
        subtitle = "Sleep, steps, resting HR, HRV & exercise (already-granted permissions only)",
    ),
    Declutter(
        key = "declutter",
        title = "Declutter",
        subtitle = "Kept apps, removals, later queue & custom replacement marks",
    ),
    Rules(
        key = "rules",
        title = "Rules",
        subtitle = "Automation rules, triggers and actions",
    ),
    Settings(
        key = "settings",
        title = "Settings",
        subtitle = "User preferences and You lock status (keys, tokens, ciphertexts & credentials excluded)",
    ),
}

/** Health Connect metrics supported in JSON export, each strictly gated by its read permission. */
enum class ExportHealthMetric(
    val jsonKey: String,
    val permission: String,
) {
    Steps("steps", HealthPermission.getReadPermission(StepsRecord::class)),
    Distance("distance_m", HealthPermission.getReadPermission(DistanceRecord::class)),
    ActiveCalories("active_kcal", HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)),
    Floors("floors", HealthPermission.getReadPermission(FloorsClimbedRecord::class)),
    Sleep("sleep_min", HealthPermission.getReadPermission(SleepSessionRecord::class)),
    RestingHr("resting_hr_bpm", HealthPermission.getReadPermission(RestingHeartRateRecord::class)),
    HeartRate("heart_rate_bpm", HealthPermission.getReadPermission(HeartRateRecord::class)),
    Hrv("hrv_ms", HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class)),
    Exercise("exercise", HealthPermission.getReadPermission(ExerciseSessionRecord::class)),
    Spo2("spo2_pct", HealthPermission.getReadPermission(OxygenSaturationRecord::class)),
    RespiratoryRate("breaths_per_min", HealthPermission.getReadPermission(RespiratoryRateRecord::class)),
    Weight("weight_kg", HealthPermission.getReadPermission(WeightRecord::class)),
    BodyFat("body_fat_pct", HealthPermission.getReadPermission(BodyFatRecord::class)),
}

/** Pure Health Connect input fed into [YouExportBuilder]. */
data class HealthExportInput(
    val available: Boolean,
    val grantedPermissions: Set<String>,
    val days: List<HealthDay>,
)

/** One Declutter removal item from the current session (if any). */
data class DeclutterRemovalExportItem(
    val packageName: String,
    val label: String,
    val status: String,
    val backedUp: Boolean = false,
)

/** One Declutter "Later" item from the current session (if any). */
data class DeclutterLaterExportItem(
    val packageName: String,
    val label: String,
    val reason: String = "",
)

/** Pure Declutter input fed into [YouExportBuilder]. */
data class DeclutterExportInput(
    val kept: List<KeptRecord> = emptyList(),
    val removals: List<DeclutterRemovalExportItem> = emptyList(),
    val later: List<DeclutterLaterExportItem> = emptyList(),
    val customReplacements: List<Replacement> = emptyList(),
    val acceptedReplacements: Set<String> = emptySet(),
)

/** Complete pure snapshot fed into [YouExportBuilder.build] so all JSON building is JVM unit-testable. */
data class ExportSnapshot(
    val exportedAtMs: Long,
    val zone: ZoneId = ZoneId.systemDefault(),
    val appVersion: String,
    val appVersionCode: Int,
    val journal: JournalReadResult = JournalReadResult(emptyList()),
    val health: HealthExportInput = HealthExportInput(available = false, grantedPermissions = emptySet(), days = emptyList()),
    val declutter: DeclutterExportInput = DeclutterExportInput(),
    val rules: List<Rule> = emptyList(),
    val rawSettingsByFile: Map<String, Map<String, Any?>> = emptyMap(),
    val youLockEnabled: Boolean = false,
)

/** Output of [YouExportBuilder.build], carrying the JSON payload plus honest warnings (e.g. journal corruption). */
data class ExportResult(
    val json: JSONObject,
    val prettyJson: String,
    val includedSections: List<ExportSection>,
    val warnings: List<String>,
)

/**
 * Defensive secret/key/token filter for exported user settings.
 * Never allows Keystore material, API keys, tokens, IVs/ciphertext, credentials, or unsupported value types.
 */
object ExportSecretFilter {
    /**
     * Explicit allowlist of user-preference SharedPreferences files collected for the `settings` section.
     * Deliberately excludes `"ai"` (KeyVault), `"mesh"`, `"friends"`, `"mood_log"`, `"food-journal"`,
     * `"inbox"`, `"clips"`, `"you_support_state"`, and `"you_export_prefs"`.
     */
    val ALLOWED_SETTINGS_FILES: List<String> = listOf(
        "launcher",
        "home",
        "shell",
        "edge_gestures",
        "orb",
        "spatial",
        "focus",
        "sound-calibration",
        "sensors",
        "ruler",
        "storage",
        "studio",
        "terminal",
        "traffic",
        "updates",
        "kept_controls",
    )

    private val BLOCKED_FILE_TOKENS = setOf(
        "ai", "vault", "ssh", "key", "keys", "secret", "secrets", "token", "tokens",
        "auth", "cred", "credential", "credentials", "keystore", "journal", "mood",
        "inbox", "clips", "mesh", "friends", "password", "pass", "cert",
    )

    private val SENSITIVE_KEY_TOKENS = setOf(
        "key", "keys", "apikey", "token", "tokens", "secret", "secrets",
        "pass", "passwd", "password", "pwd", "auth", "oauth", "cred", "creds", "credential", "credentials",
        "vault", "ct", "cipher", "ciphertext", "iv", "nonce", "salt", "hash", "digest",
        "cert", "certificate", "priv", "private", "pem", "ssh", "cookie", "cookies",
        "bearer", "session", "grant", "grants", "pin", "seed", "mnemonic", "keystore",
        "encrypt", "encrypted", "decrypt", "jwt", "hmac", "signature", "signing",
        "anthropic", "openai", "claude", "gemini",
    )

    private val SENSITIVE_KEY_SUBSTRINGS = listOf(
        "secret", "token", "password", "passwd", "apikey", "api_key", "keystore",
        "ciphertext", "credential", "privatekey", "private_key", "bearer", "mnemonic",
        "oauth", "anthropic", "openai", "passphrase", "passcode", "authorization", "biometric", "fingerprint",
    )

    private val CACHE_BLOB_KEYS_BY_FILE: Map<String, Set<String>> = mapOf(
        "home" to setOf("facts"),
        "spatial" to setOf("places"),
        "storage" to setOf("trend"),
        "launcher" to setOf("recent"),
    )

    private val IV_CIPHERTEXT_PATTERN = Regex("^[A-Za-z0-9+/=_-]{12,}:[A-Za-z0-9+/=_-]{16,}$")
    private val HEX_SECRET_PATTERN = Regex("^[0-9a-fA-F]{48,}$")
    private val BASE64_SECRET_PATTERN = Regex("^[A-Za-z0-9+/]{40,}={0,2}$")
    private val JWT_PATTERN = Regex("^eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}$")
    private val TOKEN_SPLIT_PATTERN = Regex("(?<=[A-Z])(?=[A-Z][a-z])|(?<=[a-z0-9])(?=[A-Z])|[^A-Za-z0-9]+")

    fun isBlockedFileName(fileName: String): Boolean {
        val tokens = tokenize(fileName)
        return tokens.any { it in BLOCKED_FILE_TOKENS }
    }

    fun isSensitiveKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.US)
        if (SENSITIVE_KEY_SUBSTRINGS.any { it in lower }) return true
        val tokens = tokenize(trimmed)
        return tokens.any { it in SENSITIVE_KEY_TOKENS }
    }

    fun isAllowedValueType(value: Any?): Boolean = when (value) {
        null -> false
        is Boolean, is Int, is Long, is Float, is Double, is String -> true
        is Set<*> -> value.all { it is String }
        else -> false
    }

    fun isSensitiveValue(value: Any?): Boolean {
        if (!isAllowedValueType(value)) return true
        return when (value) {
            is String -> value.trimStart().startsWith("Basic ", ignoreCase = true) || isSensitiveString(value)
            is Set<*> -> value.any { it !is String || isSensitiveValue(it) }
            is Float -> !value.isFinite()
            is Double -> !value.isFinite()
            else -> false
        }
    }

    private val embeddedSecret = Regex(
        """(?i)(?:\b(?:bearer\s+\S+|basic\s+[a-z0-9+/]{8,}={0,2})|\b(?:sk-|ghp_|github_pat_|AIza|xox[bp]-|ya29\.)[\w-]+|\b(?:api[_-]?key|(?:access[_-]?)?token|password|secret|authorization)["']?\s*[:=]|://[^/\s]+:[^/\s]+@)""",
    )

    const val REDACTED = "[redacted]"

    internal fun exportText(value: String): String = if (isSensitiveString(value)) REDACTED else value

    private fun isSensitiveString(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        val lower = s.lowercase(Locale.US)
        if (lower.startsWith("sk-") ||
            lower.startsWith("sk_live_") ||
            lower.startsWith("pk_live_") ||
            lower.startsWith("ghp_") ||
            lower.startsWith("gho_") ||
            lower.startsWith("github_pat_") ||
            s.startsWith("AIza") ||
            lower.startsWith("xoxb-") ||
            lower.startsWith("xoxp-") ||
            s.startsWith("ya29.") ||
            lower.startsWith("bearer ") ||
            s.contains("-----BEGIN ")
        ) {
            return true
        }
        if (embeddedSecret.containsMatchIn(s)) return true
        if (JWT_PATTERN.matches(s)) return true
        if (IV_CIPHERTEXT_PATTERN.matches(s)) return true
        if (HEX_SECRET_PATTERN.matches(s)) return true
        if (BASE64_SECRET_PATTERN.matches(s) && (s.contains('+') || s.contains('/') || s.endsWith('='))) return true
        return false
    }

    /**
     * Filters [rawByFile] defensively by file name, key name, value type, and value shape.
     * Returns a deterministic sorted map of clean preference files and keys.
     */
    fun filterSettings(rawByFile: Map<String, Map<String, Any?>>): Map<String, Map<String, Any>> {
        val out = LinkedHashMap<String, Map<String, Any>>()
        for (fileName in rawByFile.keys.sorted()) {
            if (fileName !in ALLOWED_SETTINGS_FILES || isBlockedFileName(fileName)) continue
            val entries = rawByFile[fileName].orEmpty()
            val cacheKeys = CACHE_BLOB_KEYS_BY_FILE[fileName].orEmpty()
            val clean = LinkedHashMap<String, Any>()
            for (k in entries.keys.sorted()) {
                if (k in cacheKeys) continue
                if (isSensitiveKey(k) || isSensitiveString(k)) continue
                val v = entries[k] ?: continue
                if (!isAllowedValueType(v)) continue
                if (isSensitiveValue(v)) continue
                clean[k] = v
            }
            if (clean.isNotEmpty()) {
                out[fileName] = clean
            }
        }
        return out
    }

    private fun tokenize(text: String): List<String> =
        text.split(TOKEN_SPLIT_PATTERN)
            .map { it.lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
}

/**
 * Pure, testable versioned JSON builders (`org.json`) for Ultimate's "Export You & settings (JSON)" and
 * per-section exports, plus "Copy for AI" header formatting.
 */
object YouExportBuilder {
    const val SCHEMA_VERSION = 1

    private val fileDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    /** Builds one versioned JSON document containing the requested [sections]. */
    fun build(
        snapshot: ExportSnapshot,
        sections: Set<ExportSection> = ExportSection.entries.toSet(),
    ): ExportResult {
        val ordered = ExportSection.entries.filter { it in sections }
        val warnings = ArrayList<String>()
        val exportedAtIso = formatIsoOffset(snapshot.exportedAtMs, snapshot.zone)

        if ((ExportSection.Journal in ordered || ExportSection.Chakra in ordered) && snapshot.journal.hasCorruption) {
            warnings += snapshot.journal.errorMessage?.let(ExportSecretFilter::exportText)
                ?: if (snapshot.journal.fileCorrupted) {
                    "The journal could not be read or decrypted. Journal-based results are incomplete."
                } else {
                    "${snapshot.journal.unreadableEntries} journal entries could not be decrypted."
                }
        }

        val sectionsObj = JSONObject()
        for (section in ordered) {
            when (section) {
                ExportSection.Journal -> sectionsObj.put(section.key, buildJournalSection(snapshot.journal, snapshot.zone)
                    .put("trends", buildTrends(snapshot, ExportSection.HealthConnect in sections)))
                ExportSection.Chakra -> sectionsObj.put(section.key, buildChakraSection(snapshot.journal))
                ExportSection.HealthConnect -> sectionsObj.put(section.key, buildHealthSection(snapshot.health))
                ExportSection.Declutter -> sectionsObj.put(section.key, buildDeclutterSection(snapshot.declutter, snapshot.zone))
                ExportSection.Rules -> sectionsObj.put(section.key, buildRulesSection(snapshot.rules))
                ExportSection.Settings -> sectionsObj.put(section.key, buildSettingsSection(snapshot.rawSettingsByFile)
                    .put("you_lock", JSONObject()
                        .put("enabled", snapshot.youLockEnabled)
                        .put("method", if (snapshot.youLockEnabled) "biometric_or_device_credential" else "none")))
            }
        }
        // Whole free-text fields (notes, rule text, labels) are replaced when they look like a credential.
        // Say so, so a user feeding this to an AI is not surprised by missing notes.
        if (sectionsObj.toString().contains(ExportSecretFilter.REDACTED)) {
            warnings += "Some text fields looked like a password or key and were replaced with ${ExportSecretFilter.REDACTED}."
        }

        val root = JSONObject().apply {
            put("schema_version", SCHEMA_VERSION)
            put("exported_at", exportedAtIso)
            put("app_version", snapshot.appVersion)
            put("app_version_code", snapshot.appVersionCode)
            put("sections", sectionsObj)
        }

        return ExportResult(
            json = root,
            prettyJson = root.toString(2),
            includedSections = ordered,
            warnings = warnings,
        )
    }

    /** Formats [result] for clipboard "Copy for AI" with a short, clear field-guide header. */
    fun buildAiText(result: ExportResult): String = buildString {
        val isAll = result.includedSections.size == ExportSection.entries.size
        val scopeLabel = if (isAll) "all sections" else result.includedSections.joinToString(", ") { it.title }
        appendLine("Ultimate Android JSON Export ($scopeLabel, schema_version=${SCHEMA_VERSION})")
        appendLine("Note: Exported by the user from Ultimate on-device. Unencrypted plain text. Review personal notes before sharing.")
        appendLine("Top-level fields: schema_version (int), exported_at (ISO-8601 with offset), app_version, app_version_code, sections.")
        for (section in result.includedSections) {
            appendLine("- sections.${section.key}: ${aiSectionGuide(section)}")
        }
        if (result.warnings.isNotEmpty()) {
            appendLine("Warnings: ${result.warnings.joinToString("; ")}")
        }
        appendLine()
        append(result.prettyJson)
    }

    fun suggestedFileName(
        sections: Set<ExportSection>,
        exportedAtMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateStr = Instant.ofEpochMilli(exportedAtMs).atZone(zone).toLocalDate().format(fileDateFmt)
        val suffix = if (sections.size == ExportSection.entries.size) {
            "all"
        } else if (sections.size == 1) {
            sections.single().key
        } else {
            "selected"
        }
        return "ultimate-export-$suffix-$dateStr.json"
    }

    fun formatIsoOffset(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    private fun aiSectionGuide(section: ExportSection): String = when (section) {
        ExportSection.Journal ->
            "decrypted reflective check-ins (status, entry_count, unreadable_entries, entries[] with date, mode, mental/emotional/physical/spiritual on 1-5 scale, feeling, soreness, practice, note, chakra_ratings 1-5). trends[] contains 7/30/90-day daily means and observations. With Health Connect, Pearson r pairs same-day readings (sleep by wake date) over at least 10 days. Correlation does not imply cause."
        ExportSection.Chakra ->
            "per-day computed seven-center reflections from ChakraEngine (days[] with date and centers[] Crown->Root, level 1.0-5.0 or null, source FromDials/DirectRating/None, tone)."
        ExportSection.HealthConnect ->
            "daily summaries for granted metrics only. days[] uses steps, distance_m, active_kcal, floors, sleep_min, deep_sleep_min, rem_sleep_min, resting_hr_bpm, avg_hr_bpm, max_hr_bpm, hrv_ms, workouts (count), workout_min, spo2_pct, breaths_per_min, weight_kg and body_fat_pct. Missing values are unknown."
        ExportSection.Declutter ->
            "app cleanup decisions (kept apps with 90-day keep timestamps, session removals (status Kept means still installed and does not add a 90-day keep), session later queue, custom_replacements, accepted_replacements)."
        ExportSection.Rules ->
            "user automation rules (rules[] with name, enabled, undo_when_ends, plain-English summary, trigger, actions)."
        ExportSection.Settings ->
            "non-secret app and launcher preferences grouped by preference file, plus you_lock (enabled and method only)."
    }

    private fun buildTrends(snapshot: ExportSnapshot, includeHealth: Boolean): JSONArray {
        val today = Instant.ofEpochMilli(snapshot.exportedAtMs).atZone(snapshot.zone).toLocalDate().toEpochDay()
        // Filter before generating prose. Lowercasing or embedding a secret can defeat whole-value checks.
        val entries = snapshot.journal.entries.filter { it.day in (today - 89)..today }.map { e ->
            e.copy(practice = e.practice?.takeUnless(ExportSecretFilter::isSensitiveValue),
                soreness = e.soreness?.takeUnless(ExportSecretFilter::isSensitiveValue))
        }
        val health = snapshot.health
        val shared = YouTrendsMath.sharedSignals(includeHealth && health.available, health.grantedPermissions)
        return JSONArray().apply {
            for (range in TrendRange.entries) {
                val averages = JSONObject()
                for (series in TrendSeries.entries) {
                    val summary = YouTrendsMath.summarize(entries, series, range, today)
                    averages.put(series.id, summary.average ?: JSONObject.NULL)
                }
                val correlations = JSONArray()
                YouTrendsMath.correlations(entries, health.days, shared, range, today).forEach { c ->
                    correlations.put(JSONObject().put("series", c.series.id).put("signal", c.signal.id)
                        .put("paired_days", c.pairedDays).put("pearson_r", c.r))
                }
                val insights = JSONArray()
                YouTrendsMath.insights(entries, health.days, shared, range, today).forEach { insight ->
                    insights.put(JSONObject().put("text", ExportSecretFilter.exportText(insight.text))
                        .put("paired_days", insight.pairedDays)
                        .put("factors", JSONArray(insight.factors.map(ExportSecretFilter::exportText))))
                }
                put(JSONObject().put("range_days", range.days).put("averages", averages)
                    .put("correlations", correlations).put("insights", insights))
            }
        }
    }

    internal fun buildJournalSection(journal: JournalReadResult, zone: ZoneId): JSONObject {
        val status = when {
            journal.fileCorrupted -> "corrupted"
            journal.unreadableEntries > 0 -> "partial_corruption"
            else -> "ok"
        }
        val entriesArr = JSONArray()
        for (e in YouJournalMath.allNewestFirst(journal.entries)) {
            val obj = JSONObject().apply {
                put("id", ExportSecretFilter.exportText(e.id))
                put("day", e.day)
                put("date", LocalDate.ofEpochDay(e.day).toString())
                put("at_ms", e.atMs)
                put("at", formatIsoOffset(e.atMs, zone))
                put("mode", e.mode.name)
                e.legacyMoodIndex?.let { put("legacy_mood_index", it) }
                e.mental?.let { put("mental", it) }
                e.emotional?.let { put("emotional", it) }
                e.feeling?.let { put("feeling", ExportSecretFilter.exportText(it)) }
                e.physical?.let { put("physical", it) }
                e.soreness?.let { put("soreness", ExportSecretFilter.exportText(it)) }
                e.spiritual?.let { put("spiritual", it) }
                e.practice?.let { put("practice", ExportSecretFilter.exportText(it)) }
                e.note?.let { put("note", ExportSecretFilter.exportText(it)) }
                if (e.chakraRatings.isNotEmpty()) {
                    val chakrasObj = JSONObject()
                    e.chakraRatings.entries.sortedBy { it.key.ordinal }.forEach { (center, rating) ->
                        chakrasObj.put(center.id, rating)
                    }
                    put("chakra_ratings", chakrasObj)
                }
            }
            entriesArr.put(obj)
        }
        return JSONObject().apply {
            put("status", status)
            put("entry_count", journal.entries.size)
            put("unreadable_entries", journal.unreadableEntries)
            put("file_corrupted", journal.fileCorrupted)
            journal.errorMessage?.let { put("error", ExportSecretFilter.exportText(it)) }
            put("entries", entriesArr)
        }
    }

    internal fun buildChakraSection(journal: JournalReadResult): JSONObject {
        val status = when {
            journal.fileCorrupted -> "journal_corrupted"
            journal.unreadableEntries > 0 -> "partial_journal_corruption"
            else -> "ok"
        }
        val byDay = journal.entries.groupBy { it.day }.toSortedMap()
        val daysArr = JSONArray()
        for ((day, entries) in byDay) {
            val readings = ChakraEngine.computeDay(entries, day)
            val centersArr = JSONArray()
            for (r in readings) {
                centersArr.put(
                    JSONObject().apply {
                        put("id", r.center.id)
                        put("title", r.center.title)
                        if (r.level != null) put("level", r.level) else put("level", JSONObject.NULL)
                        put("source", r.source.name)
                        put("tone", r.toneWord)
                        put("basis", r.basis)
                    },
                )
            }
            daysArr.put(
                JSONObject().apply {
                    put("day", day)
                    put("date", LocalDate.ofEpochDay(day).toString())
                    put("centers", centersArr)
                },
            )
        }
        return JSONObject().apply {
            put("status", status)
            put("day_count", byDay.size)
            if (journal.hasCorruption) {
                put("unreadable_journal_entries", journal.unreadableEntries)
                put("journal_file_corrupted", journal.fileCorrupted)
                journal.errorMessage?.let { put("error", ExportSecretFilter.exportText(it)) }
            }
            put("days", daysArr)
        }
    }

    internal fun buildHealthSection(health: HealthExportInput): JSONObject {
        val grantedMetrics = if (health.available) {
            ExportHealthMetric.entries.filter { it.permission in health.grantedPermissions }
        } else {
            emptyList()
        }
        val grantedSet = grantedMetrics.toSet()
        val unavailableMetrics = ExportHealthMetric.entries.filter { it !in grantedSet }
        val status = when {
            !health.available -> "unavailable"
            grantedSet.isEmpty() -> "no_permissions_granted"
            else -> "ok"
        }

        val daysArr = JSONArray()
        if (health.available && grantedSet.isNotEmpty()) {
            for (d in health.days.sortedBy { it.day }) {
                val obj = JSONObject()
                if (ExportHealthMetric.Steps in grantedSet) d.steps?.let { obj.put("steps", it) }
                if (ExportHealthMetric.Distance in grantedSet) d.distanceM?.let { obj.put("distance_m", it) }
                if (ExportHealthMetric.ActiveCalories in grantedSet) d.activeKcal?.let { obj.put("active_kcal", it) }
                if (ExportHealthMetric.Floors in grantedSet) d.floors?.let { obj.put("floors", it) }
                if (ExportHealthMetric.Sleep in grantedSet) {
                    d.sleepMin?.let { obj.put("sleep_min", it) }
                    d.deepMin?.let { obj.put("deep_sleep_min", it) }
                    d.remMin?.let { obj.put("rem_sleep_min", it) }
                }
                if (ExportHealthMetric.RestingHr in grantedSet) d.restingHr?.let { obj.put("resting_hr_bpm", it) }
                if (ExportHealthMetric.HeartRate in grantedSet) {
                    d.avgHr?.let { obj.put("avg_hr_bpm", it) }
                    d.maxHr?.let { obj.put("max_hr_bpm", it) }
                }
                if (ExportHealthMetric.Hrv in grantedSet) d.hrvMs?.let { obj.put("hrv_ms", it) }
                if (ExportHealthMetric.Exercise in grantedSet && (d.workouts > 0 || d.workoutMin > 0)) {
                    obj.put("workouts", d.workouts)
                    obj.put("workout_min", d.workoutMin)
                }
                if (ExportHealthMetric.Spo2 in grantedSet) d.spo2?.let { obj.put("spo2_pct", it) }
                if (ExportHealthMetric.RespiratoryRate in grantedSet) d.breathsPerMin?.let { obj.put("breaths_per_min", it) }
                if (ExportHealthMetric.Weight in grantedSet) d.weightKg?.let { obj.put("weight_kg", it) }
                if (ExportHealthMetric.BodyFat in grantedSet) d.bodyFatPct?.let { obj.put("body_fat_pct", it) }

                if (obj.length() > 0) {
                    obj.put("day", d.day)
                    obj.put("date", LocalDate.ofEpochDay(d.day).toString())
                    daysArr.put(obj)
                }
            }
        }

        return JSONObject().apply {
            put("status", status)
            put("available", health.available)
            put("granted_metrics", JSONArray(grantedMetrics.map { it.jsonKey }))
            put("unavailable_metrics", JSONArray(unavailableMetrics.map { it.jsonKey }))
            put("days", daysArr)
        }
    }

    internal fun buildDeclutterSection(declutter: DeclutterExportInput, zone: ZoneId): JSONObject {
        val keptArr = JSONArray()
        declutter.kept.sortedByDescending { it.keptAt }.forEach { k ->
            keptArr.put(
                JSONObject().apply {
                    put("package_name", k.packageName)
                    put("label", ExportSecretFilter.exportText(k.label))
                    put("kept_at_ms", k.keptAt)
                    put("kept_at", formatIsoOffset(k.keptAt, zone))
                },
            )
        }

        val removalsArr = JSONArray()
        declutter.removals.forEach { r ->
            removalsArr.put(
                JSONObject().apply {
                    put("package_name", r.packageName)
                    put("label", ExportSecretFilter.exportText(r.label))
                    put("status", r.status)
                    // Keep the legacy status for readers of schema 1.
                    if (r.status == "Kept") put("still_installed", true)
                    put("backed_up", r.backedUp)
                },
            )
        }

        val laterArr = JSONArray()
        declutter.later.forEach { l ->
            laterArr.put(
                JSONObject().apply {
                    put("package_name", l.packageName)
                    put("label", ExportSecretFilter.exportText(l.label))
                    if (l.reason.isNotBlank()) put("reason", ExportSecretFilter.exportText(l.reason))
                },
            )
        }

        val customArr = JSONArray()
        declutter.customReplacements.sortedBy { it.originalPackage }.forEach { r ->
            customArr.put(
                JSONObject().apply {
                    put("package_name", r.originalPackage)
                    put("label", ExportSecretFilter.exportText(r.originalName))
                    put("tool_id", r.toolId)
                    put("coverage", r.coverage.name)
                },
            )
        }

        return JSONObject().apply {
            put("kept", keptArr)
            put("removals", removalsArr)
            put("later", laterArr)
            put("custom_replacements", customArr)
            put("accepted_replacements", JSONArray(declutter.acceptedReplacements.sorted()))
        }
    }

    internal fun buildRulesSection(rules: List<Rule>): JSONObject {
        val arr = JSONArray()
        for (rule in rules) {
            // Scrub before deriving the human-readable summary, which repeats action text.
            val r = rule.copy(
                id = ExportSecretFilter.exportText(rule.id),
                name = ExportSecretFilter.exportText(rule.name),
                trigger = rule.trigger.copy(
                    app = ExportSecretFilter.exportText(rule.trigger.app),
                    contains = ExportSecretFilter.exportText(rule.trigger.contains),
                ),
                actions = rule.actions.map { it.copy(text = ExportSecretFilter.exportText(it.text)) },
            )
            val trig = JSONObject().apply {
                put("type", r.trigger.type.name)
                put("on", r.trigger.on)
                put("percent", r.trigger.percent)
                put("minutes", r.trigger.minutes)
                put("days", JSONArray(r.trigger.days.sorted()))
                if (r.trigger.app.isNotBlank()) put("app", r.trigger.app)
                if (r.trigger.contains.isNotBlank()) put("contains", r.trigger.contains)
            }
            val actionsArr = JSONArray()
            for (a in r.actions) {
                actionsArr.put(
                    JSONObject().apply {
                        put("type", a.type.name)
                        if (a.text.isNotBlank()) put("text", a.text)
                        put("value", a.value)
                    },
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("enabled", r.enabled)
                    put("undo_when_ends", r.undoWhenEnds)
                    put("summary", Describe.rule(r))
                    put("trigger", trig)
                    put("actions", actionsArr)
                },
            )
        }
        return JSONObject().apply {
            put("rule_count", rules.size)
            put("rules", arr)
        }
    }

    internal fun buildSettingsSection(rawSettingsByFile: Map<String, Map<String, Any?>>): JSONObject {
        val filtered = ExportSecretFilter.filterSettings(rawSettingsByFile)
        val filesObj = JSONObject()
        for ((fileName, entries) in filtered) {
            val fileJson = JSONObject()
            for ((k, v) in entries) {
                when (v) {
                    is Set<*> -> fileJson.put(k, JSONArray(v.filterIsInstance<String>().sorted()))
                    is Float -> fileJson.put(k, v.toDouble())
                    else -> fileJson.put(k, v)
                }
            }
            filesObj.put(fileName, fileJson)
        }
        return JSONObject().apply {
            put("secrets_filtered", true)
            put("preferences", filesObj)
        }
    }
}

/** Remembers whether the user has acknowledged the one-time plain-text export warning. */
class ExportPrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasAcknowledgedPlainTextWarning(): Boolean = prefs.getBoolean(KEY_ACK, false)

    fun acknowledgePlainTextWarning() {
        prefs.edit().putBoolean(KEY_ACK, true).apply()
    }

    fun resetForTest() {
        prefs.edit().clear().commit()
    }

    companion object {
        const val PREFS_NAME = "you_export_prefs"
        private const val KEY_ACK = "plain_text_warning_ack"
    }
}

/** Lightweight counts/status summary shown on the Export screen before running an export. */
data class ExportSectionSummary(
    val section: ExportSection,
    val detail: String,
    val hasWarning: Boolean = false,
)

/**
 * Android IO layer for JSON export: gathers live data on [Dispatchers.IO] (never requesting permissions,
 * never touching Keystore directly except via [YouJournalStore.read]), writes cache files for FileProvider
 * share intents, and writes SAF `ACTION_CREATE_DOCUMENT` destinations.
 */
object YouExportCollector {
    private const val CACHE_DIR_NAME = "exports"
    private const val HEALTH_LOOKBACK_DAYS = 90

    /** Summarizes what each section currently holds without building the full JSON payload. */
    suspend fun loadSummaries(app: UltimateApp): List<ExportSectionSummary> = withContext(Dispatchers.IO) {
        // Opening Settings or exporting unrelated sections must not decrypt the journal.
        val hcAvail = runCatching { HealthReader.available(app) }.getOrDefault(false)
        val hcAllowed = if (hcAvail) runCatching { HealthReader.allowed(app) }.getOrDefault(emptySet()) else emptySet()
        val grantedCount = if (hcAvail) ExportHealthMetric.entries.count { it.permission in hcAllowed } else 0

        val keptCount = KeptRules.active(app.declutterKept.records.value, System.currentTimeMillis()).size
        val marks = app.pluckReplacements.marks.value
        val rulesCount = if (BuildConfig.HAS_RULES) app.rules.rules.value.size else 0
        val settingsFiles = ExportSecretFilter.filterSettings(readAllowedPrefs(app)).size

        val hcDetail = when {
            !hcAvail -> "Health Connect unavailable"
            grantedCount == 0 -> "No metrics allowed yet"
            else -> "$grantedCount ${if (grantedCount == 1) "metric" else "metrics"} allowed"
        }
        val declutterDetail = buildString {
            append("$keptCount kept")
            val markCount = marks.custom.size + marks.accepted.size
            if (markCount > 0) append(" · $markCount replacement marks")
        }
        val rulesDetail = if (rulesCount == 0) "No rules" else "$rulesCount ${if (rulesCount == 1) "rule" else "rules"}"
        val settingsDetail = "$settingsFiles preference ${if (settingsFiles == 1) "group" else "groups"} · secrets excluded"

        listOf(
            ExportSectionSummary(ExportSection.Journal, "Encrypted · on export"),
            ExportSectionSummary(ExportSection.Chakra, "Derived on export"),
            ExportSectionSummary(ExportSection.HealthConnect, hcDetail),
            ExportSectionSummary(ExportSection.Declutter, declutterDetail),
            ExportSectionSummary(ExportSection.Rules, rulesDetail),
            ExportSectionSummary(ExportSection.Settings, settingsDetail),
        )
    }

    /** Collects the requested [sections] off the main thread and builds the versioned JSON payload. */
    suspend fun collect(
        app: UltimateApp,
        sections: Set<ExportSection>,
        nowMs: Long = System.currentTimeMillis(),
    ): ExportResult = withContext(Dispatchers.IO) {
        val needsJournal = ExportSection.Journal in sections || ExportSection.Chakra in sections
        val journal = if (needsJournal) {
            runCatching { app.youJournal.read() }.getOrElse {
                JournalReadResult(
                    entries = emptyList(),
                    fileCorrupted = true,
                    errorMessage = "Could not decrypt journal.",
                )
            }
        } else {
            JournalReadResult(emptyList())
        }

        val health = if (ExportSection.HealthConnect in sections) {
            val avail = runCatching { HealthReader.available(app) }.getOrDefault(false)
            if (!avail) {
                HealthExportInput(available = false, grantedPermissions = emptySet(), days = emptyList())
            } else {
                val allowed = runCatching { HealthReader.allowed(app) }.getOrDefault(emptySet())
                val readable = HealthKind.entries.filter { kind -> kind.permissions.any { it in allowed } }.toSet()
                val days = if (readable.isNotEmpty()) {
                    runCatching { HealthReader.days(app, readable, HEALTH_LOOKBACK_DAYS, grantedPermissions = allowed) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                HealthExportInput(available = true, grantedPermissions = allowed, days = days)
            }
        } else {
            HealthExportInput(available = false, grantedPermissions = emptySet(), days = emptyList())
        }

        val declutter = if (ExportSection.Declutter in sections) {
            val kept = KeptRules.active(app.declutterKept.records.value, nowMs).values.toList()
            val marks = app.pluckReplacements.marks.value
            val sessionUi = app.tools.filterIsInstance<DeclutterTool>().firstOrNull()?.session?.ui?.value
            val removals = buildList {
                if (sessionUi != null) {
                    val recordedPkgs = HashSet<String>()
                    sessionUi.removalEntries.forEach { entry ->
                        recordedPkgs += entry.candidate.packageName
                        add(
                            DeclutterRemovalExportItem(
                                packageName = entry.candidate.packageName,
                                label = entry.candidate.label,
                                status = entry.status.name,
                                backedUp = entry.backedUp,
                            ),
                        )
                    }
                    sessionUi.queuedRemoveCandidates.forEach { cand ->
                        if (cand.packageName !in recordedPkgs) {
                            add(
                                DeclutterRemovalExportItem(
                                    packageName = cand.packageName,
                                    label = cand.label,
                                    status = "Queued",
                                    backedUp = cand.packageName in sessionUi.backedUpPackages,
                                ),
                            )
                        }
                    }
                }
            }
            val later = sessionUi?.history
                ?.filter { it.decision == DeckDecision.Later }
                ?.map { step ->
                    DeclutterLaterExportItem(
                        packageName = step.candidate.packageName,
                        label = step.candidate.label,
                        reason = step.candidate.reason,
                    )
                }
                .orEmpty()

            DeclutterExportInput(
                kept = kept,
                removals = removals,
                later = later,
                customReplacements = marks.custom.values.toList(),
                acceptedReplacements = marks.accepted,
            )
        } else {
            DeclutterExportInput()
        }

        val rules = if (ExportSection.Rules in sections && BuildConfig.HAS_RULES) app.rules.rules.value else emptyList()
        val rawSettings = if (ExportSection.Settings in sections) readAllowedPrefs(app) else emptyMap()

        val snapshot = ExportSnapshot(
            exportedAtMs = nowMs,
            zone = ZoneId.systemDefault(),
            appVersion = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            journal = journal,
            health = health,
            declutter = declutter,
            rules = rules,
            rawSettingsByFile = rawSettings,
            youLockEnabled = ExportSection.Settings in sections && app.youLock.enabled,
        )
        YouExportBuilder.build(snapshot, sections)
    }

    /** Writes [content] to `cacheDir/exports/<fileName>` (clearing older cached exports) and returns a FileProvider URI. */
    suspend fun writeShareFile(context: Context, fileName: String, content: String): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, CACHE_DIR_NAME).apply {
            mkdirs()
            listFiles()?.forEach { runCatching { it.delete() } }
        }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Never reuse a URI that may still have an outstanding read grant.
        val file = File(dir, "${java.util.UUID.randomUUID()}-$safeName").apply { writeText(content, Charsets.UTF_8) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Launches the Android share sheet for a cached JSON export URI. */
    fun launchShareIntent(context: Context, uri: Uri, subject: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply {
                clipData = ClipData.newRawUri(subject, uri)
            }
        val chooser = Intent.createChooser(send, "Share JSON export")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    /** Writes [content] to a user-chosen SAF destination URI off the main thread. */
    suspend fun writeToDocumentUri(context: Context, uri: Uri, content: String) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(uri)
            ?: error("Could not open the chosen file for writing")
        stream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(content)
            writer.flush()
        }
    }

    private fun readAllowedPrefs(context: Context): Map<String, Map<String, Any?>> {
        val out = LinkedHashMap<String, Map<String, Any?>>()
        for (name in ExportSecretFilter.ALLOWED_SETTINGS_FILES) {
            runCatching {
                val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
                if (all.isNotEmpty()) {
                    out[name] = HashMap(all)
                }
            }
        }
        return out
    }
}

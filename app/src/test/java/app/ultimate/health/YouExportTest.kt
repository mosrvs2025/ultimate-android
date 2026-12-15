package app.ultimate.health

import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.declutter.KeptRecord
import app.ultimate.pluck.model.Coverage
import app.ultimate.pluck.model.Replacement
import app.ultimate.rules.Action
import app.ultimate.rules.ActionType
import app.ultimate.rules.Rule
import app.ultimate.rules.Trigger
import app.ultimate.rules.TriggerType
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Pure JVM tests for Ultimate 2.64.0 JSON export builders:
 * - Versioned schema (`schema_version`, ISO-8601 `exported_at`, `app_version`, `app_version_code`, `sections`)
 * - Single-section filtering & suggested filenames
 * - Decrypted journal & computed chakra sections without any IV/ciphertext/key material
 * - Honest corruption reporting when journal is unreadable or partially undecryptable
 * - Health Connect strict permission gating (ungranted metrics omitted, never prompted)
 * - Declutter & Rules serialization
 * - Defensive secret filtering (blocked files, sensitive key names, secret value shapes, invalid types)
 * - "Copy for AI" plain-text header + parseable JSON payload
 */
class YouExportBuilderTest {
    private val today = 20_500L
    private val zone = ZoneOffset.ofHours(-8)
    private val exportedAtMs = LocalDate.ofEpochDay(today).atTime(14, 30).toInstant(zone).toEpochMilli()

    private fun sampleSnapshot(
        journal: JournalReadResult = JournalReadResult(
            entries = listOf(
                JournalEntry(
                    id = "e-1",
                    day = today,
                    atMs = exportedAtMs - 3_600_000L,
                    mode = CheckInMode.FullCheckIn,
                    legacyMoodIndex = 2,
                    mental = 4,
                    emotional = 4,
                    feeling = "Calm",
                    physical = 3,
                    soreness = "Mild",
                    spiritual = 5,
                    practice = "Swim",
                    note = "Quiet afternoon laps.",
                    chakraRatings = mapOf(ChakraCenter.Heart to 5),
                ),
            ),
        ),
        health: HealthExportInput = HealthExportInput(
            available = true,
            grantedPermissions = setOf(ExportHealthMetric.Steps.permission, ExportHealthMetric.Sleep.permission),
            days = listOf(
                HealthDay(
                    day = today,
                    steps = 8_420L,
                    sleepMin = 455L,
                    deepMin = 92L,
                    remMin = 104L,
                    restingHr = 57L, // NOT granted -> must be omitted
                    hrvMs = 63.0,    // NOT granted -> must be omitted
                    weightKg = 74.5, // NOT granted -> must be omitted
                    workouts = 1,    // NOT granted -> must be omitted
                    workoutMin = 40L,
                ),
            ),
        ),
        rawSettings: Map<String, Map<String, Any?>> = mapOf(
            "launcher" to mapOf(
                "accent" to "Ice",
                "backdrop" to "Pulse",
                "favouritesShown" to 5,
                "railTicks" to true,
                "hidden" to "com.example.one,com.example.two,com.example.three,com.example.four",
            ),
            "home" to mapOf(
                "live_preview" to true,
                "facts" to "{\"bat\":88}", // cache blob -> excluded
            ),
            "ai" to mapOf(
                "anthropicKey" to "QUFBQUFBQUFBQUFB:QkJCQkJCQkJCQkJCQkJCQg==",
            ),
        ),
    ): ExportSnapshot = ExportSnapshot(
        exportedAtMs = exportedAtMs,
        zone = zone,
        appVersion = "2.64.0",
        appVersionCode = 192,
        journal = journal,
        health = health,
        declutter = DeclutterExportInput(
            kept = listOf(KeptRecord("com.keep.app", "Keep App", exportedAtMs - 86_400_000L)),
            removals = listOf(DeclutterRemovalExportItem("com.drop.app", "Drop App", "Removed", backedUp = true)),
            later = listOf(DeclutterLaterExportItem("com.later.app", "Later App", "Idle 45 days")),
            customReplacements = listOf(Replacement("com.old.rec", "Old Rec", "recorder", Coverage.Full)),
            acceptedReplacements = setOf("com.partial.app"),
        ),
        rules = listOf(
            Rule(
                id = "r-1",
                name = "Night calm",
                enabled = true,
                trigger = Trigger(TriggerType.Sensed, contains = "body:mood_low"),
                undoWhenEnds = false,
                actions = listOf(Action(ActionType.Dnd, value = 1)),
            ),
        ),
        rawSettingsByFile = rawSettings,
    )

    @Test fun serializedEnvelopeAndJournalFieldsMatchSchemaOne() {
        val root = JSONObject(YouExportBuilder.build(sampleSnapshot()).prettyJson)
        assertEquals(setOf("schema_version", "exported_at", "app_version", "app_version_code", "sections"),
            root.keys().asSequence().toSet())
        assertTrue(root.get("schema_version") is Int)
        assertEquals(zone, OffsetDateTime.parse(root.getString("exported_at")).offset)
        val sections = root.getJSONObject("sections")
        assertEquals(setOf("journal", "chakra", "health_connect", "declutter", "rules", "settings"),
            sections.keys().asSequence().toSet())
        val entry = sections.getJSONObject("journal").getJSONArray("entries").getJSONObject(0)
        assertEquals("e-1", entry.getString("id"))
        assertEquals(today, entry.getLong("day"))
        assertEquals(LocalDate.ofEpochDay(today).toString(), entry.getString("date"))
        assertEquals(exportedAtMs - 3_600_000L, entry.getLong("at_ms"))
        assertEquals(entry.getLong("at_ms"), OffsetDateTime.parse(entry.getString("at")).toInstant().toEpochMilli())
        assertEquals("FullCheckIn", entry.getString("mode"))
        assertEquals(2, entry.getInt("legacy_mood_index"))
        assertEquals(listOf(4, 4, 3, 5), listOf("mental", "emotional", "physical", "spiritual").map { entry.getInt(it) })
        val centers = sections.getJSONObject("chakra").getJSONArray("days").getJSONObject(0).getJSONArray("centers")
        val heart = centers.getJSONObject(ChakraCenter.Heart.ordinal)
        assertEquals("heart", heart.getString("id"))
        assertEquals("DirectRating", heart.getString("source"))
        assertEquals(5.0, heart.getDouble("level"), 0.0)
        val rule = sections.getJSONObject("rules").getJSONArray("rules").getJSONObject(0)
        assertEquals("body:mood_low", rule.getJSONObject("trigger").getString("contains"))
        assertEquals("Dnd", rule.getJSONArray("actions").getJSONObject(0).getString("type"))
    }

    @Test fun eachReadPermissionUnlocksExactlyItsOwnDailyFields() {
        val day = HealthDay(today, steps = 1L, distanceM = 2.0, activeKcal = 3.0, floors = 4.0,
            sleepMin = 5L, deepMin = 1L, remMin = 2L, restingHr = 60L, avgHr = 72L, maxHr = 120L,
            hrvMs = 40.0, spo2 = 98.0, breathsPerMin = 14.0, weightKg = 72.0, bodyFatPct = 20.0,
            workouts = 1, workoutMin = 5L)
        val fields = mapOf(
            "STEPS" to setOf("steps"), "DISTANCE" to setOf("distance_m"),
            "ACTIVE_CALORIES_BURNED" to setOf("active_kcal"), "FLOORS_CLIMBED" to setOf("floors"),
            "SLEEP" to setOf("sleep_min", "deep_sleep_min", "rem_sleep_min"),
            "RESTING_HEART_RATE" to setOf("resting_hr_bpm"), "HEART_RATE" to setOf("avg_hr_bpm", "max_hr_bpm"),
            "HEART_RATE_VARIABILITY" to setOf("hrv_ms"), "EXERCISE" to setOf("workouts", "workout_min"),
            "OXYGEN_SATURATION" to setOf("spo2_pct"), "RESPIRATORY_RATE" to setOf("breaths_per_min"),
            "WEIGHT" to setOf("weight_kg"), "BODY_FAT" to setOf("body_fat_pct"),
        )
        fun section(grants: Set<String>, available: Boolean = true) =
            YouExportBuilder.buildHealthSection(HealthExportInput(available, grants, listOf(day)))
        for ((permission, expected) in fields) {
            val grant = setOf("android.permission.health.READ_$permission")
            val json = section(grant)
            assertEquals(permission, 1, json.getJSONArray("granted_metrics").length())
            assertEquals(permission, expected + setOf("day", "date"),
                json.getJSONArray("days").getJSONObject(0).keys().asSequence().toSet())
            assertEquals(0, section(grant, false).getJSONArray("days").length())
        }
        val denied = section(setOf("android.permission.health.WRITE_STEPS"))
        assertEquals("no_permissions_granted", denied.getString("status"))
        assertEquals(0, denied.getJSONArray("days").length())
    }

    @Test fun settingsDenyUnknownFilesAndRejectMixedSetsAndCredentialAliases() {
        val settings = mapOf(
            "future_store" to mapOf("accent" to "excluded"),
            ExportPrefs.PREFS_NAME to mapOf("ack" to true),
            "launcher" to mapOf(
                "accent" to "Ice", "packages" to setOf("z", "a"), "IVBytes" to "excluded",
                "ct" to "excluded", "passphrase" to "excluded", "authorization" to "excluded",
                "values" to setOf("ok", "Bearer excluded"), "mixed" to setOf(1, "ok"),
                "ratio" to Float.POSITIVE_INFINITY, "url" to "https://example.invalid/?token=excluded",
            ),
        )
        val result = YouExportBuilder.build(sampleSnapshot(rawSettings = settings), setOf(ExportSection.Settings))
        val prefs = result.json.getJSONObject("sections").getJSONObject("settings").getJSONObject("preferences")
        assertEquals(setOf("launcher"), prefs.keys().asSequence().toSet())
        val launcher = prefs.getJSONObject("launcher")
        assertEquals(setOf("accent", "packages"), launcher.keys().asSequence().toSet())
        assertEquals("a", launcher.getJSONArray("packages").getString(0))
        assertFalse(result.prettyJson.contains("excluded"))
    }

    @Test fun credentialsDoNotEchoThroughRuleSummaryOrAiBody() {
        val snapshot = sampleSnapshot()
        val rule = snapshot.rules.single().copy(actions = listOf(
            Action(ActionType.OpenLink, "https://example.invalid/?api_key=sentinel"),
        ))
        val entry = snapshot.journal.entries.single().copy(note = "Authorization: Bearer sentinel")
        val result = YouExportBuilder.build(snapshot.copy(rules = listOf(rule), journal = JournalReadResult(listOf(entry))))
        assertFalse(YouExportBuilder.buildAiText(result).contains("sentinel"))
        assertTrue(result.prettyJson.contains("[redacted]"))
        // Redacting a whole note must be announced, never silent.
        assertTrue(result.warnings.any { it.contains("[redacted]") })
        assertFalse(result.warnings.any { it.contains("sentinel") })
    }

    @Test fun eachAiGuideDescribesOnlyTheRequestedSectionAndCarriesRelevantWarnings() {
        val snapshot = sampleSnapshot(journal = JournalReadResult(emptyList(), fileCorrupted = true))
        for (section in ExportSection.entries) {
            val result = YouExportBuilder.build(snapshot, setOf(section))
            val text = YouExportBuilder.buildAiText(result)
            assertTrue(text.endsWith(result.prettyJson))
            val header = text.removeSuffix(result.prettyJson)
            assertTrue(header.contains("Unencrypted plain text"))
            assertTrue(header.contains("exported_at (ISO-8601 with offset)"))
            assertEquals(section in setOf(ExportSection.Journal, ExportSection.Chakra), header.contains("Warnings:"))
            for (candidate in ExportSection.entries) {
                assertEquals(candidate == section, header.contains("sections.${candidate.key}:"))
            }
        }
    }

    @Test fun fullExportMatchesVersionedSchemaAndIncludesAllSixSections() {
        val result = YouExportBuilder.build(sampleSnapshot())
        assertTrue(result.warnings.isEmpty())

        val root = result.json
        assertEquals(1, root.getInt("schema_version"))
        assertEquals("2.64.0", root.getString("app_version"))
        assertEquals(192, root.getInt("app_version_code"))

        // ISO-8601 timestamp with offset parses cleanly.
        val parsedAt = OffsetDateTime.parse(root.getString("exported_at"))
        assertEquals(exportedAtMs, parsedAt.toInstant().toEpochMilli())

        val sections = root.getJSONObject("sections")
        ExportSection.entries.forEach { s ->
            assertTrue("missing section ${s.key}", sections.has(s.key))
        }

        // Journal preserves all fields and never leaks crypto envelopes.
        val journalObj = sections.getJSONObject("journal")
        assertEquals("ok", journalObj.getString("status"))
        assertEquals(1, journalObj.getInt("entry_count"))
        val entry = journalObj.getJSONArray("entries").getJSONObject(0)
        assertEquals("Calm", entry.getString("feeling"))
        assertEquals("Mild", entry.getString("soreness"))
        assertEquals("Swim", entry.getString("practice"))
        assertEquals("Quiet afternoon laps.", entry.getString("note"))
        assertEquals(5, entry.getJSONObject("chakra_ratings").getInt("heart"))
        assertFalse(result.prettyJson.contains("\"ct\""))
        assertFalse(result.prettyJson.contains("\"iv\""))

        // Chakra computed per-day readings match ChakraEngine.
        val chakraObj = sections.getJSONObject("chakra")
        assertEquals("ok", chakraObj.getString("status"))
        assertEquals(1, chakraObj.getInt("day_count"))
        val centers = chakraObj.getJSONArray("days").getJSONObject(0).getJSONArray("centers")
        assertEquals(7, centers.length())

        // Declutter includes kept, removals, later, custom & accepted replacements.
        val declutterObj = sections.getJSONObject("declutter")
        assertEquals(1, declutterObj.getJSONArray("kept").length())
        assertEquals(1, declutterObj.getJSONArray("removals").length())
        assertEquals(1, declutterObj.getJSONArray("later").length())
        assertEquals(1, declutterObj.getJSONArray("custom_replacements").length())
        assertEquals(1, declutterObj.getJSONArray("accepted_replacements").length())

        // Rules includes trigger, actions, and plain-English summary.
        val rulesObj = sections.getJSONObject("rules")
        assertEquals(1, rulesObj.getInt("rule_count"))
        val rule0 = rulesObj.getJSONArray("rules").getJSONObject(0)
        assertEquals("Night calm", rule0.getString("name"))
        assertTrue(rule0.getString("summary").isNotBlank())
    }

    @Test fun singleSectionExportFiltersOutputAndNamesFileClearly() {
        for (section in ExportSection.entries) {
            val res = YouExportBuilder.build(sampleSnapshot(), setOf(section))
            val sections = res.json.getJSONObject("sections")
            assertEquals(1, sections.length())
            assertTrue(sections.has(section.key))
            val fileName = YouExportBuilder.suggestedFileName(setOf(section), exportedAtMs, zone)
            assertTrue(fileName.contains(section.key))
            assertTrue(fileName.endsWith(".json"))
        }
        val allFileName = YouExportBuilder.suggestedFileName(ExportSection.entries.toSet(), exportedAtMs, zone)
        assertTrue(allFileName.startsWith("ultimate-export-all-"))
    }

    @Test fun healthConnectExportsOnlyAlreadyGrantedMetricsAndHandlesUnavailable() {
        val res = YouExportBuilder.build(sampleSnapshot(), setOf(ExportSection.HealthConnect))
        val hc = res.json.getJSONObject("sections").getJSONObject("health_connect")
        assertEquals("ok", hc.getString("status"))
        assertTrue(hc.getBoolean("available"))
        val day0 = hc.getJSONArray("days").getJSONObject(0)
        assertEquals(8_420L, day0.getLong("steps"))
        assertEquals(455L, day0.getLong("sleep_min"))
        assertEquals(92L, day0.getLong("deep_sleep_min"))
        assertFalse("ungranted resting HR must be omitted", day0.has("resting_hr_bpm"))
        assertFalse("ungranted HRV must be omitted", day0.has("hrv_ms"))
        assertFalse("ungranted weight must be omitted", day0.has("weight_kg"))
        assertFalse("ungranted workouts must be omitted", day0.has("workouts"))

        val unavailableSnap = sampleSnapshot(
            health = HealthExportInput(
                available = false,
                grantedPermissions = setOf(ExportHealthMetric.Steps.permission),
                days = listOf(HealthDay(day = today, steps = 5000L)),
            ),
        )
        val unavailHc = YouExportBuilder.build(unavailableSnap, setOf(ExportSection.HealthConnect))
            .json.getJSONObject("sections").getJSONObject("health_connect")
        assertEquals("unavailable", unavailHc.getString("status"))
        assertEquals(0, unavailHc.getJSONArray("days").length())
    }

    @Test fun corruptedOrPartiallyUndecryptableJournalReportsHonestly() {
        val corruptedSnap = sampleSnapshot(
            journal = JournalReadResult(
                entries = emptyList(),
                unreadableEntries = 0,
                fileCorrupted = true,
                errorMessage = "Journal file is not valid JSON; existing file preserved",
            ),
        )
        val corruptedRes = YouExportBuilder.build(corruptedSnap, setOf(ExportSection.Journal, ExportSection.Chakra))
        assertTrue("must surface corruption warning", corruptedRes.warnings.isNotEmpty())
        val j = corruptedRes.json.getJSONObject("sections").getJSONObject("journal")
        assertEquals("corrupted", j.getString("status"))
        assertTrue(j.getBoolean("file_corrupted"))
        assertTrue(j.getString("error").contains("not valid JSON"))
        val c = corruptedRes.json.getJSONObject("sections").getJSONObject("chakra")
        assertEquals("journal_corrupted", c.getString("status"))

        val partialSnap = sampleSnapshot(
            journal = JournalReadResult(
                entries = sampleSnapshot().journal.entries,
                unreadableEntries = 2,
                fileCorrupted = false,
                errorMessage = "2 journal entries could not be decrypted",
            ),
        )
        val partialRes = YouExportBuilder.build(partialSnap, setOf(ExportSection.Journal))
        assertTrue(partialRes.warnings.isNotEmpty())
        val pj = partialRes.json.getJSONObject("sections").getJSONObject("journal")
        assertEquals("partial_corruption", pj.getString("status"))
        assertEquals(2, pj.getInt("unreadable_entries"))
        assertEquals(1, pj.getInt("entry_count"))
    }

    @Test fun secretFilterExcludesKeysTokensCiphertextsBlockedFilesAndBadTypes() {
        val hostilePrefs: Map<String, Map<String, Any?>> = mapOf(
            "ai" to mapOf("provider" to "claude", "anthropicKey" to "sk-ant-123456"),
            "ssh_vault" to mapOf("host" to "10.0.0.1"),
            "mesh" to mapOf("grants" to "some-grant"),
            "launcher" to mapOf(
                "accent" to "Pulse",
                "live_preview" to true,
                "favouritesShown" to 6,
                "hidden" to "com.app.alpha,com.app.beta,com.app.gamma,com.app.delta",
                "api_token" to "plain-value",
                "userSecret" to "plain-value",
                "gcm_iv" to "1234",
                "password" to "hunter2",
                "keystoreAlias" to "ultimate-you-journal-v1",
                "innocent_a" to "sk-ant-api03-abcdefghijklmnop",
                "innocent_b" to "AIzaSyD-1234567890abcdef",
                "innocent_c" to "QUFBQUFBQUFBQUFB:QkJCQkJCQkJCQkJCQkJCQg==",
                "innocent_d" to "-----BEGIN PRIVATE KEY-----\nMIIE...\n-----END PRIVATE KEY-----",
                "innocent_e" to "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                "innocent_f" to "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c",
                "raw_bytes" to byteArrayOf(1, 2, 3),
                "nan_value" to Double.NaN,
            ),
            "home" to mapOf(
                "facts" to "{\"bat\":90}",
                "compact_cards" to false,
            ),
        )

        val filtered = ExportSecretFilter.filterSettings(hostilePrefs)
        assertFalse(filtered.containsKey("ai"))
        assertFalse(filtered.containsKey("ssh_vault"))
        assertFalse(filtered.containsKey("mesh"))

        val launcher = filtered["launcher"]
        assertNotNull(launcher)
        assertEquals(setOf("accent", "live_preview", "favouritesShown", "hidden"), launcher!!.keys)

        val home = filtered["home"]
        assertNotNull(home)
        assertEquals(setOf("compact_cards"), home!!.keys)
    }

    @Test fun copyForAiIncludesFieldGuideHeaderAndValidJsonBody() {
        val result = YouExportBuilder.build(sampleSnapshot(), setOf(ExportSection.Journal, ExportSection.Rules))
        val text = YouExportBuilder.buildAiText(result)

        assertTrue(text.contains("schema_version=1"))
        assertTrue(text.contains("sections.journal"))
        assertTrue(text.contains("sections.rules"))
        assertFalse(text.contains("sections.declutter"))

        val jsonStart = text.indexOf('{')
        assertTrue(jsonStart > 0)
        val parsed = JSONObject(text.substring(jsonStart))
        assertEquals(1, parsed.getInt("schema_version"))
        assertTrue(parsed.getJSONObject("sections").has("journal"))
        assertTrue(parsed.getJSONObject("sections").has("rules"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class ExportPrefsTest {
    @Test fun plainTextWarningAcknowledgementPersistsAcrossInstances() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val prefs = ExportPrefs(app)
        prefs.resetForTest()

        assertFalse(prefs.hasAcknowledgedPlainTextWarning())
        // Reading settings must not itself acknowledge the warning or leak the private flag.
        fun settings() = runBlocking { YouExportCollector.collect(app, setOf(ExportSection.Settings)) }
        assertFalse(settings().prettyJson.contains(ExportPrefs.PREFS_NAME))
        assertFalse(ExportPrefs(app).hasAcknowledgedPlainTextWarning())
        prefs.acknowledgePlainTextWarning()
        ExportPrefs(app).acknowledgePlainTextWarning()
        assertTrue(ExportPrefs(app).hasAcknowledgedPlainTextWarning())
        assertFalse(settings().prettyJson.contains(ExportPrefs.PREFS_NAME))
    }

    @Test fun repeatedSharesNeverReuseAnEarlierRecipientsUri() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        val first = YouExportCollector.writeShareFile(app, "test.json", "{}")
        val next = YouExportCollector.writeShareFile(app, "test.json", "{\"schema_version\":1}")
        assertEquals("content", next.scheme)
        assertEquals("${app.packageName}.files", next.authority)
        assertFalse(first == next)
    }
}

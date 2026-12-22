package app.ultimate.health

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneOffset
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM tests for Phase 1B (Ultimate You v1):
 * - Dedicated encrypted journal AES-GCM round-trip, ciphertext secrecy & AAD binding
 * - Corruption handling (malformed file & partially undecryptable entries never crash and never silently wipe)
 * - Chakra mapping from 4 dials, partial dials, direct chakra ratings, recency & non-diagnostic wording
 * - Several entries per day ordering, single-entry delete & wipe-all
 * - Support card trigger rule & snooze/dismiss cooldowns
 * - Honest notification baseline (notificationsNormal)
 * - Mood signal compatibility for Rules and launcher summary privacy
 */
class YouJournalEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private val today = 20_500L
    private val baseMs = LocalDate.ofEpochDay(today).atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun newStore(
        file: File = File(tmp.root, "you_journal.enc.json"),
        cipher: JournalCipher = InMemoryAesGcmCipher(),
    ) = YouJournalStore(file, cipher)

    @Test fun encryptedRoundTripPreservesAllFieldsAndHidesPlaintextOnDisk() {
        val file = File(tmp.root, "journal.enc.json")
        val cipher = InMemoryAesGcmCipher()
        val store = newStore(file, cipher)

        val original = JournalEntry(
            id = "entry-1",
            day = today,
            atMs = baseMs,
            mode = CheckInMode.FullCheckIn,
            legacyMoodIndex = 2,
            mental = 4,
            emotional = 4,
            feeling = "Grateful",
            physical = 3,
            soreness = "Mild",
            spiritual = 5,
            practice = "Swim",
            note = "Quiet morning laps before work",
            chakraRatings = mapOf(ChakraCenter.Heart to 5, ChakraCenter.Root to 4),
        )

        assertEquals(JournalWriteResult.Ok, store.upsert(original))
        assertTrue(file.exists())

        val rawOnDisk = file.readText(Charsets.UTF_8)
        assertFalse("plaintext note must never appear on disk", "Quiet morning laps" in rawOnDisk)
        assertFalse("plaintext feeling must never appear on disk", "Grateful" in rawOnDisk)
        assertFalse("plaintext practice must never appear on disk", "Swim" in rawOnDisk)

        val loaded = newStore(file, cipher).read()
        assertFalse(loaded.hasCorruption)
        assertEquals(listOf(original), loaded.entries)
    }

    @Test fun wrongKeyDoesNotCrashAndNeverSilentlyWipes() {
        val file = File(tmp.root, "tampered.enc.json")
        val cipherA = InMemoryAesGcmCipher()
        val cipherB = InMemoryAesGcmCipher()
        val storeA = newStore(file, cipherA)

        val e1 = JournalEntry("e1", today, baseMs, CheckInMode.QuickMood, legacyMoodIndex = 2, emotional = 4, note = "Private")
        assertEquals(JournalWriteResult.Ok, storeA.upsert(e1))
        val originalBytes = file.readText(Charsets.UTF_8)

        // Reading with a different key must report unreadable entries without crashing or altering the file.
        val storeB = newStore(file, cipherB)
        val wrongKeyRead = storeB.read()
        assertFalse(wrongKeyRead.fileCorrupted)
        assertEquals(1, wrongKeyRead.unreadableEntries)
        assertTrue(wrongKeyRead.entries.isEmpty())
        assertEquals("file on disk must remain untouched", originalBytes, file.readText(Charsets.UTF_8))

        // Writing a new entry with cipherB must preserve the undecryptable envelope from cipherA.
        val e2 = JournalEntry("e2", today, baseMs + 60_000L, CheckInMode.QuickMood, legacyMoodIndex = 3, emotional = 5)
        assertEquals(JournalWriteResult.Ok, storeB.upsert(e2))

        // CipherA can still decrypt e1, proving e1 was not silently wiped.
        val readBackA = storeA.read()
        assertEquals(1, readBackA.entries.size)
        assertEquals("e1", readBackA.entries.single().id)
        assertEquals(1, readBackA.unreadableEntries)
    }

    @Test fun tamperingOneCiphertextPreservesItAcrossUnrelatedUpdatesAndDeletes() {
        val file = File(tmp.root, "tamper")
        val store = newStore(file)
        val first = JournalEntry("first", today, baseMs, CheckInMode.QuickMood, emotional = 2)
        val other = first.copy(id = "other", emotional = 4)
        assertEquals(JournalWriteResult.Ok, store.upsertAll(listOf(first, other)))
        val root = JSONObject(file.readText())
        val record = root.getJSONArray("entries").getJSONObject(0)
        val original = record.getString("ct")
        val changed = (if (original.first() == 'A') "B" else "A") + original.drop(1)
        record.put("ct", changed)
        file.writeText(root.toString())
        assertEquals(listOf(other), store.read().entries)
        assertEquals(1, store.read().unreadableEntries)
        assertTrue(store.upsert(first) is JournalWriteResult.BlockedByCorruption)
        assertTrue(store.delete(first.id) is JournalWriteResult.BlockedByCorruption)
        assertEquals(JournalWriteResult.Ok, store.upsert(other.copy(emotional = 5)))
        assertEquals(JournalWriteResult.Ok, store.delete(other.id))
        assertEquals(changed, JSONObject(file.readText()).getJSONArray("entries").getJSONObject(0).getString("ct"))
        assertEquals(1, store.read().unreadableEntries)
    }

    @Test fun storeBindsTheEnvelopeIdToTheAuthenticationTag() {
        val file = File(tmp.root, "aad")
        val cipher = InMemoryAesGcmCipher()
        val store = newStore(file, cipher)
        val entry = JournalEntry("alpha", today, baseMs, CheckInMode.QuickMood, emotional = 4)
        assertEquals(JournalWriteResult.Ok, store.upsert(entry))
        val record = JSONObject(file.readText()).getJSONArray("entries").getJSONObject(0)
        val decoder = java.util.Base64.getDecoder()
        val payload = EncryptedPayload(decoder.decode(record.getString("iv")), decoder.decode(record.getString("ct")))
        val plain = cipher.decrypt(payload, "you-journal:v1:alpha".toByteArray())
        assertEquals("alpha", JSONObject(String(plain)).getString("id"))
        org.junit.Assert.assertThrows(javax.crypto.AEADBadTagException::class.java) {
            cipher.decrypt(payload, "you-journal:v1:beta".toByteArray())
        }
    }

    @Test fun samePlaintextUsesFreshIvAndRejectsAnotherEntryId() {
        val cipher = InMemoryAesGcmCipher()
        val plain = "test".toByteArray()
        val a = cipher.encrypt(plain, "a".toByteArray())
        val b = cipher.encrypt(plain, "a".toByteArray())
        assertFalse(a.iv.contentEquals(b.iv))
        org.junit.Assert.assertThrows(javax.crypto.AEADBadTagException::class.java) {
            cipher.decrypt(a, "b".toByteArray())
        }
    }

    @Test fun malformedRecordDuplicateIdOrUnknownSchemaBlocksBothMutations() {
        val file = File(tmp.root, "broken")
        val store = newStore(file)
        for (raw in listOf("", """{"v":1,"entries":[null]}""", """{"v":2,"entries":[]}""",
            """{"v":1,"entries":[{"id":"a"},{"id":"a"}]}""")) {
            file.writeText(raw)
            assertTrue(store.read().fileCorrupted)
            assertTrue(store.delete("a") is JournalWriteResult.BlockedByCorruption)
            assertTrue(store.upsert(JournalEntry("b", today, baseMs, CheckInMode.QuickMood)) is JournalWriteResult.BlockedByCorruption)
            assertEquals(raw, file.readText())
        }
    }

    @Test fun morningCheckInSupersedesMigratedMoodAndOnlyUpdatesRelatedCenters() {
        val old = MoodLogMigration.toEntry(today, 0, ZoneOffset.UTC)
        val direct = JournalEntry("a", today, baseMs, CheckInMode.ChakraDirect,
            chakraRatings = mapOf(ChakraCenter.Heart to 1, ChakraCenter.Root to 3))
        val quick = JournalEntry("b", today, baseMs, CheckInMode.QuickMood, emotional = 5)
        val all = listOf(quick, old, direct, quick.copy(day = today - 1, mental = 5))
        assertEquals(3, YouJournalMath.latestMoodForDay(all, today))
        val levels = ChakraEngine.computeDay(all, today).associateBy { it.center }
        assertEquals(5.0, levels.getValue(ChakraCenter.Heart).level!!, 0.001)
        assertEquals(ChakraLevelSource.DirectRating, levels.getValue(ChakraCenter.Root).source)
        assertNull(levels.getValue(ChakraCenter.ThirdEye).level)
    }

    @Test fun malformedJournalFileBlocksSilentOverwriteUntilExplicitWipe() {
        val file = File(tmp.root, "corrupt.enc.json")
        val garbage = "{not valid json at all!!!"
        file.writeText(garbage, Charsets.UTF_8)
        val store = newStore(file)

        val read = store.read()
        assertTrue(read.fileCorrupted)
        assertTrue(read.entries.isEmpty())
        assertNotNull(read.errorMessage)
        assertEquals("corrupted bytes must not be wiped on read", garbage, file.readText(Charsets.UTF_8))

        val write = store.upsert(JournalEntry("e1", today, baseMs, CheckInMode.QuickMood, legacyMoodIndex = 2, emotional = 4))
        assertTrue("write must refuse to silently clobber corrupted file", write is JournalWriteResult.BlockedByCorruption)
        assertEquals("corrupted bytes must remain intact", garbage, file.readText(Charsets.UTF_8))

        // Explicit wipe clears corruption and lets the journal work again.
        assertTrue(store.wipeAll())
        assertFalse(file.exists())
        assertEquals(JournalWriteResult.Ok, store.upsert(JournalEntry("e2", today, baseMs, CheckInMode.QuickMood, legacyMoodIndex = 3, emotional = 5)))
        assertEquals(1, store.read().entries.size)
    }

    @Test fun multipleEntriesPerDayOrderDeleteAndWipe() {
        val store = newStore()
        val morning = JournalEntry("a-morning", today, baseMs, CheckInMode.FullCheckIn, mental = 4, emotional = 3, physical = 4, spiritual = 4)
        val noon = JournalEntry("b-noon", today, baseMs + 4 * 3_600_000L, CheckInMode.QuickMood, legacyMoodIndex = 2, emotional = 4)
        val evening = JournalEntry("c-evening", today, baseMs + 11 * 3_600_000L, CheckInMode.FullCheckIn, mental = 3, emotional = 5, physical = 3, spiritual = 5)
        val yesterday = JournalEntry("y-entry", today - 1, baseMs - 86_400_000L, CheckInMode.QuickMood, legacyMoodIndex = 1, emotional = 2)

        assertEquals(JournalWriteResult.Ok, store.upsert(noon))
        assertEquals(JournalWriteResult.Ok, store.upsert(yesterday))
        assertEquals(JournalWriteResult.Ok, store.upsert(evening))
        assertEquals(JournalWriteResult.Ok, store.upsert(morning))

        val all = store.read().entries
        assertEquals(4, all.size)
        assertEquals(listOf("c-evening", "b-noon", "a-morning"), YouJournalMath.forDayNewestFirst(all, today).map { it.id })
        assertEquals(listOf("a-morning", "b-noon", "c-evening"), YouJournalMath.forDayChronological(all, today).map { it.id })
        assertEquals(2, YouJournalMath.loggedDayCount(all))

        // Delete a single entry
        assertEquals(JournalWriteResult.Ok, store.delete("b-noon"))
        assertEquals(listOf("c-evening", "a-morning"), YouJournalMath.forDayNewestFirst(store.read().entries, today).map { it.id })

        assertEquals(yesterday, store.read().entries.last())
        val stale = File(tmp.root, "you_journal.enc.json.tmp").apply { writeText("interrupted") }
        // Wipe all
        assertTrue(store.wipeAll())
        assertTrue(store.read().entries.isEmpty())
        assertFalse(stale.exists())
    }

    @Test fun chakraMappingFromFourDialsMatchesDocumentedWeights() {
        val entry = JournalEntry(
            id = "full-1",
            day = today,
            atMs = baseMs,
            mode = CheckInMode.FullCheckIn,
            mental = 5,
            emotional = 3,
            physical = 2,
            spiritual = 4,
        )
        val readings = ChakraEngine.computeDay(listOf(entry), today).associateBy { it.center }

        // Crown: 0.80*4 + 0.20*5 = 4.20
        assertEquals(4.20, readings.getValue(ChakraCenter.Crown).level!!, 1e-6)
        // ThirdEye: 0.75*5 + 0.25*4 = 4.75
        assertEquals(4.75, readings.getValue(ChakraCenter.ThirdEye).level!!, 1e-6)
        // Throat: 0.50*5 + 0.50*3 = 4.00
        assertEquals(4.00, readings.getValue(ChakraCenter.Throat).level!!, 1e-6)
        // Heart: 0.55*3 + 0.45*4 = 3.45
        assertEquals(3.45, readings.getValue(ChakraCenter.Heart).level!!, 1e-6)
        // SolarPlexus: 0.70*2 + 0.30*5 = 2.90
        assertEquals(2.90, readings.getValue(ChakraCenter.SolarPlexus).level!!, 1e-6)
        // Sacral: 0.75*3 + 0.25*2 = 2.75
        assertEquals(2.75, readings.getValue(ChakraCenter.Sacral).level!!, 1e-6)
        // Root: 0.85*2 + 0.15*4 = 2.30
        assertEquals(2.30, readings.getValue(ChakraCenter.Root).level!!, 1e-6)

        assertTrue(readings.values.all { it.source == ChakraLevelSource.FromDials })
        assertTrue("never uses diagnostic or blocked wording", readings.values.none { "blocked" in it.toneWord.lowercase() || "diagnos" in it.toneWord.lowercase() })
    }

    @Test fun partialMoodOnlyLightsEmotionalCentersAndDirectRatingTakesPrecedence() {
        val moodOnly = JournalEntry("m1", today, baseMs, CheckInMode.QuickMood, legacyMoodIndex = 2, emotional = 4)
        val partial = ChakraEngine.computeDay(listOf(moodOnly), today).associateBy { it.center }

        // Centers touched by Emotional are lit to 4.0; untouched centers stay null (never 0)
        assertEquals(4.0, partial.getValue(ChakraCenter.Sacral).level!!, 1e-6)
        assertEquals(4.0, partial.getValue(ChakraCenter.Heart).level!!, 1e-6)
        assertEquals(4.0, partial.getValue(ChakraCenter.Throat).level!!, 1e-6)
        assertNull(partial.getValue(ChakraCenter.Root).level)
        assertNull(partial.getValue(ChakraCenter.Crown).level)
        assertNull(partial.getValue(ChakraCenter.ThirdEye).level)
        assertNull(partial.getValue(ChakraCenter.SolarPlexus).level)

        // Direct rating on Root and Heart sets exact levels and marks source DirectRating
        val direct = JournalEntry(
            id = "c1",
            day = today,
            atMs = baseMs + 60_000L,
            mode = CheckInMode.ChakraDirect,
            chakraRatings = mapOf(ChakraCenter.Root to 5, ChakraCenter.Heart to 2),
        )
        val combined = ChakraEngine.computeDay(listOf(moodOnly, direct), today).associateBy { it.center }
        assertEquals(5.0, combined.getValue(ChakraCenter.Root).level!!, 1e-6)
        assertEquals(ChakraLevelSource.DirectRating, combined.getValue(ChakraCenter.Root).source)
        assertEquals(2.0, combined.getValue(ChakraCenter.Heart).level!!, 1e-6)
        assertEquals(ChakraLevelSource.DirectRating, combined.getValue(ChakraCenter.Heart).source)
    }

    @Test fun supportCardTriggersOnlyAfterSustainedLowDaysAndRespectsCooldown() {
        fun lowDay(dayOffset: Long) = JournalEntry(
            id = "d$dayOffset",
            day = today - dayOffset,
            atMs = baseMs - dayOffset * 86_400_000L,
            mode = CheckInMode.QuickMood,
            legacyMoodIndex = 0,
            emotional = 1,
        )
        fun goodDay(dayOffset: Long) = JournalEntry(
            id = "g$dayOffset",
            day = today - dayOffset,
            atMs = baseMs - dayOffset * 86_400_000L,
            mode = CheckInMode.QuickMood,
            legacyMoodIndex = 3,
            emotional = 5,
        )

        // Fewer than 3 low days -> does not show
        assertFalse(SupportCardEngine.assess(listOf(lowDay(0), lowDay(1)), today, baseMs, 0L).shouldShow)

        // 3 low days ending today -> shows
        val threeLow = listOf(lowDay(0), lowDay(1), lowDay(2))
        val triggered = SupportCardEngine.assess(threeLow, today, baseMs, 0L)
        assertTrue(triggered.shouldShow)
        assertEquals(3, triggered.lowDayCount)

        assertFalse(SupportCardEngine.assess(List(4) { lowDay(0).copy(id = "$it") }, today, baseMs, 0L).shouldShow)
        assertFalse(SupportCardEngine.assess(threeLow + goodDay(0), today, baseMs, 0L).shouldShow)

        // "Meh" (emotional 2, score == 2.0) must NOT count as a low day (strictly < 2.0 required).
        val mehDays = listOf(lowDay(4), lowDay(2), lowDay(0)).map { it.copy(legacyMoodIndex = 1, emotional = 2) }
        val mehAssessment = SupportCardEngine.assess(mehDays, today, baseMs, 0L)
        assertFalse(mehAssessment.shouldShow)
        assertEquals(0, mehAssessment.lowDayCount)

        // Clearly low days strictly below 2.0 (e.g. average 1.75) trigger and obey exact cooldown boundary.
        val boundary = listOf(4L, 2L, 0L).map { offset ->
            JournalEntry(
                id = "b$offset",
                day = today - offset,
                atMs = baseMs - offset * 86_400_000L,
                mode = CheckInMode.FullCheckIn,
                mental = 1,
                emotional = 2,
                physical = 2,
                spiritual = 2,
            )
        }
        assertTrue(SupportCardEngine.assess(boundary, today, baseMs, baseMs).shouldShow)
        assertFalse(SupportCardEngine.assess(boundary, today, baseMs, baseMs + 1).shouldShow)
        assertEquals(baseMs + 3 * 86_400_000L, SupportCardEngine.nextSnoozeUntil(baseMs))
        assertEquals(baseMs + 7 * 86_400_000L, SupportCardEngine.nextDismissUntil(baseMs))

        // Snoozed -> hidden until snooze expires
        val snoozedUntil = SupportCardEngine.nextSnoozeUntil(baseMs)
        assertFalse(SupportCardEngine.assess(threeLow, today, baseMs + 86_400_000L, snoozedUntil).shouldShow)
        assertTrue(SupportCardEngine.assess(threeLow, today, snoozedUntil + 1L, snoozedUntil).shouldShow)

        // Dismissed -> hidden for 7 days
        val dismissedUntil = SupportCardEngine.nextDismissUntil(baseMs)
        assertFalse(SupportCardEngine.assess(threeLow, today, baseMs + 6 * 86_400_000L, dismissedUntil).shouldShow)
        assertTrue(SupportCardEngine.assess(threeLow, today, dismissedUntil + 1L, dismissedUntil).shouldShow)

        // 3 old low days followed by 2 good days -> does not resurface
        val recovered = listOf(lowDay(4), lowDay(3), lowDay(2), goodDay(1), goodDay(0))
        assertFalse(SupportCardEngine.assess(recovered, today, baseMs, 0L).shouldShow)
    }

    @Test fun notificationBaselineRequiresThreePriorDaysAndExcludesToday() {
        val zone = ZoneOffset.UTC
        fun dayMs(dayOffset: Long, minuteOffset: Long = 0) =
            LocalDate.ofEpochDay(today - dayOffset).atTime(10, 0).plusMinutes(minuteOffset).toInstant(zone).toEpochMilli()

        // Only 2 prior days -> null (honest, never guesses)
        val tooFew = (0 until 20).map { dayMs(1, it.toLong()) } + (0 until 30).map { dayMs(2, it.toLong()) } + (0 until 100).map { dayMs(0, it.toLong()) }
        assertNull(NotificationBaseline.dailyNormal(tooFew, today, zone))

        // 3 prior days (20, 40, 60) + 200 today -> average is 40.0 (today excluded)
        val valid = (0 until 20).map { dayMs(1, it.toLong()) } +
            (0 until 40).map { dayMs(2, it.toLong()) } +
            (0 until 60).map { dayMs(3, it.toLong()) } +
            (0 until 200).map { dayMs(0, it.toLong()) }
        assertEquals(40.0, NotificationBaseline.dailyNormal(valid, today, zone)!!, 1e-6)
    }

    @Test fun moodSignalsKeepExactRulesContractAndLauncherOmitsNoteAndTags() {
        assertEquals("body:mood_low", YouJournalMath.moodSignal(0).key)
        assertEquals("body:mood_meh", YouJournalMath.moodSignal(1).key)
        assertEquals("body:mood_good", YouJournalMath.moodSignal(2).key)
        assertEquals("body:mood_good", YouJournalMath.moodSignal(3).key)

        val entry = JournalEntry("private", today, baseMs, CheckInMode.FullCheckIn,
            mental = 2, emotional = 4, feeling = "private feeling", practice = "private practice", note = "private note")
        assertEquals("Mental 2 · Emotional 4", YouJournalMath.entrySummary(entry))
    }

    @Test fun chakraDirectRatingsUpdateOneEntryPerCenterPerDayAndNewestWins() {
        val store = newStore()

        // First rating for Heart -> 1 row
        assertEquals(JournalWriteResult.Ok, store.upsert(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Heart, 2, baseMs)))
        assertEquals(1, YouJournalMath.forDayNewestFirst(store.read().entries, today).size)

        // Re-rating Heart on the same day updates that single entry in place instead of adding rows
        assertEquals(JournalWriteResult.Ok, store.upsert(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Heart, 5, baseMs + 60_000L)))
        val afterRerate = YouJournalMath.forDayNewestFirst(store.read().entries, today)
        assertEquals(1, afterRerate.size)
        assertEquals(5, afterRerate.single().chakraRatings[ChakraCenter.Heart])
        assertEquals(5.0, ChakraEngine.computeDay(store.read().entries, today).first { it.center == ChakraCenter.Heart }.level!!, 1e-6)

        // Intervening dial check-in takes over Heart; a newer direct re-rating still wins and keeps 1 Heart rating row
        val dials = JournalEntry(
            id = "full-midday",
            day = today,
            atMs = baseMs + 120_000L,
            mode = CheckInMode.FullCheckIn,
            mental = 3,
            emotional = 2,
            physical = 3,
            spiritual = 2,
        )
        assertEquals(JournalWriteResult.Ok, store.upsert(dials))
        val afterDials = ChakraEngine.computeDay(store.read().entries, today).first { it.center == ChakraCenter.Heart }
        assertEquals(ChakraLevelSource.FromDials, afterDials.source)
        assertEquals(2.0, afterDials.level!!, 1e-6)

        assertEquals(JournalWriteResult.Ok, store.upsert(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Heart, 4, baseMs + 180_000L)))
        val todayEntries = YouJournalMath.forDayNewestFirst(store.read().entries, today)
        assertEquals(2, todayEntries.size) // 1 FullCheckIn + 1 Heart direct rating
        assertEquals(1, todayEntries.count { it.mode == CheckInMode.ChakraDirect })
        val afterSecondRerate = ChakraEngine.computeDay(store.read().entries, today).first { it.center == ChakraCenter.Heart }
        assertEquals(ChakraLevelSource.DirectRating, afterSecondRerate.source)
        assertEquals(4.0, afterSecondRerate.level!!, 1e-6)

        // Different center on the same day and same center on a different day stay separate
        assertEquals(JournalWriteResult.Ok, store.upsert(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Root, 3, baseMs + 240_000L)))
        assertEquals(JournalWriteResult.Ok, store.upsert(YouJournalMath.chakraDirectEntry(today + 1, ChakraCenter.Heart, 1, baseMs + 86_400_000L)))
        assertEquals(2, YouJournalMath.forDayNewestFirst(store.read().entries, today).count { it.mode == CheckInMode.ChakraDirect })
        assertEquals(1, YouJournalMath.forDayNewestFirst(store.read().entries, today + 1).size)
    }

    @Test fun keystoreCipherRefusesKeyGenerationWhenEntriesExistOrAliasPresent() {
        val file = File(tmp.root, "keystore_guard.enc.json")
        var storedKey: SecretKey? = null
        var keyVisible = true
        var aliasExists = false
        var createCount = 0

        fun newKey(): SecretKey = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
        fun makeCipher() = AndroidKeystoreJournalCipher(
            alias = "test-journal-alias",
            loadExistingKey = { if (keyVisible) storedKey else null },
            hasExistingAlias = { aliasExists },
            createKey = {
                createCount++
                newKey().also { storedKey = it; aliasExists = true }
            },
        )

        // Initial empty store creates the key once and caches it.
        val store1 = YouJournalStore(file, makeCipher())
        val e1 = JournalEntry("e1", today, baseMs, CheckInMode.QuickMood, legacyMoodIndex = 2, emotional = 4, note = "First")
        val e2 = JournalEntry("e2", today, baseMs + 60_000L, CheckInMode.QuickMood, legacyMoodIndex = 3, emotional = 5, note = "Second")
        assertEquals(JournalWriteResult.Ok, store1.upsert(e1))
        assertEquals(JournalWriteResult.Ok, store1.upsert(e2))
        assertEquals(1, createCount)
        val rawBeforeOutage = file.readText(Charsets.UTF_8)

        // Simulate app restart where Keystore temporarily returns null (even if alias check also returns false):
        // because the journal file already has entries, neither read() nor upsert() may generate a replacement key.
        keyVisible = false
        aliasExists = false
        val storeDuringOutage = YouJournalStore(file, makeCipher())
        val unreadableRead = storeDuringOutage.read()
        assertEquals(2, unreadableRead.unreadableEntries)
        assertTrue(unreadableRead.entries.isEmpty())
        assertEquals("decrypt must never generate key", 1, createCount)

        val e3 = JournalEntry("e3", today, baseMs + 120_000L, CheckInMode.QuickMood, legacyMoodIndex = 1, emotional = 2)
        val refusedWrite = storeDuringOutage.upsert(e3)
        assertTrue("encrypt must refuse key generation when file already has entries", refusedWrite is JournalWriteResult.Failed)
        assertEquals("upsert must not regenerate key over existing entries", 1, createCount)
        assertEquals("journal file must remain untouched", rawBeforeOutage, file.readText(Charsets.UTF_8))

        // Even on an empty store (allowKeyGeneration = true), an existing alias whose key returned null must not be overwritten.
        aliasExists = true
        val emptyFile = File(tmp.root, "empty_existing_alias.enc.json")
        val emptyStore = YouJournalStore(emptyFile, makeCipher())
        assertTrue(emptyStore.upsert(e3) is JournalWriteResult.Failed)
        assertEquals("must not overwrite an existing alias", 1, createCount)

        // Once Keystore returns the original key again, older entries remain readable.
        keyVisible = true
        val recovered = storeDuringOutage.read()
        assertFalse(recovered.hasCorruption)
        assertEquals(listOf(e2, e1), recovered.entries)
    }
}

/**
 * Robolectric tests for Android-backed pieces:
 * - Idempotent, verified MoodLog migration (including interrupted run and failure safety)
 * - WindowSecureHelper FLAG_SECURE acquire & restore lifecycle
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YouJournalAndroidTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun moodLogMigrationIsVerifiedIdempotentAndSafeWhenInterrupted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("mood_log", Context.MODE_PRIVATE).edit().clear().commit()

        val day1 = 20_498L
        val day2 = 20_499L
        val day3 = 20_500L
        MoodLog.set(context, day1, 0)
        MoodLog.set(context, day2, 2)
        MoodLog.set(context, day3, 3)

        val file = File(tmp.root, "migrated.enc.json")
        val store = YouJournalStore(file, InMemoryAesGcmCipher())

        // Simulate interruption BEFORE deleting legacy prefs
        val interrupted = MoodLogMigration.migrateIfNeeded(context, store, ZoneOffset.UTC, deleteLegacyAfterVerify = false)
        assertTrue(interrupted is MoodMigrationResult.Migrated)
        assertEquals(3, MoodLog.all(context).size)
        assertEquals(3, store.read().entries.size)

        val afterWrite = store.version.value
        // Second run must be idempotent (still 3 entries, no duplicates) and now clean up mood_log after read-back verify
        val completed = MoodLogMigration.migrateIfNeeded(context, store, ZoneOffset.UTC, deleteLegacyAfterVerify = true)
        assertEquals(MoodMigrationResult.Migrated(migratedCount = 3, verifiedDeletedCount = 3), completed)
        assertEquals(afterWrite, store.version.value)
        assertTrue("legacy mood_log must be empty after verified migration", MoodLog.all(context).isEmpty())

        val entries = store.read().entries.associateBy { it.day }
        assertEquals(3, entries.size)
        assertEquals(0, entries.getValue(day1).legacyMoodIndex)
        assertEquals(1, entries.getValue(day1).emotional)
        assertEquals(2, entries.getValue(day2).legacyMoodIndex)
        assertEquals(4, entries.getValue(day2).emotional)
        assertEquals(3, entries.getValue(day3).legacyMoodIndex)
        assertEquals(5, entries.getValue(day3).emotional)

        // Third run is a clean no-op
        assertEquals(MoodMigrationResult.NothingToMigrate, MoodLogMigration.migrateIfNeeded(context, store, ZoneOffset.UTC))
    }

    @Test fun moodLogMigrationDoesNotDeleteLegacyPrefsIfJournalWriteFails() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("mood_log", Context.MODE_PRIVATE).edit().clear().commit()
        MoodLog.set(context, 20_500L, 1)

        val corruptFile = File(tmp.root, "corrupt_migration.enc.json").apply { writeText("CORRUPT") }
        val store = YouJournalStore(corruptFile, InMemoryAesGcmCipher())

        val result = MoodLogMigration.migrateIfNeeded(context, store, ZoneOffset.UTC)
        assertTrue(result is MoodMigrationResult.Failed)
        assertEquals("legacy mood_log must stay intact when migration fails", mapOf(20_500L to 1), MoodLog.all(context))
    }

    @Test fun failedReadBackRetainsEveryLegacyDayAndConfirmedWipePreventsReimport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = mapOf(100L to 1, 101L to 3)
        original.forEach { (day, mood) -> MoodLog.set(context, day, mood) }
        val cipher = InMemoryAesGcmCipher()
        val broken = object : JournalCipher by cipher {
            override fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray {
                check(!String(aad).endsWith("d101"))
                return cipher.decrypt(payload, aad)
            }
        }
        val file = File(tmp.root, "readback")
        val store = YouJournalStore(file, broken)
        assertTrue(MoodLogMigration.migrateIfNeeded(context, store) is MoodMigrationResult.Failed)
        assertEquals(2, YouJournalStore(file, cipher).read().entries.size)
        assertEquals(original, MoodLog.all(context))
        val version = store.version.value
        assertTrue(MoodLogMigration.migrateIfNeeded(context, store) is MoodMigrationResult.Failed)
        assertEquals(version, store.version.value)
        assertTrue(MoodLogMigration.wipeJournal(context, store))
        assertEquals(MoodMigrationResult.NothingToMigrate, MoodLogMigration.migrateIfNeeded(context, store))
        assertFalse(file.exists())
    }

    @Test fun cleanupPreservesMoodsChangedAfterSnapshot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        MoodLog.set(context, 100, 2)
        MoodLog.set(context, 101, 3)
        assertEquals(1, MoodLog.removeVerified(context, mapOf(100L to 1, 101L to 3)))
        assertEquals(mapOf(100L to 2), MoodLog.all(context))
    }

    @Test fun youStaysOutOfScreenshotsUntilAllowed() {
        // With no screen running, a plain write to what screens watch is never taken in, and every screen test after this one would wait for it.
        fun set(c: android.content.Context, on: Boolean) = androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { YouCapture.set(c, on) }
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertFalse(YouCapture.allowed(c))
        set(c, true); assertTrue(YouCapture.allowed(c))
        assertTrue("kept for next time", c.getSharedPreferences("you_privacy", 0).getBoolean("allowCapture", false))
        set(c, false); assertFalse(YouCapture.allowed(c))
    }

    @Test fun flagSecureAcquiresAndRestoresPreviousWindowState() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val window = activity.window

        // Case 1: window was NOT secure before opening You
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val acquired1 = WindowSecureHelper.acquire(window)
        assertTrue(acquired1)
        assertTrue((window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
        WindowSecureHelper.release(window, acquired1)
        assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

        // Case 2: window was ALREADY secure before opening You -> release must preserve it
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val acquired2 = WindowSecureHelper.acquire(window)
        assertFalse(acquired2)
        WindowSecureHelper.release(window, acquired2)
        assertTrue("pre-existing FLAG_SECURE must be preserved", (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
    }
}

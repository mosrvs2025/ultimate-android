package app.ultimate.health

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/** Outcome of migrating legacy `mood_log` SharedPreferences into the encrypted [YouJournalStore]. */
sealed interface MoodMigrationResult {
    data object NothingToMigrate : MoodMigrationResult
    data class Migrated(val migratedCount: Int, val verifiedDeletedCount: Int) : MoodMigrationResult
    /** Migration did not delete legacy prefs because writing or verifying read-back failed. */
    data class Failed(val reason: String) : MoodMigrationResult
}

/**
 * Idempotent, verified migration from legacy unencrypted `mood_log` SharedPreferences (logged from
 * You > Today or Home > BodyPulse in 2.62.0 and earlier) into the encrypted [YouJournalStore].
 *
 * Guarantees:
 * - Deterministic entry IDs (`migrated-mood-d<epochDay>`) make repeated or interrupted runs completely idempotent.
 * - Legacy prefs are deleted ONLY AFTER reading back and decrypting the written journal file and confirming every
 *   migrated day matches in ID, day, legacy mood index, and mapped emotional value.
 * - Uses synchronous `commit()` when removing verified keys, and only removes keys whose value still matches what
 *   was migrated, so a concurrent write cannot be lost.
 */
object MoodLogMigration {
    fun migratedId(day: Long): String = "migrated-mood-d$day"

    /** Pure conversion of a legacy `(day, moodIndex)` pair to a [JournalEntry]. */
    fun toEntry(day: Long, moodIndex: Int, zone: ZoneId = ZoneId.systemDefault()): JournalEntry {
        val clamped = moodIndex.coerceIn(0, 3)
        val startMs = LocalDate.ofEpochDay(day).atStartOfDay().atZone(zone).toInstant().toEpochMilli()
        return JournalEntry(
            id = migratedId(day),
            day = day,
            atMs = startMs,
            mode = CheckInMode.MigratedMood,
            legacyMoodIndex = clamped,
            emotional = YouJournalMath.moodIndexToEmotional(clamped),
        )
    }

    /**
     * Runs migration if legacy `mood_log` has any entries.
     * Safe to call on every launch of Today / BodyPulse; becomes an instant no-op once verified and cleaned up.
     */
    fun migrateIfNeeded(
        context: Context,
        store: YouJournalStore,
        zone: ZoneId = ZoneId.systemDefault(),
        deleteLegacyAfterVerify: Boolean = true,
    ): MoodMigrationResult {
        return store.transaction { migrateLocked(context, store, zone, deleteLegacyAfterVerify) }
    }

    /** Explicit, confirmed wipe also removes pending migrations so they cannot reappear on next launch. */
    fun wipeJournal(context: Context, store: YouJournalStore): Boolean = store.transaction {
        context.getSharedPreferences("mood_log", Context.MODE_PRIVATE).edit().clear().commit() && store.wipeAll()
    }

    private fun migrateLocked(
        context: Context, store: YouJournalStore, zone: ZoneId, deleteLegacyAfterVerify: Boolean,
    ): MoodMigrationResult {
        val legacy = MoodLog.all(context)
        if (legacy.isEmpty()) return MoodMigrationResult.NothingToMigrate

        val expected = runCatching {
            legacy.entries.sortedBy { it.key }.map { (day, mood) ->
                require(mood in 0..3)
                toEntry(day, mood, zone)
            }
        }.getOrElse { return MoodMigrationResult.Failed("Invalid legacy mood data") }
        val existing = store.read().entries.associateBy { it.id }
        val writeResult = store.upsertAll(expected.filter { existing[it.id] != it })
        if (writeResult !is JournalWriteResult.Ok) {
            val reason = when (writeResult) {
                is JournalWriteResult.BlockedByCorruption -> writeResult.reason
                is JournalWriteResult.Failed -> writeResult.reason
                JournalWriteResult.Ok -> ""
            }
            return MoodMigrationResult.Failed("Write failed before verification: $reason")
        }

        // Read back freshly from disk and decrypt before touching legacy prefs.
        val readBack = store.read()
        if (readBack.fileCorrupted) {
            return MoodMigrationResult.Failed("Verification read failed: journal file is corrupted")
        }
        val byId = readBack.entries.associateBy { it.id }
        val allVerified = expected.all { byId[it.id] == it }
        if (!allVerified) {
            return MoodMigrationResult.Failed("Read-back verification did not match all legacy entries; mood_log kept")
        }

        if (!deleteLegacyAfterVerify) {
            return MoodMigrationResult.Migrated(migratedCount = expected.size, verifiedDeletedCount = 0)
        }

        val deleted = MoodLog.removeVerified(context, legacy)
        return MoodMigrationResult.Migrated(migratedCount = expected.size, verifiedDeletedCount = deleted)
    }
}

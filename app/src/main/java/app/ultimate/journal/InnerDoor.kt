package app.ultimate.journal

import app.ultimate.UltimateApp
import app.ultimate.health.ChakraCenter
import app.ultimate.health.CheckInMode
import app.ultimate.health.JournalEntry
import app.ultimate.health.JournalWriteResult
import app.ultimate.health.YouJournalMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** The journal's way to the check-ins in You. While You is locked nothing is read, but what you give is still kept. */
internal interface InnerDoor {
    val checks: StateFlow<List<JournalEntry>>
    /** Why the last one couldn't be kept, or null. */
    val trouble: StateFlow<String?>
    val locked: Boolean
    fun unlock()
    /** The mood of this page is the mood of that moment, everywhere. */
    fun mood(p: JournalPage, zone: ZoneId)
    /** The page is gone, and its mood with it. */
    fun gone(p: JournalPage)
    fun rate(day: LocalDate, c: ChakraCenter, level: Int)
    /** After the seven breaths. */
    fun breathed(mood: Int)
    fun refresh()
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class YouDoor(private val app: UltimateApp, private val ask: () -> Unit) : InnerDoor {
    override val checks = MutableStateFlow<List<JournalEntry>>(emptyList()); override val trouble = MutableStateFlow<String?>(null)
    override val locked get() = app.youLock.locked
    override fun unlock() = ask()
    private fun run(f: () -> JournalWriteResult) { LINE.launch { trouble.value = when (val r = f()) { JournalWriteResult.Ok -> null; is JournalWriteResult.BlockedByCorruption -> r.reason; is JournalWriteResult.Failed -> r.reason }; read() } }
    private fun read() { checks.value = if (locked) emptyList() else runCatching { app.youJournal.read().entries }.getOrDefault(emptyList()) }
    override fun refresh() { LINE.launch { read() } }
    override fun mood(p: JournalPage, zone: ZoneId) { if (p.id == 0L) return; val e = Inner.check(p, zone); if (e == null) gone(p) else { run { app.youJournal.upsert(e) }; if (e.day == LocalDate.now(zone).toEpochDay()) e.effectiveMoodIndex?.let { app.senses.publish(YouJournalMath.moodSignal(it)) } } }
    override fun gone(p: JournalPage) = run { app.youJournal.delete(Inner.idOf(p.id)) }
    override fun rate(day: LocalDate, c: ChakraCenter, level: Int) = run { app.youJournal.upsert(YouJournalMath.chakraDirectEntry(day.toEpochDay(), c, level, System.currentTimeMillis())) }
    override fun breathed(mood: Int) = run { app.youJournal.upsert(JournalEntry(app.youJournal.newId(), LocalDate.now().toEpochDay(), System.currentTimeMillis(), CheckInMode.Journal, emotional = mood, practice = "Meditation")) }
    /** One after another, also when the page that asked is already closed. */
    private companion object { val LINE = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)) }
}

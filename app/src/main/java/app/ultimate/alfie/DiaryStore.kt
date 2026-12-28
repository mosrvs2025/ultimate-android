package app.ultimate.alfie

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.util.AtomicFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ultimate.UltimateApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** His diary, in one file only this app can open. It is in no backup and goes nowhere. */
internal object DiaryStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("diary", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("on", false)
    val all = MutableStateFlow<List<Page>?>(null)
    /** The weeks he told, newest first, in a file of their own beside it. */
    val weeks = MutableStateFlow<List<Week>?>(null)
    private fun file(c: Context, name: String = "diary.json") = AtomicFile(File(c.applicationContext.noBackupFilesDir, name))
    private fun gone(c: Context) = prefs(c).getStringSet("gone", emptySet()).orEmpty().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    fun thrown(c: Context, d: LocalDate) = d in gone(c)

    @Synchronized fun load(c: Context): List<Page> = all.value ?: runCatching { read(String(file(c).readFully())) }.getOrDefault(emptyList()).also { all.value = it }
    @Synchronized private fun write(c: Context, l: List<Page>) { all.value = l; save(file(c), if (l.isEmpty()) null else text(l)) }
    private fun save(f: AtomicFile, t: String?) { if (t == null) { f.delete(); return }; val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(t.toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }
    @Synchronized fun put(c: Context, p: Page) = write(c, Diary.put(load(c), p, gone(c)))
    /** Thrown away for good: he won't write that day again. */
    @Synchronized fun delete(c: Context, d: LocalDate) { prefs(c).edit().putStringSet("gone", (gone(c) + d).sortedDescending().take(400).map { it.toString() }.toSet()).apply(); write(c, load(c).filter { it.day != d }) }
    @Synchronized fun clear(c: Context) { val l = load(c); prefs(c).edit().putStringSet("gone", (gone(c) + l.map { it.day }).sortedDescending().take(400).map { it.toString() }.toSet()).apply(); write(c, emptyList()); loadWeeks(c).forEach { dropWeek(c, it.end) } }

    @Synchronized fun loadWeeks(c: Context): List<Week> = weeks.value ?: runCatching { readWeeks(String(file(c, "weeks.json").readFully())) }.getOrDefault(emptyList()).also { weeks.value = it }
    private fun keepWeeks(c: Context, l: List<Week>) { weeks.value = l; save(file(c, "weeks.json"), if (l.isEmpty()) null else weeksText(l)) }
    private fun goneWeeks(c: Context) = prefs(c).getStringSet("goneWeeks", emptySet()).orEmpty()
    @Synchronized fun putWeek(c: Context, w: Week) { if (w.end.toString() !in goneWeeks(c)) keepWeeks(c, (loadWeeks(c).filter { it.end != w.end } + w).sortedByDescending { it.end }.take(120)) }
    @Synchronized fun dropWeek(c: Context, end: LocalDate) { prefs(c).edit().putStringSet("goneWeeks", (goneWeeks(c) + end.toString()).sortedDescending().take(120).toSet()).apply(); keepWeeks(c, loadWeeks(c).filter { it.end != end }) }
    /** Whether the week that ended on [end] is still to be told. */
    fun wantsWeek(c: Context, end: LocalDate) = end.toString() !in goneWeeks(c) && loadWeeks(c).none { it.end == end }

    /** The day he last asked about, whether you answered or not. */
    fun asked(c: Context): LocalDate? = prefs(c).getString("asked", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun asked(c: Context, d: LocalDate) { prefs(c).edit().putString("asked", d.toString()).apply() }

    /** How long the last page took him, and what it did to the battery when it wasn't charging. Shown as it is. */
    fun cost(c: Context): String? = prefs(c).getString("cost", null)
    fun cost(c: Context, s: String) { prefs(c).edit().putString("cost", s).apply() }

    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); replan(c) }
    /** He works at night for the diary, to write down your days, and to go over your chats, whichever of them you turned on. */
    fun replan(c: Context) { if (on(c) || DayBook.on(c) || PickStore.on(c)) plan(c) else WorkManager.getInstance(c).cancelUniqueWork(WORK) }
    private const val WORK = "alfie-night"
    /** Only on the charger. It looks every two hours, and does something once a day. */
    private fun plan(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<NightWorker>(2, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build()).build())

    private fun notes(l: List<Note>) = JSONArray().apply { l.forEach { put(JSONArray(listOf(it.kind.name, it.text))) } }
    private fun notes(f: JSONArray) = (0 until f.length()).mapNotNull { j -> val x = f.getJSONArray(j); kind(x.getString(0))?.let { Note(it, x.getString(1)) } }
    fun weeksText(l: List<Week>): String = JSONArray().apply { l.forEach { put(JSONObject().put("d", it.end.toString()).put("w", it.words).put("f", notes(it.facts))) } }.toString()
    fun readWeeks(t: String): List<Week> { val a = JSONArray(t); return (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i); Week(LocalDate.parse(o.getString("d")), notes(o.getJSONArray("f")), o.getString("w")) }.getOrNull() } }
    fun text(l: List<Page>): String = JSONArray().apply { l.forEach { p -> put(JSONObject().put("d", p.day.toString()).put("w", p.words).put("m", p.mine).put("y", p.why).put("f", notes(p.facts))
        .apply { p.say?.let { s -> put("s", JSONObject().put("k", s.key).put("t", s.text).put("g", s.weight.toDouble()).put("f", JSONArray(s.kinds.map { it.name }))) } }) } }.toString()
    private fun kind(s: String) = NoteKind.entries.firstOrNull { it.name == s }
    fun read(t: String): List<Page> { val a = JSONArray(t); return (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i)
        Page(LocalDate.parse(o.getString("d")), notes(o.getJSONArray("f")), o.getString("w"), o.getBoolean("m"),
            o.optJSONObject("s")?.let { s -> val k = s.getJSONArray("f"); Clue(s.getString("k"), s.getString("t"), (0 until k.length()).mapNotNull { kind(k.getString(it)) }, s.getDouble("g").toFloat()) }, o.optString("y")) }.getOrNull() } }
}

/** Goes over a finished day and writes its page. */
internal object Nights {
    private val one = Mutex()
    /** The page for [day], or null when there is nothing about that day he may see. */
    suspend fun write(app: UltimateApp, day: LocalDate): Page? = one.withLock {
        if (DiaryStore.thrown(app, day)) return@withLock null
        val old = DiaryStore.load(app); old.firstOrNull { it.day == day && it.mine }?.let { return@withLock it }
        val rows = DaysReader.rows(app, alone = true); val row = rows.firstOrNull { it.day == day }
        val facts = row?.values.orEmpty().filter { it.value > 0 }.map { (m, v) -> Note(m.kind, "${m.label.replaceFirstChar { it.uppercase() }}: ${m.say(v)}") } + NotesReader.day(app, day)
        if (facts.isEmpty()) return@withLock null
        val say = Night.pick(day, rows, old.mapNotNull { it.say?.key })
        val raw = try { LocalChat.engine?.takeIf { it.ready(app) }?.page(app, facts) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        val p = Page(day, facts, Night.checked(raw, facts).orEmpty(), say = say, why = old.firstOrNull { it.day == day }?.why.orEmpty())
        if (Wonder.asks(p, old, DiaryStore.asked(app))) DiaryStore.asked(app, day)
        p.also { DiaryStore.put(app, it) }
    }
    /** The story of the week that ended on [end], or null when too little of it is known. */
    suspend fun week(app: UltimateApp, end: LocalDate): Week? = one.withLock {
        val days = Weeks.days(end)
        val songs = Weeks.songs(NotesReader.played(app, days.start, days.endInclusive)).map { (t, n) -> Note(NoteKind.Music, "$t came up on $n days") }
        val facts = Weeks.facts(end, DaysReader.rows(app, alone = true), DiaryStore.load(app)).ifEmpty { return@withLock null } + songs
        val raw = try { LocalChat.engine?.takeIf { it.ready(app) }?.page(app, facts, week = true) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        Week(end, facts, Night.checked(raw, facts).orEmpty()).also { DiaryStore.putWeek(app, it) }
    }
}

class NightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? UltimateApp ?: return Result.success(); val day = LocalDate.now().minusDays(1)
        if (DayBook.due(app)) try { DaysReader.again(); DaysReader.rows(app, alone = true) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        val diary = DiaryStore.on(app); val chats = PickStore.on(app) && PickStore.left(app); if (!diary && !chats) return Result.success()
        val page = diary && !DiaryStore.thrown(app, day) && DiaryStore.load(app).none { it.day == day }; val today = LocalDate.now(); val end = Weeks.end(today)
        // A week is told on the Sunday after it, or a day or two later when the phone wasn't on the charger.
        val week = diary && !today.isAfter(end.plusDays(3)) && DiaryStore.wantsWeek(app, end); if (!page && !week && !chats) return Result.success()
        // While you use the phone it is yours. He looks again in two hours.
        if (app.getSystemService(PowerManager::class.java)?.isInteractive == true) return Result.success()
        val m = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; if (m.lowMemory || m.availMem < 2_600_000_000L) return Result.success()
        val t = android.os.SystemClock.elapsedRealtime(); val p = if (page) Nights.write(app, day) else null
        if (p != null) DiaryStore.cost(app, "The last page took him ${((android.os.SystemClock.elapsedRealtime() - t) / 1000).coerceAtLeast(1)} seconds, on the charger.")
        if (week) Nights.week(app, end)
        if (chats) PickStore.go(app)
        return Result.success()
    }
}

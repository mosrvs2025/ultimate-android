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
    private fun file(c: Context) = AtomicFile(File(c.applicationContext.noBackupFilesDir, "diary.json"))
    private fun gone(c: Context) = prefs(c).getStringSet("gone", emptySet()).orEmpty().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    fun thrown(c: Context, d: LocalDate) = d in gone(c)

    @Synchronized fun load(c: Context): List<Page> = all.value ?: runCatching { read(String(file(c).readFully())) }.getOrDefault(emptyList()).also { all.value = it }
    @Synchronized private fun write(c: Context, l: List<Page>) { all.value = l; val f = file(c); if (l.isEmpty()) { f.delete(); return }; val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(text(l).toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }
    @Synchronized fun put(c: Context, p: Page) = write(c, Diary.put(load(c), p, gone(c)))
    /** Thrown away for good: he won't write that day again. */
    @Synchronized fun delete(c: Context, d: LocalDate) { prefs(c).edit().putStringSet("gone", (gone(c) + d).sortedDescending().take(400).map { it.toString() }.toSet()).apply(); write(c, load(c).filter { it.day != d }) }
    @Synchronized fun clear(c: Context) { val l = load(c); prefs(c).edit().putStringSet("gone", (gone(c) + l.map { it.day }).sortedDescending().take(400).map { it.toString() }.toSet()).apply(); write(c, emptyList()) }

    /** How long the last page took him, and what it did to the battery when it wasn't charging. Shown as it is. */
    fun cost(c: Context): String? = prefs(c).getString("cost", null)
    fun cost(c: Context, s: String) { prefs(c).edit().putString("cost", s).apply() }

    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); if (on) plan(c) else WorkManager.getInstance(c).cancelUniqueWork(WORK) }
    private const val WORK = "alfie-night"
    /** Only on the charger. It looks every two hours, and does something once a day. */
    private fun plan(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<NightWorker>(2, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build()).build())

    fun text(l: List<Page>): String = JSONArray().apply { l.forEach { p -> put(JSONObject().put("d", p.day.toString()).put("w", p.words).put("m", p.mine).put("f", JSONArray().apply { p.facts.forEach { put(JSONArray(listOf(it.kind.name, it.text))) } })
        .apply { p.say?.let { s -> put("s", JSONObject().put("k", s.key).put("t", s.text).put("g", s.weight.toDouble()).put("f", JSONArray(s.kinds.map { it.name }))) } }) } }.toString()
    private fun kind(s: String) = NoteKind.entries.firstOrNull { it.name == s }
    fun read(t: String): List<Page> { val a = JSONArray(t); return (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i); val f = o.getJSONArray("f")
        Page(LocalDate.parse(o.getString("d")), (0 until f.length()).mapNotNull { j -> val x = f.getJSONArray(j); kind(x.getString(0))?.let { Note(it, x.getString(1)) } }, o.getString("w"), o.getBoolean("m"),
            o.optJSONObject("s")?.let { s -> val k = s.getJSONArray("f"); Clue(s.getString("k"), s.getString("t"), (0 until k.length()).mapNotNull { kind(k.getString(it)) }, s.getDouble("g").toFloat()) }) }.getOrNull() } }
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
        Page(day, facts, Night.checked(raw, facts).orEmpty(), say = say).also { DiaryStore.put(app, it) }
    }
}

class NightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? UltimateApp ?: return Result.success(); val day = LocalDate.now().minusDays(1)
        if (!DiaryStore.on(app) || DiaryStore.thrown(app, day) || DiaryStore.load(app).any { it.day == day }) return Result.success()
        // While you use the phone it is yours. He looks again in two hours.
        if (app.getSystemService(PowerManager::class.java)?.isInteractive == true) return Result.success()
        val m = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; if (m.lowMemory || m.availMem < 2_600_000_000L) return Result.success()
        val t = android.os.SystemClock.elapsedRealtime(); val p = Nights.write(app, day)
        if (p != null) DiaryStore.cost(app, "The last page took him ${((android.os.SystemClock.elapsedRealtime() - t) / 1000).coerceAtLeast(1)} seconds, on the charger.")
        return Result.success()
    }
}

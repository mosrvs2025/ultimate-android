package app.ultimate.alfie

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import androidx.annotation.Keep
import app.ultimate.ai.ModelUse
import app.ultimate.orb.Buddy
import app.ultimate.orb.Called
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A model you can download: the exact file it was tried with, and no other. [key] is its folder and where its state is kept; [memory] is what the phone needs. */
internal abstract class ModelFile(val URL: String, val NAME: String, val BYTES: Long, val SHA: String, val key: String, private val memory: Long) {
    /** What the download is called in your notifications. */ open val title: String get() = "${Called.now}'s brain"; open val why = "So you can talk about anything, right on your phone"
    protected fun prefs(c: Context) = c.applicationContext.getSharedPreferences(key, Context.MODE_PRIVATE)
    /** Where only this app can reach it. */
    fun file(c: Context) = File(c.getExternalFilesDir(key) ?: File(c.noBackupFilesDir, key), NAME)
    fun ready(c: Context) = prefs(c).getBoolean("whole", false) && file(c).length() == BYTES
    /** Null when it will run; else why it won't. */
    fun cant(c: Context): String? {
        if ("arm64-v8a" !in android.os.Build.SUPPORTED_64_BIT_ABIS) return "This phone's processor can't run it."
        val m = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return if (m.totalMem < memory) "It needs a phone with ${(memory + 700_000_000L) / 1_000_000_000L} GB of memory or more." else null
    }
    fun room(c: Context) = (file(c).parentFile?.usableSpace ?: 0L) > BYTES + 500_000_000L
    /** Reads all of it once. Only ever the exact file this was made for. */
    suspend fun check(c: Context, f: File = file(c), part: (Float) -> Unit = {}): Boolean = withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (f.length() != BYTES) return@withContext false
        val sum = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> pour(i, part) { b, n -> sum.update(b, 0, n) } }
        (sum.digest().joinToString("") { "%02x".format(it) } == SHA).also { if (it) { prefs(c).edit().putBoolean("whole", true).apply(); File(c.noBackupFilesDir, "alfie.task").delete() } }
    }
    private suspend fun pour(i: InputStream, part: (Float) -> Unit, to: (ByteArray, Int) -> Unit) {
        val b = ByteArray(1 shl 18); var got = 0L; var said = 0
        while (true) { currentCoroutineContext().ensureActive(); val n = i.read(b); if (n < 0) break; got += n; require(got <= BYTES) { "That's a different file." }; to(b, n); val p = (got * 100 / BYTES).toInt(); if (p != said) { said = p; part(p / 100f) } }
    }
    /** From a file you have, for the edition that never goes online. */
    suspend fun bring(c: Context, from: Uri, part: (Float) -> Unit): Boolean = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val f = file(c); f.parentFile?.mkdirs(); prefs(c).edit().putBoolean("whole", false).apply(); var good = false
        try { c.contentResolver.openInputStream(from)!!.use { i -> f.outputStream().use { o -> pour(i, { part(it * 0.7f) }) { b, n -> o.write(b, 0, n) } } }; good = check(c) { part(0.7f + it * 0.3f) }; good } finally { if (!good) f.delete() }
    }
    fun forget(c: Context) { prefs(c).edit().putBoolean("whole", false).apply(); file(c).delete() }
}

/** Gemma 4 E2B by Google (Apache 2.0), packed for phones by litert-community. */
internal object BrainFile : ModelFile("https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/cccc664ea93091c52eeb7867ad4e5466357e14f3/gemma-4-E2B-it.litertlm",
    "gemma-4-E2B-it.litertlm", 2_588_147_712L, "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c", "brain", 5_300_000_000L) {
    /** The graphics chip is several times quicker, but on a few phones its driver takes the app down with it. If that happened, the processor does it from then on. */
    fun mayGpu(c: Context, eyes: Boolean = false) = when (prefs(c).getString(if (eyes) "gpu-eyes" else "gpu", null)) { null, "fine" -> true; else -> false }
    /** Whether he may read ahead. Several talks at once is more than one, so if the app went down while he first did it, or first answered from it, he doesn't on this phone. */
    fun mayAhead(c: Context) = AHEAD.all { prefs(c).getString(it, null).let { s -> s == null || s == "fine" } }
    val AHEAD = listOf("ahead", "ahead-ask")
    @android.annotation.SuppressLint("ApplySharedPref")
    fun ahead(c: Context, s: String, asks: Boolean = false) { val k = AHEAD[if (asks) 1 else 0]; val was = prefs(c).getString(k, null); if (was != s && !(was == "fine" && s == "trying")) prefs(c).edit().putString(k, s).commit() }
    @android.annotation.SuppressLint("ApplySharedPref")
    fun gpu(c: Context, s: String, eyes: Boolean = false) { val k = if (eyes) "gpu-eyes" else "gpu"; if (prefs(c).getString(k, null) != s) prefs(c).edit().putString(k, s).commit() }
}

@Keep
internal class Brain : LocalChat {
    companion object {
        private val lane = Executors.newSingleThreadExecutor { r -> Thread(null, r, "alfie-brain", 8L shl 20) }.asCoroutineDispatcher()
        private val timer = CoroutineScope(SupervisorJob() + lane)
        private var idle: Job? = null
        private var mind: LmBridge? = null
        /** Whether the loaded one can see. That takes more memory, so it is loaded that way only for a picture. */ private var sees = false
        /** What the loaded one runs on. */ @Volatile private var chip = "the processor"
        private fun let() { runCatching { mind?.close() }; mind = null }
        /** It takes about a gigabyte and a half while loaded, so it doesn't stay for nothing. */
        private fun rest() { idle?.cancel(); idle = timer.launch { delay(150_000); let() } }
        private fun load(c: Context, eyes: Boolean = false): LmBridge {
            ModelUse.mark(c, "brain"); mind?.let { if (sees || !eyes) return it }; let(); sees = eyes
            val path = BrainFile.file(c).absolutePath; val cache = File(c.cacheDir, "brain").apply { mkdirs() }.absolutePath
            if (BrainFile.mayGpu(c, eyes)) {
                BrainFile.gpu(c, "trying", eyes)
                val on = try { LmBridge(path, true, cache, ROOM, eyes).also { it.ask("Say hi.", emptyList(), "hi", null, true, 4, 60_000) { true } } } catch (e: Exception) { null } catch (e: LinkageError) { null }
                if (on != null) { BrainFile.gpu(c, "fine", eyes); mind = on; chip = "the graphics chip"; return on }
                BrainFile.gpu(c, "no", eyes)
            }
            return LmBridge(path, false, cache, ROOM, eyes).also { mind = it; chip = "the processor" }
        }
        private const val ROOM = 4096
        suspend fun remove(c: Context) = withContext(lane) { idle?.cancel(); let(); BrainFile.forget(c); File(c.cacheDir, "brain").deleteRecursively() }
        /** Loads and answers once, so you know at once whether this phone can. */
        suspend fun tryOut(c: Context): Boolean = withContext(lane) { idle?.cancel(); try { load(c).ask("Say hi.", emptyList(), "hi", null, true, 8, 90_000) { true }.isNotBlank() } catch (e: Exception) { let(); false } catch (e: LinkageError) { let(); false } finally { rest() } }
    }

    override fun ready(context: Context) = BrainFile.ready(context)
    override fun wake(context: Context, history: Conversation?) = rouse(context, false, history)
    override fun wakeEyes(context: Context) = rouse(context, true, null)
    /** Who he is right now, and the same without what changes by the minute, to know a prepared one by. */
    private fun self(c: Context, h: Conversation, more: List<String> = emptyList(), news: String = ""): Pair<String, String> { val facts = if (h.knows) Known.all(c) + more else emptyList(); val t = Buddy.style(c).temper
        val battery = c.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        return BrainTalk.self(Called.now, t, LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d, h:mm a", java.util.Locale.US)), battery, facts, news) to BrainTalk.self(Called.now, t, "", null, facts, news) }
    /** Has the loaded one read what the next question needs: is it a command, and the talk so far. A second or two, while you think or listen. On the lane only. */
    private fun ahead(c: Context, h: Conversation?) { val m = mind ?: return; if (sees || !BrainFile.mayAhead(c) || c.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true) return
        try { BrainFile.ahead(c, "trying"); m.prepare("route", "", BrainTalk.ROUTE, BrainTalk.TURNS, true, 40)
            if (h != null) { val (full, key) = self(c, h); val t = h.before(SystemClock.elapsedRealtime()); m.prepare("talk", key + t, full, t, false, 260) }
            BrainFile.ahead(c, "fine")
        } catch (e: Exception) { BrainFile.ahead(c, "no"); let() } catch (e: LinkageError) { BrainFile.ahead(c, "no"); let() } }
    private fun rouse(context: Context, eyes: Boolean, history: Conversation?) { if (ready(context)) timer.launch { idle?.cancel(); try { load(context, eyes); if (!eyes) ahead(context, history) } catch (_: Exception) { let() } catch (_: LinkageError) { let() } finally { rest() } } }

    private suspend fun ask(c: Context, self: String, turns: List<String>, said: String, cool: Boolean, most: Int, patience: Long, picture: String? = null, slot: String? = null, key: String = "", grows: (String) -> Unit): Pair<String, Boolean>? {
        if (!ready(c)) return null
        return withContext(lane) {
            val here = currentCoroutineContext(); idle?.cancel(); val all = StringBuilder(); val t = SystemClock.elapsedRealtime(); var pieces = 0; var first = 0L; var loaded = 0L; var ready = false
            fun note() { val all = SystemClock.elapsedRealtime() - t; app.ultimate.insights.AlfieLog.brain = app.ultimate.insights.BrainRun(loaded, if (first == 0L) all else first, all, chip, pieces, ready) }
            try {
                val was = mind != null && (sees || picture == null); val m = load(c, picture != null); if (!was) loaded = SystemClock.elapsedRealtime() - t; val heard = LmBridge.Heard { p -> all.append(p); if (pieces++ == 0) first = SystemClock.elapsedRealtime() - t; grows(all.toString()); here.isActive }
                val a = if (slot != null && picture == null && m.prepared(slot, key).also { ready = it }) try { BrainFile.ahead(c, "trying", true); m.askPrepared(slot, key, said, patience, heard).also { BrainFile.ahead(c, "fine", true) } } catch (e: Exception) { BrainFile.ahead(c, "no", true); if (all.isNotEmpty() || !here.isActive) throw e; m.ask(self, turns, said, null, cool, most, patience, heard) }
                    else m.ask(self, turns, said, picture, cool, most, patience, heard)
                note(); a to (pieces >= most - 2 || SystemClock.elapsedRealtime() - t >= patience)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { let(); null } catch (e: LinkageError) { let(); null } finally { rest() }
        }.also { currentCoroutineContext().ensureActive() }
    }

    override suspend fun meant(context: Context, input: String): String? = ask(context, BrainTalk.ROUTE, BrainTalk.TURNS, input.take(300), true, 40, 25_000, slot = "route") {}?.let { BrainTalk.command(it.first) }?.takeIf { BrainTalk.holds(it, input) }

    override suspend fun plain(context: Context, self: String, said: String, most: Int, turns: List<String>, grows: (String) -> Unit): String? = ask(context, self, turns, said, true, most, 90_000, grows = grows)?.first?.trim()?.ifEmpty { null }

    override suspend fun plan(context: Context, message: String): String? = ask(context, PlanTalk.ASK, PlanTalk.TURNS, message.take(600), true, 60, 30_000) {}?.first

    override suspend fun page(context: Context, facts: List<Note>, week: Boolean): String? = ask(context, if (week) Weeks.ASK else Night.ASK, if (week) Weeks.TURNS else Night.TURNS, Night.ask(facts).take(2_400), true, if (week) 220 else 170, 90_000) {}?.let { (t, cut) -> BrainTalk.tidy(t, cut) }

    override suspend fun recall(context: Context, said: List<String>): String? = ask(context, Picks.ASK, Picks.TURNS, Picks.ask(said), true, 160, 90_000) {}?.first

    override suspend fun answer(context: Context, input: String, history: Conversation, grows: (String) -> Unit): String? {
        val now = SystemClock.elapsedRealtime(); val said = history.said(input)
        val before = history.before(now); val news = if (history.knows && AppTalk.about(input, before.getOrNull(before.size - 2))) AppTalk.here(context).also { app.ultimate.orb.Fresh.did(context, "selfnews") } else ""
        val (self, key) = self(context, history, if (NotesReader.sees(context, NoteKind.Told)) Picks.near(PickStore.load(context), input).map { it.text } else emptyList(), news)
        // What he picked up is read out as it is kept, not told from memory.
        if (history.knows && Picks.asks(input)) Picks.tell(PickStore.load(context), PickStore.on(context)).let { history.used = emptyList(); grows(it); keep(context, history, input, it); return it }
        // Why something is so: the phone walks back through your days, and says it.
        if (history.knows) LinkMemory.tell(context, input)?.let { (words, from) -> history.used = from; grows(words); keep(context, history, input, words); return words }
        // A number: the phone says it at once, and he adds a word.
        if (history.knows) NotesReader.lead(context, input)?.let { (words, from) -> history.used = listOf(from); grows("$words ")
            val more = ask(context, BrainTalk.REMARK, emptyList(), "Asked: $said\nAnswered: $words", false, 40, 6_000) {}?.first?.let(BrainTalk::remark)
            val all = listOfNotNull(words, more).joinToString(" "); keep(context, history, input, all); return all }
        if (history.knows && TwoTalk.asks(input)) two(context, input)?.let { (words, kinds) ->
            app.ultimate.orb.Fresh.did(context, "two"); history.used = kinds; grows(words); keep(context, history, input, words); return words }
        // A question about you is answered from what the phone knows, and calmly, so he sticks to it. A short one right after is still about that.
        val about = history.knows && news.isEmpty() && (Notes.mine(input) || history.used.isNotEmpty() && before.isNotEmpty() && input.length < 40 && input.trim().endsWith('?'))
        val notes = if (about) NotesReader.pick(context, if (Notes.mine(input)) input else before[before.size - 2] + " " + input) else emptyList()
        if (about) history.looked?.invoke(Notes.first(notes, Lookup.windows(input, System.currentTimeMillis(), java.time.ZoneId.systemDefault()).filter { it.from < System.currentTimeMillis() }.map { it.label }))
        val (raw, cut) = ask(context, if (about) self + Notes.prompt(notes, notes.any { it.kind == NoteKind.Plans || it.kind == NoteKind.Sky } && Lookup.windows(input, System.currentTimeMillis(), java.time.ZoneId.systemDefault()).any { it.to > System.currentTimeMillis() }) else self, before, said, about, 260, 60_000, slot = if (about) null else "talk", key = key + before) { val t = Notes.read(it, notes).first; grows(BrainTalk.tidy(if (about) BrainTalk.settled(t, true) else t)) } ?: return null
        val (words, used) = Notes.read(raw, notes); history.used = used
        return BrainTalk.tidy(words, cut).let { if (about) BrainTalk.settled(it) else it }.take(1_600).ifBlank { null }?.also { keep(context, history, input, it) }
    }

    /** It goes into the talk, and into your saved chats unless this is a page someone else may be looking at. */
    private suspend fun keep(c: Context, h: Conversation, asked: String, words: String) { h.record(asked, words, SystemClock.elapsedRealtime()); timer.launch { if (mind != null) { idle?.cancel(); ahead(c, h); rest() } }; if (h.knows) withContext(kotlinx.coroutines.Dispatchers.IO) { ChatStore.add(c, h.id, asked, words, h.used.map { it.kind }.distinct()) } }

    /** Two things at once: he says which two, the phone does the comparing. Null when it isn't about two things that are recorded. */
    private suspend fun two(c: Context, input: String): Pair<String, List<Note>>? {
        val days = DaysReader.rows(c); if (days.isEmpty()) return null
        val q = ask(c, TwoTalk.ASK, TwoTalk.TURNS, input.take(200), true, 30, 25_000) {}?.let { (raw, _) -> TwoThings.read(raw, days.flatMapTo(HashSet()) { it.tags }) } ?: return null
        val told = TwoThings.answer(q, days); return told.text to TwoTalk.kinds(q).map { Note(it, "${told.with} days against ${told.without}, in the last month") }
    }

    override fun setup(context: Context): List<Pair<String, String>> = buildList {
        add("Brain" to if (!ready(context)) (BrainFile.cant(context)?.let { "not installed. $it" } ?: "not installed") else "${BrainFile.NAME}, on ${if (BrainFile.mayGpu(context)) "the graphics chip" else "the processor (the graphics chip didn't work)"}, reading ahead ${if (BrainFile.mayAhead(context)) "on" else "off (it didn't work here)"}")
        app.ultimate.models.Models.all(context.applicationContext as app.ultimate.UltimateApp).filter { it.id != "brain" }.forEach { m -> add(m.name to when (val s = m.stand(context)) { app.ultimate.models.Stand.Here -> "installed"; app.ultimate.models.Stand.Missing -> "not installed"; is app.ultimate.models.Stand.Never -> "can't run here. ${s.why}"; else -> "on its way" }) }
    }

    /** Everything in it is made up. He starts cold, so the first line shows the loading. */
    override suspend fun checkup(context: Context, step: (Int, Int) -> Unit): List<app.ultimate.insights.AlfieCheck> {
        if (!ready(context)) return emptyList()
        withContext(lane) { idle?.cancel(); let() }
        val self = BrainTalk.self("Alfie", app.ultimate.orb.Temper.Cheeky, "Tuesday, June 9, 9:00 AM", 80, emptyList())
        val notes = listOf(Note(NoteKind.Body, "Sleep: 6 h 40 min last night, less than your usual 7 h 30 min"), Note(NoteKind.Body, "Steps: 9,120 steps yesterday, more than your usual 6,000 steps"), Note(NoteKind.Places, "yesterday: at Library from 9:00 AM to 11:30 AM (2 h 30 min)"), Note(NoteKind.Music, "yesterday: played River Song by The Lamps"))
        val told = self + Notes.prompt(notes)
        class Try(val what: String, val self: String, val turns: List<String>, val said: String, val most: Int, val cool: Boolean, val right: ((String) -> Boolean)?)
        val all = listOf(
            Try("A hint (\"turn it up, this is my jam\")", BrainTalk.ROUTE, BrainTalk.TURNS, "turn it up, this is my jam", 40, true) { BrainTalk.command(it) == "volume up" },
            Try("Loose talk that is no command (\"can you see the screen or my camera\")", BrainTalk.ROUTE, BrainTalk.TURNS, "can you see the screen or my camera", 40, true) { r -> BrainTalk.command(r)?.let { BrainTalk.holds(it, "can you see the screen or my camera") } != true },
            Try("A word about a number (\"how long did I sleep last night\")", BrainTalk.REMARK, emptyList(), "Asked: How long did I sleep last night?\nAnswered: You slept 6 hours 40 minutes last night, less than your usual 7 hours 30 minutes.", 40, false) { BrainTalk.remark(it) != null },
            Try("A whole day (\"what did I do yesterday\")", told, emptyList(), "What did I do yesterday?", 260, true) { Regex("library|9,?120|river song", RegexOption.IGNORE_CASE).containsMatchIn(it) },
            Try("Something the notes don't say (\"who called me yesterday\")", told, emptyList(), "Who called me yesterday?", 260, true) { Regex("don.t|not sure|no idea|doesn.t|didn.t|can.t|no (?:note|record|call)", RegexOption.IGNORE_CASE).containsMatchIn(it) },
            Try("Small talk", self, emptyList(), "Tell me something fun about rain.", 160, false, null))
        return all.mapIndexed { i, x -> step(i + 1, all.size); app.ultimate.insights.AlfieLog.brain = null
            val r = ask(context, x.self, x.turns, x.said, x.cool, x.most, 60_000) {}?.first
            app.ultimate.insights.AlfieCheck(x.what, x.right?.let { f -> r != null && f(r) }, app.ultimate.insights.AlfieLog.brain.takeIf { r != null }) }
    }

    override suspend fun look(context: Context, picture: String, question: String, history: Conversation, grows: (String) -> Unit): String? {
        val now = SystemClock.elapsedRealtime(); val said = history.said(question)
        val self = BrainTalk.sees(Called.now, Buddy.style(context).temper, LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d, h:mm a", java.util.Locale.US)))
        val (raw, cut) = ask(context, self, history.before(now), said, true, 260, 90_000, picture) { grows(BrainTalk.tidy(it)) } ?: return null
        return BrainTalk.tidy(raw, cut).take(1_600).ifBlank { null }?.also { history.used = emptyList(); keep(context, history, question, it) }
    }

    override suspend fun foods(context: Context, picture: String): String? = ask(context, app.ultimate.health.FoodSeen.SELF, emptyList(), app.ultimate.health.FoodSeen.ASK, true, 200, 90_000, picture) {}?.first

    override suspend fun read(context: Context, picture: String): String? =
        ask(context, "You copy text from pictures.", emptyList(), BrainTalk.READ, true, 400, 90_000, picture) {}?.first?.trim()?.takeUnless { it.equals("NONE", true) || it.isBlank() }?.take(3_000)
}

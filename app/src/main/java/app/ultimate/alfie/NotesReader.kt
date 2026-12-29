package app.ultimate.alfie

import android.content.Context
import android.content.Intent
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.ask.AskWhen
import app.ultimate.drive.RoadStore
import app.ultimate.footprint.FootprintReaders
import app.ultimate.footprint.Habits
import app.ultimate.identities.PlaceWords
import app.ultimate.identities.Stays
import app.ultimate.identities.StaysWords
import app.ultimate.orb.Fresh
import app.ultimate.schedule.ScheduleReader
import app.ultimate.timeline.DeepReader
import app.ultimate.timeline.Moment
import app.ultimate.timeline.Source
import app.ultimate.timeline.Theme
import app.ultimate.journal.Journal
import app.ultimate.journal.JournalStore
import app.ultimate.timeline.TimelineReader
import app.ultimate.weather.WeatherStore
import app.ultimate.world.WorldExport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Reads what the phone keeps into notes for his brain. Nothing is asked for here, nothing is stored, and what you switched off isn't read into them. */
internal object NotesReader {
    private const val DAY = 86_400_000L
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("notes", Context.MODE_PRIVATE)
    /** What you wrote yourself stays yours until you say he may read it; the rest is on until you switch it off. */
    fun sees(c: Context, k: NoteKind) = prefs(c).getBoolean(k.name, k != NoteKind.Journal)
    fun set(c: Context, k: NoteKind, on: Boolean) { prefs(c).edit().putBoolean(k.name, on).apply(); kept = null }
    fun open(c: Context, k: NoteKind) { if (k.tool.isNotEmpty()) runCatching { c.startActivity(Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, k.tool).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    private class Kept(val at: Long, val locked: Boolean, val notes: List<Note>)
    @Volatile private var kept: Kept? = null

    /** A plain question for a number, answered by the phone itself. */
    suspend fun lead(c: Context, question: String): Pair<String, Note>? { val now = System.currentTimeMillis(); val z = ZoneId.systemDefault(); if (Lookup.asksNumber(question, now, z) == null) return null
        return quietly(null) { Lookup.lead(question, DaysReader.untilNow(c), now, z) { sees(c, it) } }?.also { app.ultimate.orb.Fresh.did(c, "numbers") } }

    /** The notes for this [question]. Reading a month of records takes a moment, so they are kept in memory for ten minutes. */
    suspend fun pick(c: Context, question: String): List<Note> = withContext(Dispatchers.IO) {
        // On the lock screen anyone could be asking.
        if (c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) return@withContext emptyList()
        val app = c.applicationContext as UltimateApp; val now = System.currentTimeMillis()
        val all = kept?.takeIf { now - it.at in 0 until 600_000 && it.locked == app.youLock.locked }?.notes ?: all(app, now).also { kept = Kept(now, app.youLock.locked, it) }
        val z = ZoneId.systemDefault(); fun date(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).toLocalDate()
        val times = Lookup.windows(question, now, z)
        val day = times.filter { it.from < now && it.to - it.from <= 8 * DAY }.flatMap { w -> then(app, w.from, minOf(w.to, now), w.label).let { l -> l + Notes.recall(DiaryStore.load(app).filter { it.day in date(w.from)..date(minOf(w.to, now) - 1) }, l, w.label) { sees(c, it) } }.take(if (times.size > 1) 4 else 12) }
        // Your numbers for those days, compared here: he is bad at that.
        val numbers = if (times.any { it.from < now }) quietly(emptyList()) { Lookup.numbers(question, times.filter { it.from < now }, DaysReader.untilNow(c), z) { sees(c, it) } } else emptyList()
        val h24 = android.text.format.DateFormat.is24HourFormat(c); val outside = Lookup.sky(question)
        val seen = if (sees(c, NoteKind.Sky)) quietly(null) { WeatherStore.load(c); WeatherStore.flow.value?.takeIf { WeatherStore.allowed.value == true && now - it.at in 0 until DAY / 2 } } else null
        val ahead = if (sees(c, NoteKind.Plans) && ScheduleReader.allowed(app)) times.filter { it.to > now }.mapNotNull { w -> quietly(null) { ScheduleReader.between(app, maxOf(w.from, now), w.to) }?.let { Lookup.plans(it, w, seen.takeIf { outside }, now, z, h24) } } else emptyList()
        val sky = seen?.takeIf { outside }?.let { w -> times.filter { it.to > now }.ifEmpty { if (times.isEmpty()) listOf(AskWhen(now, now + DAY / 2, "in the next 12 hours")) else emptyList() }.mapNotNull { Lookup.weather(w, it, now, z, WeatherStore.fahrenheit.value, h24) } }.orEmpty()
        val told = if (sees(c, NoteKind.Told)) Known.all(c).map { Note(NoteKind.Told, it) } else emptyList()
        // What he picked up from your chats: what fits by its words or its meaning first, and else the newest.
        val picks = if (sees(c, NoteKind.Told)) PickStore.load(c) else emptyList(); val today = date(now)
        val fits = (Picks.near(picks, question, 4) + if (picks.size > 4 && Meaning.engine?.ready(c) == true) quietly(null) { MeaningIndex.closest(c, "picks", picks.mapIndexed { i, p -> i.toLong() to p.text }, question, 3) }.orEmpty().mapNotNull { picks.getOrNull(it.toInt()) } else emptyList()).distinct().take(5)
        // Your own pages only when you allowed it, and never past the journal's lock.
        val wrote = if (sees(c, NoteKind.Journal) && !JournalStore.locked(c)) { val z = ZoneId.systemDefault(); val pages = JournalStore.get(c).load(); val by = Journal.recall(pages, question)
            // By meaning too, when that is on this phone: "when did my leg hurt" is the day with the bad knee.
            val near = if (by.size < 3 && Meaning.engine?.ready(c) == true) quietly(null) { MeaningIndex.closest(c, "journal", pages.map { it.id to it.text }, question, 3) }.orEmpty().mapNotNull { id -> pages.firstOrNull { it.id == id } } else emptyList()
            (by + near).distinctBy { it.id }.take(3).map { p -> Note(NoteKind.Journal, "You wrote on ${Journal.head(p, z)}: ${p.text.replace('\n', ' ').take(320)}") } } else emptyList()
        val looked = (numbers + sky + ahead + day).distinct(); if (times.size > 1 && numbers.isNotEmpty() || sky.isNotEmpty() && ahead.isNotEmpty()) Fresh.did(c, "looks")
        wrote + looked + fits.map { Picks.note(it, today) } + Notes.pick((told + (picks - fits.toSet()).take(6).map { Picks.note(it, today) } + here(app, now) + all).filter { it !in looked }, question, (Notes.MOST - looked.size.coerceAtMost(9) - wrote.size - fits.size).coerceAtLeast(3))
    }

    private suspend fun <T> quietly(none: T, f: suspend () -> T): T = try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { none }
    private fun hm(ms: Long) = if (ms >= 3_600_000) "${ms / 3_600_000} h ${ms / 60_000 % 60} min" else "${ms / 60_000} min"
    private val CHAT = Regex("messag|mms|whatsapp|discord|telegram|signal|orca|instagram|snapchat|slack|teams", RegexOption.IGNORE_CASE)
    /** Messages from people, as far as their notifications say who wrote. */
    fun wrote(all: List<Moment>) = all.filter { it.source == Source.Notification && it.title.isNotBlank() && CHAT.containsMatchIn(it.pkg.orEmpty()) && !it.title.equals(it.app, true) }
    private fun writers(all: List<Moment>) = wrote(all).groupingBy { it.title.take(30) }.eachCount().entries.sortedByDescending { it.value }

    private fun named(app: UltimateApp): (String) -> String? { val l = app.identitiesManager.state.value.places; return { id -> l.firstOrNull { it.id == id && !PlaceWords.unnamed(it) }?.label } }
    /** Where you are now and since when. Read fresh each time: it changes while the rest is kept in memory. */
    private fun here(app: UltimateApp, now: Long): List<Note> {
        val s = app.identitiesManager.state.value; if (!sees(app, NoteKind.Places) || !s.config.enabled) return emptyList(); val all = s.stays ?: return emptyList()
        val at = Stays.here(all, Stays.at(all, s.decision.identity)) ?: return emptyList(); val n = named(app)(at.place) ?: return emptyList(); val z = ZoneId.systemDefault(); val f = SimpleDateFormat("h:mm a", Locale.US)
        return listOf(Note(NoteKind.Places, "Right now: at $n. " + (listOf(StaysWords.since(at, now, z) { f.format(Date(it)) } + ", ${StaysWords.long(now - at.from)} so far") + StaysWords.more(all, at, now, z, { f.format(Date(it)) }, named(app))).joinToString(". ")))
    }

    /** The name of the place you are at, when Places is on and knows it. For a page of the journal. */
    fun placeNow(app: UltimateApp): String? { val s = app.identitiesManager.state.value; if (!s.config.enabled) return null; val all = s.stays ?: return null; return Stays.here(all, Stays.at(all, s.decision.identity))?.let { named(app)(it.place) } }

    private suspend fun all(app: UltimateApp, now: Long): List<Note> {
        val on = NoteKind.entries.filter { sees(app, it) }.toSet(); val out = ArrayList<Note>()
        val month = if (BuildConfig.HAS_FOOTPRINT && !app.youLock.locked) quietly(emptyList()) { TimelineReader.read(app, now - 30 * DAY) } else emptyList()
        if (NoteKind.Plans in on && ScheduleReader.allowed(app)) quietly(Unit) {
            val f = SimpleDateFormat("EEEE, MMM d 'at' h:mm a", Locale.US); val d = SimpleDateFormat("EEEE, MMM d", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            ScheduleReader.between(app, now, now + 7 * DAY).orEmpty().filter { it.endMs > now }.take(6).forEach { e -> out += Note(NoteKind.Plans, "${e.title.ifBlank { "Busy" }}, ${if (e.allDay) d.format(Date(e.startMs)) + ", all day" else f.format(Date(e.startMs))}") }
        }
        if (NoteKind.Places in on) quietly(Unit) {
            val s = app.identitiesManager.state.value; val when_ = SimpleDateFormat("EEEE, MMM d", Locale.US)
            s.details.values.sortedByDescending { it.scans }.take(5).forEach { b ->
                val p = s.places.firstOrNull { it.id == b.place } ?: s.places.firstOrNull { it.label == b.label }; val hours = p?.hourHistogram?.toList().orEmpty().map { it.toInt() }
                out += Note(NoteKind.Places, "${b.label}: ${WorldExport.usual(hours)?.let { "usually there $it" } ?: "not there often enough to know the hours"}, last seen there ${when_.format(Date(b.lastMs))}")
            }
        }
        if (month.isNotEmpty()) {
            quietly(Unit) { DeepReader.find(app, month, now).forEach { d ->
                val k = when { d.health || d.theme == Theme.Body -> NoteKind.Body; d.drives || d.theme == Theme.Road -> NoteKind.Road; d.theme == Theme.Making -> NoteKind.Making; else -> NoteKind.Phone }
                // A link between two things leans on both, so it is left out when either is switched off.
                if (k in on && (!d.health || NoteKind.Body in on) && (!d.drives || NoteKind.Road in on)) out += Note(k, d.finding.text)
            } }
            if (NoteKind.Phone in on) quietly(Unit) { FootprintReaders.usage(app)?.let { u -> Habits.sentences(u, { FootprintReaders.label(app, it) }).forEach { out += Note(NoteKind.Phone, it) }
                u.opens.entries.sortedByDescending { it.value }.take(5).map { FootprintReaders.label(app, it.key) }.takeIf { it.isNotEmpty() }?.let { out += Note(NoteKind.Phone, "Opens most: ${it.joinToString(", ")}") } } }
            if (NoteKind.Music in on) month.filter { it.source == Source.Watched }.takeIf { it.isNotEmpty() }?.let { l ->
                val who = l.filter { it.detail.isNotBlank() }.groupBy { it.detail }.mapValues { (_, v) -> v.sumOf { it.end - it.at } }.entries.sortedByDescending { it.value }.take(5).joinToString(", ") { it.key }
                out += Note(NoteKind.Music, "About ${hm(l.sumOf { it.end - it.at } * 7 / 30)} a week" + if (who.isBlank()) "" else ", most time with: $who")
            }
            if (NoteKind.People in on) writers(month.filter { it.at > now - 7 * DAY }).take(5).takeIf { it.isNotEmpty() }?.let { l -> out += Note(NoteKind.People, "Wrote most this week: ${l.joinToString(", ") { "${it.key} (${it.value} notifications)" }}") }
            if (NoteKind.Making in on) month.filter { it.source == Source.Focus }.takeIf { it.isNotEmpty() }?.let { l -> out += Note(NoteKind.Making, "${l.size} focus sessions this month, on: ${l.sortedByDescending { it.at }.map { it.title }.distinct().take(4).joinToString(", ")}") }
        }
        return out.filter { it.text.isNotBlank() }.distinct()
    }

    /** What was in [day], for his diary. He reads it for himself, at night; the page is only shown when the phone is unlocked. */
    suspend fun day(app: UltimateApp, day: java.time.LocalDate): List<Note> = withContext(Dispatchers.IO) { val z = ZoneId.systemDefault(); then(app, day.atStartOfDay(z).toInstant().toEpochMilli(), day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli(), "") }

    /** What you played on each day from [a] to [b], by title. */
    suspend fun played(app: UltimateApp, a: java.time.LocalDate, b: java.time.LocalDate): Map<java.time.LocalDate, List<String>> = withContext(Dispatchers.IO) {
        if (!BuildConfig.HAS_FOOTPRINT || app.youLock.locked || !sees(app, NoteKind.Music)) return@withContext emptyMap(); val z = ZoneId.systemDefault(); val from = a.atStartOfDay(z).toInstant().toEpochMilli(); val to = b.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        quietly(emptyList()) { TimelineReader.read(app, from) }.filter { it.source == Source.Watched && it.at in from until to }.groupBy({ java.time.Instant.ofEpochMilli(it.at).atZone(z).toLocalDate() }, { it.title + if (it.detail.isBlank()) "" else " by ${it.detail}" })
    }

    /** One day or evening you asked about, from its own records. */
    private suspend fun then(app: UltimateApp, from: Long, to: Long, label: String): List<Note> {
        val out = ArrayList<Note>(); fun add(k: NoteKind, t: String) { if (sees(app, k)) out += Note(k, if (label.isEmpty()) t else "$label: $t") }; val clock = SimpleDateFormat("h:mm a", Locale.US)
        if (ScheduleReader.allowed(app)) quietly(Unit) { ScheduleReader.between(app, from, to).orEmpty().take(3).forEach { add(NoteKind.Plans, "${it.title.ifBlank { "Busy" }} was on the calendar" + if (it.allDay) "" else " at ${clock.format(Date(it.startMs))}") } }
        quietly(Unit) { if (to - from <= DAY + 3_600_000) app.identitiesManager.state.value.stays?.let { l ->
            val cut = l.filter { it.to > from && it.from < to && (it.ms >= Stays.PASSING || it.open) }.map { s -> s.copy(from = maxOf(s.from, from), to = minOf(s.to, to), out = if (s.open && to >= System.currentTimeMillis() - 60_000) 0 else to) }
            StaysWords.told(cut, { clock.format(Date(it)) }, named(app)).takeIf { it.isNotEmpty() }?.let { add(NoteKind.Places, it.joinToString("; ")) } } }
        if (!BuildConfig.HAS_FOOTPRINT || app.youLock.locked) return out
        val l = quietly(emptyList()) { TimelineReader.read(app, from).filter { it.at in from until to } }
        writers(l).take(3).takeIf { it.isNotEmpty() }?.let { w -> add(NoteKind.People, "heard from ${w.joinToString(", ") { it.key }}") }
        l.filter { it.source == Source.Watched }.sortedByDescending { it.end - it.at }.distinctBy { it.title }.take(3).takeIf { it.isNotEmpty() }?.let { w -> add(NoteKind.Music, "played ${w.joinToString(", ") { it.title + if (it.detail.isBlank()) "" else " by ${it.detail}" }}") }
        l.count { it.source == Source.Photo }.takeIf { it > 0 }?.let { add(NoteKind.Making, "$it photos or videos") }
        l.filter { it.source == Source.Focus }.take(3).takeIf { it.isNotEmpty() }?.let { w -> add(NoteKind.Making, "focused on ${w.joinToString(", ") { it.title }}") }
        quietly(Unit) { RoadStore.trips(app).filter { it.startMs in from until to }.takeIf { it.isNotEmpty() }?.let { t -> val mph = RoadStore.mph(app); add(NoteKind.Road, "${t.size} drives, ${Math.round(t.sumOf { it.distanceM } / if (mph) 1609.34 else 1000.0)} ${if (mph) "miles" else "km"}, the first at ${clock.format(Date(t.minOf { it.startMs }))}") } }
        return out
    }
}

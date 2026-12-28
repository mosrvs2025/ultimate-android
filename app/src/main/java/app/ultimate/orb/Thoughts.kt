package app.ultimate.orb

import android.content.Context

/** How often the helper speaks up by itself. Reminders you set always come. */
enum class Chatty(val label: String, val blurb: String, val gapMin: Int, val perDay: Int) {
    Quiet("Never", "Only reminders you set", 0, 0),
    Some("Now and then", "Up to 4 times a day", 90, 4),
    Lots("Often", "Up to 10 times a day", 35, 10),
}

enum class ThoughtKind { Reminder, Event, Battery, Morning, Evening, HowAreYou, Break, /** You threw it. */ Play, /** Something happened to the phone. */ Vibe, /** Your shift. */ Work, /** Someone liked your stuff. */ Cheer, /** Someone wrote to you about a plan. */ Plan, /** A new version. */ Update, /** Something new to try. */ Fresh, /** A walk or a run, and recording it. */ Walk, /** A moment you kept. */ Keep, /** Something you asked him to make. */ Made, /** Who wrote while you were away. */ News, /** What he made of your day at night. */ Noticed, /** Today isn't like your other days. */ Hunch }
enum class ThoughtDo { Close, /** How the thing you tried went. */ Verdict, /** His diary, at that page. */ Diary, /** See what is waiting. */ News, /** On the calendar with it. */ Plan, NoPlan, /** Whether we've parked. */ Parked, Done, Later, Feel, Alarm, Directions, /** Let's play this. */ Game, /** Not now. */ NoGame, /** For your shift. */ Work, /** Off to another phone. */ Travel, /** What came from another phone. */ Open, /** Put the new version on. */ Update, WhatsNew, /** May he look for versions himself. */ Watch, /** Open the new thing. */ Try, /** Already done. */ Tried, /** For a walk: go, no, open or stop. */ Walk, /** Open this moment. */ Keep, /** Don't keep it after all. */ Unkeep, /** What he made: send, show or copy. */ Made, /** Off to bed. */ Night, /** Listen to me. */ Talk, /** He may sleep on. */ Nap, /** The phone's sound back on. */ Sound }
data class Choice(val label: String, val what: ThoughtDo, val arg: String = "")
/** Something on its mind. [key] is this one occasion, so nothing is said twice. */
data class Thought(val kind: ThoughtKind, val key: String, val text: String, val choices: List<Choice> = emptyList(), val mood: Mood = Mood.Curious)

/** What it knows of your day, all read on the phone. A null is something it can't know, and then it says nothing about it. */
data class DayFacts(
    val now: Long, val date: String, val hour: Int,
    val event: Happening? = null, val firstToday: Happening? = null, val firstTomorrow: Happening? = null, val calendar: Boolean = false,
    val alarmAt: Long? = null, val battery: Int? = null, val charging: Boolean = false,
    val waiting: Reminder? = null, val remindersToday: Int = 0, val onForMin: Int = 0,
    /** What people did with your posts since it last told you. */ val cheer: String? = null,
    /** A newer version that is here and checked. */ val update: String? = null, /** He was just updated to this. */ val arrived: String? = null, val notes: List<String> = emptyList(),
    /** A plan in a message, not on your calendar yet. */ val plan: app.ultimate.alfie.Plan? = null,
    /** A moment you kept, whose day has come round. */ val back: app.ultimate.keeps.Back? = null,
    /** He may be asked to look for versions himself. */ val mayAsk: Boolean = false,
    /** Something new you haven't tried, and the version you are on. */ val fresh: FreshThing? = null, val version: String = "",
    /** What stood out about yesterday, as he worked it out at night, and that day. */ val noticed: Pair<String, String>? = null,
    /** He can't tell why, and asks. */ val wonders: Boolean = false,
    /** The last day of the week he just told. */ val week: String? = null,
    /** The weather in a few words, and rain or snow about to start: when, and in words. */ val sky: String? = null, val rain: Pair<Long, String>? = null,
    /** Something about right now that isn't as on your other days. */ val hunch: Thought? = null,
)
data class Happening(val id: Long, val title: String, val at: Long, val time: String, val place: String = "")

/** What was said and how it went down. Closing the same kind three times in a row rests it for a week. */
data class ThoughtMemory(val said: List<String> = emptyList(), val lastAt: Long = 0, val day: String = "", val today: Int = 0, val closed: Map<ThoughtKind, Int> = emptyMap(), val rest: Map<ThoughtKind, Long> = emptyMap()) {
    fun said(t: Thought, f: DayFacts) = copy(said = (said + t.key).takeLast(80), lastAt = f.now, day = f.date, today = (if (day == f.date) today else 0) + 1)
    fun closed(k: ThoughtKind, now: Long): ThoughtMemory { val n = (closed[k] ?: 0) + 1; return if (n >= 3) copy(closed = closed - k, rest = rest + (k to now + 7 * 86_400_000L)) else copy(closed = closed + (k to n)) }
    fun liked(k: ThoughtKind) = copy(closed = closed - k)
}

/** Picks the one thing worth saying now, or nothing. Every line rests on a fact, never on a guess about you. */
object Thoughts {
    fun pick(f: DayFacts, m: ThoughtMemory, c: Chatty): Thought? {
        fun ok(t: Thought?) = t?.takeUnless { it.key in m.said || (m.rest[it.kind] ?: 0L) > f.now }
        // One you set and haven't answered is asked about again, twice at most.
        f.waiting?.takeIf { it.nags < 2 && f.now - it.rang > (it.nags + 1) * 45 * 60_000L }?.let { r ->
            ok(Thought(ThoughtKind.Reminder, "again:${r.id}:${r.rang}:${r.nags}", "Did you get to this? ${r.text}", listOf(Choice("Done", ThoughtDo.Done, "${r.id}"), Choice("In an hour", ThoughtDo.Later, "${r.id}"))))?.let { return it }
        }
        if (c == Chatty.Quiet) return null
        // Something about to start doesn't wait its turn.
        f.event?.takeIf { it.at - f.now in 3 * 60_000L..30 * 60_000L }?.let { e ->
            ok(Thought(ThoughtKind.Event, "event:${e.id}:${e.at}", "${e.title} in ${(e.at - f.now + 30_000) / 60_000} minutes", buildList { if (e.place.isNotBlank()) add(Choice("Directions", ThoughtDo.Directions, e.place)); add(Choice("Got it", ThoughtDo.Close)) }))?.let { return it }
        }
        // You just updated him: said once, whatever the hour, because you are there.
        f.arrived?.let { v -> ok(UpdateTalk.installed(v, f.notes))?.let { return it } }
        if (f.hour >= 23 || f.hour < 6) return null
        // Once a day until it is on.
        f.update?.let { v -> ok(UpdateTalk.found(v, f.date))?.let { return it } }
        // Someone may be waiting for an answer, so a plan doesn't wait for a quiet moment.
        f.plan?.let { p -> ok(Thought(ThoughtKind.Plan, p.key, p.line(java.time.LocalDate.parse(f.date)), listOf(Choice("Add it", ThoughtDo.Plan, p.key), Choice("No thanks", ThoughtDo.NoPlan, p.key))))?.let { return it } }
        // Worth knowing before you walk out, so it doesn't wait its turn; once for each time it starts.
        f.rain?.takeIf { it.first - f.now in 0..90 * 60_000L }?.let { (at, line) -> ok(Thought(ThoughtKind.Vibe, "rain:${f.date}:${at / 10_800_000L}", line, listOf(Choice("Got it", ThoughtDo.Close)), Mood.Curious))?.let { return it } }
        if (m.day == f.date && m.today >= c.perDay || f.now - m.lastAt < c.gapMin * 60_000L) return null
        return listOfNotNull(
            // The calendar knows better when tomorrow starts.
            f.hunch?.takeUnless { f.hour in 20..22 && evening(f) != null },
            f.battery?.takeIf { it <= 20 && !f.charging }?.let { Thought(ThoughtKind.Battery, "battery:${f.date}", "I'm down to $it%. Plug me in soon?", listOf(Choice("Will do", ThoughtDo.Close)), Mood.Tired) },
            f.cheer?.let { Thought(ThoughtKind.Cheer, "cheer:${f.date}:${it.hashCode()}", it, listOf(Choice("Nice!", ThoughtDo.Close)), Mood.Happy) },
            f.back?.takeIf { f.hour >= 9 }?.let { Thought(ThoughtKind.Keep, it.key, it.text, listOf(Choice("Show me", ThoughtDo.Keep, "${it.at}"), Choice("Not now", ThoughtDo.Close)), Mood.Happy) },
            if (f.hour in 6..10) morning(f) else null,
            // The one thing from last night, once. Most mornings there is none.
            f.noticed?.takeIf { f.hour in 6..13 }?.let { (day, line) -> Thought(ThoughtKind.Noticed, "noticed:$day", if (f.wonders) "$line Do you know why?" else line, listOf(Choice(if (f.wonders) "I do" else "Show me", ThoughtDo.Diary, day), Choice(if (f.wonders) "No idea" else "Thanks", ThoughtDo.Close)), Mood.Curious) },
            f.week?.takeIf { f.hour in 8..20 }?.let { Thought(ThoughtKind.Noticed, "week:$it", "I wrote down the story of your week. Want to see it?", listOf(Choice("Show me", ThoughtDo.Diary, "week:$it"), Choice("Not now", ThoughtDo.Close)), Mood.Happy) },
            if (f.hour in 20..22) evening(f) else null,
            // On the charger that late usually means bed. Asked once, never pressed.
            if (f.hour in 21..22 && f.charging) Thought(ThoughtKind.Evening, "night:${f.date}", "Heading to bed? I can get us ready for tomorrow.", listOf(Choice("Goodnight", ThoughtDo.Night), Choice("Not yet", ThoughtDo.Close)), Mood.Tired) else null,
            if (f.mayAsk) UpdateTalk.ask() else null,
            // Once a day, at an hour that changes from day to day.
            f.fresh?.takeIf { f.hour >= 10 + Math.floorMod(f.date.hashCode(), 9) }?.let { UpdateTalk.fresh(it, f.version, f.date) },
            if (f.onForMin >= 60 && f.hour < 23) Thought(ThoughtKind.Break, "break:${f.date}:${f.hour / 4}", "That's ${if (f.onForMin >= 120) "${f.onForMin / 60} hours" else "an hour"} without a break. Stretch a bit?", listOf(Choice("Good idea", ThoughtDo.Close)), Mood.Sleepy) else null,
            if (f.hour in 13..18) Thought(ThoughtKind.HowAreYou, "how:${f.date}", "How's your day going?", Feeling.entries.map { Choice(it.label, ThoughtDo.Feel, it.name) }, Mood.Happy) else null,
        ).firstNotNullOfOrNull { ok(it) }
    }

    private fun morning(f: DayFacts): Thought {
        val first = f.firstToday?.takeIf { it.at > f.now }?.let { "First up: ${it.title} at ${it.time}." }
        val rem = f.remindersToday.takeIf { it > 0 }?.let { if (it == 1) "One reminder today." else "$it reminders today." }
        val free = if (first == null && f.calendar && f.firstToday == null) "Nothing on your calendar today." else null
        return Thought(ThoughtKind.Morning, "morning:${f.date}", listOfNotNull("Good morning!", f.sky?.let { "$it." }, first ?: free, rem).joinToString(" "), listOf(Choice("Morning!", ThoughtDo.Close)), Mood.Happy)
    }

    /** Only when tomorrow starts with something and no alarm goes off before it. */
    private fun evening(f: DayFacts): Thought? {
        val t = f.firstTomorrow ?: return null
        if (f.alarmAt != null && f.alarmAt < t.at) return null
        return Thought(ThoughtKind.Evening, "evening:${f.date}", "Tomorrow starts with ${t.title} at ${t.time}, and no alarm is set before it", listOf(Choice("Set an alarm", ThoughtDo.Alarm, "${t.at - 3_600_000L}"), Choice("I'm good", ThoughtDo.Close)))
    }

    fun reminder(r: Reminder) = Thought(ThoughtKind.Reminder, "ring:${r.id}:${r.rang}", r.text, listOf(Choice("Done", ThoughtDo.Done, "${r.id}"), Choice("In an hour", ThoughtDo.Later, "${r.id}")))
}

enum class Feeling(val label: String, val answer: String) { Good("Good", "Love that. Keep it going!"), Okay("Okay", "Okay counts. I'm around."), Rough("Rough", "Sorry, that sounds hard. Take it one thing at a time.") }

/** The helper's choices and memory, kept on the phone. */
object ThoughtStore {
    private fun prefs(c: Context) = c.getSharedPreferences("buddy", Context.MODE_PRIVATE)
    fun chatty(c: Context): Chatty = runCatching { Chatty.valueOf(prefs(c).getString("chatty", null)!!) }.getOrDefault(Chatty.Some)
    fun setChatty(c: Context, v: Chatty) { prefs(c).edit().putString("chatty", v.name).remove("rest").remove("closed").apply() }

    private fun <T> map(s: String?, v: (String) -> T?): Map<ThoughtKind, T> = s.orEmpty().split(',').mapNotNull { p -> val k = runCatching { ThoughtKind.valueOf(p.substringBefore('=')) }.getOrNull(); val x = v(p.substringAfter('=')); if (k != null && x != null) k to x else null }.toMap()
    fun memory(c: Context) = prefs(c).let { p -> ThoughtMemory(p.getString("said", "").orEmpty().split('\n').filter { it.isNotEmpty() }, p.getLong("lastAt", 0), p.getString("day", "").orEmpty(), p.getInt("today", 0), map(p.getString("closed", null)) { it.toIntOrNull() }, map(p.getString("rest", null)) { it.toLongOrNull() }) }
    fun save(c: Context, m: ThoughtMemory) { prefs(c).edit().putString("said", m.said.joinToString("\n")).putLong("lastAt", m.lastAt).putString("day", m.day).putInt("today", m.today).putString("closed", m.closed.entries.joinToString(",") { "${it.key}=${it.value}" }).putString("rest", m.rest.entries.joinToString(",") { "${it.key}=${it.value}" }).apply() }

    /** How you said your days went, the last two weeks. */
    fun feelings(c: Context): Map<String, Feeling> = prefs(c).getString("feelings", "").orEmpty().split(',').mapNotNull { p -> runCatching { p.substringBefore('=') to Feeling.valueOf(p.substringAfter('=')) }.getOrNull() }.toMap()
    fun feel(c: Context, date: String, f: Feeling) { prefs(c).edit().putString("feelings", (feelings(c) + (date to f)).entries.sortedBy { it.key }.takeLast(14).joinToString(",") { "${it.key}=${it.value}" }).apply() }
    fun forget(c: Context) { prefs(c).edit().remove("feelings").apply() }
}

/** Reads the day from what Ultimate may already read. It never asks for a permission. Off the main thread. */
object DayReader {
    /** Not a good moment: driving, in a call, sideways (a film, a game), locked, or Do Not Disturb. */
    fun busy(c: Context, wide: Boolean): Boolean = wide || hushed(c) || c.getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL
    /** Not even when you play with it: driving, in a call, locked. */
    fun hushed(c: Context): Boolean {
        val turn = app.ultimate.drive.DriveSignal.turn.value
        return app.ultimate.drive.DriveSignal.car.value != null || turn != null && System.currentTimeMillis() - turn.atMs < 120_000 ||
            c.getSystemService(android.media.AudioManager::class.java).mode != android.media.AudioManager.MODE_NORMAL ||
            c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
    }

    fun read(c: Context, battery: Int?, charging: Boolean, onForMin: Int): DayFacts {
        val now = System.currentTimeMillis(); val zone = java.time.ZoneId.systemDefault(); val t = java.time.Instant.ofEpochMilli(now).atZone(zone); val today = t.toLocalDate()
        val h24 = android.text.format.DateFormat.is24HourFormat(c)
        val events = app.ultimate.schedule.ScheduleReader.events(c, now, zone)
        fun day(d: java.time.LocalDate) = events.orEmpty().filter { !it.allDay && java.time.Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() == d }.minByOrNull { it.startMs }
        fun of(e: app.ultimate.schedule.CalEvent) = Happening(e.id, e.title.ifBlank { "Something" }, e.startMs, app.ultimate.schedule.ScheduleMath.time(e.startMs, zone, h24), e.location)
        val r = Reminders.get(c); val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        fun <T> diary(f: app.ultimate.alfie.DiaryStore.() -> T?): T? = runCatching { app.ultimate.alfie.DiaryStore.run { if (on(c)) f() else null } }.getOrNull()
        val night = diary { val l = load(c); l.firstOrNull { it.day == today.minusDays(1) }?.let { p -> app.ultimate.alfie.Night.morning(p)?.let { line -> val old = app.ultimate.alfie.Wonder.again(p, l)
            (p.day.toString() to if (old != null) "$line Last time you said: ${old.why}" else line) to app.ultimate.alfie.Wonder.asks(p, l, asked(c)) } } }
        return DayFacts(now, today.toString(), t.hour, plan = app.ultimate.alfie.PlanCatch.next(),
            event = events.orEmpty().filter { !it.allDay && it.startMs > now }.minByOrNull { it.startMs }?.let(::of), firstToday = day(today)?.let(::of), firstTomorrow = day(today.plusDays(1))?.let(::of),
            // An all-day event is on the calendar too, so the day isn't called empty.
            calendar = events != null && events.none { it.allDay && it.startMs < end + 86_400_000L && it.endMs > now },
            alarmAt = runCatching { c.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull(), battery = battery, charging = charging,
            waiting = r.open(now).maxByOrNull { it.rang }, remindersToday = r.all.value.count { it.at in now until end && it.rang == 0L }, onForMin = onForMin, cheer = runCatching { CheerNews.fresh(c, now, zone) }.getOrNull(),
            update = if (app.ultimate.BuildConfig.HAS_FILES) runCatching { app.ultimate.files.UpdateWatcher.find(c)?.versionName }.getOrNull() else null,
            arrived = VersionSeen.arrived(c), notes = VersionSeen.notes(), mayAsk = app.ultimate.files.UpdateLook.able && !app.ultimate.files.UpdateLook.asked(c),
            back = runCatching { app.ultimate.keeps.Keeps.get(c).back() }.getOrNull(),
            fresh = runCatching { Fresh.next(c, now) }.getOrNull(), version = app.ultimate.BuildConfig.VERSION_NAME,
            noticed = night?.first, wonders = night?.second == true, week = diary { val end = app.ultimate.alfie.Weeks.end(today); if (today <= end.plusDays(3)) loadWeeks(c).firstOrNull { it.end == end }?.end?.toString() else null }, sky = runCatching { app.ultimate.weather.WeatherStore.run { load(c); line(now, h24) } }.getOrNull(),
            rain = runCatching { app.ultimate.weather.WeatherStore.flow.value?.let { w -> app.ultimate.weather.WeatherTalk.soon(w, now)?.let { h -> h.at to "${h.air.word} around ${app.ultimate.weather.WeatherTalk.clock(h.at, zone, h24)}. ${if (h.air == app.ultimate.weather.Air.Snow) "Dress warm" else "Take a jacket"}?" } } }.getOrNull())
    }
}

package app.ultimate.orb

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.ultimate.MainActivity
import app.ultimate.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** How often a reminder comes back. [Weekly] is on the weekday it is set for. */
enum class Again(val label: String) { Once(""), Daily("every day"), Workdays("every workday"), Weekly("every week") }

/** Works out when from the words themselves, on the phone. Pure. */
object RemindWhen {
    data class Found(val text: String, val at: LocalDateTime?, val again: Again)

    private val DAYS = DayOfWeek.entries.associateBy { it.name.lowercase() }
    private const val DAY = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private const val PART = "morning|afternoon|evening|night"
    private const val UNIT = "seconds?|minutes?|mins?|hours?|days?|weeks?"
    private val EVERY = Regex("\\bevery (?:single )?(?:(day|weekday|workday|work day|week)\\b|($PART)\\b|($DAY)s?\\b)|\\b(daily)\\b")
    private val AFTER = Regex("\\bin (\\d+) ($UNIT)(?: and (\\d+) ($UNIT))?\\b")
    private val CLOCK = Regex("\\b(?:at|by|around) (\\d{1,2})(?:[: ](\\d{2}))? ?(am|pm)?(?: o clock)?(?= to\\b| today| tomorrow| tonight| on | in the | every| this | that | about |$)|\\b(\\d{1,2})(?::(\\d{2}))? ?(am|pm)\\b|\\b(?:at |by )?(noon|midnight)\\b")
    private val WHICH = Regex("\\b(?:(day after tomorrow)|(tomorrow)(?: ($PART))?|(today)|(tonight)|(?:in the|this) ($PART)|(?:on |this |next )?($DAY)(?: ($PART))?)\\b")
    private val LATER = Regex("\\b(?:later(?: today| on)?|in a (?:bit|while|little while|little bit))\\b")

    /** [t] is in small letters with its numbers as digits. */
    fun read(t: String, now: LocalDateTime): Found {
        var rest = t
        fun take(r: Regex): MatchResult? = r.find(rest)?.also { rest = rest.removeRange(it.range).replace(Regex("\\s+"), " ").trim() }
        fun words() = rest.replace(Regex("^(?:to|that|about|for|of)\\b ?"), "").replace(Regex(" (?:to|at|on|by)$"), "").trim()

        take(AFTER)?.let { m ->
            fun add(d: LocalDateTime, n: String, u: String) = n.toLong().coerceAtMost(9_999).let { k -> when { u.startsWith("s") -> d.plusSeconds(k); u.startsWith("m") -> d.plusMinutes(k); u.startsWith("h") -> d.plusHours(k); u.startsWith("d") -> d.plusDays(k); else -> d.plusWeeks(k) } }
            var at = add(now, m.groupValues[1], m.groupValues[2]); if (m.groupValues[3].isNotEmpty()) at = add(at, m.groupValues[3], m.groupValues[4])
            return Found(words(), at, Again.Once)
        }
        val every = take(EVERY); val clock = take(CLOCK); val which = take(WHICH)
        val later = if (every == null && clock == null && which == null) take(LATER) else null
        if (every == null && clock == null && which == null) return Found(words(), later?.let { now.plusHours(2) }, Again.Once)

        val e = every?.groupValues; val w = which?.groupValues
        val part = listOfNotNull(e?.get(2), w?.get(3), w?.get(6), w?.get(8), w?.get(5)?.takeIf { it.isNotEmpty() }?.let { "night" }).firstOrNull { it.isNotEmpty() }
        val named = (e?.get(3)?.takeIf { it.isNotEmpty() } ?: w?.get(7)?.takeIf { it.isNotEmpty() })?.let { DAYS[it] }
        val again = when { e == null -> Again.Once; e[3].isNotEmpty() || e[1] == "week" -> Again.Weekly; e[1].startsWith("w") -> Again.Workdays; else -> Again.Daily }
        val day: LocalDate? = when { w == null -> null; w[1].isNotEmpty() -> now.toLocalDate().plusDays(2); w[2].isNotEmpty() -> now.toLocalDate().plusDays(1); w[4].isNotEmpty() || w[5].isNotEmpty() || w[6].isNotEmpty() -> now.toLocalDate(); else -> null }

        val c = clock?.groupValues; val said = c?.let { it[1].ifEmpty { it[4] } }?.toIntOrNull()?.takeIf { it <= 23 }
        val minute = c?.let { it[2].ifEmpty { it[5] } }?.toIntOrNull()?.coerceAtMost(59) ?: 0; val half = c?.let { it[3].ifEmpty { it[6] } }.orEmpty()
        val time: LocalTime; var open = false
        when {
            c?.get(7) == "noon" -> time = LocalTime.NOON
            c?.get(7) == "midnight" -> time = LocalTime.MIDNIGHT
            said != null -> {
                val h = when {
                    half == "pm" -> if (said < 12) said + 12 else said
                    half == "am" -> if (said == 12) 0 else said
                    said > 12 || said == 0 -> said
                    part == "morning" -> if (said == 12) 0 else said
                    part != null -> if (said < 12) said + 12 else if (part == "night") 0 else 12
                    // Nobody said which half of the day: the next one that comes, or for another day the hours people are up.
                    else -> { open = day == null && named == null && again == Again.Once || day == now.toLocalDate(); if (said < 7) said + 12 else said }
                }
                time = LocalTime.of(h, minute)
            }
            else -> time = when (part) { "morning" -> LocalTime.of(8, 0); "afternoon" -> LocalTime.of(15, 0); "evening" -> LocalTime.of(19, 0); "night" -> LocalTime.of(20, 0); else -> LocalTime.of(9, 0) }
        }
        val at = when {
            named != null -> { var d = now.toLocalDate(); while (d.dayOfWeek != named || !d.atTime(time).isAfter(now)) d = d.plusDays(1); d.atTime(time) }
            open && said != null -> {
                val base = LocalTime.of(said % 12, minute)
                generateSequence(now.toLocalDate().atTime(base)) { it.plusHours(12) }.first { it.isAfter(now) }
            }
            // "Today" with no time, once nine has gone: a few hours from now.
            day == now.toLocalDate() && said == null && c == null && !day.atTime(time).isAfter(now) -> now.plusHours(if (part == null) 3 else 1)
            time == LocalTime.MIDNIGHT && (day == null || w?.get(5)?.isNotEmpty() == true) -> now.toLocalDate().plusDays(1).atStartOfDay()
            day != null -> day.atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
            else -> now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
        }.let { if (again == Again.Workdays) work(it) else it }
        return Found(words(), at, again)
    }

    private fun work(d: LocalDateTime): LocalDateTime { var x = d; while (x.dayOfWeek >= DayOfWeek.SATURDAY) x = x.plusDays(1); return x }

    /** When a repeating one comes next, after [now], at the same time of day even across a clock change. */
    fun next(at: LocalDateTime, again: Again, now: LocalDateTime): LocalDateTime? {
        if (again == Again.Once) return null
        var d = at
        do { d = when (again) { Again.Weekly -> d.plusWeeks(1); Again.Workdays -> work(d.plusDays(1)); else -> d.plusDays(1) } } while (!d.isAfter(now))
        return d
    }

    fun say(at: LocalDateTime, again: Again, now: LocalDateTime, h24: Boolean): String {
        val time = at.format(java.time.format.DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", java.util.Locale.US))
        val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
        val name = at.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
        return when {
            again == Again.Daily -> "Every day at $time"; again == Again.Workdays -> "Every workday at $time"; again == Again.Weekly -> "Every $name at $time"
            days == 0L -> "Today at $time"; days == 1L -> "Tomorrow at $time"; days < 7 -> "$name at $time"
            else -> at.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US)) + " at $time"
        }
    }
}

/** [rang] is when it last went off without you having answered it yet, or 0. [nags] is how often the helper has asked about it since. */
data class Reminder(val id: Long, val text: String, val at: Long, val again: Again = Again.Once, val rang: Long = 0, val nags: Int = 0)

/** Your reminders, in one file in the app's own storage. Android's alarm clock wakes the app for each, so nothing runs in between. */
class Reminders internal constructor(private val c: Context, private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<Reminder>> = _all
    private fun local(ms: Long) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    private fun ms(d: LocalDateTime) = d.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Synchronized fun add(text: String, at: LocalDateTime, again: Again): Reminder? {
        val r = Reminder(maxOf(clock(), (_all.value.maxOfOrNull { it.id } ?: 0L) + 1), text.trim(), ms(at), again)
        return r.takeIf { text.isNotBlank() && put(_all.value + r) }?.also(::set)
    }
    @Synchronized fun remove(id: Long): Reminder? { val r = find(id) ?: return null; cancel(id); put(_all.value - r); return r }
    @Synchronized fun restore(r: Reminder) { if (find(r.id) == null && put(_all.value + r) && r.rang == 0L) set(r) }
    fun find(id: Long) = _all.value.firstOrNull { it.id == id }

    /** It went off. A repeating one is set for its next time at once, whether or not this one gets answered. */
    @Synchronized fun rang(id: Long): Reminder? {
        val r = find(id) ?: return null; val now = clock()
        // Android may deliver an old alarm after the reminder was moved.
        if (r.at > now + 5_000) { set(r); return null }
        val next = RemindWhen.next(local(r.at), r.again, local(now))
        val after = r.copy(at = next?.let(::ms) ?: r.at, rang = now, nags = 0)
        put(_all.value.map { if (it.id == id) after else it }); if (next != null) set(after)
        return after
    }
    @Synchronized fun done(id: Long) { val r = find(id) ?: return; if (r.again == Again.Once) remove(id) else put(_all.value.map { if (it.id == id) it.copy(rang = 0, nags = 0) else it }); hide(id) }
    /** Later: a repeating one keeps its own times, and gets a single extra one. */
    @Synchronized fun later(id: Long, minutes: Int) {
        val r = find(id) ?: return; val at = clock() + minutes * 60_000L
        if (r.again == Again.Once) { val n = r.copy(at = at, rang = 0, nags = 0); put(_all.value.map { if (it.id == id) n else it }); set(n) }
        else { done(id); add(r.text, local(at), Again.Once) }
        hide(id)
    }
    @Synchronized fun nagged(id: Long) { put(_all.value.map { if (it.id == id) it.copy(nags = it.nags + 1) else it }) }
    fun open(now: Long = clock()): List<Reminder> = _all.value.filter { it.rang > 0 && now - it.rang < 86_400_000L }

    /** After a restart, an update or a clock change Android has forgotten them; one whose time passed meanwhile goes off now. */
    fun resync() = _all.value.filter { it.rang == 0L || it.again != Again.Once }.forEach(::set)

    private fun fire(id: Long) = PendingIntent.getBroadcast(c, id.hashCode(), Intent(c, ReminderReceiver::class.java).setAction(ReminderReceiver.RING + id).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun set(r: Reminder) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        runCatching { if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, fire(r.id)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, fire(r.id)) }
    }
    private fun cancel(id: Long) { runCatching { c.getSystemService(AlarmManager::class.java).cancel(fire(id)) }; hide(id) }
    private fun hide(id: Long) { runCatching { c.getSystemService(NotificationManager::class.java).cancel("remind", id.hashCode()) } }

    private fun put(list: List<Reminder>): Boolean = runCatching {
        val out = JSONArray(); list.forEach { out.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("again", it.again.name).put("rang", it.rang).put("nags", it.nags)) }
        file.parentFile?.mkdirs(); val tmp = File(file.path + ".tmp"); tmp.writeText(out.toString()); check(tmp.renameTo(file)); _all.value = list.sortedBy { it.at }
    }.isSuccess
    private fun load(): List<Reminder> = if (!file.exists()) emptyList() else runCatching {
        val a = JSONArray(file.readText()); (0 until a.length()).map { i -> a.getJSONObject(i).let { Reminder(it.getLong("id"), it.getString("text"), it.getLong("at"), runCatching { Again.valueOf(it.getString("again")) }.getOrDefault(Again.Once), it.optLong("rang"), it.optInt("nags")) } }.sortedBy { it.at }
        // One that can't be read is set aside, never overwritten.
    }.getOrElse { file.renameTo(File(file.path + ".unreadable-" + System.currentTimeMillis())); emptyList() }

    companion object {
        @Volatile private var one: Reminders? = null
        fun get(c: Context): Reminders = one?.takeIf { it.c === c.applicationContext } ?: synchronized(this) { one?.takeIf { it.c === c.applicationContext } ?: Reminders(c.applicationContext, File(c.applicationContext.filesDir, "reminders.json")).also { one = it } }
        /** One that just went off, for the helper's bubble. */
        val ringing = MutableStateFlow<Reminder?>(null)
        fun canNotify(c: Context) = c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val all = Reminders.get(context); val id = intent.getLongExtra("id", 0); val a = intent.action.orEmpty()
        when {
            a.startsWith(RING) -> all.rang(id)?.let { show(context, it); Reminders.ringing.value = it }
            a.startsWith(DONE) -> all.done(id)
            a.startsWith(LATER) -> all.later(id, intent.getIntExtra("min", 10))
            a == Intent.ACTION_BOOT_COMPLETED || a == Intent.ACTION_MY_PACKAGE_REPLACED || a == Intent.ACTION_TIME_CHANGED || a == Intent.ACTION_TIMEZONE_CHANGED -> all.resync()
        }
    }

    private fun show(c: Context, r: Reminder) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        fun act(what: String, min: Int = 0) = PendingIntent.getBroadcast(c, (what + min + r.id).hashCode(), Intent(c, ReminderReceiver::class.java).setAction(what + min + ":" + r.id).putExtra("id", r.id).putExtra("min", min), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(c, 71, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "orb"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun button(label: String, p: PendingIntent) = Notification.Action.Builder(null, label, p).build()
        val n = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(r.text).setContentText("You asked me to remind you").setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true)
            // What you wrote stays off the lock screen when you hide private things there.
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open)
            .addAction(button("Done", act(DONE))).addAction(button("In 10 min", act(LATER, 10))).addAction(button("In an hour", act(LATER, 60))).build()
        runCatching { nm.notify("remind", r.id.hashCode(), n) }
    }

    companion object { const val RING = "app.ultimate.remind.RING:"; const val DONE = "app.ultimate.remind.DONE:"; const val LATER = "app.ultimate.remind.LATER:"; const val CHANNEL = "reminders" }
}

package app.ultimate.shift

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.schedule.ScheduleMath
import app.ultimate.schedule.ScheduleReader
import app.ultimate.schedule.ScheduleSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as Work
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Your shifts, in one file in the app's own storage. */
class Shifts internal constructor(private val c: Context, private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val prefs = c.getSharedPreferences("shift", Context.MODE_PRIVATE)
    private val _now = MutableStateFlow<Shift?>(null); val now: StateFlow<Shift?> = _now
    private val _past = MutableStateFlow<List<Shift>>(emptyList()); val past: StateFlow<List<Shift>> = _past
    private val _jobs = MutableStateFlow(loadJobs()); val jobs: StateFlow<List<Job>> = _jobs
    init { load() }
    private var known: Pair<Int, Map<String, Float>>? = null
    /** Your own pace on each job, worked out again when a shift is added. */
    fun learned(): Map<String, Float> = known?.takeIf { it.first == _past.value.size }?.second ?: ShiftMath.learned(_past.value.take(40), clock()).also { known = _past.value.size to it }

    /** Off until you switch it on or start a shift yourself. */
    var noticing: Boolean get() = prefs.getBoolean("notice", false); set(v) = prefs.edit().putBoolean("notice", v).apply()
    /** What an hour pays, for "so far"; 0 is not said. */
    var rate: Float get() = prefs.getFloat("rate", 0f); set(v) = prefs.edit().putFloat("rate", v.coerceIn(0f, 10_000f)).apply()
    /** Where work is, as you marked it. */
    var place: Pair<Double, Double>? get() = prefs.getString("place", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        set(v) = prefs.edit().apply { if (v == null) remove("place") else putString("place", "${v.first},${v.second}") }.apply()
    /** Asks at the top of each hour what it is for. */
    var hourly: Boolean get() = prefs.getBoolean("hourly", true); set(v) = prefs.edit().putBoolean("hourly", v).apply()
    /** The hours you usually work, for days your calendar says nothing. */
    var usual: Usual? get() = prefs.getString("usual", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size >= 2 }?.let { Usual(it[0], it[1], it.drop(2).toSet()) }
        set(v) = prefs.edit().apply { if (v == null) remove("usual") else putString("usual", (listOf(v.from, v.to) + v.days.sorted()).joinToString(",")) }.apply()
    private fun usualEnd(at: Long) = usual?.around(at, ZoneId.systemDefault())?.takeIf { at >= it.first - 60 * ShiftMath.MIN }?.second
    var declined: String? get() = prefs.getString("declined", null); set(v) = prefs.edit().putString("declined", v).apply()

    @Synchronized fun begin(at: Long = clock(), until: Long? = null): Shift = _now.value ?: Shift(at, until = until ?: usualEnd(at)).also { set(it) }
    @Synchronized fun finish(at: Long = clock()): Shift? {
        val s = _now.value ?: return null; val e = at.coerceIn(s.start, maxOf(s.start, clock())); val n = ((e - s.start + ShiftMath.MIN - 1) / ShiftMath.MIN).toInt()
        val done = s.copy(end = e, minutes = s.minutes.take(n), turns = s.turns.filter { it.from < e }, said = emptySet())
        // One started by mistake isn't kept.
        if (e - s.start >= 5 * ShiftMath.MIN) _past.value = (listOf(done) + _past.value).take(250)
        _now.value = null; save(); return done
    }
    @Synchronized fun change(f: (Shift) -> Shift) { _now.value?.let { s -> val n = f(s); if (n != s) set(n) } }
    /** Saying it once also answers for this hour. */
    fun on(job: String, at: Long = clock()) = change { s -> val h = Hours.of(clock()); ShiftMath.on(s, job, at).let { if (job.equals(Job.BREAK, true) || h in s.plan) it else it.copy(plan = it.plan + (h to job)) } }
    fun hour(h: Long, job: String) = change { Hours.set(it, h, job, clock()) }
    @Synchronized fun remove(s: Shift) { _past.value = _past.value.filter { it.start != s.start }; known = null; save() }
    @Synchronized fun restore(s: Shift) { if (_past.value.none { it.start == s.start }) { _past.value = (_past.value + s).sortedByDescending { it.start }; known = null; save() } }
    @Synchronized fun addJob(name: String): Job? { val n = name.trim().replace('\n', ' ').take(24); if (n.isEmpty()) return null; Job.match(n, _jobs.value)?.let { return it }
        return Job(n.replaceFirstChar { it.uppercase() }).also { j -> _jobs.value = _jobs.value.filter { !it.rest } + j + _jobs.value.filter { it.rest }; saveJobs() } }
    @Synchronized fun removeJob(j: Job) { _jobs.value = _jobs.value - j; saveJobs() }

    private fun set(s: Shift) { _now.value = s; save() }
    private fun saveJobs() = prefs.edit().putString("jobs", JSONArray().apply { _jobs.value.forEach { put(JSONObject().put("n", it.name).put("p", it.pace.toDouble())) } }.toString()).apply()
    private fun loadJobs(): List<Job> = runCatching { JSONArray(prefs.getString("jobs", null)!!).let { a -> List(a.length()) { a.getJSONObject(it).let { o -> Job(o.getString("n"), o.getDouble("p").toFloat()) } } } }.getOrDefault(Job.STARTERS)

    private fun json(s: Shift) = JSONObject().put("start", s.start).apply { s.end?.let { put("end", it) }; s.until?.let { put("until", it) } }.put("asked", s.askedAt).put("plan", JSONObject().apply { s.plan.forEach { (k, v) -> put("$k", v) } }).put("said", JSONArray(s.said.toList())).put("min", JSONArray(s.minutes)).put("turns", JSONArray().apply { s.turns.forEach { put(JSONObject().put("at", it.from).apply { if (it.job != null) put("job", it.job) }) } })
    private fun shift(o: JSONObject): Shift { val m = o.getJSONArray("min"); val t = o.getJSONArray("turns"); val k = o.getJSONArray("said")
        return Shift(o.getLong("start"), if (o.has("end")) o.getLong("end") else null, if (o.has("until")) o.getLong("until") else null, List(t.length()) { t.getJSONObject(it).let { x -> Turn(x.getLong("at"), if (x.has("job")) x.getString("job") else null) } }, List(m.length()) { m.getInt(it) }, List(k.length()) { k.getString(it) }.toSet(), o.optLong("asked"), o.optJSONObject("plan")?.let { p -> p.keys().asSequence().associate { it.toLong() to p.getString(it) } }.orEmpty()) }
    private fun save() { runCatching { val o = JSONObject().put("past", JSONArray().apply { _past.value.forEach { put(json(it)) } }); _now.value?.let { o.put("now", json(it)) }
        file.parentFile?.mkdirs(); val tmp = File(file.path + ".tmp"); tmp.writeText(o.toString()); check(tmp.renameTo(file)) } }
    private fun load() { if (!file.exists()) return
        // One that can't be read is set aside, never overwritten.
        runCatching { val o = JSONObject(file.readText()); val a = o.getJSONArray("past"); _past.value = List(a.length()) { shift(a.getJSONObject(it)) }; _now.value = o.optJSONObject("now")?.let(::shift) }.onFailure { file.renameTo(File(file.path + ".unreadable-" + System.currentTimeMillis())) } }

    /** Does what a button said, from the helper's bubble or a notification. Returns what to say back, or null for nothing. */
    fun act(arg: String): String? {
        val p = arg.split('|', limit = 3); val t = clock()
        return when (p[0]) {
            "job" -> { val at = p.getOrNull(1)?.toLongOrNull() ?: t; val name = p.getOrNull(2) ?: return null; if (_now.value == null) begin(t); on(name, if (at <= 0) t else at)
                if (name.equals(Job.BREAK, true)) "Enjoy your break!" else "$name, got it" }
            "hour" -> { val h = p.getOrNull(1)?.toLongOrNull() ?: return null; val name = p.getOrNull(2).orEmpty(); if (_now.value == null) return null; hour(h, name)
                if (name.isBlank()) "Nothing this hour. Nice!" else "$name till ${ScheduleMath.time(h + Hours.H, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(c))}, got it" }
            "begin" -> { begin(p.getOrNull(1)?.toLongOrNull() ?: t, p.getOrNull(2)?.toLongOrNull()); "Have a good shift! Tell me what you're on" }
            "end" -> { val before = _past.value; val d = finish(p.getOrNull(1)?.toLongOrNull() ?: t) ?: return null; "Done! " + ShiftTalk.recap(d, before, ShiftMath.milesHere()) }
            "notday" -> { declined = LocalDate.now().toString(); _now.value?.let { if (t - it.start < 60 * ShiftMath.MIN) { _now.value = null; save() } }; "Okay, enjoy your day" }
            "over" -> { change { it.copy(said = it.said + "over") }; "Okay, still counting" }
            else -> null
        }
    }

    companion object {
        @Volatile private var one: Shifts? = null
        fun get(c: Context): Shifts = one?.takeIf { it.c === c.applicationContext } ?: synchronized(this) { one?.takeIf { it.c === c.applicationContext } ?: Shifts(c.applicationContext, File(c.applicationContext.filesDir, "shifts.json")).also { one = it } }
    }
}

/**
 * Counts your steps at work and speaks up. The step counter is a chip that counts on its own: during a shift it reports every few minutes, also with
 * the phone in your pocket. Outside a shift nothing is counted, and it only looks (once a minute while the phone is awake) if you switched noticing on.
 */
@SuppressLint("StaticFieldLeak") // Only ever the application.
object ShiftKeeper {
    /** For the helper's bubble. With nobody there to show it, it is a notification. */
    val say = MutableSharedFlow<Remark>(extraBufferCapacity = 4)
    private var c: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loop: Work? = null
    private var last: Pair<Long, Long>? = null
    private var here: Boolean? = null; private var awaySince: Long? = null; private var looked = 0L; private var drawn = ""

    fun start(app: Context) {
        val x = app.applicationContext; if (c === x) return
        c = x; val s = Shifts.get(x)
        scope.launch { s.now.collect { n -> if (n != null) listen(x) else rest(x); if (n?.start != felt) { felt = n?.start; FeelService.follow(x) }; wake(); card(x, n) } }
        scope.launch { s.now.map { it?.start }.distinctUntilChanged().collect { ring(x) } }
    }
    /** After a switch or a button. */
    fun wake() {
        val x = c ?: return; val s = Shifts.get(x); ring(x)
        if (s.now.value == null && !s.noticing) { loop?.cancel(); loop = null; return }
        if (loop?.isActive != true) loop = scope.launch { while (true) { runCatching { look(x) }; delay(60_000) } }
    }

    /** An alarm for the top of the next hour, or the start of your next shift, so it comes on time with the phone asleep in your pocket. */
    private fun ring(x: Context) {
        val s = Shifts.get(x); val now = System.currentTimeMillis(); val z = ZoneId.systemDefault(); val am = x.getSystemService(AlarmManager::class.java) ?: return
        val at = if (s.now.value != null) Hours.of(now, z) + Hours.H else if (s.noticing) s.usual?.next(now, z) else null
        val p = press(x, "tick"); if (at == null || s.now.value != null && !s.hourly) { rung = 0; runCatching { am.cancel(p) }; return }
        if (at == rung) return; rung = at
        runCatching { if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 2_000, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 2_000, p) }
    }
    private var rung = 0L
    private var felt: Long? = null
    internal fun tick(app: Context, done: () -> Unit) { start(app); rung = 0; scope.launch { try { kotlinx.coroutines.withTimeoutOrNull(9_000) { runCatching { /* The hour first: finding out where you are can take longer than Android waits for us. */ if (here != false) consider(c!!); look(c!!) } } } finally { wake(); done() } } }

    // ---- steps

    private var hearing = false
    private val steps = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) { c?.let { took(it, e.values[0].toLong(), System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - e.timestamp).coerceAtLeast(0) / 1_000_000) } }
        override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    }
    fun mayCount(c: Context) = c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    fun canCount(c: Context) = c.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    /** Again after the permission was given. */
    fun listen(x: Context) {
        if (hearing || !mayCount(x)) return
        val sm = x.getSystemService(SensorManager::class.java)
        // The kind that may wake the phone, but only once in five minutes, so a question can come while it's in your pocket.
        val s = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER, true) ?: sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        last = null; hearing = sm.registerListener(steps, s, SensorManager.SENSOR_DELAY_NORMAL, 5 * 60_000_000)
    }
    private fun rest(x: Context) { if (hearing) { hearing = false; x.getSystemService(SensorManager::class.java).unregisterListener(steps) }; last = null }

    /** The counter stood at [total] at [at]. It only ever goes up, and starts at 0 again when the phone does. */
    internal fun took(x: Context, total: Long, at: Long) {
        val shifts = Shifts.get(x); val was = last; last = total to at; val p = x.getSharedPreferences("shift", Context.MODE_PRIVATE)
        // The first word after the app was closed: what was walked meanwhile counts too, if the phone wasn't restarted.
        val from = was ?: p.getLong("total", -1).takeIf { it in 0..total }?.let { it to p.getLong("totalAt", at) }?.takeIf { (_, t) -> (shifts.now.value?.start ?: at) <= t }
        p.edit().putLong("total", total).putLong("totalAt", at).apply()
        if (from == null || at < from.second) return
        val n = if (total >= from.first) total - from.first else total
        if (n > 0) shifts.change { ShiftMath.add(it, from.second, at, n.toInt().coerceAtMost(200_000)) }
        consider(x)
    }

    // ---- the minute

    private suspend fun look(x: Context) {
        val s = Shifts.get(x); val now = System.currentTimeMillis()
        if (s.place != null && now - looked > 5 * ShiftMath.MIN) { looked = now; val at = whereAmI(x); here = if (at == null) null else near(at, s.place!!); awaySince = if (here == false) awaySince ?: now else null }
        val w = withContext(Dispatchers.IO) { runCatching { val r = ScheduleSettings.rule(x); ScheduleReader.events(x, now).orEmpty().filter { !it.allDay && ScheduleMath.isWork(it, r) && now in it.startMs - 30 * ShiftMath.MIN..it.endMs } .minByOrNull { it.startMs } }.getOrNull() }
        // Your calendar first, your usual hours when it says nothing.
        val due = w?.let { it.startMs to it.endMs } ?: s.usual?.around(now, ZoneId.systemDefault())
        val cur = s.now.value
        when (ShiftSensing.decide(now, cur, here, awaySince, due?.first, due?.second, s.declined == LocalDate.now().toString() || !s.noticing || !fresh(s, now))) {
            ShiftSensing.Do.Begin -> { s.begin(now, due?.second); tell(x, Remark("begun", "You're at work, so I started your shift. What are you on?", s.jobs.value.filter { !it.rest }.take(2).map { it.name to ShiftTalk.job(it, 0) } + ("Not working" to "notday"), true)) }
            ShiftSensing.Do.AskBegin -> if (s.asked != LocalDate.now().toString()) { s.asked = LocalDate.now().toString(); tell(x, Remark("begin?", "At work? I can count your shift.", listOf("Start it" to "begin|$now|${due?.second ?: ""}", "Not today" to "notday"), true)) }
            ShiftSensing.Do.End -> { val before = s.past.value; val at = (if (cur != null && now - cur.start > ShiftMath.LONGEST) cur.until ?: (cur.start + cur.minutes.indexOfLast { it > 0 }.coerceAtLeast(0) * ShiftMath.MIN) else awaySince) ?: now; s.finish(at)?.let { d -> tell(x, Remark("recap", "Shift done! " + ShiftTalk.recap(d, before, ShiftMath.milesHere()))) } }
            ShiftSensing.Do.AskEnd -> { s.change { it.copy(said = it.said + "over") }; tell(x, Remark("over?", "Your shift was over at ${ScheduleMath.time(cur!!.until!!, java.time.ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(x))}. All done?", listOf("I'm done" to "end|${cur.until}", "Still here" to "over"), true)) }
            null -> consider(x)
        }
        s.now.value?.let { card(x, it) }
    }
    /** Not again right after a shift just ended. */
    private fun fresh(s: Shifts, now: Long) = now - (s.past.value.firstOrNull()?.end ?: 0) > 2 * 60 * ShiftMath.MIN
    private var Shifts.asked: String? get() = c?.getSharedPreferences("shift", Context.MODE_PRIVATE)?.getString("asked", null); set(v) { c?.getSharedPreferences("shift", Context.MODE_PRIVATE)?.edit()?.putString("asked", v)?.apply() }

    private fun consider(x: Context) {
        val s = Shifts.get(x); val cur = s.now.value ?: return; val now = System.currentTimeMillis()
        // Nobody answers a bubble at the wheel.
        if (app.ultimate.drive.DriveSignal.car.value != null) return
        if (s.hourly) { val z = ZoneId.systemDefault(); s.change { Hours.turn(it, now, z) }
            Hours.ask(s.now.value ?: return, now, s.jobs.value, z, android.text.format.DateFormat.is24HourFormat(x))?.let { r -> s.change { it.copy(said = it.said + r.key, askedAt = now) }; tell(x, r, HOUR); return } }
        val r = ShiftTalk.pick(s.now.value ?: return, now, s.jobs.value, s.learned(), ShiftMath.milesHere(), s.hourly && Hours.of(now) in cur.plan) ?: return
        s.change { it.copy(said = it.said + r.key, askedAt = if (r.asks) now else it.askedAt) }; tell(x, r)
    }

    // ---- where

    fun mayPlace(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun mayAlways(c: Context) = mayPlace(c) && (Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)
    internal fun near(l: Location, p: Pair<Double, Double>): Boolean? { val d = FloatArray(1); Location.distanceBetween(l.latitude, l.longitude, p.first, p.second, d); return if (d[0] <= 250) true else if (d[0] - l.accuracy > 350) false else null }
    /** One rough look, mostly Wi-Fi and cell towers. Null when Android won't say. */
    @SuppressLint("MissingPermission")
    suspend fun whereAmI(x: Context): Location? {
        if (!mayPlace(x)) return null; val lm = x.getSystemService(LocationManager::class.java)
        val by = listOfNotNull(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        if (Build.VERSION.SDK_INT < 30) return runCatching { lm.getLastKnownLocation(by) }.getOrNull()?.takeIf { System.currentTimeMillis() - it.time < 10 * ShiftMath.MIN }
        return kotlinx.coroutines.withTimeoutOrNull(20_000) { kotlinx.coroutines.suspendCancellableCoroutine { k -> val stop = android.os.CancellationSignal(); k.invokeOnCancellation { stop.cancel() }
            runCatching { lm.getCurrentLocation(by, stop, x.mainExecutor) { l -> if (k.isActive) k.resumeWith(Result.success(l)) } }.onFailure { if (k.isActive) k.resumeWith(Result.success(null)) } } }
    }

    // ---- saying it

    private const val HOUR = "work-hour"; private const val ASKS = "work"; private const val CARD = "work-card"
    private fun tell(x: Context, r: Remark, channel: String = ASKS) {
        val open = x.getSystemService(PowerManager::class.java).isInteractive && !x.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (open && say.subscriptionCount.value > 0 && say.tryEmit(r)) return
        val nm = x.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(if (channel == HOUR) NotificationChannel(HOUR, "Every hour at work", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "A short buzz, no sound"; setSound(null, null); enableVibration(true); vibrationPattern = longArrayOf(0, 60) } else NotificationChannel(ASKS, "At work", NotificationManager.IMPORTANCE_DEFAULT))
        val b = Notification.Builder(x, channel).setSmallIcon(R.drawable.ic_stat).setContentTitle(r.text).setStyle(Notification.BigTextStyle().bigText("")).setAutoCancel(true).setTimeoutAfter(30 * ShiftMath.MIN).setContentIntent(page(x))
        r.choices.take(3).forEach { (l, a) -> b.addAction(Notification.Action.Builder(null, l, press(x, a)).build()) }
        runCatching { nm.notify(channel, 1, b.build()) }
    }
    private fun page(x: Context) = PendingIntent.getActivity(x, 72, Intent(x, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "shift"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun press(x: Context, a: String) = PendingIntent.getBroadcast(x, a.hashCode(), Intent(x, ShiftReceiver::class.java).setAction("app.ultimate.shift:$a").putExtra("act", a), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun quiet(x: Context) { runCatching { x.getSystemService(NotificationManager::class.java).let { it.cancel(ASKS, 1); it.cancel(HOUR, 1) } } }

    /** The shift in the notification shade and on the lock screen, with the other jobs one tap away. */
    private fun card(x: Context, s: Shift?) {
        val nm = x.getSystemService(NotificationManager::class.java); if (s == null) { drawn = ""; runCatching { nm.cancel(CARD, 1) }; return }
        val now = System.currentTimeMillis(); val title = "${s.job ?: "At work"} \u00b7 ${ShiftMath.num(s.steps)} steps"; val text = ShiftMath.time(s.lasted(now)) + " in" + (s.until?.takeIf { it > now }?.let { ", ${ShiftMath.time(it - now)} to go" } ?: "")
        if (drawn == title + text) return; drawn = title + text
        nm.createNotificationChannel(NotificationChannel(CARD, "Your shift", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(x, CARD).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setContentIntent(page(x))
        Shifts.get(x).jobs.value.filter { !it.name.equals(s.job, true) }.sortedByDescending { it.rest }.take(3).forEach { b.addAction(Notification.Action.Builder(null, it.name, press(x, ShiftTalk.job(it, 0))).build()) }
        runCatching { nm.notify(CARD, 1, b.build()) }
    }
}

class ShiftReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.getStringExtra("act") == "tick") { val r = goAsync(); return ShiftKeeper.tick(c) { r?.finish() } }; val said = i.getStringExtra("act")?.let { Shifts.get(c).act(it) }; ShiftKeeper.quiet(c); ShiftKeeper.wake(); if (said != null) runCatching { android.widget.Toast.makeText(c, said, android.widget.Toast.LENGTH_LONG).show() } }
}

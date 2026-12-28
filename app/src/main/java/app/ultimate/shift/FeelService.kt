package app.ultimate.shift

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import app.ultimate.MainActivity
import app.ultimate.R
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What was taught and what was felt, in the app's own storage. The newest [KEEP] shifts are kept. */
class FeelStore internal constructor(private val dir: File) {
    data class State(val lessons: Map<String, List<Look>> = emptyMap(), /** What is being taught, and when it ends; before [from] you are putting the phone away. */ val teaching: String? = null, val from: Long = 0, val to: Long = 0, val said: String? = null, val feeling: Boolean = false, val version: Int = 0)
    private val book = File(dir, "lessons.txt")
    private val _state = MutableStateFlow(State(lessons = runCatching { if (book.exists()) FeelText.read(book.readText()) else emptyMap() }.getOrDefault(emptyMap()))); val state: StateFlow<State> = _state
    internal fun set(f: (State) -> State) = _state.update(f)
    /** Another lesson in the same thing adds to the last ones, up to five minutes of it. */
    @Synchronized fun learn(name: String, l: List<Look>) = keep(_state.value.lessons.let { it + (name to (it[name].orEmpty() + l).takeLast(150)) })
    @Synchronized fun forget(name: String) = keep(_state.value.lessons - name)
    private fun keep(m: Map<String, List<Look>>) { dir.mkdirs(); val tmp = File(dir, "lessons.tmp"); tmp.writeText(FeelText.write(m)); tmp.renameTo(book); _state.update { it.copy(lessons = m) } }
    private fun day(start: Long) = File(dir, "shift-$start.txt")
    @Synchronized fun add(start: Long, l: List<Look>) { if (l.isEmpty()) return; dir.mkdirs(); day(start).appendText(l.joinToString("") { FeelText.line(it) + "\n" }); dir.listFiles { f -> f.name.startsWith("shift-") }?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }; _state.update { it.copy(version = it.version + 1) } }
    fun looks(start: Long): List<Look> = runCatching { day(start).useLines { s -> s.mapNotNull(FeelText::look).toList() } }.getOrDefault(emptyList())
    @Synchronized fun remove(start: Long) { day(start).delete(); _state.update { it.copy(version = it.version + 1) } }
    companion object { const val KEEP = 30; @Volatile private var one: FeelStore? = null; fun get(c: Context): FeelStore = one ?: synchronized(this) { one ?: FeelStore(File(c.applicationContext.filesDir, "feel")).also { one = it } } }
}

/**
 * Feels a lesson or a shift. Only with your switch or your tap, and always with its notification. The sensors keep their readings and wake the
 * phone every 20 seconds, where the phone has sensors that can; elsewhere the phone is kept awake for as long as it feels.
 */
class FeelService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); private val thread = HandlerThread("feel"); private var weave = Weave(); private var lock: PowerManager.WakeLock? = null; private var on = false; private var lesson: ArrayList<Look>? = null; private var from = 0L
    private val store by lazy { FeelStore.get(this) }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("feel", "Feeling your work", NotificationManager.IMPORTANCE_LOW)); val teach = i?.getStringExtra("teach")
        val n = note(teach); runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(7411, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7411, n) }.onFailure { stopSelf(); return START_NOT_STICKY }
        if (i?.action == "stop") { wanted(this, false); stopSelf(); return START_NOT_STICKY }
        if (teach != null) teach(teach) else if (shift() == null) { stopSelf(); return START_NOT_STICKY }
        feel(); return if (teach == null) START_STICKY else START_NOT_STICKY
    }
    private fun shift() = if (wanted(this)) Shifts.get(this).now.value else null
    private fun note(teach: String?): Notification { val open = PendingIntent.getActivity(this, 73, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "shift"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "feel").setSmallIcon(R.drawable.ic_stat).setContentTitle(if (teach != null) "Learning: $teach" else "Feeling your shift").setContentText(if (teach != null) "Phone in your pocket. It buzzes when it's done." else "Motion only, kept on this phone").setOngoing(true).setContentIntent(open)
            .apply { if (teach == null) addAction(Notification.Action.Builder(null, "Stop", PendingIntent.getService(this@FeelService, 74, Intent(this@FeelService, FeelService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)).build()) }.build() }

    @SuppressLint("WakelockTimeout")
    private fun feel() { if (on) return; val sm = getSystemService(SensorManager::class.java); if (!thread.isAlive) thread.start(); val h = Handler(thread.looper)
        val push = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); val turn = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE, true) ?: sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (push == null) { store.set { it.copy(teaching = null, said = "This phone has no motion sensor.") }; stopSelf(); return }
        weave = Weave(turn != null); val room = push.fifoMaxEventCount > 25 * Feel.RATE; val wakes = push.isWakeUpSensor && turn?.isWakeUpSensor != false && room
        // A lesson is short and wants its end on time.
        if (!wakes || lesson != null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultimate:feel").apply { setReferenceCounted(false); acquire(ShiftMath.LONGEST) }
        val late = if (lesson != null) 0 else if (room) 20_000_000 else 0; on = sm.registerListener(this, push, 1_000_000 / Feel.RATE, late, h); turn?.let { sm.registerListener(this, it, 1_000_000 / Feel.RATE, late, h) }
        store.set { it.copy(feeling = on) }
        if (lesson == null) scope.launch { Shifts.get(this@FeelService).now.collect { if (it == null && lesson == null) stopSelf() } } }

    override fun onSensorChanged(e: SensorEvent) { if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) weave.push(e.timestamp, e.values.copyOf(3)) else weave.turn(e.timestamp, e.values.copyOf(3)); if (++seen % 100 == 0) take() }
    private var seen = 0
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
    private fun take() { val off = System.currentTimeMillis() * 1_000_000 - SystemClock.elapsedRealtimeNanos(); val l = weave.take { (it + off) / 1_000_000 }; if (l.isEmpty()) return
        val now = lesson; if (now != null) synchronized(now) { now += l.filter { it.at >= from } } else shift()?.let { s -> store.add(s.start, l.filter { it.at >= s.start }) } }

    private fun teach(name: String) { if (lesson != null) return; val going = on; val l = ArrayList<Look>(); from = System.currentTimeMillis() + AWAY * 1000; val to = from + LESSON * 1000; if (going) quit(); lesson = l; store.set { it.copy(teaching = name, from = from, to = to, said = null) }
        scope.launch { delay(from - System.currentTimeMillis()); buzz(120); delay(to - System.currentTimeMillis()); val got = synchronized(l) { l.toList() }; lesson = null
            // Taken out of the pocket at the end: that isn't part of it.
            val good = got.dropLast(1); if (store.state.value.teaching != name) return@launch
            if (good.size >= 20) { store.learn(name, good); store.set { it.copy(teaching = null, said = "Got it. I know what ${name.lowercase()} feels like.") }; app.ultimate.orb.Fresh.did(this@FeelService, "feel") } else store.set { it.copy(teaching = null, said = "Too little came from the motion sensor. Try once more.") }
            buzz(400); quit(); if (shift() != null) feel() else stopSelf() } }
    private fun buzz(ms: Long) { runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } }
    private fun quit() { if (on) { on = false; getSystemService(SensorManager::class.java).unregisterListener(this) }; lock?.let { if (it.isHeld) it.release() }; lock = null }
    override fun onDestroy() { quit(); scope.cancel(); thread.quitSafely(); store.set { it.copy(feeling = false, teaching = null) }; super.onDestroy() }

    companion object {
        /** Seconds to put the phone away, and seconds of a lesson. */ const val AWAY = 8L; const val LESSON = 60L
        private fun prefs(c: Context) = c.getSharedPreferences("shift", Context.MODE_PRIVATE)
        /** Off until you switch it on. */
        fun wanted(c: Context) = prefs(c).getBoolean("feel", false)
        fun wanted(c: Context, v: Boolean) { prefs(c).edit().putBoolean("feel", v).apply(); if (v) follow(c) else c.stopService(Intent(c, FeelService::class.java)) }
        /** Starts it when a shift is running. Android may refuse that while the app is closed; then it begins when you next open it. */
        fun follow(c: Context) { if (wanted(c) && Shifts.get(c).now.value != null) runCatching { c.startForegroundService(Intent(c, FeelService::class.java)) } }
        fun teach(c: Context, name: String) { runCatching { c.startForegroundService(Intent(c, FeelService::class.java).putExtra("teach", name)) } }
        fun stopTeaching(c: Context) { FeelStore.get(c).set { it.copy(teaching = null) }; c.stopService(Intent(c, FeelService::class.java)); follow(c) }
    }
}

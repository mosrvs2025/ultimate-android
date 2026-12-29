package app.ultimate.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import app.ultimate.air.Finger
import app.ultimate.air.Knocks
import app.ultimate.air.TapModel
import app.ultimate.air.TapTwice
import app.ultimate.air.TapWire
import app.ultimate.air.WristFeel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** Feels knocks at the wrist, as fast as this watch's sensors go, on a thread of its own. [out] is called on the main thread. */
class TapSense(private val c: Context, private val out: (at: Long, x: FloatArray, rate: Float) -> Unit) : SensorEventListener {
    private val main = Handler(Looper.getMainLooper()); private var thread: HandlerThread? = null
    private var knocks = Knocks(1_200); private val turn = FloatArray(3)
    /** Sensor time to the clock on the wall, once, so the time between two knocks is exact. */
    private var wall = 0L

    /** False when this watch can't feel it. */
    fun start(): Boolean {
        if (thread != null) return true; val sm = c.getSystemService(SensorManager::class.java) ?: return false
        val push = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: return false; val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return false
        knocks = Knocks(1_200); wall = System.currentTimeMillis() - SystemClock.elapsedRealtime(); val t = HandlerThread("taps").also { it.start(); thread = it }; val h = Handler(t.looper)
        val ok = sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_FASTEST, h) && sm.registerListener(this, push, SensorManager.SENSOR_DELAY_FASTEST, h); if (!ok) stop(); return ok
    }
    fun stop() { c.getSystemService(SensorManager::class.java)?.unregisterListener(this); thread?.quitSafely(); thread = null }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_GYROSCOPE) { e.values.copyInto(turn, 0, 0, 3); return }
        val k = knocks.feed(WristFeel(e.timestamp / 1_000_000 + wall, turn[0], turn[1], turn[2], e.values[0], e.values[1], e.values[2])) ?: return
        val x = knocks.print(k.at) ?: return; val r = knocks.rate; main.post { if (thread != null) out(k.at, x, r) }
    }
}

/**
 * Finger taps, once they were taught with the phone's camera: tap the same finger twice and the phone does what you chose. Off until you turn it on, with a
 * notification that has Stop. It feels only while this watch's own screen is lit, and only the finger's name is sent.
 */
class TapsService : Service() {
    private lateinit var link: PhoneLink; private var listening = false; private val twice = TapTwice()
    private val sense by lazy { TapSense(this) { at, x, _ -> val m = model.value?.takeIf { !teaching } ?: return@TapSense; twice.feed(m.which(x), at)?.let { f ->
        state.value = f.words; feel(this, VibrationEffect.EFFECT_CLICK); link.send(TapWire.did(f)) { ok -> if (!ok) state.value = "Your phone is out of reach" } } } }
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = follow(i.action == Intent.ACTION_SCREEN_ON) }
    private fun follow(lit: Boolean) { if (lit && !listening) { listening = sense.start(); if (!listening) state.value = "This watch can't feel taps" } else if (!lit && listening) { sense.stop(); listening = false; twice.feed(null, 0) } }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); link = PhoneLink(this); load(this); registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }) }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { set(this, false); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Finger taps", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 5, Intent(this, TapsService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Finger taps").setContentText("Feels for a double tap while this screen is lit.").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(ID, n) }.onFailure { stopSelf(); return START_NOT_STICKY }
        // Nothing taught: every knock would be felt for nothing.
        if (model.value == null) { stopSelf(); return START_NOT_STICKY }
        follow(getSystemService(PowerManager::class.java)?.isInteractive == true); return START_STICKY
    }
    override fun onDestroy() { runCatching { unregisterReceiver(screen) }; follow(false); super.onDestroy() }

    companion object {
        private const val CHANNEL = "taps"; private const val ID = 11; private const val STOP = "app.ultimate.wear.TAPS_STOP"
        /** The lesson is open: those taps are for learning. */
        @Volatile var teaching = false
        /** What was taught, once it was. */
        val model = MutableStateFlow<TapModel?>(null)
        /** What just happened, for the screen. */
        val state = MutableStateFlow<String?>(null)
        private fun file(c: Context) = File(c.filesDir, "taps.txt")
        fun load(c: Context) { if (model.value == null) model.value = runCatching { TapWire.readModel(file(c).readText()) }.getOrNull()?.takeIf { it.fingers.isNotEmpty() } }
        private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)
        fun on(c: Context) = prefs(c).getBoolean("taps", false)
        fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("taps", on).apply(); state.value = null; PhoneLink(c).send(if (on) TapWire.ON else TapWire.OFF); if (on) start(c) else c.stopService(Intent(c, TapsService::class.java)) }
        /** Android may refuse this for an app that isn't showing; opening the watch app starts it again. */
        fun start(c: Context) = runCatching { c.startForegroundService(Intent(c, TapsService::class.java)) }

        fun fromPhone(c: Context, text: String) {
            if (!text.startsWith("taps:")) return
            TapWire.readModel(text)?.let { m -> val some = m.fingers.isNotEmpty(); runCatching { if (some) file(c).writeText(text) else file(c).delete() }; model.value = m.takeIf { some }; if (!some && on(c)) set(c, false) else if (some && on(c)) start(c); if (some) PhoneLink(c).send("taps:got:${m.fingers.size}"); return }
            when (text) { TapWire.DONE -> feel(c, VibrationEffect.EFFECT_TICK); TapWire.LOCKED -> { state.value = "Turn on the switch in Watch, on your phone"; feel(c, VibrationEffect.EFFECT_HEAVY_CLICK) } }
        }
        internal fun feel(c: Context, effect: Int) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(effect)) } }
    }
}

/** For the lesson and the switch: what [saw] the phone's camera named last. */
internal object TapsTalk { fun title(saw: Finger?, felt: Boolean, able: Boolean) = when { !able -> "This watch can't feel taps"; saw != null -> saw.words; felt -> "I felt that"; else -> "Tap a table with one finger" } }

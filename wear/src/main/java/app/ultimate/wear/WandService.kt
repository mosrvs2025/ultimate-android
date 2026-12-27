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
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The magic wand: [Wand] fed by the watch's motion sensors. Off until you turn it on, and a notification with Stop shows while it is
 * on. It feels for a spell only while this watch's own screen is lit, which lifting your wrist does, so the phone's screen can be
 * off and the sensors rest the rest of the time. Only the spell's name is sent, never motion.
 */
class WandService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val wand = Wand()
    private var listening = false
    private lateinit var link: PhoneLink

    private val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) {
            // Readings can arrive late, after the watch slept: a move from a while ago is not for now.
            if (SystemClock.elapsedRealtimeNanos() - e.timestamp > 1_000_000_000L) return
            if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) { wand.accel(e.values[0]); return }
            when (val s = wand.gyro(e.values[0], e.values[1], e.values[2], e.timestamp / 1_000_000)) {
                null -> Unit
                Wand.Said.Awake -> { state.value = Shown("Ready: cast now", Step.Awake); feel(this@WandService, VibrationEffect.EFFECT_DOUBLE_CLICK); link.send("wand:awake") }
                Wand.Said.Faded -> { state.value = Shown("It went back to sleep", Step.Faded); link.send("wand:faded") }
                is Wand.Said.Did -> { state.value = Shown(s.spell.label, Step.Did, s.spell); feel(this@WandService, VibrationEffect.EFFECT_CLICK)
                    link.send("wand:${s.spell.key}") { ok -> if (!ok) state.value = Shown("Your phone is out of reach", Step.Trouble) } }
            }
        }
    }
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = follow(i.action == Intent.ACTION_SCREEN_ON) }

    private fun follow(lit: Boolean) {
        val sm = getSystemService(SensorManager::class.java) ?: return
        if (lit && !listening) {
            val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE); val push = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            if (gyro == null) { state.value = Shown("This watch has no turn sensor", Step.Trouble); return }
            listening = sm.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            push?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        } else if (!lit && listening) { sm.unregisterListener(listener); listening = false; wand.sleep() }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate(); link = PhoneLink(this)
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { set(this, false); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Magic wand", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 4, Intent(this, WandService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Magic wand")
            .setContentText("Feels for a spell while this screen is lit.").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(ID, n) }
            .onFailure { stopSelf(); return START_NOT_STICKY }
        val prefs = getSharedPreferences("watch", MODE_PRIVATE)
        wand.up = prefs.getInt("wave_up", if (prefs.getBoolean("right_wrist", false)) -1 else 1)
        follow(getSystemService(PowerManager::class.java)?.isInteractive == true)
        return START_STICKY
    }

    override fun onDestroy() { runCatching { unregisterReceiver(screen) }; handler.removeCallbacksAndMessages(null); follow(false); super.onDestroy() }

    enum class Step { Awake, Did, Faded, Trouble }
    data class Shown(val text: String, val step: Step, val spell: Wand.Spell? = null, val at: Long = System.currentTimeMillis())

    companion object {
        private const val CHANNEL = "wand"; private const val ID = 10; private const val STOP = "app.ultimate.wear.WAND_STOP"
        /** What just happened, for the screen. */
        val state = MutableStateFlow<Shown?>(null)
        fun on(c: Context) = c.getSharedPreferences("watch", MODE_PRIVATE).getBoolean("wand", false)
        fun set(c: Context, on: Boolean) {
            c.getSharedPreferences("watch", MODE_PRIVATE).edit().putBoolean("wand", on).apply(); state.value = null
            PhoneLink(c).send(if (on) "wand:on" else "wand:off")
            if (on) start(c) else c.stopService(Intent(c, WandService::class.java))
        }
        /** Android may refuse this for an app that isn't showing; opening the watch app starts it again. */
        fun start(c: Context) = runCatching { c.startForegroundService(Intent(c, WandService::class.java)) }

        /** The phone's answer to a spell: it worked, or why it didn't. */
        fun fromPhone(c: Context, text: String) {
            when (text) {
                "wand:done" -> feel(c, VibrationEffect.EFFECT_TICK)
                "wand:locked" -> { state.value = Shown("Turn on Watch controls the phone, in Watch on your phone", Step.Trouble); feel(c, VibrationEffect.EFFECT_HEAVY_CLICK) }
            }
        }
        private fun feel(c: Context, effect: Int) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(effect)) } }
    }
}

package app.ultimate.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * "Wave at Alfie": wave your watch hand and the helper on your phone waves back. Off until you turn it on, and a notification
 * with Stop shows while it is on. To spare the battery the sensor runs only while the phone says its screen is on and the
 * helper is out, and nothing keeps the watch awake for it: lifting your arm does. Only "you waved" is sent, never motion.
 */
class WaveService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val lease = WaveLease()
    private val wave = WristWave()
    private var listening = false
    private lateinit var link: PhoneLink
    private val prefs get() = getSharedPreferences("watch", MODE_PRIVATE)

    private val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) {
            val was = wave.learning
            if (!wave.feed(e.values[0], e.values[1], e.values[2], e.timestamp / 1_000_000)) return
            // Readings can arrive late, after the watch slept: a wave from a while ago is not for now.
            if (SystemClock.elapsedRealtimeNanos() - e.timestamp > 2_000_000_000L) return
            if (was) { prefs.edit().putInt("wave_up", wave.up).apply(); buzz(this@WaveService, VibrationEffect.EFFECT_CLICK) }
            seen.value = System.currentTimeMillis()
            link.send("wave:hi")
        }
    }
    private val check = Runnable { follow() }

    /** Starts or stops the sensor as the lease says, and looks again when it runs out. */
    private fun follow() {
        handler.removeCallbacks(check)
        val left = lease.left(SystemClock.elapsedRealtime()); val sm = getSystemService(SensorManager::class.java)
        if (left > 0 && !listening) sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { listening = sm.registerListener(listener, it, 40_000) }
        if (left == 0L) { if (listening) { sm?.unregisterListener(listener); listening = false }; wave.learning = false } else handler.postDelayed(check, left + 50)
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); link = PhoneLink(this); here = this }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { set(this, false); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Wave at Alfie", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 3, Intent(this, WaveService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Wave at Alfie")
            .setContentText("Looks for a wave while your phone's screen is on.").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(ID, n) }
            .onFailure { stopSelf(); return START_NOT_STICKY }
        wave.up = prefs.getInt("wave_up", if (prefs.getBoolean("right_wrist", false)) -1 else 1)
        if (intent?.getBooleanExtra(TRY, false) == true) { wave.learning = true; lease.tryOut(SystemClock.elapsedRealtime()) }
        link.send("wave:on"); follow()
        return START_STICKY
    }

    override fun onDestroy() {
        here = null; handler.removeCallbacksAndMessages(null)
        getSystemService(SensorManager::class.java)?.unregisterListener(listener); listening = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "wave"; private const val ID = 9; private const val STOP = "app.ultimate.wear.WAVE_STOP"; private const val TRY = "try"
        @Volatile private var here: WaveService? = null
        /** When the last wave was seen, for the screen. */
        val seen = MutableStateFlow(0L)
        fun on(c: Context) = c.getSharedPreferences("watch", MODE_PRIVATE).getBoolean("wave_hi", false)

        /** Turned on, it also looks for a first wave right away, whatever the phone is doing, so you can see that it works. */
        fun set(c: Context, on: Boolean) {
            c.getSharedPreferences("watch", MODE_PRIVATE).edit().putBoolean("wave_hi", on).apply()
            if (on) start(c, true) else { PhoneLink(c).send("wave:off"); c.stopService(Intent(c, WaveService::class.java)) }
        }
        /** Android may refuse this for an app that isn't showing; opening the watch app starts it again. */
        fun start(c: Context, tryIt: Boolean = false) = runCatching { c.startForegroundService(Intent(c, WaveService::class.java).putExtra(TRY, tryIt)) }

        /** What the phone says about waving. */
        fun fromPhone(c: Context, text: String) {
            if (!text.startsWith("wave:")) return
            if (text == "wave:back") { buzz(c, VibrationEffect.EFFECT_DOUBLE_CLICK); return }
            if (!on(c)) { if (text == "wave:listen") PhoneLink(c).send("wave:off"); return }
            here?.let { s -> s.handler.post { s.lease.hear(text, SystemClock.elapsedRealtime()); s.follow() } } ?: start(c)
        }
        private fun buzz(c: Context, effect: Int) { runCatching { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(effect)) } }
    }
}

/** After the watch restarts, carries on if it was left on. */
class WaveBoot : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action != Intent.ACTION_BOOT_COMPLETED) return; DrainLog.start(c); if (WaveService.on(c)) WaveService.start(c); if (WandService.on(c)) WandService.start(c); if (TapsService.on(c)) TapsService.start(c) } }

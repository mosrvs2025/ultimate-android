package app.ultimate.drive

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.*
import android.location.*
import android.os.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.io.OutputStream
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.sqrt

internal data class AmbientState(
    val active: Boolean = false, val status: String = "Ready", val stops: Int = 0,
    val repeats: Int = 0, val seconds: Long = 0, val gps: String = "",
    val history: List<String> = emptyList()
)

internal object AmbientLog {
    val state = mutableStateOf(AmbientState())
    private const val alias = "blueprint.ambient.v1"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    fun file(c: Context) = File(c.noBackupFilesDir,"ambient-v1.enc")
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    fun append(c: Context, line: String, fail: () -> Unit) {
        io.execute {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE,key())
                file(c).appendText(Base64.encodeToString(cipher.iv + cipher.doFinal(line.toByteArray()),Base64.NO_WRAP)+"\n")
            }.onFailure { main.post { fail() } }
        }
    }
    fun drain(done: () -> Unit) { io.execute { main.post { done() } } }
    fun restore(c: Context): List<Signal> {
        val atlas = Atlas()
        val k = key()
        file(c).forEachLine { line ->
            val bytes = Base64.decode(line,Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,k,GCMParameterSpec(128,bytes,0,12))
            JSONObject(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
                .optJSONArray("signals")?.let { atlas.read(it) }
        }
        return atlas.entries.values.toList()
    }
    fun export(c: Context, out: OutputStream) {
        val k = key()
        out.bufferedWriter().use { writer ->
            file(c).forEachLine { line ->
                val bytes = Base64.decode(line,Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE,k,GCMParameterSpec(128,bytes,0,12))
                writer.appendLine(String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8))
            }
        }
    }
}

class AmbientService : Service(), SensorEventListener, LocationListener {
    private val handler = Handler(Looper.getMainLooper())
    private val engine = AmbientFusion()
    private var started = 0L
    private var previous = 0L
    private var lux = -1.0
    private var near: Boolean? = null
    private var fix = -1L
    private var speed = -1f
    private var pressure = -1f
    private var radio: AmbientRadio? = null
    private var gps = false
    private var ending = false
    private var reason = "Session ended"
    private var lock: PowerManager.WakeLock? = null
    private val sensors by lazy { getSystemService(SensorManager::class.java)!! }
    private val locations by lazy { getSystemService(LocationManager::class.java)!! }
    override fun onBind(intent: Intent?) = null

    @SuppressLint("MissingPermission", "WakelockTimeout")
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if (intent?.action == "end") { end("Session ended"); return START_NOT_STICKY }
        if (intent?.action == "mark") {
            if (started != 0L && !ending) {
                val tag = intent.getStringExtra("tag") ?: "Moment"
                engine.events.add("User mark · $tag · ${SystemClock.elapsedRealtime()-started} ms")
            } else stopSelf()
            return START_NOT_STICKY
        }
        if (started != 0L || ending) return START_NOT_STICKY
        runCatching {
            check(!AmbientLog.file(this).exists())
            gps = intent?.getBooleanExtra("gps",false) == true &&
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val mapping = gps && intent?.getBooleanExtra("radio",false) == true
            val notifications = getSystemService(NotificationManager::class.java)!!
            notifications.createNotificationChannel(NotificationChannel("ambient","Blueprint sessions",NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this,0,Intent(this,AmbientService::class.java).setAction("end"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note = Notification.Builder(this,"ambient").setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("Blueprint is recording")
                .setContentText(if (mapping) "Signal map, motion and GPS" else if (gps) "Motion, environment and GPS" else "Motion and environment")
                .setOngoing(true).addAction(Notification.Action.Builder(null,"Stop",stop).build()).build()
            val type = (if (gps) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) or
                (if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            startForeground(7142,note,type)
            started = SystemClock.elapsedRealtime()
            previous = started
            RadioView.clear()
            if (mapping) radio = AmbientRadio(applicationContext,started).also { it.begin() }
            AmbientLog.state.value = AmbientState(true,"Learning motion")
            lock = getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Ultimate:Blueprint")
                .apply { acquire(12*3600_000L + 10000) }
            for (kind in listOf(Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_PRESSURE,Sensor.TYPE_LIGHT,Sensor.TYPE_PROXIMITY)) {
                sensors.getDefaultSensor(kind)?.let { sensors.registerListener(this,it,40_000) }
            }
            if (gps) runCatching { locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this) }
                .onFailure { gps = false }
            handler.postDelayed({ tick() },5000)
        }.onFailure { end("Could not start · check permissions and saved session") }
        return START_NOT_STICKY
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_PRESSURE -> pressure = e.values[0]
            Sensor.TYPE_LIGHT -> lux = e.values[0].toDouble()
            Sensor.TYPE_PROXIMITY -> near = e.values[0] < minOf(5f,e.sensor.maximumRange)
            Sensor.TYPE_ACCELEROMETER -> {
                val v = e.values
                engine.acceleration(e.timestamp/1000000,sqrt((v[0]*v[0]+v[1]*v[1]+v[2]*v[2]).toDouble()))
            }
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Legacy callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onLocationChanged(l: Location) {
        radio?.fix(l)
        val t = l.elapsedRealtimeNanos/1000000
        if (t < started || t <= fix || SystemClock.elapsedRealtime()-t !in 0L..3000L ||
            !l.hasAccuracy() || l.accuracy > 15 || !l.hasSpeed() ||
            !l.hasSpeedAccuracy() || l.speedAccuracyMetersPerSecond > 1 || !l.speed.isFinite()) return
        fix = t
        speed = l.speed
        engine.gps(t,l.speed.toDouble(),l.latitude,l.longitude)
    }

    private fun tick(final: Boolean = false) {
        if (ending && !final) return
        val now = SystemClock.elapsedRealtime()
        val screen = getSystemService(PowerManager::class.java)!!.isInteractive
        if (!final || now-previous >= 4000) engine.finish(lux,near,screen,now-previous)
        val seconds = (now-started)/1000
        val fresh = gps && fix >= 0 && now-fix <= 4000
        val label = when { !gps -> "GPS off"; fresh -> "GPS live"; else -> "Waiting for precise GPS" }
        val row = JSONObject().put("schema","ambient/1").put("utcMs",System.currentTimeMillis())
            .put("elapsedMs",now).put("windowMs",now-previous).put("screenOn",screen)
            .put("activity",engine.activity).put("events",JSONArray(engine.events))
            .put("stops",engine.stops).put("repeatStops",engine.repeats)
        if (fresh) row.put("speedMps",speed.toDouble()).put("fixAgeMs",now-fix)
        if (pressure > 0 && pressure.isFinite()) row.put("pressureHpa",pressure.toDouble())
        if (lux >= 0 && lux.isFinite()) row.put("lux",lux)
        near?.let { row.put("near",it) }
        if (now-previous >= 4000 && engine.spread >= 0) row.put("accelStdMps2",engine.spread).put("peaksPerMinute",engine.cadence)
        radio?.flush(row,now)
        AmbientLog.append(applicationContext,row.toString()) { end("Stopped · storage error") }
        val lines = engine.events.reversed().map { "%d:%02d  ·  %s".format(seconds/60,seconds%60,it) }
        AmbientLog.state.value = AmbientState(true,engine.activity,engine.stops,engine.repeats,seconds,label,
            (lines + AmbientLog.state.value.history).take(100))
        engine.events.clear()
        previous = now
        if (final) return
        if (seconds >= 43200) end("12 hour limit reached") else handler.postDelayed({ tick() },5000)
    }
    private fun end(message: String) {
        if (ending) return
        ending = true
        reason = message
        stopSelf()
    }
    override fun onDestroy() {
        ending = true
        handler.removeCallbacksAndMessages(null)
        if (started != 0L && reason == "Session ended" && (radio != null || engine.events.isNotEmpty() || SystemClock.elapsedRealtime()-previous >= 1000)) tick(true)
        radio?.close()
        sensors.unregisterListener(this)
        runCatching { locations.removeUpdates(this) }
        lock?.let { if (it.isHeld) it.release() }
        AmbientLog.drain {
            AmbientLog.state.value = AmbientLog.state.value.copy(active=false,status=reason,gps="")
        }
        super.onDestroy()
    }
}

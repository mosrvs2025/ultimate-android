package app.ultimate.drive

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.*
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.ultimate.R
import kotlinx.coroutines.flow.MutableStateFlow

/** Both services use the main looper. The final owner saves exactly one report. */
internal object TripOwners {
    private var shared: SharedTrip? = null
    // Both services deliver fixes on the main looper. One cache and one timer survive camera handoffs.
    var radio = RoadRadio()
        private set
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var reader: Runnable? = null
    private val locked = listOf("WPA", "WEP", "RSN", "SAE", "EAP", "OWE", "PSK")

    fun join(context: Context, camera: Boolean): SharedTrip {
        val session = shared ?: SharedTrip(System.currentTimeMillis()).also { shared=it; ReviewLog.start(context) }
        if (reader == null) {
            val app = context.applicationContext
            radio = RoadRadio()
            reader = object : Runnable {
                @SuppressLint("MissingPermission")
                @Suppress("DEPRECATION")
                override fun run() {
                    if (shared !== session) return
                    runCatching {
                        val wifi = app.getSystemService(android.net.wifi.WifiManager::class.java) ?: return@runCatching
                        val now = SystemClock.elapsedRealtime()
                        val wall = System.currentTimeMillis()
                        wifi.scanResults.forEach { r ->
                            val age = now - r.timestamp / 1000
                            val at = wall - age
                            if (age in 0L until 12_000L && at >= session.startMs) radio.where(at)?.let { (la, lo) ->
                                radio.seen(at, la, lo, r.BSSID.orEmpty(), r.SSID.orEmpty(), r.level, r.frequency, locked.none { it in r.capabilities.orEmpty() })
                            }
                        }
                        wifi.startScan()
                    }
                    handler.postDelayed(this, 20_000)
                }
            }.also { handler.postDelayed(it, 15_000) }
        }
        session.join(camera)
        return session
    }

    fun leave(context: Context, camera: Boolean, close: Int=0, brakes: Int=0,
              reds: Int=0, signs: Int=0, events: List<RoadEvent> = emptyList()) {
        val session = shared ?: return
        val trip = session.leave(camera,System.currentTimeMillis(),close,brakes,reds,signs,events,null) ?: return
        reader?.let { handler.removeCallbacks(it) }
        reader = null
        shared=null
        val heard = radio
        radio = RoadRadio()
        ReviewLog.finish(context,session.startMs,trip.distanceM >= TripLog.MIN_KEEP_M)
        if (trip.distanceM < TripLog.MIN_KEEP_M) return
        val store = DriveStore.get(context)
        val signals = heard.count.takeIf { it > 0 }?.let { RoadSignals(session.startMs, it, heard.travelling()) }
        runCatching { RoadStore.add(context,session.events,signals) }
        store.addTrip(trip)
        val app = context.applicationContext
        if (signals != null && store.settings.value.wifiList) Thread {
            runCatching {
                val spots = heard.spots { WifiLog.scramble(app, it) }
                synchronized(store) {
                    if (store.settings.value.wifiList && store.trips.value.any { it.startMs == trip.startMs })
                        WifiLog.save(app, trip.startMs, spots)
                }
            }
        }.start()
    }
}

class TripGpsService : Service(), LocationListener {
    companion object {
        val running = MutableStateFlow(false)
        val message = MutableStateFlow("")
        private const val END = "end-trip-gps"
        fun start(c: Context) {
            if (running.value) return
            runCatching { ContextCompat.startForegroundService(c,Intent(c,TripGpsService::class.java)) }
                .onFailure { message.value="GPS session unavailable. Reopen Drive to try again." }
        }
        fun end(c: Context) { c.stopService(Intent(c,TripGpsService::class.java)) }
    }
    private var trip: SharedTrip? = null
    private val handler = Handler(Looper.getMainLooper())
    private var movingAt = 0L
    private var started = 0L
    private val timeout = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (now-movingAt >= 15*60_000L || now-started >= 12*3600_000L) stopSelf()
            else handler.postDelayed(this,30_000L)
        }
    }
    override fun onBind(intent: Intent?) = null
    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = DriveStore.get(this).settings.value
        if (intent?.action==END || !settings.autoTrip || !settings.trips) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (trip!=null) return START_NOT_STICKY
        runCatching {
            check(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)
            val lm = getSystemService(LocationManager::class.java)!!
            check(lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
            val nm = getSystemService(NotificationManager::class.java)!!
            nm.createNotificationChannel(NotificationChannel("drive-gps","GPS trip",NotificationManager.IMPORTANCE_LOW))
            val end = PendingIntent.getService(this,781,Intent(this,TripGpsService::class.java).setAction(END),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note = NotificationCompat.Builder(this,"drive-gps").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("GPS trip active · Return to Drive")
                .setContentText("Saving route and speed. Dash cam has its own controls.")
                .setContentIntent(CarLink.returnIntent(this)).setOngoing(true)
                .addAction(0,"End GPS trip",end).build()
            startForeground(781,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this,Looper.getMainLooper())
            started=SystemClock.elapsedRealtime()
            movingAt=started
            trip=TripOwners.join(this,false)
            running.value=true
            message.value=""
            CarLink.hideReturn(this)
            handler.postDelayed(timeout,30_000L)
        }.onFailure { message.value="GPS trip unavailable. Check precise location and GPS."; stopSelf() }
        return START_NOT_STICKY
    }
    override fun onLocationChanged(l: Location) {
        if (!BlueprintClock.fresh(l.elapsedRealtimeNanos,SystemClock.elapsedRealtimeNanos()) ||
            l.elapsedRealtimeNanos/1000000 < started || !l.hasAccuracy() || l.accuracy !in 0f..30f) return
        val speed = l.speed.takeIf { l.hasSpeed() && it.isFinite() && it>=0f &&
            (!l.hasSpeedAccuracy() || l.speedAccuracyMetersPerSecond<=3f) }
        if (speed!=null && speed>=2f) movingAt=SystemClock.elapsedRealtime()
        if (trip != null) TripOwners.radio.moved(System.currentTimeMillis(), l.latitude, l.longitude)
        trip?.fix(l.elapsedRealtimeNanos,TripPoint(System.currentTimeMillis(),l.latitude,l.longitude,speed,l.accuracy))
    }
    override fun onProviderDisabled(provider: String) { message.value="GPS turned off"; stopSelf() }
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Legacy callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        runCatching { getSystemService(LocationManager::class.java)?.removeUpdates(this) }
        if (trip!=null) TripOwners.leave(this,false)
        trip=null
        running.value=false
        if (CarLink.connected) CarLink.showReturn(this)
        super.onDestroy()
    }
}

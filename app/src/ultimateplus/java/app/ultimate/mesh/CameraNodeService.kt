package app.ultimate.mesh

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.mesh.home.CameraNotificationText
import app.ultimate.mesh.home.CameraServiceLogic
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.CameraStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Camera mode's foreground service. It exists only while the camera is armed, and it is what makes the camera visible: an ongoing
 * notification, shown on the lock screen too, that says the camera is on, names whoever is watching, and has Stop on it.
 *
 *  - It is started only by [CameraNode.arm] from this phone's own screen (a viewer, the boot broadcast and a restarted process cannot start it:
 *    it is not exported, has no intent filter, and returns START_NOT_STICKY, so Android never recreates it).
 *  - Its type is `camera`, plus `microphone` **only when the owner turned sound on**.
 *  - The camera opens only after the notification is up, and is released (with the microphone, network and wake lock) when the service ends.
 *  - If the notification or a permission is missing it does not run.
 */
class CameraNodeService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var watcher: NetworkWatcher? = null
    private var sawActive = false
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val node = CameraNode.get(this)
        when (intent?.action) {
            ACTION_STOP -> { node.controller.stop(); main.postDelayed({ finish(node) }, 4_000); return START_NOT_STICKY }
            ACTION_START -> begin(node)
            else -> { stopSelf(); return START_NOT_STICKY }   // a null or unknown intent (the system recreating us) never arms anything
        }
        return START_NOT_STICKY
    }

    private fun begin(node: CameraNode) {
        if (scope != null) return   // already running; a second Arm tap changes nothing
        val config = node.controller.status.value.config
        val audio = config.audio && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Camera mode", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        // The notification goes up first; Android requires it within seconds of startForegroundService, and the camera never opens without it.
        // No camera permission: there is no foreground type we may declare, so none is (a type we are not allowed would throw, and a type we do not need is worse). The service just ends.
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { fail("Camera permission is off"); return }
        val ok = runCatching { ServiceCompat.startForeground(this, ID, notification(node.status.value, node.pendingCount.value), foregroundTypes(audio)) }.isSuccess
        if (!ok) { fail("Android would not start the camera service"); return }
        // The camera never runs where its notification cannot be seen.
        if (!notificationsUsable(this)) { fail("Notifications for camera mode are turned off. Turn them on to arm the camera."); return }

        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { scope = it }
        watcher = NetworkWatcher(this) { up -> node.controller.onNetwork(up) }.also { it.start() }
        val session = node.controller.arm()
        s.launch {
            combine(node.status, node.pendingCount) { st, pending -> st to pending }.collect { (st, pending) ->
                if (st.session >= session && st.state.armed) sawActive = true
                // The status may still be the last run's Error or Stopped until the camera thread reaches this Arm: those are not about this run.
                when (CameraServiceLogic.react(st, session)) {
                    CameraServiceLogic.Reaction.IGNORE -> {}
                    CameraServiceLogic.Reaction.ALERT_AND_FINISH -> { alert(st); finish(node) }
                    CameraServiceLogic.Reaction.FINISH -> finish(node)
                    CameraServiceLogic.Reaction.SHOW -> runCatching { nm.notify(ID, notification(st, pending)) }
                }
            }
        }
        // If arming never got going (nothing happened for 20 s) do not sit here holding a notification.
        main.postDelayed({ if (!sawActive && !finished) finish(node) }, 20_000)
    }

    private fun fail(message: String) {
        getSystemService(NotificationManager::class.java)?.notify(ID + 1, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("Camera did not start").setContentText(message).setAutoCancel(true).build())
        finished = true
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun alert(st: CameraStatus) {
        val e = st.state as? CameraState.Error ?: return
        getSystemService(NotificationManager::class.java)?.notify(ID + 1, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("Camera stopped").setContentText(e.message)
            .setContentIntent(open()).setAutoCancel(true).build())
    }

    private fun finish(node: CameraNode) {
        if (finished) return
        finished = true
        node.controller.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun open() = PendingIntent.getActivity(this, 81, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "mesh").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(st: CameraStatus, pending: Int): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat).setOngoing(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_SERVICE).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentTitle(CameraNotificationText.title(st)).setContentText(CameraNotificationText.body(st, pending, Build.MODEL))
        .setStyle(NotificationCompat.BigTextStyle().bigText(CameraNotificationText.body(st, pending, Build.MODEL)))
        .setContentIntent(open())
        .addAction(0, "Stop", PendingIntent.getService(this, 82, Intent(this, CameraNodeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)).build()

    override fun onDestroy() {
        finished = true
        main.removeCallbacksAndMessages(null)
        watcher?.stop(); watcher = null
        scope?.cancel(); scope = null
        // Whatever ended the service, the camera, microphone, network and wake lock go with it.
        CameraNode.get(this).controller.stopAndWait(3_000)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.ultimate.mesh.CAMERA_START"
        const val ACTION_STOP = "app.ultimate.mesh.CAMERA_STOP"
        private const val CHANNEL = "camera-node"
        private const val ID = 83

        /** Whether the camera's notification can actually be seen: notifications are on for the app, and the owner has not switched this channel off. */
        fun notificationsUsable(context: android.content.Context): Boolean {
            if (!androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)
            return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        }

        /** The foreground-service types to declare: the camera always, the microphone only while sound is on. */
        fun foregroundTypes(audio: Boolean): Int =
            if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or (if (audio) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0) else 0
    }
}

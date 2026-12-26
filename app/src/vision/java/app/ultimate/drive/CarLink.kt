package app.ultimate.drive

import android.annotation.SuppressLint

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.ultimate.MainActivity
import app.ultimate.R

/**
 * Notices your car: Android tells every app when a Bluetooth device connects or drops, and this only acts when it is one you marked
 * as your car in Drive mode. It never starts the camera from the background by itself: it opens Drive mode (only if you allowed
 * Ultimate to open over other apps, and chose "Open Drive mode"), or it asks with a notification. When the car drops, a dash cam that
 * a drive started is stopped and Do Not Disturb is put back.
 */
class CarLink : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val device: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)) ?: return
        val store = DriveStore.get(context)
        val s = store.settings.value
        val address = runCatching { device.address }.getOrNull() ?: return
        if (address !in s.cars) {
            // Not marked as your car, but it says it is a car stereo: the home screen and Drive mode
            // may ask "driving?" and offer to remember it. Nothing opens or records by itself for it.
            @SuppressLint("MissingPermission")
            val name = runCatching { device.name }.getOrNull()
            @SuppressLint("MissingPermission")
            val cls = runCatching { device.bluetoothClass?.deviceClass }.getOrNull()
            if (cls == CarGuess.CAR_AUDIO) when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> DriveSignal.car.value = DriveSignal.CarSeen(address, name, marked = false)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> if (DriveSignal.car.value?.address == address) DriveSignal.car.value = null
            }
            return
        }
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> { if (connected && DriveSignal.car.value?.address == address) return; connected = true; carName = s.cars[address]; DriveSignal.car.value = DriveSignal.CarSeen(address, carName, marked = true); tell("car_on"); started(context, s) }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> { connected = false; if (DriveSignal.car.value?.address == address) DriveSignal.car.value = null; tell("car_off"); ended(context) }
        }
    }

    companion object {
        /** Whether one of your cars is connected right now (as far as this run of the app has heard). */
        @Volatile var connected = false
        @Volatile var carName: String? = null
        private const val CHANNEL = "drive"
        private const val ID = 97

        // Posted, so that when this broadcast is what started the app, Rules is listening by the time it goes out.
        private fun tell(what: String) { android.os.Handler(android.os.Looper.getMainLooper()).post { DriveSignal.onChange?.invoke(what) } }

        fun started(context: Context, s: DriveSettings) {
            val withCam = s.dashStart == DashStart.Auto
            if (s.whenDriving == WhenDriving.Nothing && s.dashStart != DashStart.Auto) return
            // Opening Drive mode over other apps is only possible with Android's "Display over other apps" for Ultimate.
            if (s.whenDriving == WhenDriving.Open || withCam) showReturn(context)
            if ((s.whenDriving == WhenDriving.Open || withCam) && Settings.canDrawOverlays(context)) {
                val ok = runCatching { context.startActivity(launch(context, if (withCam) SOURCE_CAM else SOURCE_CAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                if (ok) return
            }
            hideReturn(context)
            ask(context, s)
        }

        private fun ask(context: Context, s: DriveSettings) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && Build.VERSION.SDK_INT >= 33) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Driving", NotificationManager.IMPORTANCE_HIGH))
            val camToo = s.dashStart != DashStart.Off
            val b = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setContentTitle("Driving${carName?.let { " · $it" } ?: ""}?")
                .setContentText(if (s.dashStart == DashStart.Auto) "Tap to start Drive mode and the dash cam" else "Tap for Drive mode: big buttons, your speed, one-tap navigation")
                .setContentIntent(pending(context, if (s.dashStart == DashStart.Auto) SOURCE_CAM else SOURCE_CAR, 0))
                .setTimeoutAfter(10 * 60_000L)
            b.addAction(0, "Drive mode", pending(context, SOURCE_CAR, 1))
            if (camToo) b.addAction(0, "Drive mode + dash cam", pending(context, SOURCE_CAM, 2))
            runCatching { nm.notify(ID, b.build()) }
        }

        const val SOURCE_RETURN = "drive-return"
        fun returnIntent(c: Context) = pending(c,SOURCE_RETURN,4)
        fun hideReturn(c: Context) { c.getSystemService(NotificationManager::class.java)?.cancel(978) }

        fun showReturn(c: Context) {
            if (TripGpsService.running.value) return
            if (Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return
            val nm=c.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel("drive-return","Return to Drive",NotificationManager.IMPORTANCE_LOW))
            val note=NotificationCompat.Builder(c,"drive-return").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Return to Drive").setContentText("Tap for speed, maps and music")
                .setContentIntent(returnIntent(c)).setOnlyAlertOnce(true).setTimeoutAfter(12*3600_000L).build()
            runCatching { nm.notify(978,note) }
        }

        fun ended(context: Context) {
            hideReturn(context)
            TripGpsService.end(context)
            context.getSystemService(NotificationManager::class.java)?.cancel(ID)
            // On a drive the dash cam finishes by itself: it checks you've really stopped, saves the spot and sums up. Bluetooth can drop on the move.
            if (DashCam.startedByDrive && !ParkTalk.watching) DashCamService.stop(context)
            DriveQuiet.restore(context)
        }

        const val SOURCE_CAR = "car"
        const val SOURCE_CAM = "car+cam"

        private fun launch(context: Context, source: String) = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "drive").putExtra(MainActivity.EXTRA_SOURCE, source)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun pending(context: Context, source: String, n: Int) = PendingIntent.getActivity(context, 970 + n, launch(context, source), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** Do Not Disturb while Drive mode is open, when you turned that on and allowed it; put back as it was afterwards. */
object DriveQuiet {
    private var before: Int? = null

    fun allowed(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    fun on(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!allowed(context) || before != null) return
        before = nm.currentInterruptionFilter
        runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
    }

    fun restore(context: Context) {
        val b = before ?: return
        before = null
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (allowed(context)) runCatching { nm.setInterruptionFilter(b) }
    }
}

package app.ultimate.hidden

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import app.ultimate.MainActivity
import app.ultimate.R

/**
 * "Something is hidden near here", only when you turn it on. Android itself watches the places, seldom while the screen is off, so nothing of
 * this app runs in between and no place is written down.
 */
object HiddenNear {
    private const val CHANNEL = "hidden"; private const val AROUND = 80f; private const val MOST = 40
    private fun prefs(c: Context) = c.getSharedPreferences("hidden", Context.MODE_PRIVATE)
    fun on(c: Context) = prefs(c).getBoolean("near", false)
    fun may(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun turn(c: Context, on: Boolean) { prefs(c).edit().putBoolean("near", on).apply(); follow(c) }

    private fun knock(c: Context, slot: Int, id: String?) = PendingIntent.getBroadcast(c, 41_000 + slot, Intent(c, HiddenReceiver::class.java).setAction(HiddenReceiver.NEAR).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)

    /** Watches exactly the pieces from others that you haven't found. Called when the list or the switch changes, and after a restart. */
    @SuppressLint("MissingPermission")
    fun follow(c: Context) {
        val lm = c.getSystemService(LocationManager::class.java) ?: return
        for (i in 0 until MOST) runCatching { lm.removeProximityAlert(knock(c, i, null)) }
        if (!on(c) || !may(c)) return
        HiddenStore.get(c).pieces.value.filter { !it.mine && it.foundAt == null }.take(MOST).forEachIndexed { i, p -> runCatching { lm.addProximityAlert(p.lat, p.lon, AROUND + p.within.coerceAtMost(60), -1, knock(c, i, p.id)) } }
    }

    fun tell(c: Context, id: String) {
        val p = HiddenStore.get(c).pieces.value.firstOrNull { it.id == id && !it.mine && it.foundAt == null } ?: return
        val now = System.currentTimeMillis(); val key = "told:$id"; if (!on(c) || !HiddenMath.open(p, now) || now - prefs(c).getLong(key, 0) < 6 * 3_600_000L) return
        prefs(c).edit().putLong(key, now).apply()
        val nm = c.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hidden art near you", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 41_900, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "hidden").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { nm.notify(id.hashCode(), Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("Something is hidden near here").setContentText(if (p.by.isBlank()) p.title else "${p.title}, from ${p.by}").setAutoCancel(true).setContentIntent(open).build()) }
    }
}

class HiddenReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { when (i.action) {
        NEAR -> if (i.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)) i.getStringExtra("id")?.let { HiddenNear.tell(c, it) }
        Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> HiddenNear.follow(c)
    } }
    companion object { const val NEAR = "app.ultimate.hidden.NEAR" }
}

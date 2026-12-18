package app.ultimate.drive

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the rest of the app (the home screen, the notification listener) knows about driving, kept in memory only:
 * a car's Bluetooth that is connected now, and the next turn from your navigation app.
 */
object DriveSignal {
    /** A car's Bluetooth connected now. [marked] is false when it only looks like a car (you haven't marked it in Drive mode). */
    data class CarSeen(val address: String, val name: String?, val marked: Boolean)
    val car = MutableStateFlow<CarSeen?>(null)

    /** The next turn, as your navigation app shows it in its notification: "200 m", "Turn right onto Main St", "12 min · 4 km". */
    data class NextTurn(val pkg: String, val big: String, val text: String, val sub: String?, val arrow: Bitmap?, val atMs: Long)
    val turn = MutableStateFlow<NextTurn?>(null)

    /** Navigation apps whose turn-by-turn notification is shown big in Drive mode. */
    val NAV_APPS = setOf(
        "com.google.android.apps.maps", "com.waze", "com.here.app.maps", "net.osmand", "net.osmand.plus", "app.organicmaps",
        "com.sygic.aura", "com.mapquest.android.ace", "com.tomtom.gplay.navapp",
    )

    /** From the notification listener (only when you gave Ultimate notification access). Nothing is stored. */
    fun onPosted(context: Context, pkg: String, n: Notification) {
        if (pkg !in NAV_APPS) return
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        if (n.category != Notification.CATEGORY_NAVIGATION && !ongoing) return
        val e = n.extras
        val t = NavText.of(e.getCharSequence(Notification.EXTRA_TITLE)?.toString(), e.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()) ?: return
        val arrow = runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap(160, 160) }.getOrNull()
        turn.value = NextTurn(pkg, t.first, t.second, t.third, arrow, System.currentTimeMillis())
    }

    fun onRemoved(pkg: String) { if (turn.value?.pkg == pkg) turn.value = null }

    /**
     * Asks Android which Bluetooth devices are connected now (for audio or calls), so a car that connected before Ultimate was
     * running (or before an update restarted it) is still noticed. Needs Bluetooth permission (asked in Drive settings); without it,
     * nothing happens.
     */
    @android.annotation.SuppressLint("MissingPermission")
    fun checkConnected(context: Context) {
        if (android.os.Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val adapter = context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val cars = prefs(context).getString("cars", "").orEmpty().lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        listOf(android.bluetooth.BluetoothProfile.A2DP, android.bluetooth.BluetoothProfile.HEADSET).forEach { profile ->
            runCatching {
                adapter.getProfileProxy(context.applicationContext, object : android.bluetooth.BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: android.bluetooth.BluetoothProfile) {
                        runCatching {
                            val devices = proxy.connectedDevices
                            val marked = devices.firstOrNull { it.address in cars }
                            val stereo = devices.firstOrNull { runCatching { it.bluetoothClass?.deviceClass }.getOrNull() == CarGuess.CAR_AUDIO }
                            when {
                                marked != null -> car.value = CarSeen(marked.address, cars[marked.address], marked = true)
                                stereo != null && car.value == null -> car.value = CarSeen(stereo.address, runCatching { stereo.name }.getOrNull(), marked = false)
                            }
                        }
                        runCatching { adapter.closeProfileProxy(p, proxy) }
                    }
                    override fun onServiceDisconnected(p: Int) {}
                }, profile)
            }
        }
    }

    /** Drive mode's choices, read from its own settings (the home screen lives in every edition; Drive only in the full ones). */
    fun whenDriving(context: Context): WhenDriving =
        runCatching { WhenDriving.valueOf(prefs(context).getString("when", null)!!) }.getOrDefault(WhenDriving.Ask)
    fun dashStart(context: Context): DashStart =
        runCatching { DashStart.valueOf(prefs(context).getString("dash", null)!!) }.getOrDefault(DashStart.Ask)
    fun mph(context: Context): Boolean = prefs(context).getBoolean("mph", DriveText.milesHere(java.util.Locale.getDefault().country))
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)

    /** The dash cam is recording in this process right now (set by the dash cam itself). */
    @Volatile var dashLive = false

    /**
     * The dash cam marks when it starts and clears the mark when it stops properly, so a recording that ended without Stop (the app
     * was closed by Android, or crashed) is noticed the next time Ultimate opens and Home offers to pick the drive back up.
     */
    fun markDash(context: Context, on: Boolean) { prefs(context).edit().putLong("dashSince", if (on) System.currentTimeMillis() else 0L).apply() }

    /** When a recording that never stopped properly began, or null. Older than six hours is a drive long over. */
    fun dashInterrupted(context: Context, now: Long = System.currentTimeMillis()): Long? =
        prefs(context).getLong("dashSince", 0L).takeIf { it > 0 && !dashLive && now - it < 6 * 3_600_000L }

    fun forgetInterrupted(context: Context) = markDash(context, false)
}

/** What Home's drive card says, from what is known now. Pure, so the rules are tested. */
object DriveResume {
    enum class Kind { Recording, Interrupted, Driving }
    data class Card(val kind: Kind, val title: String, val line: String, val button: String, val withCam: Boolean)

    fun card(recording: Boolean, interruptedSince: Long?, carName: String?, carConnected: Boolean, now: Long): Card? = when {
        recording -> Card(Kind.Recording, "Dash cam is recording", "Drive mode is one tap away", "Back to Drive", withCam = false)
        interruptedSince != null -> Card(Kind.Interrupted, "Your dash cam stopped", "It was recording ${ago(now - interruptedSince)} and didn't stop properly. Clips before that are kept.",
            "Resume Drive + dash cam", withCam = true)
        carConnected -> Card(Kind.Driving, "You're driving", "Connected to ${carName ?: "your car"}", "Drive mode", withCam = false)
        else -> null
    }

    private fun ago(ms: Long): String { val m = (ms / 60_000).coerceAtLeast(0); return if (m < 1) "just now" else if (m < 60) "$m min ago" else "${m / 60} h ago" }
}

object NavText {
    /** The big line, the line under it and the small one, from a navigation notification; null when it says nothing useful. */
    fun of(title: String?, text: String?, sub: String?): Triple<String, String, String?>? {
        val a = title?.trim().orEmpty(); val b = text?.trim().orEmpty()
        if (a.isEmpty() && b.isEmpty()) return null
        return if (a.isEmpty()) Triple(b, "", sub?.trim()?.ifEmpty { null }) else Triple(a, b, sub?.trim()?.ifEmpty { null })
    }
}

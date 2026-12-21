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
    fun nav(context: Context): NavApp =
        runCatching { NavApp.valueOf(prefs(context).getString("nav", null)!!) }.getOrDefault(NavApp.Maps)
    fun mph(context: Context): Boolean = prefs(context).getBoolean("mph", DriveText.milesHere(java.util.Locale.getDefault().country))
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)

    /** The dash cam is recording in this process right now (set by the dash cam itself). */
    @Volatile var dashLive = false
        set(v) { val was = field; field = v; if (was != v) onChange?.invoke(if (v) "dash_on" else "dash_off") }

    /** Told when the dash cam starts or stops ("dash_on", "dash_off") and when a car you marked connects or drops ("car_on", "car_off"). */
    @Volatile var onChange: ((String) -> Unit)? = null

    /**
     * The dash cam marks when it starts and clears the mark when it stops properly, so a recording that ended without Stop (the app
     * was closed by Android, or crashed) is noticed the next time Ultimate opens and Home offers to pick the drive back up.
     */
    fun markDash(context: Context, on: Boolean) {
        prefs(context).edit().putLong("dashSince", if (on) System.currentTimeMillis() else 0L).remove("dashBeat").apply()
    }

    // Keep only the last sample, with no camera data, coordinates or file names.
    fun checkpoint(context: Context, summary: String) {
        prefs(context).edit().putString("dashSample", summary.take(150))
            .putLong("dashSampleAt", System.currentTimeMillis()).apply()
    }

    fun beat(context: Context) {
        prefs(context).edit().putLong("dashBeat",System.currentTimeMillis()).apply()
    }

    fun recordIssue(context: Context, message: String) {
        prefs(context).edit().putString("dashIssue",message.take(160)).putLong("dashIssueAt",System.currentTimeMillis()).apply()
    }

    /** Capture the OS exit category only for the same process and the interrupted session. */
    fun inspectExit(context: Context, since: Long) {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val exit = runCatching {
            manager.getHistoricalProcessExitReasons(context.packageName,0,8).firstOrNull {
                it.processName == android.app.Application.getProcessName() && it.timestamp >= since
            }
        }.getOrNull() ?: return
        if (exit.timestamp <= prefs(context).getLong("dashIssueAt",0)) return
        val reason = when(exit.reason) {
            android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
            android.app.ApplicationExitInfo.REASON_ANR -> "app unresponsive"
            android.app.ApplicationExitInfo.REASON_CRASH -> "app crash"
            android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "user request"
            else -> "exit code ${exit.reason}"
        }
        val p = prefs(context)
        val sampleAt = p.getLong("dashSampleAt", 0L)
        val sample = p.getString("dashSample", null)?.takeIf {
            DriveCheckpoint.matches(p.getLong("dashSince", 0L), sampleAt, exit.timestamp)
        }
        val details = if (sample == null) "" else " · Last sample: $sample"
        // What Android and the app's own crash catcher know about this exit: the crash's type and first own frame, or the memory in use.
        val crash = if (exit.reason == android.app.ApplicationExitInfo.REASON_CRASH)
            runCatching { (context.applicationContext as? app.ultimate.UltimateApp)?.insights?.crashes() }.getOrNull()
                ?.lastOrNull { DriveCheckpoint.sameCrash(it.at, exit.timestamp) }
                ?.let { c -> " · ${c.type.substringAfterLast('.')}" + (c.frames.firstOrNull()?.let { " at $it" } ?: "") } ?: "" else ""
        val memory = if (exit.pss > 0) " · PSS ${exit.pss / 1024} MB" else ""
        val text = exit.description?.takeIf { it.isNotBlank() }?.let { " (${it.take(60)})" } ?: ""
        p.edit().putString("dashIssue","Android reported $reason$text$crash$memory$details").putLong("dashIssueAt",exit.timestamp).apply()
    }

    fun latestIssue(context: Context): String? {
        val p = prefs(context)
        val issue = p.getString("dashIssue",null) ?: return null
        val whenText = java.text.SimpleDateFormat("MMM d, HH:mm",java.util.Locale.getDefault()).format(java.util.Date(p.getLong("dashIssueAt",0L)))
        return "$whenText · $issue"
    }

    /** When a recording that never stopped properly began, or null. Older than six hours is a drive long over. */
    fun dashInterrupted(context: Context, now: Long = System.currentTimeMillis()): Long? =
        prefs(context).let { maxOf(it.getLong("dashSince",0L),it.getLong("dashBeat",0L)) }.takeIf { it > 0 && !dashLive && now-it in 0L until 6 * 3_600_000L }

    fun forgetInterrupted(context: Context) = markDash(context, false)
}

/** What Home's drive card says, from what is known now. Pure, so the rules are tested. */
object DriveResume {
    enum class Kind { Recording, Interrupted, Driving }
    data class Card(val kind: Kind, val title: String, val line: String, val button: String, val withCam: Boolean)

    fun card(recording: Boolean, interruptedSince: Long?, carName: String?, carConnected: Boolean, now: Long): Card? = when {
        recording -> Card(Kind.Recording, "Dash cam is recording", "Drive mode is one tap away", "Back to Drive", withCam = false)
        interruptedSince != null -> Card(Kind.Interrupted, "Your dash cam stopped", "Last activity ${ago(now - interruptedSince)}. Check saved clips for gaps.",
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


/** A prior session's temperature must never appear on the next interruption. */
internal object DriveCheckpoint {
    fun matches(start: Long, sample: Long, exit: Long): Boolean =
        start > 0L && sample >= start && exit - sample in 0L..15_000L
    /** The app's crash record and Android's exit report describe the same crash when they're within a few seconds. */
    fun sameCrash(crashAt: Long, exit: Long): Boolean = kotlin.math.abs(exit - crashAt) <= 10_000L
}

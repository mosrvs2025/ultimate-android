package app.ultimate.edge

import app.ultimate.core.orSay
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import app.ultimate.MainActivity
import app.ultimate.home.YouTarget
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * The flashlight, through the camera service's torch switch. Turning the torch on and off needs no camera permission; its
 * state comes from a callback (event-driven, nothing polled), registered only while Edge gestures runs.
 */
class Torch(context: Context) {
    private val cm = context.getSystemService(CameraManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    /** The first back camera with a flash, or any camera with one. */
    val cameraId: String? = runCatching {
        val ids = cm.cameraIdList.filter { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        ids.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: ids.firstOrNull()
    }.getOrNull()
    var on = false; private set
    var available = cameraId != null; private set
    var onChange: (() -> Unit)? = null
    private val cb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) { if (id == cameraId) { on = enabled; available = true; onChange?.invoke() } }
        override fun onTorchModeUnavailable(id: String) { if (id == cameraId) { available = false; on = false; onChange?.invoke() } }
    }
    fun start() { if (cameraId != null) runCatching { cm.registerTorchCallback(cb, handler) } }
    fun stop() { runCatching { cm.unregisterTorchCallback(cb) } }
    /** Flips the torch; false when this phone has no flash or the camera app is using it. */
    fun toggle(): Boolean = cameraId?.let { id -> runCatching { cm.setTorchMode(id, !on); true }.getOrDefault(false) } ?: false
}

/** Brightness, volume, ringer and rotation for Quick tools, with honest fallbacks where Android needs you to allow something. */
object EdgeControls {
    fun canWriteSettings(c: Context) = Settings.System.canWrite(c)
    fun writeSettingsIntent(c: Context) = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Screen brightness as 0..1 (the phone's 0..255 scale). */
    fun brightness(c: Context): Float = runCatching { Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
    fun setBrightness(c: Context, v: Float): Boolean = canWriteSettings(c) && runCatching {
        Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v.coerceIn(0.01f, 1f) * 255).toInt())
    }.isSuccess

    private fun audio(c: Context) = c.getSystemService(AudioManager::class.java)
    fun volume(c: Context): Float = audio(c).let { it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    fun setVolume(c: Context, v: Float) = audio(c).let { runCatching { it.setStreamVolume(AudioManager.STREAM_MUSIC, (v.coerceIn(0f, 1f) * it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(), 0) } }

    fun muted(c: Context) = audio(c).ringerMode != AudioManager.RINGER_MODE_NORMAL
    /** Ring <-> vibrate. When Do Not Disturb rules stop an app changing it, opens the sound settings instead. */
    fun toggleMute(c: Context) {
        val a = audio(c)
        val ok = runCatching { a.ringerMode = if (a.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL }.isSuccess
        if (!ok) open(c, Intent(Settings.ACTION_SOUND_SETTINGS))
    }

    fun rotationLocked(c: Context) = runCatching { Settings.System.getInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 0 }.getOrDefault(false)
    fun toggleRotation(c: Context) {
        if (!canWriteSettings(c)) { open(c, writeSettingsIntent(c)); return }
        runCatching { Settings.System.putInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationLocked(c)) 1 else 0) }
    }

    fun auto(c: Context) = runCatching { Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC }.getOrDefault(false)
    fun toggleAuto(c: Context) {
        if (!canWriteSettings(c)) { open(c, writeSettingsIntent(c)); return }
        runCatching { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, if (auto(c)) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) }
    }

    /** How long the screen stays on without a touch. */
    fun timeout(c: Context): Long = runCatching { Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT).toLong() }.getOrDefault(60_000)
    fun nextTimeout(c: Context) {
        if (!canWriteSettings(c)) { open(c, writeSettingsIntent(c)); return }
        runCatching { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ScreenTimeout.next(timeout(c)).toInt()) }
    }

    private fun alerts(c: Context) = c.getSystemService(android.app.NotificationManager::class.java)
    fun quiet(c: Context) = alerts(c).currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL
    /** Do Not Disturb. False when Android first wants it allowed, and then its page opens. */
    fun toggleQuiet(c: Context): Boolean {
        val n = alerts(c)
        if (!n.isNotificationPolicyAccessGranted) { open(c, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return false }
        return runCatching { n.setInterruptionFilter(if (quiet(c)) android.app.NotificationManager.INTERRUPTION_FILTER_ALL else android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY) }.isSuccess
    }
    fun playing(c: Context) = audio(c).isMusicActive

    fun open(c: Context, i: Intent) { runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(c) }
    fun wifiPanel(c: Context) = open(c, if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS))
    fun bluetooth(c: Context) = open(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    fun media(c: Context, code: Int) {
        val a = audio(c); val t = SystemClock.uptimeMillis()
        a.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        a.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}

/** Runs the plain actions a gesture can do. Panels (drawer, quick tools, note) and toasts are the service's, through [ui]. */
object EdgeActions {
    interface Ui {
        fun pill(text: String)
        fun appDrawer()
        fun quickTools()
        fun quickNote()
        fun shade()
        fun recentList()
        fun record()
        fun terminal()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastReach = 0L

    fun run(s: AccessibilityService, a: SlotAction, torch: Torch?, ui: Ui) {
        fun g(id: Int) = s.performGlobalAction(id)
        // A guest can get around, and nothing more.
        if (app.ultimate.launcher.People.guest(s) && a.action !in setOf(EdgeAction.None, EdgeAction.Back, EdgeAction.Home, EdgeAction.LockScreen)) { ui.pill("Not for guests"); return }
        when (a.action) {
            EdgeAction.None -> Unit
            EdgeAction.Back -> g(AccessibilityService.GLOBAL_ACTION_BACK)
            EdgeAction.Home -> g(AccessibilityService.GLOBAL_ACTION_HOME)
            EdgeAction.Recents -> g(AccessibilityService.GLOBAL_ACTION_RECENTS)
            EdgeAction.PreviousApp -> { g(AccessibilityService.GLOBAL_ACTION_RECENTS); handler.postDelayed({ g(AccessibilityService.GLOBAL_ACTION_RECENTS) }, 180) }
            EdgeAction.Notifications -> g(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            EdgeAction.QuickSettings -> g(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            EdgeAction.ReachDown -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastReach < 2_000) { g(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); lastReach = 0 } else { g(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); lastReach = now }
            }
            EdgeAction.Screenshot -> if (Build.VERSION.SDK_INT >= 28) g(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) else ui.pill("Needs Android 9")
            EdgeAction.LockScreen -> if (Build.VERSION.SDK_INT >= 28) g(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) else ui.pill("Needs Android 9")
            EdgeAction.PowerMenu -> g(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            EdgeAction.SplitScreen -> if (!g(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)) ui.pill("This app can't split")
            EdgeAction.Flashlight -> if (torch?.toggle() != true) ui.pill(if (torch?.cameraId == null) "No flashlight" else "Flash is busy")
            EdgeAction.Paste -> ui.pill(if (paste(s)) "Paste" else "Nothing to paste into")
            EdgeAction.ScrollToTop -> if (!scroll(s, up = true)) ui.pill("Nothing to scroll")
            EdgeAction.ScrollToBottom -> if (!scroll(s, up = false)) ui.pill("Nothing to scroll")
            EdgeAction.MediaPlayPause -> EdgeControls.media(s, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            EdgeAction.MediaNext -> EdgeControls.media(s, KeyEvent.KEYCODE_MEDIA_NEXT)
            EdgeAction.MediaPrevious -> EdgeControls.media(s, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            EdgeAction.VolumePanel -> s.getSystemService(AudioManager::class.java).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            EdgeAction.Brightness, EdgeAction.QuickTools -> ui.quickTools()
            EdgeAction.AppDrawer -> ui.appDrawer()
            EdgeAction.QuickNote -> ui.quickNote()
            EdgeAction.Terminal -> ui.terminal()
            EdgeAction.Shade -> ui.shade()
            EdgeAction.RecentList -> ui.recentList()
            EdgeAction.RecordScreen -> ui.record()
            EdgeAction.Chakra -> EdgeControls.open(s, Intent(s, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TOOL, YouTarget.TOOL_ID)
                .putExtra(MainActivity.EXTRA_SOURCE, YouTarget.Chakra.source))
            EdgeAction.LaunchApp -> {
                val i = a.pkg?.let { s.packageManager.getLaunchIntentForPackage(it) }
                if (i == null) ui.pill("Pick an app in Edge gestures") else EdgeControls.open(s, i)
            }
        }
    }

    /** Asks the text box you're typing in to paste: the app pastes itself, so Ultimate never reads your clipboard. */
    private fun paste(s: AccessibilityService): Boolean = runCatching {
        s.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.performAction(AccessibilityNodeInfo.ACTION_PASTE) == true
    }.getOrDefault(false)

    private fun scroll(s: AccessibilityService, up: Boolean): Boolean = runCatching {
        val node = s.rootInActiveWindow?.let { firstScrollable(it, 0) } ?: return false
        var any = false
        repeat(12) { if (node.performAction(if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) any = true else return any }
        any
    }.getOrDefault(false)

    /** The first scrollable thing on screen, breadth-first and not too deep (a long walk would cost time on every use). */
    private fun firstScrollable(root: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>(); queue.add(root to depth)
        while (queue.isNotEmpty()) {
            val (n, d) = queue.removeFirst()
            if (n.isScrollable) return n
            if (d < 12) for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it to d + 1) }
        }
        return null
    }
}

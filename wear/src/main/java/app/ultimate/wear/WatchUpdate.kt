package app.ultimate.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.File

/**
 * Updates from the phone: Ultimate+ on the phone sends the new watch app over the watch link (Bluetooth or Wi-Fi), and
 * the watch installs it with Android's own installer, which asks for one tap. No wireless debugging, no computer.
 * The first time, Android asks to allow Ultimate+ to install apps.
 */
class WatchUpdateService : WearableListenerService() {
    /** The phone asks which version is installed, so it can offer an update; answered even when the app isn't open. */
    override fun onMessageReceived(event: com.google.android.gms.wearable.MessageEvent) {
        if (event.path != PhoneLink.FROM_PHONE) return
        val text = String(event.data)
        if (text == "version?") report(this, hello(this))
        if (text.startsWith("update:offer:")) UpdateNews.offered(this, text)
        if (text.startsWith("update:size:")) expected = text.removePrefix("update:size:").toLongOrNull() ?: 0L
        // The phone started or stopped a movement recording: the watch screen shows it, and the sharing service follows more closely.
        StepActivity.fromPhone(text)
        app.ultimate.find.FindWire.read(text)?.let { (way, _) -> runCatching { getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createWaveform(app.ultimate.find.FindWire.buzz(way), -1)) } }
        app.ultimate.air.CoachBuzz.read(text)?.let { b -> runCatching { getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createWaveform(b.wave, -1)) } }
        WristCodes.fromPhone(this, text)
        Pages.fromPhone(this, text)
        Homes.fromPhone(text)
        if (Commands.fromPhone(text)) return
        WaveService.fromPhone(this, text)
        WandService.fromPhone(this, text)
        TapsService.fromPhone(this, text)
        Alfie.fromPhone(this, text)
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path != UPDATE_PATH) return
        val client = Wearable.getChannelClient(this)
        val file = File(cacheDir, "update.apk").apply { delete() }
        tell(this, "receiving")
        val here = java.util.concurrent.atomic.AtomicBoolean(true)
        if (expected > 0) Thread {
            var said = -1
            while (here.get()) { val p = (file.length() * 100 / expected).toInt().coerceIn(0, 99); if (p / 5 != said) { said = p / 5; tell(this, "got:$p") }; Thread.sleep(400) }
        }.apply { isDaemon = true }.start()
        client.receiveFile(channel, android.net.Uri.fromFile(file), false)
        client.registerChannelCallback(channel, object : ChannelClient.ChannelCallback() {
            override fun onInputClosed(c: ChannelClient.Channel, closeReason: Int, appErrorCode: Int) {
                client.unregisterChannelCallback(this); here.set(false)
                if (closeReason != CLOSE_REASON_NORMAL || !file.exists() || file.length() == 0L) { file.delete(); tell(this@WatchUpdateService, "failed:the transfer stopped, try again"); return }
                install(this@WatchUpdateService, file)
            }
        })
    }

    companion object {
        const val UPDATE_PATH = "/ultimate/update"
        /** How large the update is, as the phone announced it just before sending. */
        @Volatile private var expected = 0L

        /** What came in and is not installed yet, if it is newer than this. Anything else is thrown away. */
        fun waiting(c: Context): File? = File(c.cacheDir, "update.apk").takeIf { it.exists() }?.let { f ->
            fun code(i: android.content.pm.PackageInfo) = @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()
            val new = c.packageManager.getPackageArchiveInfo(f.path, 0)
            if (new != null && new.packageName == c.packageName && code(new) > code(c.packageManager.getPackageInfo(c.packageName, 0))) f else null
        }

        /** Where the update is, for the phone and for the screen here. When it needs you, a notification brings that screen up. */
        fun tell(c: Context, text: String) { report(c, "update:$text"); UpdateNews.at(c, text) }

        fun report(c: Context, text: String) = PhoneLink(c).send(text)

        /** "hello:<versionCode>:<versionName>", the watch app's version for the phone. */
        fun hello(c: Context): String {
            val info = c.packageManager.getPackageInfo(c.packageName, 0)
            @Suppress("DEPRECATION") val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            return "hello:$code:${info.versionName}"
        }

        /** Hands [apk] to Android's installer; Android shows its own confirmation on the watch. */
        fun install(c: Context, apk: File, pkg: String = c.packageName) {
            val pm = c.packageManager
            if (Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
                // The watch app itself: its own screen asks, and carries on once it is allowed. Android won't open settings for an app that isn't showing.
                if (pkg == c.packageName) { tell(c, "needs-permission"); return }
                val ok = runCatching {
                    c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                report(c, if (ok) "update:needs-permission" else "update:unsupported:this watch doesn't let apps install updates; use wireless debugging")
                return
            }
            runCatching {
                val installer = pm.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(pkg)
                    // An app replacing itself may do so without asking again (Android 12 and later).
                    if (pkg == c.packageName && Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { s ->
                    s.openWrite("ultimate-watch", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val done = PendingIntent.getBroadcast(c, id, Intent(c, UpdateResult::class.java).putExtra("face", pkg != c.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    s.commit(done.intentSender)
                }
                if (pkg == c.packageName) tell(c, "installing") else report(c, "update:installing")
            }.onFailure { e -> if (pkg == c.packageName) tell(c, "failed:${e.message ?: e.javaClass.simpleName}") else report(c, "update:failed:${e.message ?: e.javaClass.simpleName}") }
        }
    }
}

/** Android's answer about the install: show its confirmation when it needs one, and tell the phone how it went. */
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        // The watch face is the watch's own business: the phone waits for news of the app only.
        val face = i.getBooleanExtra("face", false)
        fun report(c: Context, text: String) { if (face) FaceActivity.news.value = text.removePrefix("update:") else WatchUpdateService.tell(c, text.removePrefix("update:")) }
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (!face) UpdateNews.confirm = confirm
                confirm?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                report(c, "update:confirm")
            }
            PackageInstaller.STATUS_SUCCESS -> report(c, "update:installed")
            else -> report(c, "update:failed:${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "the watch didn't install it"}")
        }
    }
}

package app.ultimate

import app.ultimate.core.LocalAlive
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import app.ultimate.core.UltimateTheme
import app.ultimate.core.aliveTouch
import app.ultimate.home.UltimateRoot
import app.ultimate.home.EntryOrigin
import app.ultimate.home.YouTarget

class MainActivity : FragmentActivity() {
    companion object { const val EXTRA_TOOL = "app.ultimate.TOOL"; /** Straight to what's new, behind the version number. */ const val EXTRA_NEWS = "app.ultimate.NEWS"; const val EXTRA_SOURCE = "app.ultimate.SOURCE"; const val EXTRA_FILES = "app.ultimate.FILES"; const val EXTRA_ITEM = "app.ultimate.ITEM"; const val EXTRA_QUERY = "app.ultimate.QUERY" }

    private val ultimate get() = application as UltimateApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        // An update that went through is noticed here, on the first start of the new version: Android restarts the app when it replaces itself, so no "installed" answer ever arrives.
        runCatching {
            val code = packageManager.getPackageInfo(packageName, 0).longVersionCode
            val prefs = getSharedPreferences("updates", MODE_PRIVATE)
            val last = prefs.getLong("lastCode", 0L)
            if (last != 0L && last != code) ultimate.insights.count("update.completed")
            prefs.edit().putLong("lastCode", code).apply()
        }
        setContent { app.ultimate.core.AliveBars(this); UltimateTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.aliveTouch(LocalAlive.current)) { UltimateRoot(ultimate); if (BuildConfig.HAS_ORB) app.ultimate.glow.GlowInside(calm = false) } } }
        // A screen that offers a floating window (the dash cam while it records) pops out when you leave Ultimate.
        app.ultimate.core.PopOut.enterNow = { app.ultimate.core.PopOut.enter(this) }
        lifecycleScope.launch {
            var last: app.ultimate.core.PopOut.Offer? = null
            app.ultimate.core.PopOut.offer.collect { o -> if (o != last) { if (o != null || last != null) app.ultimate.core.PopOut.apply(this@MainActivity, o); last = o } }
        }
    }

    override fun onDestroy() {
        app.ultimate.core.PopOut.enterNow = null
        super.onDestroy()
    }

    // Android 12 and later pop out by themselves (auto-enter); older versions are asked here, when you press Home.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && !isInPictureInPictureMode) app.ultimate.core.PopOut.enter(this)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        app.ultimate.core.PopOut.active.value = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        ultimate.inApp.value = true
    }

    override fun onStop() {
        ultimate.inApp.value = false
        ultimate.youLock.onAppBackgrounded()
        app.ultimate.orb.OrbSettings.onLeftApp(this)
        super.onStop()
    }

    // Android lets an app read the clipboard only while it has focus, so each return to Ultimate keeps whatever was copied.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && BuildConfig.HAS_CLIPS) ultimate.clips.captureNow("opened")
        // A newer APK downloaded while Ultimate was closed is offered the next time it opens.
        // The orb comes back whenever Ultimate is opened, if it was left on.
        if (hasFocus && BuildConfig.HAS_ORB) app.ultimate.orb.OrbService.resume(this)
        if (hasFocus && BuildConfig.HAS_FILES) Thread { runCatching { app.ultimate.files.UpdateWatcher.find(this)?.let { app.ultimate.files.UpdateWatcher.notify(this, it) } } }.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        if (intent?.getBooleanExtra(app.ultimate.send.PhoneActions.EXTRA_STOP_RING, false) == true && BuildConfig.HAS_SEND) { ultimate.sendServer.actions.stopRing(); return }
        if (intent?.getBooleanExtra(EXTRA_NEWS, false) == true) { ultimate.shell.showAbout(); return }
        // A finished-work notification names its tool, so tapping it lands there instead of on Home.
        intent?.getStringExtra(EXTRA_TOOL)?.let { id ->
            val files = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(EXTRA_FILES, Uri::class.java) else intent.getParcelableArrayListExtra<Uri>(EXTRA_FILES)).orEmpty()
            val source = intent.getStringExtra(EXTRA_SOURCE)
            val chakra = id == YouTarget.TOOL_ID && source == YouTarget.Chakra.source
            val origin = if (chakra && !ultimate.inApp.value) EntryOrigin.EXTERNAL else EntryOrigin.OTHER
            ultimate.tools.firstOrNull { it.id == id }?.let {
                if (chakra) ultimate.shell.hideAbout()
                ultimate.shell.openFrom(it, origin, app.ultimate.core.ToolLaunch(files, openItemId = intent.getStringExtra(EXTRA_ITEM), query = intent.getStringExtra(EXTRA_QUERY), source = source))
            }
            return
        }
        val uris: List<Uri> = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM),
            )
            Intent.ACTION_SEND_MULTIPLE ->
                (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) ultimate.shell.offerShared(uris, intent?.type)
    }
}

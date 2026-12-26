package app.ultimate.launcher

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.fragment.app.FragmentActivity
import app.ultimate.UltimateApp
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.toArgb
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.orb.OrbService
import app.ultimate.core.UltimateTheme
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * The home screen activity Android shows when you press Home, once you have chosen Ultimate as your home app. It is separate from
 * Ultimate's own window, so opening Ultimate from home and pressing Home again comes back here as with any launcher.
 */
class HomeActivity : FragmentActivity() {
    private val presses = mutableIntStateOf(0)
    private lateinit var repo: LauncherRepo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repo = LauncherRepo.shared(this)
        // Android fades home in over whatever is behind it. With a background of its own the wallpaper is never meant to be seen, so it isn't behind it.
        behind(repo.settings.value.backdrop); lifecycleScope.launch { repo.settings.collect { behind(it.backdrop) } }
        // Home has nowhere to go back to, so Back on the bare home screen does nothing instead of leaving it. This is added before the screen
        // is composed, so every Back handler the screen adds later (closing search, a settings page, the edit panel) is asked first.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = Unit })
        // Newer Android hands Back to the app through its own callback list. This one is asked first and passes it on to the handlers above.
        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { onBackPressedDispatcher.onBackPressed() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
            platformBack = cb
        }
        setContent {
            UltimateTheme {
                val openTool = { tool: String, source: String? -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, tool).also { i -> source?.let { i.putExtra(MainActivity.EXTRA_SOURCE, it) } }) }
                val people = androidx.compose.runtime.remember { People.get(this) }; val who = androidx.compose.runtime.remember { people.now.value }
                val guestApps by people.guestApps.collectAsStateWithLifecycle()
                if (who == PeopleMath.GUEST) GuestHome(repo, guestApps) { swap(PeopleMath.OWNER) }
                else androidx.compose.foundation.layout.Box {
                    LauncherHome(repo, presses.intValue, onOpenUltimate = { startActivity(Intent(this@HomeActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                        onOpenTool = { tool, source -> openTool(tool, source) }, hasDrive = hasDrive, onPerson = ::swap)
                    if (BuildConfig.HAS_ORB) app.ultimate.glow.GlowInside(calm = true)
                }
            }
        }
    }

    /** Somebody else's turn: what belongs to the last one is put away, and home is drawn afresh. */
    private fun swap(id: String) = People.get(this).go(this, id) {
        EdgeRailService.pause(this)
        if (BuildConfig.HAS_ORB && id == PeopleMath.GUEST) stopService(Intent(this, OrbService::class.java))
        EdgeRailService.resume(this); recreate()
    }

    private var backdrop: Backdrop? = null
    private fun behind(b: Backdrop) {
        if (b == backdrop) return; backdrop = b; val show = android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
        if (b == Backdrop.Wallpaper) { window.addFlags(show); window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)) }
        else { window.clearFlags(show); window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(b.colors.first().toArgb())) }
    }

    private var platformBack: OnBackInvokedCallback? = null
    private val hasDrive by lazy { (application as UltimateApp).tools.any { it.id == "drive" } }

    // Launcher Settings also hosts You export.
    override fun onStop() {
        (application as UltimateApp).youLock.onAppBackgrounded()
        super.onStop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) platformBack?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        super.onDestroy()
    }

    /** Home pressed while already home: close search and the letter panel. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); presses.intValue++ }

    override fun onPause() { super.onPause(); AppLeaving.atHome = false }

    /** Apps may have been installed or removed while away. */
    override fun onResume() {
        super.onResume(); AppLeaving.atHome = true
        // The helper you keep on screen is there on home too.
        if (BuildConfig.HAS_ORB) OrbService.resume(this)
; presses.intValue++; lifecycleScope.launch { repo.load() }
        // The opportunistic battery reading: coming home is something you already do, so it costs no wakeup (throttled to 1 per 5 min).
        app.ultimate.battery.BatterySampler.sampleAsync(this, "home")
    }

    companion object {
        /**
         * Whether this edition has the home screen at all. The single-tool editions (Squeeze, Audio, Studio, ...) don't declare this
         * activity, so their Settings leaves the home screen's pages out. A component that has been switched off counts as absent too.
         */
        fun inThisEdition(context: android.content.Context): Boolean = runCatching {
            context.packageManager.resolveActivity(Intent().setClassName(context.packageName, HomeActivity::class.java.name), 0) != null
        }.getOrDefault(false)
    }
}

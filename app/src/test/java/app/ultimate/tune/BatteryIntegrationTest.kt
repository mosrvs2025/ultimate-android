package app.ultimate.tune

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.home.Facts
import app.ultimate.home.FactsCache
import app.ultimate.home.Route
import app.ultimate.home.TodayDashboard
import app.ultimate.launcher.HomeActivity
import app.ultimate.rules.LiveTriggers
import app.ultimate.rules.RulesService
import app.ultimate.timeline.ChargeLog
import app.ultimate.timeline.ChargeReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Robolectric integration tests covering:
 * - ChargeReceiver audit (no dead manifest implicit broadcast receiver) and dynamic process-wide registration
 * - Immediate charging transition logging to both ChargeLog and shared TuneStore
 * - Shared TuneStore persistence, legacy migration, and zero-write 5-min throttling
 * - HomeActivity launcher-resume opportunistic sampling (without starting RulesService)
 * - RulesService LiveTriggers piggyback sampling
 * - TuneCollector per-app OEM-safe fallback navigation skipping unexported activities
 * - Home Battery glance opening Tune Overview (with Android Battery Usage one tap away)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class BatteryIntegrationTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var app: UltimateApp

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        TuneStore.shared(app).clearSamples()
        app.getSharedPreferences("charging", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun stickyBattery(
        level: Int,
        plugged: Int = 0,
        status: Int = if (plugged != 0) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_DISCHARGING,
        tempDeciC: Int = 315,
    ): Intent = Intent(Intent.ACTION_BATTERY_CHANGED)
        .putExtra(BatteryManager.EXTRA_LEVEL, level)
        .putExtra(BatteryManager.EXTRA_SCALE, 100)
        .putExtra(BatteryManager.EXTRA_PLUGGED, plugged)
        .putExtra(BatteryManager.EXTRA_STATUS, status)
        .putExtra(BatteryManager.EXTRA_TEMPERATURE, tempDeciC)

    @Test fun chargeReceiverIsDynamicallyRegisteredNotManifestImplicitAndRecordsImmediately() {
        // Audit invariant: neither edition relies on a broken manifest implicit ACTION_POWER_CONNECTED receiver.
        val manifestReceivers = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_POWER_CONNECTED), 0)
        assertTrue(
            "ChargeReceiver must not be manifest-registered for implicit ACTION_POWER_CONNECTED on Android 8+",
            manifestReceivers.none { it.activityInfo.name.endsWith("ChargeReceiver") },
        )

        // UltimateApp.onCreate() registers ChargeReceiver dynamically while the process is alive.
        assertTrue("ChargeReceiver must be dynamically registered in UltimateApp", ChargeReceiver.isRegistered(app))

        // Seed a recent LauncherResume sample so we prove ChargeCallback bypasses the 5-min throttle.
        val store = TuneStore.shared(app)
        val recentNow = System.currentTimeMillis() - 60_000L
        app.sendStickyBroadcast(stickyBattery(level = 72, plugged = 0))
        val first = BatterySampler.sampleOpportunistic(app, SampleSource.LauncherResume, nowMs = recentNow, elapsedRealtimeMs = 10_000L)
        assertNotNull(first)
        assertTrue(first!!.accepted)

        // Simulate OS delivering ACTION_POWER_CONNECTED to the dynamically registered receiver.
        app.sendStickyBroadcast(stickyBattery(level = 72, plugged = BatteryManager.BATTERY_PLUGGED_AC))
        app.sendBroadcast(Intent(Intent.ACTION_POWER_CONNECTED))
        shadowOf(app.mainLooper).idle()

        assertNotNull("ChargeLog must record plug-in immediately", ChargeLog.current(app))
        val afterPlug = store.loadSamples()
        assertEquals(2, afterPlug.size)
        assertEquals(SampleSource.ChargeCallback, afterPlug.last().source)
        assertTrue(afterPlug.last().charging)

        // Advance time slightly and unplug -> ChargeLog closes session and TuneStore records unplug immediately.
        ChargeLog.plugged(app, at = System.currentTimeMillis() - 60_000L)
        app.sendStickyBroadcast(stickyBattery(level = 85, plugged = 0))
        app.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        shadowOf(app.mainLooper).idle()

        assertNull("ChargeLog must clear ongoing session on unplug", ChargeLog.current(app))
        assertEquals(1, ChargeLog.sessions(app).size)
        val afterUnplug = store.loadSamples()
        assertEquals(3, afterUnplug.size)
        assertEquals(SampleSource.ChargeCallback, afterUnplug.last().source)
        assertFalse(afterUnplug.last().charging)
    }

    @Test fun chargeLogReconcileClearsStaleOpenSessionWithoutFabricatingUnplugTime() {
        ChargeLog.plugged(app, at = 1_000_000L)
        assertNotNull(ChargeLog.current(app, now = 2_000_000L))

        // Process returns while phone is actually unplugged (disconnect happened while dead).
        app.sendStickyBroadcast(stickyBattery(level = 68, plugged = 0))
        ChargeLog.reconcileWithSticky(app)

        assertNull("Stale open session must be cleared when sticky confirms unplugged", ChargeLog.current(app))
        assertTrue("Reconcile must never fabricate an unknown unplug session", ChargeLog.sessions(app).isEmpty())
    }

    @Test fun sharedStoreDoesZeroDiskWritesOnThrottledResumesAndMigratesLegacyPrefs() {
        // Test legacy SharedPreferences migration on a fresh TuneStore instance.
        val legacyFile = File(app.filesDir, "tune_battery_samples.json")
        if (legacyFile.exists()) legacyFile.delete()
        val now = 1_795_000_000_000L
        app.getSharedPreferences("tune", Context.MODE_PRIVATE).edit()
            .putString("samples", "[[${now - 3_600_000L},84,false]]")
            .commit()

        val freshStore = TuneStore(app)
        val migrated = freshStore.loadSamples()
        assertEquals(1, migrated.size)
        assertEquals(84, migrated.first().levelPercent)
        assertEquals(SampleSource.Legacy, migrated.first().source)
        val writesAfterMigration = freshStore.sampleWriteCount

        // First LauncherResume accepted -> 1 disk write.
        val s1 = BatterySample(now, 80, charging = false, elapsedRealtimeMs = 1_000_000L, source = SampleSource.LauncherResume, bootCount = 3)
        assertTrue(freshStore.recordSampleResult(s1).accepted)
        assertEquals(writesAfterMigration + 1, freshStore.sampleWriteCount)

        // Second LauncherResume 90 seconds later -> throttled, ZERO disk writes!
        val s2 = BatterySample(now + 90_000L, 79, charging = false, elapsedRealtimeMs = 1_090_000L, source = SampleSource.LauncherResume, bootCount = 3)
        val r2 = freshStore.recordSampleResult(s2)
        assertFalse(r2.accepted)
        assertEquals("Throttled resume must not touch disk", writesAfterMigration + 1, freshStore.sampleWriteCount)

        // Charging transition 10 seconds later -> accepted immediately, 1 more disk write!
        val s3 = BatterySample(now + 100_000L, 79, charging = true, elapsedRealtimeMs = 1_100_000L, source = SampleSource.ChargeCallback, bootCount = 3)
        assertTrue(freshStore.recordSampleResult(s3).accepted)
        assertEquals(writesAfterMigration + 2, freshStore.sampleWriteCount)
    }

    @Test fun homeActivityResumeRecordsOpportunisticSampleWithoutStartingRulesService() {
        app.sendStickyBroadcast(stickyBattery(level = 77, plugged = 0))
        val store = TuneStore.shared(app)
        val writesBefore = store.sampleWriteCount

        val controller = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        // Allow the IO coroutine in onResume() to complete.
        val deadline = System.currentTimeMillis() + 2_000L
        while (store.loadSamples().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }

        val samples = store.loadSamples()
        assertTrue("HomeActivity.onResume should record an opportunistic sample", samples.isNotEmpty())
        assertEquals(SampleSource.LauncherResume, samples.last().source)
        assertEquals(77, samples.last().levelPercent)
        assertEquals(writesBefore + 1, store.sampleWriteCount)

        // Immediate second resume within 5 min must be throttled with zero additional disk writes.
        controller.pause().resume()
        Thread.sleep(100)
        assertEquals("Immediate second launcher resume must not write to disk", writesBefore + 1, store.sampleWriteCount)

        // Never starts RulesService just to sample battery!
        val startedService = shadowOf(app).nextStartedService
        assertTrue(
            "Launcher sampling must not start RulesService",
            startedService == null || startedService.component?.className != RulesService::class.java.name,
        )
        controller.pause().stop().destroy()
    }

    @Test fun rulesLiveTriggersPiggybacksSamplesWithThrottleAndImmediateTransitions() {
        app.sendStickyBroadcast(stickyBattery(level = 65, plugged = 0))
        val triggers = LiveTriggers(app) {}
        triggers.start()
        try {
            val store = TuneStore.shared(app)
            // First ACTION_BATTERY_CHANGED accepted.
            app.sendBroadcast(stickyBattery(level = 64, plugged = 0))
            shadowOf(app.mainLooper).idle()
            assertEquals(1, store.loadSamples().size)
            assertEquals(SampleSource.RulesCallback, store.loadSamples().last().source)

            // Immediate second ACTION_BATTERY_CHANGED without charging change -> throttled!
            app.sendBroadcast(stickyBattery(level = 63, plugged = 0))
            shadowOf(app.mainLooper).idle()
            assertEquals("Rules battery tick within 5 min must be throttled", 1, store.loadSamples().size)

            // Charging transition on ACTION_BATTERY_CHANGED -> recorded immediately!
            app.sendBroadcast(stickyBattery(level = 63, plugged = BatteryManager.BATTERY_PLUGGED_AC))
            shadowOf(app.mainLooper).idle()
            assertEquals("Charging transition on Rules callback must bypass throttle", 2, store.loadSamples().size)
            assertTrue(store.loadSamples().last().charging)
        } finally {
            triggers.stop()
        }
    }

    @Test fun perAppBatteryNavigationSkipsUnexportedOemActivityAndFallsBackToAppInfo() {
        val spm = shadowOf(app.packageManager)

        // Register an UNEXPORTED APP_BATTERY_SETTINGS activity -> TuneCollector must skip it safely!
        val unexportedComp = ComponentName("com.oem.settings", "com.oem.settings.HiddenAppBattery")
        spm.addActivityIfNotPresent(unexportedComp)
        spm.getInternalMutablePackageInfo("com.oem.settings").activities!!.first().exported = false
        spm.addIntentFilterForActivity(
            unexportedComp,
            IntentFilter(TuneIntents.ACTION_APP_BATTERY_SETTINGS).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("package")
            },
        )

        // Register standard exported APPLICATION_DETAILS_SETTINGS -> TuneCollector must fall back here!
        val appDetailsComp = ComponentName("com.android.settings", "com.android.settings.AppDetails")
        spm.addActivityIfNotPresent(appDetailsComp)
        spm.getInternalMutablePackageInfo("com.android.settings").activities!!.first().apply {
            exported = true
            launchMode = ActivityInfo.LAUNCH_SINGLE_TOP
        }
        spm.addIntentFilterForActivity(
            appDetailsComp,
            IntentFilter(TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("package")
            },
        )

        val collector = TuneCollector(app)
        val result = collector.openTarget(TuneTarget.AppBattery("com.example.chat"))
        assertTrue(result.opened)
        assertTrue("Expected fallback from unexported APP_BATTERY_SETTINGS", result.usedFallback)
        assertTrue(result.message.contains("App info"))

        val launched = shadowOf(app).nextStartedActivity
        assertNotNull(launched)
        assertEquals(TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, launched.action)
        assertEquals("package:com.example.chat", launched.dataString)
    }

    @Test fun homeBatteryCardOpensTuneAndKeepsAndroidBatteryUsageOneTapAway() {
        // Seed FactsCache so TodayDashboard renders the Battery card synchronously in tests.
        val now = System.currentTimeMillis()
        app.sendStickyBroadcast(stickyBattery(level = 78, plugged = 0))
        FactsCache.save(
            app,
            Facts(
                battery = 78,
                charging = false,
                free = 40L shl 30,
                total = 128L shl 30,
                screenMsToday = null,
                notificationsToday = null,
                notificationAccess = null,
                checkupScore = null,
                checkupAt = null,
                updateVersion = null,
                now = now,
            ),
        )
        assertTrue("Ultimate+ must include tune tool", app.tools.any { it.id == "tune" })
        app.shell.showHome()

        compose.setContent { UltimateTheme { TodayDashboard(app) } }
        compose.waitForIdle()

        // Tapping the Battery glance card opens Tune (Overview) via app.shell.
        compose.onNodeWithText("Battery").performClick()
        compose.waitForIdle()
        val route = app.shell.route.value
        assertTrue("Expected Route.InTool for tune, got $route", route is Route.InTool && route.tool.id == "tune")

        // Corner icon keeps Android's own Battery Usage screen one tap away.
        compose.onNodeWithContentDescription("Android battery usage").performClick()
        compose.waitForIdle()
        val started = shadowOf(app).nextStartedActivity
        assertNotNull("Corner shortcut should launch Android battery usage", started)
        assertEquals(Intent.ACTION_POWER_USAGE_SUMMARY, started.action)
    }
}

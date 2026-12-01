package app.ultimate.shots

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.launcher.Looks
import app.ultimate.launcher.tokens
import app.ultimate.tune.ActiveSessionInfo
import app.ultimate.tune.AppCacheEntry
import app.ultimate.tune.AppUsageSample
import app.ultimate.tune.BatterySample
import app.ultimate.tune.BeforeAfterCard
import app.ultimate.tune.DisplayFacts
import app.ultimate.tune.PluggedType
import app.ultimate.tune.RadioAndFootprint
import app.ultimate.tune.ScoreBreakdownCard
import app.ultimate.tune.StandbyBucket
import app.ultimate.tune.StorageFacts
import app.ultimate.tune.ThermalChargingFacts
import app.ultimate.tune.ThermalLevel
import app.ultimate.tune.TuneEngine
import app.ultimate.tune.TuneHudContent
import app.ultimate.tune.TuneInput
import app.ultimate.tune.TuneSnapshot
import app.ultimate.tune.TuneTab
import app.ultimate.tune.TuneUiState
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import app.ultimate.battery.BatteryInsightsBuilder
import app.ultimate.battery.ChargeSpan
import app.ultimate.battery.DrainResult
import app.ultimate.battery.FixFacts
import app.ultimate.battery.FixNow
import app.ultimate.battery.ScreenEvent
import java.time.ZoneOffset

/**
 * Roborazzi renderings for Phase 2 (Tune — unrooted coach): overview, app drain list,
 * display & thermal, storage & cache, before/after comparison, Pulse look, Paper look,
 * and reduced-motion variant. Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class TuneShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val now = 1_795_000_000_000L
    private val min = 60_000L
    private val hour = 3_600_000L

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        compose.onRoot().captureRoboImage(
            out.path,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
            ),
        )
    }

    private fun withAnimatorScale(scale: Float, block: () -> Unit) {
        val resolver = ApplicationProvider.getApplicationContext<UltimateApp>().contentResolver
        val previous = runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        try {
            block()
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, previous)
        }
    }


    // 2.47.1: a realistic day for the battery cards: an evening top-up, a quiet night (a real gap), a midday charge,
    // a short pocket gap, and screen on/off events. Same story as the bake-off fixture.
    private val day = 24 * hour
    private fun bs(hoursAgo: Double, pct: Int, charging: Boolean = false, src: String = "home") = BatterySample(
        now - (hoursAgo * hour).toLong(), pct, charging, boot = 12, source = src, elapsedMs = (30 * hour) - (hoursAgo * hour).toLong(),
        plugged = if (charging) 1 else 0, tempDeciC = if (charging) 365 else 310, interactive = !charging, powerSave = false,
    )
    private fun daySamples() = listOf(
        bs(23.0, 52, true, "charger"), bs(22.0, 74, true, "rules"), bs(21.0, 88, true, "charger"),
        bs(20.5, 88, false, "charger"), bs(11.5, 82), bs(10.5, 75), bs(9.5, 68), bs(8.5, 62),
        bs(8.0, 60, true, "charger"), bs(7.0, 85, true, "charger"),
        bs(6.5, 84, false, "charger"), bs(5.5, 80), bs(4.5, 76), bs(2.0, 71), bs(1.0, 67), bs(0.0, 64, false, "tune"),
    )
    private fun chargeLevels() = listOf(
        Triple(ChargeSpan(now - 3 * day - 1 * hour, now - 3 * day + 7 * hour), 19, 100),
        Triple(ChargeSpan(now - 2 * day - 1 * hour, now - 2 * day + 7 * hour), 24, 100),
        Triple(ChargeSpan(now - 23 * hour, now - 21 * hour), 52, 88),
        Triple(ChargeSpan(now - 8 * hour, now - 7 * hour), 60, 85),
    )
    private fun screenEvents() = listOf(
        ScreenEvent(now - 21 * hour, false), ScreenEvent(now - 11 * hour - 30 * min, true),
        ScreenEvent(now - 8 * hour, false), ScreenEvent(now - 6 * hour - 30 * min, true),
        ScreenEvent(now - 4 * hour - 30 * min, false), ScreenEvent(now - 2 * hour, true),
    )

    /** Battery cards for [base]: insights from the fixture, and a Fix Now list where the refresh rate was changed (re-measured,
     *  so verified), Battery Protection was reviewed, and one item was dismissed. */
    private fun withBattery(base: TuneUiState): TuneUiState {
        val report = base.report!!
        val insights = BatteryInsightsBuilder.build(daySamples(), chargeLevels().map { it.first }, screenEvents(), now, ZoneOffset.UTC, chargeLevels())
        fun facts(hz: Float) = FixFacts(false, 60_000L, true, hz, 60, 64, false, (insights.latest as? DrainResult.Rate)?.pctPerHour,
            report.rankedApps.firstOrNull { it.score >= TuneEngine.HEAVY_BG_APP_SCORE && it.backgroundServiceMs24h > 0L }?.let { it.packageName to it.label })
        val (_, r1) = FixNow.evaluate(facts(120f), emptyMap(), now - hour)
        val (_, r2) = FixNow.evaluate(facts(60f), r1, now)
        val r3 = FixNow.dismiss(FixNow.markReviewed(r2, "battery_protection", now), "adaptive_battery", now)
        return base.copy(battery = insights, screenAccess = true, fixNow = FixNow.evaluate(facts(60f), r3, now).first)
    }

    private fun sampleState(withImprovedAfter: Boolean = true): TuneUiState {
        val input = TuneInput(
            measuredAtMs = now,
            usageAccess = true,
            selfStandbyBucket = StandbyBucket.Active,
            appUsage = listOf(
                AppUsageSample(
                    packageName = "com.social.pulsechat",
                    label = "PulseChat",
                    system = false,
                    foregroundMs24h = 6 * min,
                    backgroundServiceMs24h = 3 * hour + 12 * min,
                    openCount24h = 2,
                    serviceWakeups24h = 18,
                    hasBackgroundLocation = true,
                ),
                AppUsageSample(
                    packageName = "com.shopping.deals",
                    label = "FlashDeals",
                    system = false,
                    foregroundMs24h = 2 * min,
                    backgroundServiceMs24h = 1 * hour + 25 * min,
                    openCount24h = 0,
                    serviceWakeups24h = 14,
                    observedStandbyBucket = StandbyBucket.Rare,
                ),
                AppUsageSample(
                    packageName = "com.media.stream",
                    label = "StreamBox",
                    system = false,
                    foregroundMs24h = 2 * hour + 15 * min,
                    backgroundServiceMs24h = 18 * min,
                    openCount24h = 11,
                    serviceWakeups24h = 3,
                ),
                AppUsageSample(
                    packageName = "com.maps.nav",
                    label = "RoadMap",
                    system = false,
                    foregroundMs24h = 42 * min,
                    backgroundServiceMs24h = 12 * min,
                    openCount24h = 4,
                    serviceWakeups24h = 2,
                ),
            ),
            display = DisplayFacts(
                refreshRateHz = if (withImprovedAfter) 60f else 120f,
                supportedRefreshRatesHz = listOf(60f, 120f),
                screenTimeoutMs = if (withImprovedAfter) 60_000L else 5 * min,
                brightnessRaw = if (withImprovedAfter) 128 else 224,
                adaptiveBrightness = withImprovedAfter,
                animatorScale = 1.0f,
                transitionScale = 1.0f,
                windowScale = 1.0f,
                developerOptionsEnabled = true,
            ),
            thermal = ThermalChargingFacts(
                thermalStatus = if (withImprovedAfter) ThermalLevel.Light else ThermalLevel.Moderate,
                thermalHeadroom = if (withImprovedAfter) 0.42f else 0.81f,
                batteryPercent = 64,
                batteryTempC = if (withImprovedAfter) 38.6f else 41.8f,
                batteryVoltageMv = 4_180,
                currentNowUa = 450_000,
                charging = false,
                plugged = PluggedType.Unplugged,
                batteryHealth = "Good",
                batteryCycles = 312,
                powerSaveMode = false,
            ),
            storage = StorageFacts(
                totalBytes = 256L shl 30,
                freeBytes = 42L shl 30,
                ultimateCacheBytes = 18L shl 20,
                appCaches = listOf(
                    AppCacheEntry("com.media.stream", "StreamBox", 482L shl 20, 610L shl 20, 140L shl 20),
                    AppCacheEntry("com.social.pulsechat", "PulseChat", 264L shl 20, 890L shl 20, 118L shl 20),
                    AppCacheEntry("com.maps.nav", "RoadMap", 190L shl 20, 520L shl 20, 210L shl 20),
                    AppCacheEntry("com.shopping.deals", "FlashDeals", 96L shl 20, 120L shl 20, 64L shl 20),
                ),
            ),
            radios = RadioAndFootprint(
                wifiOn = true,
                bluetoothOn = true,
                locationOn = true,
                airplaneModeOn = false,
                activeUltimateSessions = listOf(
                    ActiveSessionInfo("echo", "Echo", "Echo is listening for movement", sensitive = true, startedAt = now - 12 * min),
                ),
            ),
            batterySamples = daySamples(),
        )
        val report = TuneEngine.analyse(input)
        val baseline = TuneSnapshot(
            atMs = now - 2 * hour,
            score = 54,
            drainPctPerHour = 8.2f,
            backgroundHeavyApps = 4,
            refreshRateHz = 120,
            brightnessPercent = 88,
            screenTimeoutMs = 5 * min,
            batteryTempC = 42.1f,
            storageFreePct = 15,
            ultimateCacheBytes = 56L shl 20,
            activeUltimateSessions = 2,
        )
        return TuneUiState(
            loading = false,
            report = report,
            baseline = baseline,
            comparison = TuneEngine.compareSnapshots(baseline, report.snapshot),
            bannerMessage = null,
        ).let(::withBattery)
    }

    private fun renderTab(name: String, tab: TuneTab, look: LookTokens, animScale: Float = 1f, state: TuneUiState = sampleState()) {
        assumeTrue(dir != null)
        withAnimatorScale(animScale) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        TuneHudContent(
                            state = state,
                            selectedTab = tab,
                            onSelectTab = {},
                            onRefresh = {},
                            onSaveBaseline = {},
                            onClearBaseline = {},
                            onOpenTarget = {},
                            onRunOwnAction = {},
                            onClearUltimateCache = {},
                            onDismissBanner = {},
                            onExit = {},
                            showShellActions = false,
                        )
                    }
                }
            }
            compose.mainClock.advanceTimeBy(600)
            save(name)
        }
    }

    /** The whole Overview in one tall shot: score, 24 h battery chart, screen-off/overnight, habits, Fix Now. */
    @Config(qualifiers = "+h2300dp")
    @Test fun tuneBatteryOverviewPulse() = renderTab("tune-battery-overview-pulse", TuneTab.Overview, LookTokens.Pulse)

    /** Honest empty state: one reading, no Usage Access; nothing is drawn or estimated. */
    @Config(qualifiers = "+h1400dp")
    @Test fun tuneBatteryEmptyPulse() {
        val base = sampleState()
        renderTab("tune-battery-empty-pulse", TuneTab.Overview, LookTokens.Pulse, state = base.copy(
            battery = BatteryInsightsBuilder.build(listOf(bs(0.0, 74, false, "tune")), emptyList(), null, now, ZoneOffset.UTC),
            screenAccess = false, fixNow = emptyList(),
        ))
    }

    @Test fun tuneOverviewPulse() = renderTab("tune-overview-pulse", TuneTab.Overview, LookTokens.Pulse)

    @Test fun tuneAppsPulse() = renderTab("tune-apps-pulse", TuneTab.Apps, LookTokens.Pulse)

    @Test fun tuneDisplayThermalPulse() = renderTab("tune-display-thermal-pulse", TuneTab.DisplayHeat, LookTokens.Pulse)

    @Test fun tuneStoragePulse() = renderTab("tune-storage-pulse", TuneTab.Storage, LookTokens.Pulse)

    @Test fun tuneOverviewPaper() {
        val paperLook = Looks.paper.apply(LauncherSettings()).tokens()
        renderTab("tune-overview-paper", TuneTab.Overview, paperLook)
    }

    @Test fun tuneOverviewReducedMotion() = renderTab("tune-overview-reduced-motion", TuneTab.Overview, LookTokens.Pulse, animScale = 0f)

    @Test fun tuneBeforeAfterPulse() {
        assumeTrue(dir != null)
        withAnimatorScale(1f) {
            val state = sampleState()
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(Backdrop.Pulse.colors))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BeforeAfterCard(
                                baseline = state.baseline,
                                comparison = state.comparison,
                                onSaveBaseline = {},
                                onClearBaseline = {},
                                onRemeasure = {},
                                initiallyExpanded = true,
                            )
                            ScoreBreakdownCard(state.report!!.score)
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save("tune-before-after-pulse")
        }
    }
}

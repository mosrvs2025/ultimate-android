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
import app.ultimate.tune.ChargeSession
import app.ultimate.tune.ChargingHabitsCard
import app.ultimate.tune.ChargingStatus
import app.ultimate.tune.DisplayFacts
import app.ultimate.tune.FixNowItemCard
import app.ultimate.tune.FixNowMemory
import app.ultimate.tune.PluggedType
import app.ultimate.tune.RadioAndFootprint
import app.ultimate.tune.SampleSource
import app.ultimate.tune.ScoreBreakdownCard
import app.ultimate.tune.ScreenStateEvent
import app.ultimate.tune.StandbyBucket
import app.ultimate.tune.StorageFacts
import app.ultimate.tune.ThermalChargingFacts
import app.ultimate.tune.ThermalLevel
import app.ultimate.tune.TimelineRange
import app.ultimate.tune.TuneEngine
import app.ultimate.tune.TuneFixNow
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
import java.util.Calendar
import java.util.TimeZone

/**
 * Roborazzi renderings for Tune Battery Intelligence v1:
 * Overview with 24 h timeline + honest gaps + screen-off/overnight + Fix Now (Pulse, Paper, reduced motion),
 * empty-history Overview state, Fix Now & Charging Habits detail cards, Apps usage estimates,
 * Heat & Display, Storage, and Before/After comparison.
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class TuneShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val utc = TimeZone.getTimeZone("UTC")
    private val min = 60_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun utcMs(year: Int, month: Int, dayOfMonth: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, dayOfMonth, h, m, 0)
        }.timeInMillis

    private val now = utcMs(2026, 11, 20, 18, 0)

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

    private fun s(
        hoursAgo: Double,
        pct: Int,
        charging: Boolean = false,
        source: SampleSource = SampleSource.LauncherResume,
    ): BatterySample {
        val wall = now - (hoursAgo * hour).toLong()
        val elapsed = (30 * hour) - (hoursAgo * hour).toLong()
        return BatterySample(
            wallTimeMs = wall,
            levelPercent = pct,
            charging = charging,
            elapsedRealtimeMs = elapsed,
            pluggedType = if (charging) PluggedType.Ac else PluggedType.Unplugged,
            chargingStatus = if (charging) ChargingStatus.Charging else ChargingStatus.Discharging,
            temperatureDeciC = if (charging) 365 else 310,
            chargeCounterUah = 3_120_000L,
            interactive = !charging,
            powerSaveMode = false,
            source = source,
            bootCount = 12,
        )
    }

    private fun sampleState(withImprovedAfter: Boolean = true): TuneUiState {
        val samples24h = listOf(
            // Evening before: quick top-up to 88%
            s(23.0, 52, charging = true, source = SampleSource.ChargeCallback),
            s(22.0, 74, charging = true, source = SampleSource.RulesCallback),
            s(21.0, 88, charging = true, source = SampleSource.ChargeCallback),
            // Overnight unplugged (21h -> 11.5h ago: 88% -> 82%, idle all night with honest gap in between!)
            s(20.5, 88, charging = false, source = SampleSource.ChargeCallback),
            // 7-hour overnight sleep (honest gap in samples between 20.5h and 11.5h ago!)
            s(11.5, 82, charging = false, source = SampleSource.LauncherResume),
            // Morning active use
            s(10.5, 75, charging = false, source = SampleSource.LauncherResume),
            s(9.5, 68, charging = false, source = SampleSource.LauncherResume),
            s(8.5, 62, charging = false, source = SampleSource.LauncherResume),
            // Midday charging band (8h -> 7h ago)
            s(8.0, 60, charging = true, source = SampleSource.ChargeCallback),
            s(7.0, 85, charging = true, source = SampleSource.ChargeCallback),
            // Afternoon unplugged curve down to 64%
            s(6.5, 84, charging = false, source = SampleSource.ChargeCallback),
            s(5.5, 80, charging = false, source = SampleSource.LauncherResume),
            s(4.5, 76, charging = false, source = SampleSource.LauncherResume),
            // 2.5h Doze / pocket gap (4.5h -> 2h ago)
            s(2.0, 71, charging = false, source = SampleSource.LauncherResume),
            s(1.0, 67, charging = false, source = SampleSource.LauncherResume),
            s(0.0, 64, charging = false, source = SampleSource.TuneRefresh),
        )
        val sessions = listOf(
            ChargeSession(now - 3 * day - 1 * hour, now - 3 * day + 7 * hour, 19, 100),
            ChargeSession(now - 2 * day - 1 * hour, now - 2 * day + 7 * hour, 24, 100),
            ChargeSession(now - 23 * hour, now - 21 * hour, 52, 88),
            ChargeSession(now - 8 * hour, now - 7 * hour, 60, 85),
        )
        val screenEvents = listOf(
            ScreenStateEvent(now - 21 * hour, interactive = false),
            ScreenStateEvent(now - 11 * hour - 30 * min, interactive = true),
            ScreenStateEvent(now - 8 * hour, interactive = false),
            ScreenStateEvent(now - 6 * hour - 30 * min, interactive = true),
            ScreenStateEvent(now - 4 * hour - 30 * min, interactive = false),
            ScreenStateEvent(now - 2 * hour, interactive = true),
        )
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
                batteryTempC = if (withImprovedAfter) 36.2f else 41.8f,
                batteryVoltageMv = 4_020,
                currentNowUa = 450_000,
                charging = false,
                plugged = PluggedType.Unplugged,
                batteryHealth = "Good",
                batteryCycles = 312,
                powerSaveMode = false,
                chargeCounterUah = 3_120_000L,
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
            batterySamples = samples24h,
            chargeSessions = sessions,
            screenEvents = screenEvents,
            fixNowMemory = FixNowMemory(
                verifiedIds = setOf(TuneFixNow.ID_DISPLAY_REFRESH),
                reviewedIds = setOf(TuneFixNow.ID_BATTERY_PROTECTION),
            ),
            timeZoneId = "UTC",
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
            timelineRange = TimelineRange.Last24h,
        )
    }

    private fun emptyHistoryState(): TuneUiState {
        val input = TuneInput(
            measuredAtMs = now,
            usageAccess = false,
            selfStandbyBucket = StandbyBucket.Active,
            appUsage = emptyList(),
            display = DisplayFacts(120f, listOf(60f, 120f), 120_000L, 190, false, 1.0f, 1.0f, 1.0f, false),
            thermal = ThermalChargingFacts(ThermalLevel.None, null, 74, 30.2f, 3_980, null, false, PluggedType.Unplugged, "Good", null, false, null),
            storage = StorageFacts(128L shl 30, 54L shl 30, 2L shl 20, appCaches = null),
            radios = RadioAndFootprint(true, false, true, false, emptyList()),
            batterySamples = listOf(s(0.0, 74, charging = false, source = SampleSource.TuneRefresh)),
            chargeSessions = emptyList(),
            screenEvents = emptyList(),
            timeZoneId = "UTC",
        )
        return TuneUiState(
            loading = false,
            report = TuneEngine.analyse(input),
            baseline = null,
            comparison = null,
            bannerMessage = null,
            timelineRange = TimelineRange.Last24h,
        )
    }

    private fun renderTab(
        name: String,
        tab: TuneTab,
        look: LookTokens,
        animScale: Float = 1f,
        state: TuneUiState = sampleState(),
    ) {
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

    @Test fun tuneOverviewPulse() = renderTab("tune-overview-pulse", TuneTab.Overview, LookTokens.Pulse)

    @Test fun tuneOverviewEmptyPulse() = renderTab("tune-overview-empty-pulse", TuneTab.Overview, LookTokens.Pulse, state = emptyHistoryState())

    @Test fun tuneAppsPulse() = renderTab("tune-apps-pulse", TuneTab.Apps, LookTokens.Pulse)

    @Test fun tuneDisplayThermalPulse() = renderTab("tune-display-thermal-pulse", TuneTab.DisplayHeat, LookTokens.Pulse)

    @Test fun tuneStoragePulse() = renderTab("tune-storage-pulse", TuneTab.Storage, LookTokens.Pulse)

    @Test fun tuneOverviewPaper() {
        val paperLook = Looks.paper.apply(LauncherSettings()).tokens()
        renderTab("tune-overview-paper", TuneTab.Overview, paperLook)
    }

    @Test fun tuneOverviewReducedMotion() = renderTab("tune-overview-reduced-motion", TuneTab.Overview, LookTokens.Pulse, animScale = 0f)

    @Test fun tuneFixNowAndHabitsPulse() {
        assumeTrue(dir != null)
        withAnimatorScale(1f) {
            val report = sampleState().report!!
            val suggestedApp = report.fixNow.first { it.id.startsWith(TuneFixNow.PREFIX_APP_DRAIN) }
            val verifiedDisplay = report.fixNow.first { it.id == TuneFixNow.ID_DISPLAY_REFRESH }
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(Backdrop.Pulse.colors))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FixNowItemCard(
                                item = suggestedApp,
                                onAct = {},
                                onMarkReviewed = {},
                                onDismiss = {},
                            )
                            FixNowItemCard(
                                item = verifiedDisplay,
                                onAct = {},
                                onMarkReviewed = {},
                                onDismiss = {},
                            )
                            ChargingHabitsCard(
                                habits = report.chargingHabits,
                                onOpenProtection = {},
                                onMarkReviewed = {},
                            )
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(400)
            save("tune-fix-now-habits-pulse")
        }
    }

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

package app.ultimate.shots

import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.identities.CandidateScore
import app.ultimate.identities.EvidenceItem
import app.ultimate.identities.IdentitiesHudContent
import app.ultimate.identities.IdentitiesTab
import app.ultimate.identities.IdentitiesUiState
import app.ultimate.identities.IdentityConfig
import app.ultimate.identities.IdentityDecision
import app.ultimate.identities.IdentityId
import app.ultimate.identities.IdentityKind
import app.ultimate.identities.LearnedPlace
import app.ultimate.identities.PowerBudgetReport
import app.ultimate.identities.RadioHasher
import app.ultimate.identities.SchedulerMode
import app.ultimate.identities.SignalAvailability
import app.ultimate.identities.SignalKind
import app.ultimate.identities.SignalStatus
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.launcher.Looks
import app.ultimate.launcher.tokens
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

/**
 * Roborazzi renderings for Phase 3 (Identities engine):
 * overview (Pulse & Paper), evidence/signal details, learned places with correction UI,
 * privacy & battery panel, permissions-denied / Unknown state, and reduced-motion variant.
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class IdentityShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val hasher = RadioHasher("roborazzi_shot_salt_0123456789abcdef")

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

    private fun sampleConfidentState(): IdentitiesUiState {
        val homeWifi = hasher.hashWifiScan(mapOf("aa:bb:cc:11:22:01" to -48, "aa:bb:cc:11:22:02" to -61, "aa:bb:cc:11:22:03" to -74))
        val workWifi = hasher.hashWifiScan(mapOf("dd:ee:ff:33:44:01" to -52, "dd:ee:ff:33:44:02" to -64))
        val gymWifi = hasher.hashWifiScan(mapOf("77:88:99:55:66:01" to -56))

        val places = listOf(
            LearnedPlace(
                id = "place_home",
                identityKind = IdentityKind.Home,
                label = "Home",
                confirmed = true,
                sampleCount = 18,
                wifiCentroid = homeWifi.mapValues { it.value.toDouble() },
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid("aa:bb:cc:11:22:01")),
                bluetoothHashes = setOfNotNull(hasher.hashBluetoothAddress("11:22:33:44:55:01")),
            ),
            LearnedPlace(
                id = "place_work",
                identityKind = IdentityKind.Work,
                label = "Work",
                confirmed = true,
                sampleCount = 12,
                wifiCentroid = workWifi.mapValues { it.value.toDouble() },
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid("dd:ee:ff:33:44:01")),
            ),
            LearnedPlace(
                id = "place_gym",
                identityKind = IdentityKind.Gym,
                label = "Gym",
                confirmed = true,
                sampleCount = 5,
                wifiCentroid = gymWifi.mapValues { it.value.toDouble() },
                connectedWifiHashes = setOfNotNull(hasher.hashWifiBssid("77:88:99:55:66:01")),
            ),
            LearnedPlace(
                id = "place_kitchen",
                identityKind = IdentityKind.Custom,
                label = "Kitchen at night",
                confirmed = false,
                sampleCount = 2,
                wifiCentroid = homeWifi.mapValues { it.value.toDouble() - 6.0 },
            ),
        )

        val homeId = IdentityId(IdentityKind.Home, "Home", "place_home")
        val evidence = listOf(
            EvidenceItem(SignalKind.Wifi, "familiar Home Wi-Fi (89% match)", 0.74, supports = true),
            EvidenceItem(SignalKind.Light, "dim room (38 lux)", 0.24, supports = true),
            EvidenceItem(SignalKind.Wifi, "connected to Home Wi-Fi", 0.24, supports = true),
            EvidenceItem(SignalKind.Motion, "phone is still", 0.16, supports = true),
            EvidenceItem(SignalKind.Time, "typical hour for Home", 0.14, supports = true),
        )
        val decision = IdentityDecision(
            identity = homeId,
            confidence = 0.86,
            explanation = "Home, because familiar Home Wi-Fi (89% match) and dim room (38 lux), 86%",
            evidence = evidence,
            candidates = listOf(
                CandidateScore(homeId, 0.86, evidence, "place_home", hasActiveWitness = true),
                CandidateScore(IdentityId.SLEEPING, 0.22, emptyList(), hasActiveWitness = false),
                CandidateScore(IdentityId.WORK, 0.08, emptyList(), "place_work", hasActiveWitness = false),
            ),
            evaluatedAtMs = 1_795_000_000_000L,
        )

        val statuses = mapOf(
            SignalKind.Motion to SignalStatus(SignalKind.Motion, SignalAvailability.Active, "Still (100 samples)"),
            SignalKind.Light to SignalStatus(SignalKind.Light, SignalAvailability.Active, "38 lux"),
            SignalKind.Proximity to SignalStatus(SignalKind.Proximity, SignalAvailability.Active, "Open"),
            SignalKind.Barometer to SignalStatus(SignalKind.Barometer, SignalAvailability.Active, "1013.4 hPa"),
            SignalKind.Steps to SignalStatus(SignalKind.Steps, SignalAvailability.Active, "0 steps/min"),
            SignalKind.Charging to SignalStatus(SignalKind.Charging, SignalAvailability.Active, "On battery"),
            SignalKind.Time to SignalStatus(SignalKind.Time, SignalAvailability.Active, "20:00 · Weekday"),
            SignalKind.Wifi to SignalStatus(SignalKind.Wifi, SignalAvailability.Active, "3 hashed APs (cached)"),
            SignalKind.Bluetooth to SignalStatus(SignalKind.Bluetooth, SignalAvailability.Quiet, "No car Bluetooth connected"),
            SignalKind.Health to SignalStatus(SignalKind.Health, SignalAvailability.PermissionDenied, "Not granted in Health tool (never prompted here)"),
            SignalKind.MicBands to SignalStatus(SignalKind.MicBands, SignalAvailability.DisabledByUser, "Off by default · bands only, zero buffers kept"),
            SignalKind.CoarseGps to SignalStatus(SignalKind.CoarseGps, SignalAvailability.DisabledByUser, "Off by default · never needed for Home/Work"),
        )

        val budget = PowerBudgetReport(
            enabled = true,
            measured = true,
            burstCount = 14,
            observedWindowMs = 42 * 60_000L,
            totalActiveBurstMs = 48_000L,
            activeDutyCyclePct = 1.9,
            screenOffActiveWifiScans = 0,
            screenOffHighRateImuBursts = 0,
            measuredMahInWindow = 0.14,
            estimatedMahPerDay = 4.8,
            batteryCapacityMah = 5_000.0,
            estimatedBatteryPctPerDay = 0.10,
            modeLabel = SchedulerMode.IdleStill.label,
            capsSummary = "Screen-off Wi-Fi scans: 0 · Mic: Off · GPS: Off",
            summaryLine = "~4.8 mAh/day (~0.10%/day) · 1.9% duty",
        )

        return IdentitiesUiState(
            config = IdentityConfig(enabled = true, micBandsEnabled = false, coarseGpsEnabled = false),
            decision = decision,
            signalStatuses = statuses,
            places = places,
            exampleCount = 6,
            powerBudget = budget,
            storageBytes = 1_840L,
        )
    }

    private fun sampleDeniedUnknownState(): IdentitiesUiState {
        val statuses = mapOf(
            SignalKind.Motion to SignalStatus(SignalKind.Motion, SignalAvailability.Quiet, "No IMU samples yet"),
            SignalKind.Light to SignalStatus(SignalKind.Light, SignalAvailability.Quiet, "Waiting for light change"),
            SignalKind.Proximity to SignalStatus(SignalKind.Proximity, SignalAvailability.Quiet, "Waiting"),
            SignalKind.Barometer to SignalStatus(SignalKind.Barometer, SignalAvailability.Unavailable, "No barometer"),
            SignalKind.Steps to SignalStatus(SignalKind.Steps, SignalAvailability.PermissionDenied, "Physical activity permission denied"),
            SignalKind.Charging to SignalStatus(SignalKind.Charging, SignalAvailability.Active, "AC charger"),
            SignalKind.Time to SignalStatus(SignalKind.Time, SignalAvailability.Active, "22:00 · Weekday"),
            SignalKind.Wifi to SignalStatus(SignalKind.Wifi, SignalAvailability.PermissionDenied, "Location permission denied — Wi-Fi off"),
            SignalKind.Bluetooth to SignalStatus(SignalKind.Bluetooth, SignalAvailability.PermissionDenied, "Nearby devices permission denied"),
            SignalKind.Health to SignalStatus(SignalKind.Health, SignalAvailability.PermissionDenied, "Not granted in Health tool (never prompted here)"),
            SignalKind.MicBands to SignalStatus(SignalKind.MicBands, SignalAvailability.DisabledByUser, "Off by default · bands only, zero buffers kept"),
            SignalKind.CoarseGps to SignalStatus(SignalKind.CoarseGps, SignalAvailability.DisabledByUser, "Off by default · never needed for Home/Work"),
        )
        return IdentitiesUiState(
            config = IdentityConfig(enabled = true, micBandsEnabled = false, coarseGpsEnabled = false),
            decision = IdentityDecision(
                identity = IdentityId.UNKNOWN,
                confidence = 0.0,
                explanation = "Unknown — waiting for active sensors or optional radio permissions",
                evidence = emptyList(),
                candidates = emptyList(),
                thinEvidence = true,
            ),
            signalStatuses = statuses,
            places = emptyList(),
            exampleCount = 0,
            powerBudget = PowerBudgetReport(
                enabled = true,
                measured = false,
                burstCount = 1,
                observedWindowMs = 45_000L,
                totalActiveBurstMs = 4_000L,
                activeDutyCyclePct = 8.9,
                screenOffActiveWifiScans = 0,
                screenOffHighRateImuBursts = 0,
                measuredMahInWindow = 0.01,
                estimatedMahPerDay = null,
                batteryCapacityMah = 5_000.0,
                estimatedBatteryPctPerDay = null,
                modeLabel = SchedulerMode.IdleStill.label,
                capsSummary = "Screen-off Wi-Fi scans: 0 · Mic: Off · GPS: Off",
                summaryLine = "Measuring… (1 burst recorded)",
            ),
            storageBytes = 256L,
        )
    }

    private fun render(
        name: String,
        state: IdentitiesUiState,
        tab: IdentitiesTab,
        look: LookTokens = LookTokens.Pulse,
        animScale: Float = 1f,
        showRationale: Boolean = false,
        showCorrection: Boolean = false,
        scan: app.ultimate.identities.ScanState = app.ultimate.identities.ScanState(),
        now: Long = System.currentTimeMillis(),
    ) {
        assumeTrue(dir != null)
        withAnimatorScale(animScale) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides look) {
                        IdentitiesHudContent(
                            state = state,
                            selectedTab = tab,
                            showOptInRationale = showRationale,
                            onSelectTab = {},
                            onToggleEnabled = {},
                            onConfirmEnableWithPermissions = {},
                            onConfirmEnableBasicOnly = {},
                            onCancelRationale = {},
                            onRequestOptionalPermissions = {},
                            onToggleMicBands = {},
                            onToggleCoarseGps = {},
                            onRefresh = {},
                            onConfirmCurrent = {},
                            onCorrectCurrent = { _, _ -> },
                            onConfirmPlace = {},
                            onRenamePlace = { _, _ -> },
                            onForgetPlace = {},
                            onExport = {},
                            onClearExportPreview = {},
                            onDeleteAll = {},
                            onDismissBanner = {},
                            onExit = {},
                            showShellActions = false,
                            initiallyShowCorrection = showCorrection,
                            scan = scan, now = now,
                            hereDoes = setOf(app.ultimate.identities.HereDo.Vibrate),
                        )
                    }
                }
            }
            compose.mainClock.advanceTimeBy(600)
            save(name)
        }
    }

    /** Made-up networks and devices. */
    private fun around(): List<app.ultimate.identities.Heard> {
        val w = app.ultimate.identities.RadioKind.Wifi; val t = app.ultimate.identities.RadioKind.Tower; val b = app.ultimate.identities.RadioKind.Bluetooth
        return listOf(app.ultimate.identities.Heard(w, "w:1", "Break room", -44, "5 GHz · you're on it", yours = true), app.ultimate.identities.Heard(w, "w:2", "Stockroom", -58, "2.4 GHz"), app.ultimate.identities.Heard(w, "w:3", "Guest", -66, "5 GHz"),
            app.ultimate.identities.Heard(w, "w:4", "Hidden network", -81, "2.4 GHz"), app.ultimate.identities.Heard(w, "w:5", "Coffee cart", -77, "5 GHz"), app.ultimate.identities.Heard(t, "t:1", "Example Mobile 5G", -88, "Your phone is on it", yours = true),
            app.ultimate.identities.Heard(t, "t:2", "4G", -104, "Next in line"), app.ultimate.identities.Heard(b, "b:1", "My watch", -52, "Paired with you", yours = true), app.ultimate.identities.Heard(b, "b:2", "Till printer", -71),
            app.ultimate.identities.Heard(b, "b:3", "Unnamed device", -86, named = false), app.ultimate.identities.Heard(b, "b:4", "Something by Apple", -78, named = false))
    }

    @Test fun identityScanWhileListening() =
        render("identity-scan-live", sampleConfidentState(), IdentitiesTab.Scan, scan = app.ultimate.identities.ScanState(scanning = true, heard = around().take(7), place = "p", label = "Work"))

    @Test fun identityScanAgainstItsBlueprint() {
        val kept = app.ultimate.identities.Blueprints.merge(null, "p", "Work", around().filter { it.name != "Coffee cart" } + app.ultimate.identities.Heard(app.ultimate.identities.RadioKind.Wifi, "w:9", "Old printer", -70), System.currentTimeMillis() - 7_200_000)
        render("identity-scan-blueprint", sampleConfidentState(), IdentitiesTab.Scan, scan = app.ultimate.identities.ScanState(heard = around(), at = 1, place = "p", label = "Work", blueprint = kept))
    }

    /** Made-up days: at home, at work, home again. */
    @Test fun identityNowKnowsHowLong() {
        val z = java.time.ZoneId.systemDefault(); fun t(d: Int, h: Int, m: Int = 0) = java.time.LocalDate.of(2026, 1, 5).plusDays(d.toLong()).atTime(h, m).atZone(z).toInstant().toEpochMilli()
        val past = (0..3).flatMap { d -> listOf(app.ultimate.identities.Stay("place_home", t(d, 0), t(d, 7, 40), t(d, 7, 41), true), app.ultimate.identities.Stay("place_work", t(d, 8, 5), t(d, 16, 35), t(d, 16, 36), true),
            app.ultimate.identities.Stay("place_gym", t(d, 17), t(d, 18, 10), t(d, 18, 11), true), app.ultimate.identities.Stay("place_home", t(d, 18, 30), t(d + 1, 0) - 1, t(d + 1, 0) - 1)) }
        val today = listOf(app.ultimate.identities.Stay("place_home", t(4, 0), t(4, 7, 45), t(4, 7, 46), true), app.ultimate.identities.Stay("place_work", t(4, 8, 5), t(4, 14, 30)))
        val s = sampleConfidentState(); val work = s.copy(stays = past + today, decision = s.decision.copy(identity = IdentityId(IdentityKind.Work, "Work", "place_work")))
        render("identity-stays", work, IdentitiesTab.Overview, now = t(4, 14, 35))
        assumeTrue(dir != null); compose.onNodeWithTag("places-list").performScrollToKey("stays"); compose.mainClock.advanceTimeBy(600); save("identity-stays-day")
        compose.onNodeWithContentDescription("The day before").performClick(); compose.mainClock.advanceTimeBy(600); compose.onNodeWithText("Yesterday").assertExists(); compose.onNodeWithText("Gym").assertExists()
    }

    @Test fun identityOverviewPulse() =
        render("identity-overview-pulse", sampleConfidentState(), IdentitiesTab.Overview, LookTokens.Pulse)

    @Test fun identityEvidenceAndSignalsPulse() =
        render("identity-signals-pulse", sampleConfidentState(), IdentitiesTab.Signals, LookTokens.Pulse)

    @Test fun identityPlacesCorrectionPulse() =
        render("identity-places-correction-pulse", sampleConfidentState(), IdentitiesTab.Places, LookTokens.Pulse, showCorrection = true)

    @Test fun identityPrivacyBatteryPulse() =
        render("identity-privacy-battery-pulse", sampleConfidentState(), IdentitiesTab.Privacy, LookTokens.Pulse)

    @Test fun identityPermissionsDeniedUnknownPulse() =
        render("identity-denied-unknown-pulse", sampleDeniedUnknownState(), IdentitiesTab.Overview, LookTokens.Pulse, showRationale = false)

    @Test fun identityOptInRationalePulse() =
        render(
            "identity-opt-in-rationale-pulse",
            sampleDeniedUnknownState().copy(config = IdentityConfig.DEFAULT),
            IdentitiesTab.Overview,
            LookTokens.Pulse,
            showRationale = true,
        )

    @Test fun identityOverviewReducedMotion() =
        render("identity-overview-reduced-motion", sampleConfidentState(), IdentitiesTab.Overview, LookTokens.Pulse, animScale = 0f)

    @Test fun identityOverviewPaper() {
        val paperLook = Looks.paper.apply(LauncherSettings()).tokens()
        render("identity-overview-paper", sampleConfidentState(), IdentitiesTab.Overview, paperLook)
    }
}

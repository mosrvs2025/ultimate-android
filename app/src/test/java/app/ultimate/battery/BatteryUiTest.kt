package app.ultimate.battery

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.BatteryGlance
import app.ultimate.launcher.HomeCard
import app.ultimate.launcher.HomeCards
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.tune.BatterySample
import app.ultimate.tune.BatteryWords
import app.ultimate.tune.TuneEngine
import app.ultimate.tune.TuneHudContent
import app.ultimate.tune.TuneTab
import app.ultimate.tune.TuneTarget
import app.ultimate.tune.TuneUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

/** Renders Tune's new battery cards and checks the honest labels, the Fix Now states and the Home battery card's words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatteryUiTest {
    @get:Rule val compose = createComposeRule()
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min

    private fun state(screen: Boolean): TuneUiState {
        val samples = listOf(BatterySample(now - 5 * hour, 90, false, 1), BatterySample(now - 4 * hour - 30 * min, 86, false, 1), BatterySample(now - 30 * min, 60, false, 1), BatterySample(now, 58, false, 1))
        val events = listOf(ScreenEvent(now - 4 * hour - 25 * min, false), ScreenEvent(now - 35 * min, true))
        val insights = BatteryInsightsBuilder.build(samples, emptyList(), if (screen) events else null, now, ZoneOffset.UTC)
        val facts = FixFacts(false, 600_000L, true, 60f, null, 58, false, null, "com.example.chat" to "Chat")
        val (fix, _) = FixNow.evaluate(facts, emptyMap(), now)
        val report = TuneEngine.analyse(
            app.ultimate.tune.TuneInput(
                now, false, null, emptyList(),
                app.ultimate.tune.DisplayFacts(60f, listOf(60f), 600_000L, 100, true, 1f, 1f, 1f, false),
                app.ultimate.tune.ThermalChargingFacts(null, null, 58, null, null, null, false, null, null, null, false),
                app.ultimate.tune.StorageFacts(100, 50, 0, null),
                app.ultimate.tune.RadioAndFootprint(null, null, null, null),
                samples,
            ),
        )
        return TuneUiState(report = report, battery = insights, screenAccess = screen, fixNow = fix)
    }

    private fun show(s: TuneUiState, opened: MutableList<TuneTarget> = mutableListOf(), reviewed: MutableList<String> = mutableListOf()) {
        // Tune's HUD pulse animates forever, so the clock is driven by hand (as in TuneShotsTest).
        compose.mainClock.autoAdvance = false
        compose.setContent {
            UltimateTheme {
                CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                    TuneHudContent(s, TuneTab.Overview, {}, {}, {}, {}, { opened += it }, {}, {}, {}, {}, showShellActions = false, onMarkReviewed = { reviewed += it })
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
    }

    @Test fun overviewLeadsWithTheHonestScoreNameAndTheBatteryTimeline() {
        show(state(screen = true))
        compose.onNodeWithText("BATTERY SETTINGS SCORE").assertExists()
        compose.onNodeWithText("BATTERY · 24 H").assertExists()
        assertEquals(1, compose.onAllNodesWithText("Show 7 days").fetchSemanticsNodes().size)
    }

    /** The cards below the fold are rendered on their own (a LazyColumn would not compose them off screen). */
    private fun card(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { UltimateTheme { CompositionLocalProvider(LocalLook provides LookTokens.Pulse) { androidx.compose.foundation.layout.Column { content() } } } }
    }

    @Test fun screenOffCardShowsMeasuredDrainWithUsageAccess() {
        val s = state(screen = true)
        card { app.ultimate.tune.ScreenOffCard(s.battery, true) {} }
        compose.onNodeWithText("SCREEN-OFF & OVERNIGHT DRAIN").assertExists()
        compose.onNodeWithText("Screen-off drain").assertExists()
    }

    @Test fun withoutUsageAccessScreenOffDrainSaysUnavailable() {
        val s = state(screen = false)
        card { app.ultimate.tune.ScreenOffCard(s.battery, false) {} }
        compose.onNodeWithText("Unavailable: needs Usage Access").assertExists()
    }

    @Test fun fixNowShowsStatesAndOnlyUnreadableItemsCanBeMarkedReviewed() {
        val s = state(screen = true)
        val readable = s.fixNow.first { it.id == "screen_timeout" }
        assertEquals(FixState.Suggested, readable.state)
        val reviewed = mutableListOf<String>()
        card { s.fixNow.forEach { f -> app.ultimate.tune.FixNowCard(f, {}, { reviewed += f.id }) } }
        compose.onNodeWithText("Re-measure after changing it; it is marked done only when Tune reads the new value.").assertExists()
        // Screen timeout (readable) has no "Mark reviewed"; Adaptive Battery, Battery Protection (2.47.1) and the chat app (unreadable) do.
        assertEquals(3, compose.onAllNodesWithText("Mark reviewed").fetchSemanticsNodes().size)
        // Every item can be dismissed (2.47.1).
        assertEquals(s.fixNow.size, compose.onAllNodesWithText("Dismiss").fetchSemanticsNodes().size)
        compose.onNodeWithText("Restricting background can break messaging, alarms, wearables and VPNs. Ultimate never changes this setting; you choose in Android Settings.").assertExists()
    }

    @Test fun markReviewedReportsTheUnreadableItem() {
        val item = state(screen = true).fixNow.first { it.id == "adaptive_battery" }
        val reviewed = mutableListOf<String>()
        card { app.ultimate.tune.FixNowCard(item, {}, { reviewed += item.id }) }
        compose.onNodeWithText("Mark reviewed").performClick()
        assertEquals(listOf("adaptive_battery"), reviewed)
    }

    @Test fun aVerifiedItemShowsItsEvidenceAndNoButtons() {
        val (_, recs) = FixNow.evaluate(FixFacts(false, 600_000L, true, 60f, null, 80, false, null), emptyMap(), now)
        val (items, _) = FixNow.evaluate(FixFacts(false, 30_000L, true, 60f, null, 80, false, null), recs, now + 60_000)
        val done = items.first { it.id == "screen_timeout" }
        card { app.ultimate.tune.FixNowCard(done, {}, {}) }
        compose.onNodeWithText("Verified done").assertExists()
        compose.onNodeWithText("Was timeout 600 s, now timeout 30 s (re-measured)").assertExists()
        assertEquals(0, compose.onAllNodesWithText("Open setting").fetchSemanticsNodes().size)
    }

    @Test fun usageEstimatesLabelReplacesDrainRanking() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            UltimateTheme {
                CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                    TuneHudContent(state(true).copy(), TuneTab.Apps, {}, {}, {}, {}, {}, {}, {}, {}, {}, showShellActions = false)
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("USAGE ESTIMATES (24 H)").assertExists()
    }

    @Test fun coverageWordsAreHonestAboutGaps() {
        val empty = BatteryTimeline.build(emptyList(), emptyList(), now)
        assertTrue(BatteryWords.coverage(empty).startsWith("No readings"))
        val d = BatteryTimeline.build(listOf(BatterySample(now - 10 * hour, 80, false, 1), BatterySample(now - hour, 70, false, 1)), emptyList(), now)
        assertTrue(BatteryWords.coverage(d).contains("gaps (phone idle or not opened)"))
    }

    @Test fun homeBatteryCardOpensTuneAndNeverShowsAFakeZero() {
        assertEquals("tune" to null, HomeCards.target(HomeCard.Battery))
        assertEquals("Battery", HomeCards.batteryTitle(BatteryGlance(null, null, DrainResult.Unavailable)))
        assertEquals("64% · charging", HomeCards.batteryTitle(BatteryGlance(64, true, DrainResult.Unavailable)))
        assertEquals("drain is measured once it's off the charger", HomeCards.batteryDetail(BatteryGlance(64, true, DrainResult.Unavailable)))
        assertEquals("too little change yet to measure drain", HomeCards.batteryDetail(BatteryGlance(64, false, DrainResult.TooLittleChange(hour, 1))))
        assertEquals("using about 4.5 %/h on battery", HomeCards.batteryDetail(BatteryGlance(64, false, DrainResult.Rate(4.5f, now - hour, now, 70, 65))))
    }
}

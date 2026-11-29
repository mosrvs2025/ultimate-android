package app.ultimate.identities

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.Senses
import app.ultimate.rules.Action
import app.ultimate.rules.ActionType
import app.ultimate.rules.Describe
import app.ultimate.rules.Event
import app.ultimate.rules.Rule
import app.ultimate.rules.RuleEngine
import app.ultimate.rules.RuleMatcher
import app.ultimate.rules.SenseNames
import app.ultimate.rules.Trigger
import app.ultimate.rules.TriggerType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies publishing `identity:*` / `identity:left_*` onto `Senses` and end-to-end Rules
 * enter / leave + undo-when-it-ends semantics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class IdentitySensesAndRulesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val audio get() = context.getSystemService(AudioManager::class.java)

    @Before fun initWorkManager() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After fun restoreSecurityProviders() {
        java.security.Security.getProviders()
            .filter { it.name.contains("Conscrypt", ignoreCase = true) }
            .forEach { java.security.Security.removeProvider(it.name) }
    }

    private fun waitFor(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!ok()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            Thread.sleep(20)
        }
    }

    @Test fun publishesEnterAndLeaveKeysOntoSensesBus() {
        val senses = Senses()
        val enterHome = IdentityTransition(
            previous = IdentityId.UNKNOWN,
            current = IdentityId.HOME,
            decision = IdentityDecision(IdentityId.HOME, 0.86, "Home, 86%", emptyList(), emptyList()),
            atMs = 10_000L,
        )
        val sig1 = IdentityBusPublisher.publish(senses, enterHome)
        assertEquals(listOf("identity:home"), sig1.map { it.key })

        // Transition Home -> Car emits BOTH identity:left_home and identity:car.
        val homeToCar = IdentityTransition(
            previous = IdentityId.HOME,
            current = IdentityId.CAR,
            decision = IdentityDecision(IdentityId.CAR, 0.91, "Car, 91%", emptyList(), emptyList()),
            atMs = 50_000L,
        )
        val sig2 = IdentityBusPublisher.publish(senses, homeToCar)
        assertEquals(listOf("identity:left_home", "identity:car"), sig2.map { it.key })
        assertEquals(3, senses.recent.value.size)
        assertEquals("identity:car", senses.recent.value.first().key)
    }

    @Test fun ruleMatcherSupportsEnterLeaveAndUndoForIdentitySensedKeys() {
        assertEquals("identity:left_home", SenseNames.leaveKeyFor("identity:home"))
        assertEquals("identity:left_sleeping", SenseNames.leaveKeyFor("identity:sleeping"))
        assertEquals("identity:left_kitchen", SenseNames.leaveKeyFor("identity:kitchen"))
        assertNull(SenseNames.leaveKeyFor("identity:left_home"))
        assertNull(SenseNames.leaveKeyFor("identity:unknown"))
        assertNull(SenseNames.leaveKeyFor("echo:approach"))

        val sleepRule = Rule(
            id = "sleep_quiet",
            name = "Quiet while sleeping",
            enabled = true,
            trigger = Trigger(TriggerType.Sensed, contains = "identity:sleeping"),
            undoWhenEnds = true,
            actions = listOf(Action(ActionType.Volume, value = 10)),
        )
        assertTrue(sleepRule.trigger.supportsUndo)
        assertTrue(RuleMatcher.starts(sleepRule, Event.Sensed("identity:sleeping", "Sleeping (91%)")))
        assertFalse(RuleMatcher.starts(sleepRule, Event.Sensed("identity:home", "Home (86%)")))
        assertTrue(RuleMatcher.ends(sleepRule, Event.Sensed("identity:left_sleeping", "Left Sleeping")))
        assertFalse(RuleMatcher.ends(sleepRule, Event.Sensed("identity:left_home", "Left Home")))
        assertTrue(Describe.rule(sleepRule).contains("Put back when it ends"))
    }

    @Test fun ruleEngineAppliesActionOnIdentityEnterAndUndoesOnLeave() {
        val engine = RuleEngine(context)
        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(10)
        val initialVol = (maxVol * 0.7).toInt().coerceAtLeast(3)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, initialVol, 0)

        val rule = Rule(
            id = "sleep_vol",
            name = "Lower media volume while sleeping",
            enabled = true,
            trigger = Trigger(TriggerType.Sensed, contains = "identity:sleeping"),
            undoWhenEnds = true,
            actions = listOf(Action(ActionType.Volume, value = 0)),
        )
        engine.add(rule)

        val enterSignals = IdentityBusPublisher.signalsFor(
            IdentityTransition(
                previous = IdentityId.HOME,
                current = IdentityId.SLEEPING,
                decision = IdentityDecision(IdentityId.SLEEPING, 0.92, "Sleeping, 92%", emptyList(), emptyList()),
                atMs = 100_000L,
            ),
        )
        enterSignals.forEach { engine.fire(Event.Sensed(it.key, it.label)) }
        waitFor("volume lowered on identity:sleeping") { audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 }

        val leaveSignals = IdentityBusPublisher.signalsFor(
            IdentityTransition(
                previous = IdentityId.SLEEPING,
                current = IdentityId.HOME,
                decision = IdentityDecision(IdentityId.HOME, 0.85, "Home, 85%", emptyList(), emptyList()),
                atMs = 500_000L,
            ),
        )
        leaveSignals.forEach { engine.fire(Event.Sensed(it.key, it.label)) }
        waitFor("volume restored on identity:left_sleeping") { audio.getStreamVolume(AudioManager.STREAM_MUSIC) == initialVol }
        waitFor("two history entries") { engine.log.value.size == 2 }
        assertTrue("Expected Put back history entry, got ${engine.log.value.first().result}", engine.log.value.first().result.startsWith("Put back"))
    }
}

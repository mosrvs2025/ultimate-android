package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.air.AirActions
import app.ultimate.air.WandSpells
import app.ultimate.watch.WatchLink
import app.ultimate.watch.WatchWand
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class WatchWandTest {
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()

    @Test fun everySpellStartsWithSomethingThePhoneCanDo() { WandSpells.ALL.forEach { s -> assertTrue(s.key, AirActions.CHOICES.any { it.first == s.first }) }; assertEquals(9, WandSpells.ALL.map { it.key }.toSet().size) }
    @Test fun nothingHappensUntilTheWatchMayControlThePhone() {
        val sent = ArrayList<String>(); WatchLink.setEnabled(app, false); WatchWand.last.value = null
        assertTrue(WatchWand.receive(app, "wand:cast") { sent += it }); assertEquals(listOf("wand:locked"), sent); assertNull(WatchWand.last.value)
        WatchLink.setEnabled(app, true)
        assertTrue(WatchWand.receive(app, "wand:cast") { sent += it }); assertEquals(listOf("wand:locked", "wand:done"), sent); assertEquals("Cast forward", WatchWand.last.value?.first)
        assertEquals("watch:wand_cast", app.senses.recent.value.firstOrNull { it.source == "watch" }?.let { "${it.source}:${it.kind}" })
    }
    @Test fun aSpellCanDoSomethingElse() { val s = WandSpells.of("circle_right")!!; assertEquals("playpause", WatchWand.action(app, s)); WatchWand.setAction(app, s, "torch"); assertEquals("torch", WatchWand.action(app, s)) }
    @Test fun aNewerWatchCantMakeItDoSomethingOdd() { val sent = ArrayList<String>(); assertTrue(WatchWand.receive(app, "wand:explode") { sent += it }); assertTrue(sent.isEmpty()); assertFalse(WatchWand.receive(app, "wave:hi")) }
}

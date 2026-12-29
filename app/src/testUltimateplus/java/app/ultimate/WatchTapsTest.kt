package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.air.Finger
import app.ultimate.air.TapModel
import app.ultimate.air.TapWire
import app.ultimate.air.NowWire
import app.ultimate.air.TapeWire
import app.ultimate.capture.Capture
import app.ultimate.capture.CaptureService
import app.ultimate.capture.CaptureState
import app.ultimate.capture.Phase
import app.ultimate.air.SpellBook
import app.ultimate.air.WandSpells
import app.ultimate.mesh.MeshDevices
import app.ultimate.mesh.WatchDeviceList
import app.ultimate.watch.WatchDevices
import app.ultimate.watch.WatchWand
import app.ultimate.watch.WatchLink
import app.ultimate.watch.WatchNow
import app.ultimate.watch.WatchTape
import app.ultimate.watch.WatchTaps
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class WatchTapsTest {
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    @Test fun nothingHappensUntilTheWatchMayControlThePhone() {
        val sent = ArrayList<String>(); val did = ArrayList<String>(); fun say(t: String) = WatchTaps.receive(app, t, { sent += it }, { did += it })
        WatchLink.setEnabled(app, false); assertTrue(say(TapWire.did(Finger.Index))); assertEquals(listOf(TapWire.LOCKED), sent); assertTrue(did.isEmpty())
        WatchLink.setEnabled(app, true); assertTrue(say(TapWire.did(Finger.Index))); assertEquals(TapWire.DONE, sent.last()); assertEquals(listOf("playpause"), did); assertEquals("watch:tap_index", app.senses.recent.value.firstOrNull { it.source == "watch" }?.let { "${it.source}:${it.kind}" })
        say(TapWire.did(Finger.Thumb)); assertEquals(1, did.size); WatchTaps.setAction(app, Finger.Thumb, "torch"); say(TapWire.did(Finger.Thumb)); assertEquals("torch", did.last())
        assertTrue(say("taps:did:toe")); assertEquals(2, did.size); assertFalse(say("wand:on"))
    }
    @Test fun whatWasTaughtIsKeptAndForgotten() {
        val m = TapModel(List(8) { "tap_index" to FloatArray(6) { 1f } }); WatchTaps.keep(app, m); WatchTaps.model.value = null; WatchTaps.load(app); assertEquals(listOf(Finger.Index), WatchTaps.model.value?.fingers)
        WatchTaps.keep(app, null); WatchTaps.load(app); assertNull(WatchTaps.model.value)
    }
    @Test fun thePageOnTheWatchIsNoticed() { WatchTaps.receive(app, TapWire.OPEN, {}, {}); assertTrue(WatchTaps.open.value); WatchTaps.receive(app, TapWire.CLOSE, {}, {}); assertFalse(WatchTaps.open.value) }
    @Test fun theWatchHearsWhatIsPlayingOnlyWhenItAsks() {
        val sent = ArrayList<String>(); WatchLink.setEnabled(app, false); assertFalse(WatchNow.receive(app, "button:next") { sent += it }); assertTrue(sent.isEmpty())
        assertTrue(WatchNow.receive(app, "now?") { sent += it }); val n = NowWire.read(sent.single())!!; assertFalse(n.playing); assertFalse("it says the buttons won't work", n.able); assertEquals("", n.title)
    }
    @Test fun theWatchSeesTheRecorderButStartsItOnlyWhenAllowed() {
        val sent = ArrayList<String>(); fun say(t: String): Boolean = WatchTape.receive(app, t) { sent += it }.also { org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        WatchLink.setEnabled(app, false); assertFalse(say("now?")); assertTrue(say("tape?")); val n = TapeWire.read(sent.last())!!; assertEquals(TapeWire.Is.Idle, n.at); assertFalse(n.able)
        say("tape:go"); assertEquals(TapeWire.Is.Idle, TapeWire.read(sent.last())!!.at)
        assertNull(org.robolectric.Shadows.shadowOf(app).nextStartedActivity)
        WatchLink.setEnabled(app, true); say("tape:go"); val i = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        assertTrue("it shows itself, or asks for a tap", i?.component?.className == "app.ultimate.watch.WatchTapeActivity" || TapeWire.read(sent.last())!!.at == TapeWire.Is.TapPhone)
    }
    @Test fun theWatchSeesThatRewindIsOn() {
        val sent = ArrayList<String>(); fun say(t: String) = WatchTape.receive(app, t) { sent += it }.also { org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        WatchLink.setEnabled(app, true); Capture.state.value = CaptureState(Phase.Rolling, ms = 30_000, rewind = true, kept = 2)
        try { say("tape?"); assertEquals(TapeWire.Tape(TapeWire.Is.Rewind, 30_000, 2), TapeWire.read(sent.last())); say("tape:keep"); assertEquals(CaptureService.KEEP, org.robolectric.Shadows.shadowOf(app).nextStartedService.action)
            WatchLink.setEnabled(app, false); say("tape:keep"); assertNull("only when the watch may control the phone", org.robolectric.Shadows.shadowOf(app).nextStartedService)
        } finally { Capture.state.value = CaptureState() }
    }
    @Test fun whatTheRecorderSaysArrivesWhole() {
        val t = TapeWire.Tape(TapeWire.Is.On, 65_000, 2, 71, true, "Walk\tby the sea"); val r = TapeWire.read(TapeWire.write(t))!!
        assertEquals(t.copy(saved = "Walk by the sea"), r); assertEquals("1:05", TapeWire.clock(r.ms)); assertEquals("1:01:01", TapeWire.clock(3_661_000)); assertNull(TapeWire.read("tape:now:On\t5")); assertNull(TapeWire.read("tape:go"))
    }
    @Test fun theWatchLearnsWhatEachSpellDoes() {
        WatchLink.setEnabled(app, true); val sent = ArrayList<String>(); assertTrue(WatchWand.receive(app, SpellBook.ASK) { sent += it }); val b = SpellBook.read(sent.single())!!
        assertTrue(b.able); assertEquals(WandSpells.ALL.map { it.key }.toSet(), b.spells.keys); assertEquals("Next track", b.does("right"))
    }
    @Test fun thePhoneItselfIsTheFirstDeviceWithoutAMesh() {
        val list = WatchDeviceList.encode(emptyList(), WatchDevices.phone(app)); assertTrue(list, list.startsWith("devices:phone\t")); assertTrue(list, "Your phone" in list); assertEquals("phone" to MeshDevices.Action.Ring, WatchDeviceList.parse("device:ring:phone"))
    }
}

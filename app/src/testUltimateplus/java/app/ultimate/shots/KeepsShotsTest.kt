package app.ultimate.shots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.health.LiveHeart
import app.ultimate.keeps.KeepArt
import app.ultimate.keeps.KeepCard
import app.ultimate.keeps.Keeps
import app.ultimate.keeps.KeepsScreen
import app.ultimate.keeps.Keepsake
import app.ultimate.keeps.Pulse
import app.ultimate.keeps.SkyColors
import app.ultimate.keeps.facts
import app.ultimate.keeps.gather
import app.ultimate.watch.WatchLink
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** Keepsakes: how they look, and that keeping, naming, undoing and holding one work. Made-up moments in Denver. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class KeepsShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private fun at(s: String) = LocalDateTime.parse(s).atZone(ZoneId.of("America/Denver")).toInstant().toEpochMilli()
    private var clock = at("2026-12-25T17:05:00")
    private fun keeps(): Keeps = Keeps(app, File(app.filesDir, "test-keeps.json").also { it.delete() }) { clock }
    private fun save(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    private fun go(ms: Long) { compose.waitForIdle(); compose.mainClock.advanceTimeBy(ms) }

    private val lat = 39.74; private val lon = -104.99
    private val wave = List(100) { (18 + 60 * kotlin.math.abs(kotlin.math.sin(it * 0.33)) * kotlin.math.abs(kotlin.math.sin(it * 0.071 + 1))).toInt() }
    private val snow = Keepsake(at("2026-12-24T21:40:00"), "First snow, everybody outside", "Home", lat, lon, 88, "Winter Lights \u00b7 The Lanterns", levels = wave)
    private val dusk = Keepsake(at("2026-12-20T16:36:00"), "", "The lake", lat, lon, 104, "Long Road \u00b7 Miles East", "walking")
    private val noon = Keepsake(at("2026-06-21T12:30:00"), "Best burger ever", "", lat, lon, 71)
    private val dawn = Keepsake(at("2026-09-12T06:42:00"), "", "", lat, lon, null, "Sunday Slow \u00b7 Ada Fern")

    @Test fun theListAndAPage() {
        val k = keeps(); listOf(noon, dawn, dusk, snow).forEach(k::restore); compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { KeepsScreen(k, {}, fixed = clock) } }; go(300); save("keeps")
        compose.onNodeWithText("First snow, everybody outside").performClick(); go(400); save("keeps-page")
        compose.onNodeWithText("Hear it").assertIsDisplayed(); compose.onNodeWithText("Under a full moon").assertIsDisplayed()
        // Holding it is your heartbeat, letting go ends it.
        val orb = compose.onNodeWithContentDescription("Hold to feel your heartbeat, 88 beats a minute"); orb.performTouchInput { down(center) }; go(300); compose.onNodeWithText("That's your heart, back then").assertIsDisplayed()
        orb.performTouchInput { up() }; go(300); compose.onNodeWithText("Hold it to feel your heartbeat").assertIsDisplayed()
        compose.onNodeWithText("Edit").performClick(); go(300); compose.onNodeWithText("Name this place (I'll know it next time)").performTextInput("New "); go(100); compose.onNodeWithText("Save").performClick(); go(200)
        assertTrue(k.all.value.first { it.at == snow.at }.place, "New" in k.all.value.first { it.at == snow.at }.place)
        compose.onNodeWithText("Delete").performClick(); go(500); assertTrue(k.all.value.none { it.at == snow.at }); compose.onNodeWithText("Undo").performClick(); go(300); assertEquals(4, k.all.value.size)
    }

    @Test fun beforeTheFirst() { val k = keeps(); compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { KeepsScreen(k, {}, fixed = clock) } }; go(300); save("keeps-empty"); compose.onNodeWithText("  Save this moment").assertIsDisplayed() }

    @Test fun theSkies() {
        compose.mainClock.autoAdvance = false
        compose.setContent { Column(Modifier.fillMaxSize().background(Color.Black)) { listOf(dawn to noon, dusk to snow, snow.copy(at = at("2026-12-13T19:10:00"), bpm = 60) to dusk.copy(at = at("2026-12-20T17:05:00"))).forEach { (a, b) -> Row(Modifier.weight(1f).fillMaxWidth()) { KeepArt(a, Modifier.weight(1f).fillMaxSize()); KeepArt(b, Modifier.weight(1f).fillMaxSize()) } } } }
        go(200); save("keeps-skies")
    }

    @Test fun theLightFallsIn() {
        compose.mainClock.autoAdvance = false; val (a, b) = SkyColors.at(-3.0)
        compose.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF16202E))) { listOf(0.25f, 0.55f, 0.85f).forEach { p -> Box(Modifier.weight(1f).fillMaxWidth()) { Canvas(Modifier.fillMaxSize()) { gather(p, Offset(size.width * 0.82f, size.height * 0.6f), 60f, b, a, 5L) } } } } }
        go(100); save("keeps-gather")
    }

    @Test fun thePictureToSend() { val b = KeepCard.draw(snow, "Thursday 24 December 2026, 9:40 PM", listOf("Home") + facts(snow)); assertEquals(KeepCard.W, b.width); dir?.let { d -> d.mkdirs(); File(d, "keeps-card.png").outputStream().use { android.graphics.Bitmap.createScaledBitmap(b, 540, 675, true).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }

    @Test fun keepingTakesWhatIsThereAndTwoTapsAreOne() {
        val k = keeps(); LiveHeart.bpm.value = 93 to clock - 60_000; val a = k.save()!!; assertEquals(93, a.bpm); clock += 1_000; assertEquals(a.at, k.save("said late")!!.at); assertEquals(1, k.all.value.size); assertEquals("said late", k.all.value[0].note)
        // An old reading isn't this moment's; one the watch measures for it is.
        clock += 60_000; LiveHeart.bpm.value = 93 to clock - 7 * 60_000; val b = k.save()!!; assertNull(b.bpm); clock += 6_000; k.heart(77); assertEquals(77, k.all.value[0].bpm); assertEquals(93, k.all.value[1].bpm); LiveHeart.bpm.value = null
        // Written down: a new start reads the same.
        assertEquals(k.all.value, Keeps(app, File(app.filesDir, "test-keeps.json")).all.value)
        k.sound(b.at).writeText("x"); k.remove(b.at); assertTrue(k.sound(b.at).exists()); k.forget(b.at); assertFalse(k.sound(b.at).exists())
    }

    @Test fun oneThatCannotBeReadIsSetAside() { val f = File(app.filesDir, "bad-keeps.json"); f.writeText("{oops"); assertTrue(Keeps(app, f).all.value.isEmpty()); assertEquals("{oops", File(f.path + ".unreadable").readText()) }

    @Test fun whatCannotBeWrittenIsNotCalledKept() { val k = Keeps(app, File(app.filesDir, "nowhere/keeps.json")) { clock }; assertNull(k.save("lost")); assertTrue(k.all.value.isEmpty()) }

    @Test fun theWatchAsksAndItIsKept() {
        val all = Keeps.get(app); all.all.value.forEach { all.remove(it.at) }; WatchLink.receive(app, "moment:save"); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals(1, all.all.value.size)
        WatchLink.receive(app, "moment:heart:84"); assertEquals(84, all.all.value[0].bpm); WatchLink.receive(app, "moment:heart:999"); assertEquals(84, all.all.value[0].bpm); all.remove(all.all.value[0].at)
    }

    @Test fun theBeatLastsAsLongAsYours() { for (bpm in listOf(45, 72, 180)) { val (t, a) = Pulse.pattern(bpm); assertEquals(60_000f / bpm, t.sum().toFloat(), 1f); assertEquals(t.size, a.size) }; assertArrayEquals(intArrayOf(0, 220, 0, 120, 0), Pulse.pattern(60).second) }
}

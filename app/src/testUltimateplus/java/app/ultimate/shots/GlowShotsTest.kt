package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.glow.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The charging light: every animation at three moments, and the page where you pick one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class GlowShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private fun save(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    @Test fun everyAnimation() {
        val colors = listOf(GlowColor.Ocean, GlowColor.Ocean, GlowColor.Neon, GlowColor.Level, GlowColor.Rainbow, GlowColor.Sunset, GlowColor.Gold)
        compose.setContent { Row(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { GlowStyle.entries.forEachIndexed { i, s -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.7f, 1.4f, 3.2f).forEach { t ->
            Box(Modifier.size(49.dp, 106.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF141A26))) { GlowStill(s, colors[i], 72, Modifier.fillMaxSize(), t, 9.dp) } } } } } }
        save("glow-styles")
    }

    /** Electric from the first moment to the last, at the size of a real screen. */
    @Test fun electric() {
        compose.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.12f, 0.3f, 0.44f, 0.6f, 0.9f, 1.34f, 2f, 3f, 4.6f).chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { t ->
            Box(Modifier.size(121.dp, 262.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF141A26))) { GlowStill(GlowStyle.Electric, GlowColor.Ocean, 72, Modifier.fillMaxSize(), t, 14.dp) } } } } } }
        save("glow-electric")
    }

    /** Running out, in the style you chose; and Wi-Fi coming and going. */
    @Test fun runningOut() {
        compose.setContent { Column(Modifier.fillMaxSize().background(Color(0xFF05070B)).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val low = Moment.Low(20); val g = GlowChoice()
            val all = listOf(Triple<Moment, GlowChoice, Float>(low, g, 0.25f), Triple(low, g, 0.9f), Triple(low, g, 1.75f), Triple(low, g.copy(style = GlowStyle.Liquid), 1.1f), Triple(Moment.Low(50), g.copy(style = GlowStyle.Comet), 1f), Triple(Moment.Low(10), g.copy(style = GlowStyle.Embers), 1.1f), Triple(Moment.Unplug, g, 0.4f), Triple(Moment.Link(Net.Wifi), g, 0.7f), Triple(Moment.Link(Net.None), g, 0.7f))
            all.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { (m, x, t) -> Box(Modifier.size(121.dp, 262.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF141A26))) { MomentPlay(m, x, (m as? Moment.Low)?.mark ?: 60, Modifier.fillMaxSize(), 14.dp, at = t) } } } } } }
        save("glow-running-out")
    }

    /** The helper at five levels, and on the charger at five more. */
    @Test fun itsEnergyIsTheBattery() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp)) { listOf(app.ultimate.orb.BuddyLook.Dots, app.ultimate.orb.BuddyLook.Bot, app.ultimate.orb.BuddyLook.Drop).forEach { l -> for (on in listOf(false, true)) Row { listOf(90, 50, 35, 20, 8).forEach { v ->
            app.ultimate.orb.BuddyFace(l, app.ultimate.orb.BuddyMind.mood(app.ultimate.orb.BuddyMind.Facts(battery = v, charging = on)), Modifier.size(73.dp).padding(6.dp), pep = app.ultimate.orb.Pep(v, on)) } } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(2_400); save("helper-energy")
    }

    @Test fun lockedAndPluggedIn() {
        compose.mainClock.autoAdvance = false; var gone = 0
        compose.setContent { UltimateTheme { LockedGlow(GlowChoice(), PlugFacts(38, false, "full in 48 min"), 40.dp, app.ultimate.orb.BuddyLook.Dots, app.ultimate.orb.VibeTalk.On.Plug, app.ultimate.orb.VibeTalk.On.Plug.lines[0]) { gone++ } } }
        compose.mainClock.advanceTimeBy(1_700); save("glow-locked"); compose.onNodeWithText("38%").assertExists(); assertEquals(0, gone)
        compose.onNodeWithText("38%").performClick(); assertEquals(1, gone)
    }

    /** The one that stays: bright, dim after a minute, bright again at a touch, and away at the next. */
    @Test fun staysOnTheLockScreen() {
        compose.mainClock.autoAdvance = false; var gone = 0; val dims = ArrayList<Boolean>(); var open = 0
        val clock = app.ultimate.glow.LockClock("10:42 PM", "Thursday, December 24", "7:30 AM")
        compose.setContent { UltimateTheme { app.ultimate.glow.ChargeScreen(GlowChoice(), PlugFacts(38, true, "full in 48 min"), 40.dp, app.ultimate.orb.BuddyLook.Dots, app.ultimate.orb.VibeTalk.On.Plug.lines[0], false, { dims += it }, { open++ }, clock) { gone++ } } }
        fun run(ms: Long) { compose.waitForIdle(); compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
        run(1_700); save("glow-stays"); compose.onNodeWithText("10:42 PM").assertExists(); compose.onNodeWithText("Alarm 7:30 AM").assertExists(); run(20_000); assertEquals("still there", 0, gone); assertEquals(false, dims.last())
        run(42_000); assertEquals(true, dims.last()); save("glow-stays-dim"); compose.onNodeWithText("10:42 PM").performClick(); run(1_200); assertEquals("bright first", 0, gone); assertEquals(false, dims.last())
        compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, bottom * 0.8f), androidx.compose.ui.geometry.Offset(centerX, bottom * 0.4f), 200) }; run(100); assertEquals(1, open); assertEquals(0, gone)
        compose.onNodeWithText("10:42 PM").performClick(); run(100); assertEquals(1, gone)
    }

    /** The lower half of the page, where running low and Wi-Fi are. */
    @Test fun theLowerHalf() {
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { GlowPage {} } }; compose.mainClock.advanceTimeBy(300)
        repeat(3) { compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, bottom * 0.85f), androidx.compose.ui.geometry.Offset(centerX, bottom * 0.2f), 300) }; compose.mainClock.advanceTimeBy(900) }
        save("glow-page-low"); compose.onNodeWithText("When it runs low").assertExists()
    }

    @Test fun tapThePillToChangeIt() {
        compose.mainClock.autoAdvance = false; var tapped = 0
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1B2233))) { GlowScene(GlowChoice(), PlugFacts(64, false, "full in 48 min"), 40.dp, onPill = { tapped++ }) {} } } }
        compose.onNodeWithText("64%", substring = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(1_900); save("glow-plugged-in")
        compose.onNodeWithText("64%", substring = true).performClick(); assertEquals(1, tapped)
    }

    @Test fun pickOne() {
        val c = ApplicationProvider.getApplicationContext<UltimateApp>(); GlowChoice.save(c, GlowChoice())
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { GlowPage {} } }
        compose.mainClock.advanceTimeBy(1_600); save("glow-page")
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText("Lightning")) or (hasClickAction() and hasText("Lightning"))).performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(300)
        assertEquals(GlowStyle.Storm, GlowChoice.load(c).style); GlowChoice.save(c, GlowChoice())
    }
}

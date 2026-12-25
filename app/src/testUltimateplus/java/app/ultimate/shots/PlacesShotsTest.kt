package app.ultimate.shots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.Scaffold
import app.ultimate.core.alive.houseLook
import app.ultimate.identities.*
import app.ultimate.launcher.LocalLook
import app.ultimate.movement.MovementStore
import app.ultimate.movement.MovementTool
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

/** Places opened up, and Movement's way of teaching it your steps. Every name and spot here is made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h1500dp-night-xxhdpi")
class PlacesShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    private val now = System.currentTimeMillis()
    private fun place(id: String, label: String, named: Boolean, n: Int, from: Int) = LearnedPlace(id, if (label == "Home") IdentityKind.Home else IdentityKind.Custom, label, named, n, wifiCentroid = (1..14).associate { "w:$id$it" to -42.0 - it * 3 },
        hourHistogram = List(24) { h -> if (h in from..from + 4) n / 5 + h % 3 else 0 }, weekdayCount = n - 2, weekendCount = 2, lightMeanLog = 2.2, lightCount = 9, stillFraction = 0.9, createdAtMs = now, lastSeenMs = now - 7_200_000)
    private val places = listOf(place("h", "Home", true, 214, 18), place("w", "Library", true, 31, 9), place("c", "Unlabelled place 40", false, 135, 11), place("d", "Unlabelled place 38", false, 3, 14))
    private val cafe = Blueprints.merge(Blueprints.merge(null, "c", "x", heard(), 1), "c", "x", heard(), now - 3_600_000, Spot(51.50000, -0.12000, 14, now - 3_600_000))
    private fun heard() = listOf("Corner Cafe" to -46, "Corner Cafe 5G" to -55, "Bookshop" to -63, "Upstairs" to -71, "Hidden network" to -76, "Print shop" to -80).map { (n, d) -> Heard(RadioKind.Wifi, "w:$n", n, d) } +
        listOf(Heard(RadioKind.Tower, "t:1", "Example Mobile 4G", -88), Heard(RadioKind.Bluetooth, "b:1", "Till printer", -66))

    private fun show(details: Map<String, Blueprint>, keep: Boolean, open: String? = null, onJoin: (String, String) -> Unit = { _, _ -> }, onKeep: (Boolean) -> Unit = {}, onForget: (String) -> Unit = {}) { android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f); compose.setContent { UltimateTheme { CompositionLocalProvider(LocalLook provides houseLook()) {
        IdentitiesHudContent(IdentitiesUiState(config = IdentityConfig(enabled = true, keepDetails = keep), places = places, details = details), IdentitiesTab.Places, false, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, { _, _ -> }, onForget, {}, {}, {}, {}, {}, showShellActions = false, onJoinPlaces = onJoin, onKeepDetails = onKeep, initiallyOpen = open)
    } } } }

    @Test fun aPlaceOpensToEverythingPickedUpThere() {
        var joined = ""; var forgot = ""; show(mapOf("c" to cafe), true, onJoin = { a, b -> joined = "$a>$b" }, onForget = { forgot = it }); compose.onNodeWithText("Bookshop").assertDoesNotExist()
        compose.onNodeWithText("Near \u201cCorner Cafe\u201d").performClick(); compose.waitForIdle(); save("places-open")
        compose.onNodeWithText("Bookshop").assertExists(); compose.onNodeWithText("Open in Maps").assertExists()
    }
    @Test fun aPlaceWithOnlyCodesSaysSoAndOffersNames() { var on = false; show(emptyMap(), false, "d", onKeep = { on = it }); compose.waitForIdle(); save("places-codes"); compose.onNodeWithText("Show me names from now on").performScrollTo().performClick(); assertEquals(true, on) }

    @Test fun theListIsTidy() { show(mapOf("c" to cafe), true); compose.waitForIdle(); save("places-list") }

    @Test fun teachingItYourSteps() {
        val tool = MovementTool(app); compose.setContent { UltimateTheme { Scaffold { p -> androidx.compose.foundation.layout.Box(Modifier.padding(p)) { tool.CalibrateScreen({}, {}) } } } }
        compose.waitForIdle(); save("movement-teach"); compose.onNodeWithText("Start my 400 m").assertIsEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("20"); compose.onNodeWithText("At least 50 metres").assertIsDisplayed(); compose.onNodeWithText("Pick a length first").assertIsNotEnabled()
    }
    @Test fun recordingsAreTidy() {
        fun e(i: Int, s: Double, o: MovementStore.Origin = MovementStore.Origin.Recorded, n: String = "Movement \u00b7 x$i") = MovementStore.Entry("r$i", n, 1_760_000_000_000 + i * 86_400_000L, s, o, "", File("x"))
        var opened = ""
        val tool = MovementTool(app); compose.setContent { UltimateTheme { Scaffold { p -> Column(Modifier.padding(p).padding(16.dp), Arrangement.spacedBy(12.dp)) { tool.CalibrationSummary {}; tool.Recordings("Your recordings", (1..7).map { e(it, 300.0 + it) }, 5, { opened = it }, {}); tool.Recordings("Under a minute", listOf(e(8, 9.0, MovementStore.Origin.Mesh, "Other phone \u00b7 y")), 0, { opened = it }, {}) } } } }
        compose.waitForIdle(); save("movement-list"); compose.onNodeWithText("Other phone \u00b7 y").assertDoesNotExist(); compose.onNodeWithText("Show all 1").performClick(); compose.onNodeWithText("Other phone \u00b7 y").performClick(); assertEquals("r8", opened)
    }
}

package app.ultimate.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.glow.GlowColor
import app.ultimate.glow.ZapLayer
import app.ultimate.glow.Zaps
import app.ultimate.inlight.*
import app.ultimate.sessions.SessionFace
import app.ultimate.sessions.SessionTool
import app.ultimate.sessions.Setting
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Food, Inner Light, sound sessions and the electric walls, with made-up meals and people. Pictures only when asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h840dp-night-xxhdpi")
class CalmShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir = System.getProperty("screenshots.dir")?.let(::File)
    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(name: String, node: SemanticsNodeInteraction = compose.onRoot()) { if (dir != null) node.captureRoboImage(File(dir.apply { mkdirs() }, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun page(content: @Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize()) { content() } } }; settle() }
    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() } }
    private val foods by lazy { Foods(listOf(File("src/vision/assets/foods.txt"), File("app/src/vision/assets/foods.txt")).first { it.exists() }.readLines().asSequence()) }

    @Test fun aMealIsUnderstoodAndAdded() { var got: FoodEntry? = null; page { AddFood(emptyList(), true, {}, { got = it }, "two fried eggs, toast with butter and a coffee", foods) }; save("food", compose.onNode(isDialog()))
        compose.onNodeWithText("Likely", substring = true).assertExists(); compose.onNodeWithText("Add").performSemanticsAction(SemanticsActions.OnClick); val e = got!!; assertTrue("${e.kcal}", e.kcal!! in 200..450); assertTrue(e.low!! < e.kcal!! && e.kcal!! < e.high!!) }
    @Test fun withoutCaloriesNoneAreShown() { var got: FoodEntry? = null; page { AddFood(emptyList(), false, {}, { got = it }, "a banana", foods) }; compose.onNodeWithText("calories", substring = true).assertDoesNotExist(); compose.onNodeWithText("Add").performSemanticsAction(SemanticsActions.OnClick); assertEquals("a banana", got!!.text) }
    @Test fun whatYouAlwaysHaveIsOneTap() { var got: FoodEntry? = null; page { AddFood(listOf(FoodEntry("1", 3, 3, "Breakfast", "Oatmeal with berries", 290, 240, 350, 9)), true, {}, { got = it }, "", foods) }; save("food-again", compose.onNode(isDialog())); compose.onNodeWithText("Oatmeal with berries", substring = true).performSemanticsAction(SemanticsActions.OnClick); assertEquals(290, got!!.kcal); assertNotEquals("1", got!!.id) }

    @Test fun healthComesFirst() { var any: Boolean? = null; page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { AskFace({}) { any = it } } }; save("inner-light-ask"); compose.onNodeWithText("A seizure, ever", substring = true).assertExists(); compose.onNodeWithText("At least one").performSemanticsAction(SemanticsActions.OnClick); assertEquals(true, any) }
    @Test fun picking() { var got: Trip? = null; page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { PickFace(true, true, LightTaste(), emptyList(), null, {}, {}) { got = it } } }; save("inner-light"); compose.onNodeWithText("Temple").performSemanticsAction(SemanticsActions.OnClick); assertEquals(Trip.Temple, got) }
    @Test fun whoMayNotFlashSeesNoneOfIt() { page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { PickFace(false, true, LightTaste(), emptyList(), null, {}, {}) {} } }; Trip.entries.forEach { t -> compose.onAllNodesWithText(t.title).assertCountEquals(if (t.flashes) 0 else 1) } }
    @Test fun oneTapStarts() { var went = 0; page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { ReadyFace(Trip.Temple, false, 7, {}, app.ultimate.inlight.Sound.Music, {}, true, {}, true, {}) { went++ } } }; save("inner-light-ready"); compose.onNodeWithText("That's me. Start").performSemanticsAction(SemanticsActions.OnClick); assertEquals(1, went) }
    @Test fun heListens() { page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { TalkFace(Telling.Ask, LightEngine.End.Done, "", null, { 0f }, 0, {}, {}, {}) {} } }; save("inner-light-tell") }
    @Test fun whatYouToldBecomesAPicture() { page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { StoryFace(Trip.Space, "Blue and purple spirals, and then golden dots everywhere. I felt really light.", {}, "That's spirals for the second time. Purple into gold sounds like quite a ride. Did the dots move, or did they just hang there?", false, null, 4, {}, null, null, false, {}, {}, {}) {} } }; save("inner-light-story"); compose.onNodeWithText("Keep it").assertIsEnabled() }
    /** Typed words are checked like spoken ones: he says to rest before anything is kept, and the flashing is off. */
    @Test fun aHeadacheYouTypeCountsToo() { var off = 0; var kept = 0; page { Box(Modifier.fillMaxSize().background(Color(0xFF070611))) { TellFace(Trip.Space, LightEngine.End.Done, "", emptyList(), null, {}, { off++ }, {}) { _, _, _, _, _ -> kept++ } } }
        compose.onNodeWithText("Type").performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(500); compose.onNode(hasSetTextAction()).performTextInput("Blue rings but my head hurts"); compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Keep it").performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(500); assertEquals(1, off); assertEquals(0, kept); compose.onNodeWithText("You mentioned a headache", substring = true).assertExists()
        compose.onNodeWithText("Keep it").performSemanticsAction(SemanticsActions.OnClick); assertEquals(1, kept) }
    @Test fun everyShapeCanBePainted() { Shape.entries.forEach { s -> val b = picture(listOf(s), listOf(Color(0xFF4D8DFF), Color(0xFFFF7AC6), Color(0xFFFFD75E)), 400); val px = IntArray(160_000); b.getPixels(px, 0, 400, 0, 0, 400, 400); assertTrue(s.name, px.count { android.graphics.Color.blue(it) + android.graphics.Color.red(it) > 200 } > 1_500); if (dir != null) File(dir, "../../build/shapes").apply { mkdirs() }.resolve("$s.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
    @Test fun aPageKeepsItsVoiceAndWords() { val d = File.createTempFile("journal", "").apply { delete() }; val store = app.ultimate.journal.JournalStore(d); val f = File.createTempFile("clip", ".m4a").apply { writeText("sound") }; val p = store.put(store.blank().copy(text = page("Ocean", "Green waves", "Spirals again?", "Heart rate before 70, after 60."), voice = store.keepVoice(f)))!!
        val again = app.ultimate.journal.JournalStore(d).load().single(); assertEquals(p.voice, again.voice); assertEquals("sound", store.voice(again.voice).readText()); assertFalse(f.exists()); assertEquals("Green waves", words(again)); assertEquals(listOf(Shape.Waves), told(again).shapes); d.deleteRecursively() }
    @Test fun soundSessions() { page { SessionTool().Screen({}, ToolLaunch()) }; save("sound-sessions"); compose.onNodeWithText("Start").assertExists() }
    @Test fun aSessionBreathes() { var stop = 0; page { SessionFace(Setting(180, 6, true, true, false), {}, 5, {}, true, 187, { 0.8f }, 64, "", false, false, true, {}, {}, {}) { stop++ } }; save("sound-sessions-on"); compose.onNodeWithText("3:07").assertExists(); compose.onNodeWithText("Following your pulse, 64").assertExists(); compose.onNodeWithText("Stop").performSemanticsAction(SemanticsActions.OnClick); assertEquals(1, stop) }
    @Test fun lightning() { val now = System.nanoTime(); Zaps.clear(); Zaps.charge(Offset(700f, 1_250f), 110f); Zaps.strike(Offset(0f, 900f), 1f, Offset(700f, 1_250f)); Zaps.finger(1, Offset(1e6f, 1_700f)); page { Box(Modifier.fillMaxSize().background(Color(0xFF05060F))) { ZapLayer(GlowColor.Ocean.at(80), 40.dp, Modifier.fillMaxSize(), still = now + 120_000_000L) } }; save("zap"); Zaps.clear() }
}

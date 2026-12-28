package app.ultimate.shots

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.ClockLayout
import app.ultimate.launcher.DockRank
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LiveLine
import app.ultimate.launcher.MusicCard
import app.ultimate.launcher.SettingsTags
import app.ultimate.launcher.LastPlayed
import app.ultimate.launcher.SceneFacts
import app.ultimate.launcher.SceneKind
import app.ultimate.launcher.SideFace
import app.ultimate.launcher.SideFacts
import app.ultimate.launcher.UsualDrive
import app.ultimate.schedule.CalEvent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The home that adapts, used by a finger, with made-up apps, events and places. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class HomeScenesShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val apps = listOf("YouTube", "Chrome", "Messages", "Spotify", "Maps", "Discord", "Camera", "Gmail", "Notes", "Gallery", "Phone", "Clock").map { HomeApp("demo." + it.lowercase(), it) }

    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    private fun settle(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }

    private fun home(scene: SceneFacts, set: (app.ultimate.launcher.LauncherSettings) -> app.ultimate.launcher.LauncherSettings = { it }, facts: SideFacts = SideFacts(note = "Pick up the parcel", calendar = true, next = "Dentist" to "3:30 pm", battery = 82, torch = false, drive = "12 mi" to "Last drive, 24 min"), more: (LauncherRepo) -> Unit = {}): LauncherRepo {
        assumeTrue(dir != null)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE).edit().clear().putString("dockLog", DockRank.encodeLog(apps.drop(5).flatMap { a -> List(4) { a.pkg to now - it * 5_400_000L } }.sortedBy { it.second }))
            .putString("dockPinned", "demo.maps,demo.camera").putBoolean("dockOpen", true).commit()
        val repo = LauncherRepo(ctx)
        repo.sideFixed = facts; repo.sceneFixed = scene; more(repo)
        repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false
        repo.update { set(it.copy(clockLayout = ClockLayout.Digital)) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
        repeat(4) { settle(500); Thread.sleep(120) }
        return repo
    }

    private val zone = java.time.ZoneId.systemDefault()
    private val day = java.time.LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int = 0, d: Long = 0) = day.plusDays(d).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun event(t: String, from: Long) = CalEvent(1, t, from, from + 3_600_000L, false, 1, "Mine")
    private val evening get() = SceneFacts(at(22, 40), zone, events = listOf(event("Stand-up", at(9, 30, 1))), alarm = at(7, 0, 1), battery = 23)
    private fun gone(text: String) = compose.onAllNodesWithText(text).assertCountEquals(0)

    @Test fun theCarTurnsTheDialAndTheDock() {
        val repo = home(SceneFacts(at(8), zone, driveSince = at(7, 55), carName = "Civic", maps = "demo.maps", music = "demo.gallery"))
        compose.onNodeWithText("Because Civic connected").assertIsDisplayed()
        compose.onNode(hasContentDescription("Dial, on Last drive", substring = true)).assertExists(); compose.onNodeWithText("Drive mode").assertIsDisplayed()
        // All four favourites are still there, only bigger, and the learned music app leads the learned ones.
        listOf("YouTube", "Chrome", "Messages", "Spotify").forEach { name ->
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithText(name).assertIsDisplayed().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
            assertEquals("$name is cut off", name.length, out[0].getLineEnd(0, visibleEnd = true)); assertTrue(name, out[0].getLineRight(0) <= out[0].size.width + 1f)
        }
        val order = listOf("Gallery", "Discord").map { compose.onNodeWithContentDescription(it, substring = true).fetchSemanticsNode().boundsInRoot.left }; assertTrue("$order", order[0] < order[1])
        save("scene-car")
        assertEquals("turning by itself isn't remembered as yours", null, repo.dialAt)
        // A tap on the words says why, and changes nothing.
        compose.onNodeWithText("Because Civic connected").performClick(); settle(); compose.onNodeWithText("Keep it").assertIsDisplayed().performClick(); settle()
        // Put away, only the card goes; undone, home is as it was.
        compose.onNodeWithText("Because Civic connected").performClick(); settle(); compose.onNodeWithText("Undo").performClick(); settle()
        gone("Because Civic connected"); gone("Drive mode")
        compose.onNode(hasContentDescription("Dial, on Note", substring = true)).assertExists()
    }

    @Test fun theMorning() {
        home(SceneFacts(at(7, 10), zone, wokeAt = at(7), lastLook = at(1, 12), sleepMin = 432, usual = UsualDrive(490, 24), events = listOf(event("Dentist", at(9, 30)))))
        compose.onNodeWithText("Good morning").assertIsDisplayed(); compose.onNodeWithText("7 h 12 min").assertIsDisplayed(); compose.onNodeWithText("8:10 am").assertIsDisplayed()
        compose.onNode(hasContentDescription("Dial, on Next up", substring = true)).assertExists(); save("scene-morning")
        // Folding it away and back, then the event opens the month.
        compose.onNodeWithText("Good morning").performClick(); settle(); gone("7 h 12 min")
        compose.onNodeWithText("Good morning").performClick(); settle(); compose.onNodeWithText("At 9:30 am").performClick(); settle()
        compose.onNodeWithContentDescription("Next month").assertIsDisplayed()
    }

    @Test fun theEveningDimsAndTwoUndosSwitchItOff() {
        val repo = home(evening); compose.onNodeWithText("Winding down").assertIsDisplayed(); compose.onNodeWithText("Stand-up").assertIsDisplayed(); save("scene-evening")
        val now = app.ultimate.launcher.HomeScenes.pick(evening, SceneKind.entries.toSet(), repo.sceneMemory.value)!!; repo.undoScene(now); settle(); gone("Winding down"); assertTrue(SceneKind.Evening in repo.settings.value.scenes); save("scene-undone")
        val next = app.ultimate.launcher.HomeScenes.pick(evening.copy(now = at(22, 40, 1), alarm = null), SceneKind.entries.toSet(), repo.sceneMemory.value)!!
        repo.sceneShown(next); assertTrue(repo.undoScene(next)); assertTrue(SceneKind.Evening !in repo.settings.value.scenes)
        // Kept: a restart doesn't bring it back.
        assertTrue(SceneKind.Evening !in LauncherRepo(ctx).settings.value.scenes)
    }

    /** Something playing, the evening card and your steps, all at once: more than fits. */
    private fun crowded(favourites: Int = 4) = home(evening.copy(battery = 18), {
        it.copy(cards = setOf(app.ultimate.launcher.HomeCard.Activity), favouritesShown = favourites)
    }, more = { repo -> repo.playingFixed = app.ultimate.launcher.LiveLine.Playing("The Long Song About Quiet Rivers", "The Lanterns", true, "demo.youtube")
        repo.seedCards(app.ultimate.launcher.CardData(activity = HomeCardsShotsTest().activity(), at = 1)) })
    private fun box(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
    private fun box(n: androidx.compose.ui.test.SemanticsNodeInteraction) = n.fetchSemanticsNode().boundsInRoot
    private fun dockTop() = box(compose.onNodeWithContentDescription("Search", substring = true)).top

    @Test fun crowdedHomeFoldsUntilTheFavouritesFit() {
        crowded(); repeat(8) { settle(300) }; save("home-crowded")
        compose.onNodeWithText("Winding down").assertIsDisplayed(); gone("Stand-up"); compose.onNode(hasContentDescription("Dial, on", substring = true)).assertExists()
        compose.onNodeWithText("YouTube").assertIsDisplayed(); compose.onNodeWithText("Chrome").assertIsDisplayed()
        assertTrue("${box("Chrome")} ${dockTop()}", box("Chrome").bottom <= dockTop()); assertTrue(box("YouTube").height > 20f)
        // Opening it again is one tap, and the player gives way instead.
        compose.onNodeWithText("Winding down").performClick(); repeat(8) { settle(300) }; save("home-crowded-open")
        compose.onNodeWithText("Stand-up").assertIsDisplayed(); compose.onNodeWithContentDescription("Show all of the player").assertIsDisplayed()
        compose.onNodeWithContentDescription("Show all of the player").performClick(); repeat(8) { settle(300) }; save("home-crowded-all")
        compose.onNodeWithContentDescription("Next").assertIsDisplayed()
        compose.onNodeWithContentDescription("Put this away").performClick(); repeat(8) { settle(300) }; gone("Winding down"); compose.onNodeWithText("YouTube").assertIsDisplayed()
    }

    /** The home that was sent in: something paused, the evening card and your steps. The dial stays, and the card goes with a push and comes back tomorrow. */
    @Test fun theDialStaysInTheEvening() {
        fun dial() = compose.onNode(hasContentDescription("Dial, on", substring = true))
        val repo = home(evening.copy(battery = 25, alarm = null, events = listOf(event("Work", at(17, 30, 1)))), { it.copy(cards = setOf(app.ultimate.launcher.HomeCard.Activity), favouritesShown = 3) }, more = { r -> r.playingFixed = LiveLine.Playing("A long talk about tools", "Workshop Weekly", false, "demo.youtube"); r.seedCards(app.ultimate.launcher.CardData(activity = HomeCardsShotsTest().activity(), at = 1)) })
        repeat(8) { settle(300) }; save("home-evening-dial"); compose.onNodeWithText("Winding down").assertIsDisplayed(); dial().assertExists()
        // Folded by you, it comes folded the next evening too.
        compose.onNodeWithText("Winding down").performClick(); repeat(8) { settle(300) }; save("home-evening-open"); compose.onNodeWithText("Tomorrow at 5:30 pm").assertIsDisplayed()
        compose.onNodeWithContentDescription("Make it small").performClick(); repeat(8) { settle(300) }; gone("Tomorrow at 5:30 pm"); dial().assertExists(); assertTrue(SceneKind.Evening in repo.sceneMemory.value.small)
        compose.onNodeWithText("Winding down").performTouchInput { down(center); repeat(8) { moveBy(Offset(60f, 0f)) }; up() }; repeat(8) { settle(300) }; gone("Winding down"); save("home-evening-away"); dial().assertExists()
        assertTrue("still on", SceneKind.Evening in repo.settings.value.scenes); assertTrue("back tomorrow", app.ultimate.launcher.HomeScenes.pick(evening.copy(now = at(22, 40, 1), alarm = null), SceneKind.entries.toSet(), repo.sceneMemory.value) != null)
    }

    @Test @Config(qualifiers = "w384dp-h700dp-notnight-xxhdpi") fun crowdedOnAShortScreen() { crowded(); repeat(10) { settle(300) }; save("home-crowded-short"); assertTrue(box(compose.onAllNodes(hasContentDescription("YouTube", substring = true) or androidx.compose.ui.test.hasText("YouTube"))[0]).bottom <= dockTop() + 1f) }

    /** The home that was sent in: music, the driving card, steps, five favourites, and room left above them long ago. */
    private fun drivingHome(card: Boolean, look: (app.ultimate.launcher.LauncherSettings) -> app.ultimate.launcher.LauncherSettings = { it }) = home(SceneFacts(at(8), zone, driveSince = at(7, 55), carName = "Mitsubishi Motors Bluetooth", maps = "demo.maps", carMaps = "demo.maps" to "Maps", carMusic = listOf("demo.suno" to "Suno", "demo.youtube" to "YouTube app")), {
        look(it.copy(cards = setOf(app.ultimate.launcher.HomeCard.Activity), favouritesShown = 5, moments = card,
            arrange = it.arrange.with(app.ultimate.launcher.HomePart.Apps, app.ultimate.launcher.HomeSpot(gap = 90))))
    }, more = { repo -> repo.playingFixed = app.ultimate.launcher.LiveLine.Playing("How Much Paint", "Workshop Weekly", true, "demo.youtube")
        repo.seedCards(app.ultimate.launcher.CardData(activity = HomeCardsShotsTest().activity(), at = 1))
        if (card) repo.seedMoments(app.ultimate.moments.MomentFacts(System.currentTimeMillis(), app.ultimate.moments.DriveFacts(1, true, "Mitsubishi Motors Bluetooth", maps = app.ultimate.moments.AppRef("demo.maps", "Maps"), music = app.ultimate.moments.AppRef("demo.suno", "Suno"), alsoMusic = app.ultimate.moments.AppRef("demo.youtube", "YouTube app")))) }).also { it.setFavourites(apps.take(5).map { a -> a.pkg }) }
    private fun iconsAreBig() = apps.take(5).forEach { a ->
        val b = compose.onAllNodes(hasContentDescription(a.label) or androidx.compose.ui.test.hasText(a.label)).fetchSemanticsNodes().maxOf { minOf(it.boundsInRoot.height, 999f) } / ctx.resources.displayMetrics.density
        assertTrue("${a.label} is $b dp", b >= 18f)
    }
    @Test fun drivingWithEverythingOn() {
        drivingHome(card = true); repeat(12) { settle(300) }; save("home-driving")
        compose.onNodeWithText("Suno").assertIsDisplayed(); compose.onNodeWithText("Set up for the car").assertIsDisplayed(); iconsAreBig()
    }
    /** With the camera floating on top there is no driving card, so the slim one has the music. */
    @Test fun drivingWithoutTheCard() {
        drivingHome(card = false); repeat(12) { settle(300) }; save("home-driving-slim")
        compose.onNodeWithText("Suno").assertIsDisplayed(); assertTrue(compose.onAllNodesWithText("Maps").fetchSemanticsNodes().size >= 2); compose.onNodeWithContentDescription("Put this away").assertIsDisplayed(); iconsAreBig()
    }

    @Test fun earphones() {
        home(SceneFacts(at(14), zone, budsSince = at(13, 58), budsName = "Buds3 Pro", last = LastPlayed("Quiet fans", "Workshop Weekly", "demo.youtube", "YouTube", live = true)))
        compose.onNodeWithText("Because Buds3 Pro connected").assertIsDisplayed(); compose.onNodeWithText("Play").assertIsDisplayed(); save("scene-buds")
    }

    @Test fun switchedOffNothingHappens() { home(evening, { it.copy(scenes = emptySet()) }); gone("Winding down") }

    @Test @Config(qualifiers = "w800dp-h900dp-notnight-xhdpi") fun unfolded() { home(evening); compose.onNodeWithText("Winding down").assertIsDisplayed(); save("scene-evening-unfolded") }

    /** Opening a fold: the dial travels to its new place instead of jumping, and gets there. */
    @Test @Config(qualifiers = "w800dp-h900dp-notnight-xhdpi") fun unfoldingGlides() {
        assumeTrue(dir != null); val repo = LauncherRepo(ctx); repo.sideFixed = SideFacts(note = "Parcel", battery = 82, torch = false); repo.seed(apps, apps.take(4).map { it.pkg }); repo.usageForTests = false
        val wide = androidx.compose.runtime.mutableStateOf(384.dp)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.width(wide.value)) { LauncherHome(repo, 0, {}, autoLoad = false) } } }
        repeat(4) { settle(500); Thread.sleep(60) }
        fun x() = compose.onNode(hasContentDescription("Dial, on", substring = true)).fetchSemanticsNode().boundsInRoot.left
        val before = x(); wide.value = 800.dp; compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }; val during = x(); settle(3_000); val after = x()
        assertTrue("$before $during $after", after > before + 300 && during > before - 60 && during < after - 100)
    }

    /** Light on glass at three tilts, and the switches in settings. */
    @Test fun tiltedGlass() {
        assumeTrue(dir != null); val repo = LauncherRepo(ctx)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Column(Modifier.background(Color(0xFF111821)).padding(20.dp)) {
            listOf(Offset.Zero, Offset(0.5f, 0.2f), Offset(-0.9f, -0.4f)).forEach { o ->
                androidx.compose.runtime.CompositionLocalProvider(app.ultimate.launcher.LocalTilt provides app.ultimate.launcher.Tilt().apply { at = o }) { MusicCard(repo, null, LiveLine.Playing("Quiet fans", "Workshop Weekly", true, ctx.packageName), null, Modifier.padding(bottom = 14.dp)) }
            }
        } } }
        settle(); save("tilt-glass")
    }
}

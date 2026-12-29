package app.ultimate.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-night-xxhdpi")
class HomeSpacesShotsTest {
    @get:Rule val compose = createComposeRule()
    private val apps = listOf("Camera", "Clock", "Mail", "Maps", "Music", "Notes", "Phone", "Photos").map { HomeApp("made.up.${it.lowercase()}", it) }
    private fun repo() = LauncherRepo(ApplicationProvider.getApplicationContext()).also { it.seed(apps, emptyList()) }
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    @Test fun eachHomeIsItsOwn() { val r = repo(); r.setFavourites(apps.take(3).map { it.pkg }); val home = r.pastState(); val id = r.addSpace("Work")!!; assertEquals("adding doesn't move you", home, r.pastState())
        assertTrue(r.goSpace(id)); r.update { it.copy(homeStyle = HomeStyle.Tiles) }; r.setFavourites(listOf(apps[6].pkg)); val work = r.pastState(); assertTrue(r.goSpace(SpaceMath.FIRST)); assertEquals(home, r.pastState()); assertTrue(r.goSpace(id)); assertEquals(work, r.pastState())
        r.goSpace(SpaceMath.FIRST); assertTrue("going between them isn't a change to go back from", r.past.book.value!!.old.isEmpty()); r.removeSpace(id); assertEquals(1, r.spaces.book.value.all.size); assertEquals(home, r.pastState()) }
    @Test fun theWatchSeesAndSteps() { val r = repo(); assertTrue("one home is no space", r.spacesForWatch().second.isEmpty()); val id = r.addSpace("Work")!!; r.goSpace(id); r.update { it.copy(accent = Accent.entries[2]) }; val ink = r.settings.value.ink; r.goSpace(SpaceMath.FIRST)
        val w = app.ultimate.watch.WatchSpaces.now(r, true); assertEquals(listOf("Home", "Work"), w.all.map { it.name }); assertEquals(androidx.compose.ui.graphics.Color(w.all[1].colour), ink); assertTrue(r.goSpaceFromAfar(id)); assertEquals("Work", r.spaceCame.value); assertFalse(r.goSpaceFromAfar("nope")); r.spaceCame.value = null }
    @Test fun theOverview() { val r = repo(); r.setFavourites(apps.take(4).map { it.pkg }); val work = r.addSpace("Work")!!; r.addSpace("Evening"); r.goSpace(work); r.update { it.copy(homeStyle = HomeStyle.Tiles, accent = Accent.entries[2], backdrop = Backdrop.entries[3]) }
        r.spaces.keep(r.spaces.book.value.let { b -> b.copy(all = b.all.map { if (it.id == work) it.copy(comes = Comes.Hours(480, 1020)) else it }) })
        var went = ""; compose.setContent { UltimateTheme { val b by r.spaces.book.collectAsState(); val s by r.settings.collectAsState(); SpacesView(r, apps, r.favouritesOf(b.current!!.state), s, CardData(), b, listOf("p" to "The library"), { "%02d:%02d".format(it / 60, it % 60) }, true,
            SpaceActs({ went = it }, {}, { _, _ -> }, { id, c -> r.spaces.keep(b.copy(all = b.all.map { if (it.id == id) it.copy(comes = c) else it })) }, {}, {})) } }
        compose.onNodeWithText("Comes from 08:00 to 17:00").assertIsDisplayed(); save("spaces"); compose.onNodeWithText("Change").performClick(); compose.waitForIdle(); compose.onNodeWithText("At The library").performClick(); compose.waitForIdle(); assertEquals(Comes.At("p", "The library"), r.spaces.book.value.all[1].comes); save("spaces-change"); compose.onNodeWithText("Done").performClick(); compose.waitForIdle()
        compose.onNodeWithContentDescription("Work, where you are").performTouchInput { swipeLeft(startX = width * 0.7f, endX = width * 0.2f, durationMillis = 400) }; compose.waitForIdle(); save("spaces-turned"); assertEquals("", went); compose.onNodeWithText("Step in").performClick(); assertEquals("s3", went) }
}

package app.ultimate.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
class HomePastShotsTest {
    @get:Rule val compose = createComposeRule()
    private val apps = listOf("Camera", "Clock", "Mail", "Maps", "Music", "Notes", "Phone", "Photos").map { HomeApp("made.up.${it.lowercase()}", it) }
    private fun repo() = LauncherRepo(ApplicationProvider.getApplicationContext()).also { it.seed(apps, emptyList()) }
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    @Test fun everythingComesBackAndSavedLooksStay() { val r = repo(); val h = 3_600_000L; val now = System.currentTimeMillis()
        r.setFavourites(apps.take(3).map { it.pkg }); r.setDockPinned(listOf(apps[4].pkg)); r.update { it.copy(dial = setOf(SideFace.entries.first()), hidden = setOf(apps[6].pkg), taskbar = true, swipeDown = GestureAction.Notifications) }
        val was = r.pastState(); val settings = r.settings.value; r.past.see(was, now - 5 * h)
        r.setFavourites(listOf(apps[7].pkg)); r.setDockPinned(emptyList()); r.update { LauncherSettings(slots = listOf(LookSlot("Mine", LookCode.encode(LauncherSettings())))) }; r.past.see(r.pastState(), now - h)
        val old = r.past.book.value!!.old.single(); assertEquals(was, old.state); val slots = r.settings.value.slots; assertEquals(1, slots.size); val changed = r.pastState()
        assertEquals(0, r.goBack(old)); assertEquals(was, r.pastState()); assertEquals(settings.copy(slots = slots), r.settings.value); assertEquals(apps.take(3).map { it.pkg }, r.favourites.value)
        assertEquals("and there is a way back", changed, r.past.book.value!!.old.first().state); r.goBack(r.past.book.value!!.old.first()); assertEquals(changed, r.pastState())
        // A new start of the app reads the same.
        assertEquals(changed, LauncherRepo(ApplicationProvider.getApplicationContext()).pastState()) }
    @Test fun favouritesThePhoneGuessedAreRemembered() { val r = repo(); r.seed(apps, apps.take(2).map { it.pkg }); r.past.see(r.pastState(), System.currentTimeMillis() - 7_200_000); r.setFavourites(listOf(apps[5].pkg)); r.notePast()
        r.goBack(r.past.book.value!!.old.single()); assertEquals(apps.take(2).map { it.pkg }, r.favourites.value) }
    @Test fun noFavouritesOnPurposeStaysThatWay() { val r = repo(); r.setFavourites(emptyList()); r.past.see(r.pastState(), System.currentTimeMillis() - 7_200_000); r.setFavourites(listOf(apps[1].pkg)); r.notePast(); val p = r.past.book.value!!.old.single(); assertTrue(r.favouritesOf(p.state).isEmpty()); r.goBack(p); assertTrue(r.favourites.value.isEmpty()) }
    @Test fun aWidgetThatIsGoneIsSaid() { val r = repo(); val w = HomeWidgets.get(ApplicationProvider.getApplicationContext()); val s = r.pastState() + ("placed" to "77:160") + ("board" to "c:Battery,w:77:160"); assertEquals(1, r.goBack(PastHome(0, 1, s))); assertTrue(w.placed.value.isEmpty()); assertEquals(listOf<BoardItem>(BoardItem.Card(HomeCard.Battery)), w.board.value) }

    @Test fun thePage() { val r = repo(); val now = System.currentTimeMillis(); val h = 3_600_000L; r.setFavourites(apps.take(4).map { it.pkg }); r.past.see(r.pastState(), now - 80 * h); r.update { it.copy(homeStyle = HomeStyle.Tiles, accent = Accent.entries[2], backdrop = Backdrop.entries[3]) }; r.past.see(r.pastState(), now - 26 * h)
        r.update { it.copy(homeStyle = HomeStyle.Lists, clockLayout = ClockLayout.Digital, taskbar = true) }; r.setFavourites(emptyList()); r.past.see(r.pastState(), now - 2 * h)
        compose.setContent { UltimateTheme { var page by remember { mutableStateOf<SettingsPage?>(SettingsPage.Past) }; val now by r.settings.collectAsState(); LauncherSettingsSheet(r, apps, now, page, { page = it }, {}) } }
        compose.onAllNodesWithText("Go back to this").assertCountEquals(2); save("home-past"); compose.onAllNodesWithText("Go back to this")[0].performClick(); compose.waitForIdle()
        assertEquals(HomeStyle.Tiles, r.settings.value.homeStyle); compose.onNodeWithText("Home is back how it was.").assertIsDisplayed(); save("home-past-back"); compose.onNodeWithText("Undo").performClick(); compose.waitForIdle(); assertEquals(HomeStyle.Lists, r.settings.value.homeStyle) }
}

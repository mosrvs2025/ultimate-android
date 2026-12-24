package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.drive.DriveStore
import app.ultimate.drive.DriveTool
import app.ultimate.drive.RoadSignals
import app.ultimate.drive.RoadStore
import app.ultimate.drive.Trip
import app.ultimate.drive.WifiLog
import app.ultimate.drive.WifiSpot
import app.ultimate.timeline.Moment
import app.ultimate.timeline.Source
import app.ultimate.timeline.TimelineScreen
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random

/** The Wi-Fi list and map of a drive, with made-up networks on a made-up road. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class WifiShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app: UltimateApp get() = ApplicationProvider.getApplicationContext()
    private fun save(n: String) = System.getProperty("screenshots.dir")?.let { compose.onRoot().captureRoboImage(File(File(it).apply { mkdirs() }, "$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
    private fun settle(ms: Long = 800) { repeat(4) { Thread.sleep(150); compose.mainClock.advanceTimeBy(ms / 4) } }

    /** Findings and trips are worked out in the background, which takes longer on a busy machine: waits until the words are laid out on screen, up to 30 s. */
    private fun await(text: String) { repeat(50) {
        settle(); compose.waitForIdle(); Snapshot.sendApplyNotifications()
        val there = compose.onAllNodesWithText(text, substring = true)
        if (there.fetchSemanticsNodes().isNotEmpty() && runCatching { there[0].assertIsDisplayed() }.isSuccess) { settle(); compose.waitForIdle(); return }
    } }

    private fun drive(start: Long): Trip {
        val route = (0..60).map { i -> 40.0 + i * 0.0006 + (if (i > 30) (i - 30) * 0.0004 else 0.0) to -75.0 + (if (i > 20) (i - 20) * 0.0011 else 0.0) }
        return Trip(start, start + 1_500_000, 9_000.0, 1_200_000, 300_000, 22f, 4, 1, 0, 0, 0, 2, 1, route)
    }
    private fun networks(t: Trip): List<WifiSpot> { val r = Random(5); val names = listOf("Maple House", "Corner Cafe", "City Free WiFi", "Blue Door", "The Router Rooters", "Apartment 4", "Garage", "Library Guest", "Pizza Place", "")
        return (0 until 120).map { i -> val at = r.nextInt(t.route.size).let { if (i % 4 == 0) 28 else it }; val p = t.route[at]; val n = names[r.nextInt(names.size)]
            WifiSpot("n$i", if (n.isEmpty() || i % 3 == 0) n else "$n $i", p.first, p.second, -45 - r.nextInt(45), t.startMs + at * 25_000L, if (i % 2 == 0) 2_437 else 5_180, n.startsWith("City") || n.startsWith("Library"), 1 + r.nextInt(4)) } }

    @Test fun recordsReadTogether() {
        val now = System.currentTimeMillis(); val day = 86_400_000L; val m = ArrayList<Moment>(); val r = Random(4)
        for (d in 0..30) { val at = now - d * day
            repeat(12 + r.nextInt(6)) { m += Moment(Source.Notification, at - it * 1_200_000L, "N$it", app = listOf("Mail", "Chat", "News", "Shop", "Bank", "Map", "Club")[if (it < 9) it % 3 else r.nextInt(7)], id = "$d-$it") }
            repeat(if (d < 15) 9 else 4) { m += Moment(Source.Screenshot, at - it * 60_000L, "Screenshot", id = "$d-$it") }
            m += Moment(Source.Watched, at - 3_600_000L, "Video", "Deep Space", "YouTube", end = at + 1_800_000L * (d % 3), id = "$d") }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { TimelineScreen(app, "", {}, preset = m.filter { it.at <= now }.sortedBy { it.at }) } }
        await("Screenshots are up"); compose.onNodeWithText("Screenshots are up", substring = true).assertIsDisplayed(); save("records_together")
    }

    /** A day next to the same weekdays before it, and every time something was played. */
    @Test fun dayComparedAndPlayedBefore() {
        val now = System.currentTimeMillis(); val m = ArrayList<Moment>()
        for (w in 0..4) { val at = now - w * 7 * 86_400_000L - 60_000; repeat(4 + w) { m += Moment(Source.Screenshot, at - it * 1_000L, "Screenshot", id = "$w-$it") }
            m += Moment(Source.Watched, at - 30_000, "Slow Tide", "Demo Band", "Player", end = at, id = "p$w") }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { TimelineScreen(app, "", {}, preset = m.sortedBy { it.at }) } }
        await("What changed?"); compose.onNodeWithText("What changed?", substring = true).performClick(); await("Selected day vs median"); save("day_compared")
        compose.onNodeWithText("Done").performClick(); await("What changed?")
        fun row() = compose.onAllNodesWithText("Playback history", substring = true)
        repeat(12) { if (row().fetchSemanticsNodes().isEmpty()) { compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].performTouchInput { swipe(center, center.copy(y = 80f), 200) }; settle() } }
        row()[0].performClick(); await("5 saved"); save("played_before")
    }

    @Test fun listAndMap() {
        // The store lives as long as the process, so one opened by an earlier test still points at that test's folders.
        DriveStore::class.java.getDeclaredField("one").apply { isAccessible = true }.set(null, null)
        val start = 1_766_400_000_000L; val t = drive(start); val store = DriveStore.get(app)
        store.clearTrips(); store.addTrip(drive(start - 86_400_000L)); store.addTrip(t)
        RoadStore.add(app, emptyList(), RoadSignals(start, 120, emptyList())); RoadStore.add(app, emptyList(), RoadSignals(start - 86_400_000L, 300, emptyList()))
        WifiLog.save(app, start, networks(t)); assertEquals(120, WifiLog.read(app, start).size)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color.Black)) { DriveTool(app).Screen({}, ToolLaunch(source = RoadStore.WIFI_LINK + start)) } } }
        await("120 Wi-Fi networks"); compose.onNodeWithText("120 Wi-Fi networks").assertIsDisplayed(); save("wifi_all")
        compose.onNodeWithText("Open", substring = true).performClick(); settle(); save("wifi_open")
        compose.onNodeWithText("All 120").performClick(); settle(400)
        compose.onNodeWithContentDescription("Find a network by name").performTextInput("cafe"); settle()
        compose.onAllNodesWithText("Corner Cafe", substring = true)[0].performClick(); settle(400); save("wifi_picked"); compose.onNodeWithText("Map").assertIsDisplayed()
        // Back to the trips: this one has a list, the older one says what was kept.
        compose.onNodeWithContentDescription("Back").performClick(); settle(); compose.onAllNodesWithText("mi · ", substring = true)[0].performClick(); settle(); compose.onNodeWithText("List and map ›").assertIsDisplayed(); save("wifi_trips")
        store.removeTrip(start); assertTrue("deleting a trip deletes its list", WifiLog.read(app, start).isEmpty())
        store.clearTrips()
    }
}

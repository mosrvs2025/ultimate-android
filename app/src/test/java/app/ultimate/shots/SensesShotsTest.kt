package app.ultimate.shots

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.core.AliveShader
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.echo.AirDial
import app.ultimate.echo.EchoScene
import app.ultimate.echo.EchoTool
import app.ultimate.echo.HandJob
import app.ultimate.echo.HandTrail
import app.ultimate.echo.Sight
import app.ultimate.echo.SonarFrame
import app.ultimate.echo.SonarTracker
import app.ultimate.room.Box as SimBox
import app.ultimate.room.CloudShape
import app.ultimate.room.P3
import app.ultimate.room.RoomCloud
import app.ultimate.room.RoomEye
import app.ultimate.room.RoomGeometry
import app.ultimate.room.RoomObject
import app.ultimate.room.SavedRoom
import app.ultimate.room.Sim
import app.ultimate.room.SimPhone
import app.ultimate.room.SimWorld
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Echo's picture with a made-up hand, and a made-up room scanned by the simulated phone. */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class SensesShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private fun save(name: String) = compose.onRoot().captureRoboImage(dir!!.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    @Before fun sky() { AliveShader.picture = dir?.resolve("../readme/sky.jpg")?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    @After fun noSky() { AliveShader.picture = null }

    private fun frame(cm: Double, lean: Int?): SonarFrame { val n = 280; val at = cm / 100 * n
        val m = FloatArray(n) { val d = (it - at) / 9; val arm = (it - at - 42) / 26; (1.1 + 26 * Math.exp(-d * d) + 7 * Math.exp(-arm * arm)).toFloat() }
        return SonarFrame(SonarTracker.Fix(0.0, cm / 100, 26.0, -0.1, 90.0, m, m), null, null, lean, FloatArray(10), false, 1f, lean != null) }

    private fun scene(name: String, job: HandJob, dial: AirDial.State = AirDial.State(), note: Int? = null, lean: Int? = null, from: Double = 46.0, to: Double = 27.0) {
        assumeTrue(dir != null); val s = Sight(); val t = HandTrail(); for (i in 0..14) frame(from + (to - from) * i / 14, lean).let { t.add(it); s.add(it) }
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.padding(12.dp)) { EchoScene(s, t, true, job, dial, note, null, Modifier.fillMaxWidth().height(400.dp)) } } }
        repeat(6) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() }; save(name)
    }
    @Test fun aHandIsAStar() = scene("echo-hand", HandJob.See, lean = 1)
    @Test fun theDialIsHeld() = scene("echo-dial", HandJob.Volume, AirDial.State(AirDial.Phase.Held, 0.68), from = 22.0, to = 31.0)
    @Test fun aNoteIsPlayed() = scene("echo-play", HandJob.Play, note = 7)

    @Test fun theWholePage() { assumeTrue(dir != null); val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<UltimateApp>(); compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { EchoTool(app).Screen({}, ToolLaunch()) } }; repeat(6) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() }; save("echo-page") }

    @Test fun theBackpackGlows() {
        assumeTrue(dir != null)
        val world = SimWorld(4.6f, 3.6f, 2.5f, boxes = listOf(SimBox(0f, 0f, 0f, 1.6f, 0.55f, 2.1f), SimBox(3.6f, 0f, 0f, 4.6f, 0.75f, 1.6f), SimBox(2.2f, 0f, 3.1f, 3.4f, 1.9f, 3.6f)))
        val map = Sim.scan(world, Sim.walk(world), SimPhone(seed = 1), 0f, 0f, 0f).map.cleaned(); val stats = RoomGeometry.measure(map)!!; val y = stats.floorY ?: 0f
        // The simulated room's own corner, wherever the scan put it.
        val x0 = map.minOf { it.x } + 0.1f; val z0 = map.minOf { it.z } + 0.1f
        fun o(l: String, x: Float, h: Float, z: Float) = RoomObject(l, P3(x0 + x, y + h, z0 + z), 12, 0.8f, l, 1, System.currentTimeMillis() - 5_400_000)
        val things = listOf(o("bed", 0.8f, 0.5f, 1f), o("laptop", 4f, 0.8f, 0.8f), o("backpack", 1.95f, 0.2f, 1.7f), o("cabinet", 2.8f, 1f, 3.3f)); val room = SavedRoom("r", "Bedroom", 1, stats, things)
        compose.mainClock.autoAdvance = false; val shape = CloudShape(map, stats); val eye = RoomEye()
        compose.setContent { UltimateTheme { RoomCloud(shape, room, things, eye, "backpack", Modifier.fillMaxSize()) } }; repeat(14) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() }; save("room-backpack")
    }
}

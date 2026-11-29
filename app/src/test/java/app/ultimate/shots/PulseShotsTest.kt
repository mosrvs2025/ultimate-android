package app.ultimate.shots

import android.hardware.Sensor
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.fusion.BlueprintMapView
import app.ultimate.fusion.Blueprints
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import app.ultimate.launcher.Looks
import app.ultimate.sensors.SensorFeed
import app.ultimate.sensors.SensorsHudContent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

/**
 * Roborazzi renderings for Phase 1 (Pulse look, Sensors HUD, Blueprint map, and reduced-motion variants).
 * Skips itself unless `-Pscreenshots` is passed (`screenshots.dir` system property).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class PulseShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)

    private val names = listOf(
        "Browser", "Calculator", "Calendar", "Camera", "Chrome", "Clock", "Contacts", "Gallery", "Gmail",
        "Health", "Maps", "Messages", "Notes", "Phone", "Photos", "Settings", "Spotify", "Strava", "Telegram", "Ultimate+",
    )
    private val favs = listOf("gmail", "phone", "photos", "maps", "spotify")

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        compose.onRoot().captureRoboImage(
            out.path,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5),
            ),
        )
    }

    private fun withAnimatorScale(scale: Float, block: () -> Unit) {
        val resolver = ApplicationProvider.getApplicationContext<UltimateApp>().contentResolver
        val previous = runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        try {
            block()
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, previous)
        }
    }

    private fun sampleFeeds(): List<SensorFeed> {
        fun wave(base: Float, amp: Float, n: Int = 48): List<Float> =
            (0 until n).map { i -> base + amp * sin(i * 0.28f) + amp * 0.35f * sin(i * 0.67f) }
        return listOf(
            SensorFeed("light", Sensor.TYPE_LIGHT, "Light", "Ambient ALS-02", onChangeOnly = true, values = floatArrayOf(42f), history = wave(42f, 6f)),
            SensorFeed("prox", Sensor.TYPE_PROXIMITY, "Proximity", "TMD4910 IR Proximity", onChangeOnly = true, values = FloatArray(0), history = emptyList()),
            SensorFeed("accel", Sensor.TYPE_ACCELEROMETER, "Accelerometer", "LSM6DSO 6-axis", values = floatArrayOf(0.18f, -0.14f, 9.79f), history = wave(9.81f, 0.25f)),
            SensorFeed("baro", Sensor.TYPE_PRESSURE, "Pressure", "LPS22DF Barometer", values = floatArrayOf(1013.2f), history = wave(1013.2f, 0.45f)),
            SensorFeed("mag", Sensor.TYPE_MAGNETIC_FIELD, "Magnetic field", "AK09918C Magnetometer", values = floatArrayOf(22.4f, -34.1f, 25.8f), history = wave(48f, 4.5f)),
        )
    }

    private fun samplePlaces(): List<Blueprints.Place> {
        fun place(id: String, name: String, lat: Double, lon: Double, runs: Int): Blueprints.Place {
            val cells = (0 until 16).map { Blueprints.key((it % 4) - 2, (it / 4) - 2) }.toSet()
            return Blueprints.Place(id, name, Blueprints.Footprint(lat, lon, cells, 12.0), (1..runs).map { Blueprints.Run("w$it", 260.0, 200.0) })
        }
        return listOf(
            place("home", "Backyard loop", 40.0000, -74.0000, 6),
            place("park", "Park trail", 40.0014, -73.9982, 3),
            place("river", "River path", 39.9985, -74.0020, 4),
            place("hill", "Hill loop", 40.0011, -74.0024, 2),
        )
    }

    @Test fun pulseHome() {
        assumeTrue(dir != null)
        withAnimatorScale(1f) {
            val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
            repo.seed(names.map { HomeApp(it.lowercase(), it) }, favs)
            repo.update { Looks.pulse.apply(it) }
            compose.mainClock.autoAdvance = false
            compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
            compose.mainClock.advanceTimeBy(1_500)
            save("pulse-home")
        }
    }

    @Test fun pulseHomeReducedMotion() {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
            repo.seed(names.map { HomeApp(it.lowercase(), it) }, favs)
            repo.update { Looks.pulse.apply(it) }
            compose.mainClock.autoAdvance = false
            compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false) } }
            compose.mainClock.advanceTimeBy(1_500)
            save("pulse-home-reduced-motion")
        }
    }

    @Test fun pulseSensorsHud() {
        assumeTrue(dir != null)
        withAnimatorScale(1f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        SensorsHudContent(
                            feeds = sampleFeeds(),
                            waitedMs = 4_000L,
                            recording = false,
                            recordedRows = 0,
                            onToggleRecord = {},
                            onExit = {},
                            showShellActions = false,
                        )
                    }
                }
            }
            compose.mainClock.advanceTimeBy(800)
            save("pulse-sensors-hud")
        }
    }

    @Test fun pulseBlueprintMap() {
        assumeTrue(dir != null)
        withAnimatorScale(1f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(Backdrop.Pulse.colors)).padding(16.dp)) {
                            BlueprintMapView(
                                places = samplePlaces(),
                                currentPlaceId = "home",
                                modifier = Modifier.fillMaxWidth().height(360.dp),
                            )
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(550)
            save("pulse-blueprint-map")
        }
    }

    @Test fun pulseBlueprintMapReducedMotion() {
        assumeTrue(dir != null)
        withAnimatorScale(0f) {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                UltimateTheme {
                    CompositionLocalProvider(LocalLook provides LookTokens.Pulse) {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(Backdrop.Pulse.colors)).padding(16.dp)) {
                            BlueprintMapView(
                                places = samplePlaces(),
                                currentPlaceId = "home",
                                modifier = Modifier.fillMaxWidth().height(360.dp),
                            )
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(550)
            save("pulse-blueprint-map-reduced-motion")
        }
    }
}

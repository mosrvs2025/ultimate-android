package app.ultimate.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.UltimateTheme
import app.ultimate.episode.*
import app.ultimate.journal.JournalPage
import app.ultimate.keeps.Keepsake
import app.ultimate.shift.Shift
import app.ultimate.studio.StudioProject
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/** An episode of a made-up day. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-night-xhdpi", application = android.app.Application::class)
class EpisodeShotsTest {
    @get:Rule val compose = createComposeRule(); @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.systemDefault(); private val day = LocalDate.of(2026, 12, 28); private fun at(h: Int, m: Int = 0, d: LocalDate = day) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun photo(w: Int, h: Int): String { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(b).drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF2E6A7A.toInt(), 0xFFFFC27A.toInt(), Shader.TileMode.CLAMP) }); val f = tmp.newFile(); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; return Uri.fromFile(f).toString() }
    private fun facts(): DayFacts { var x = 0f; var y = 0f; val dots = List(900) { i -> val a = i / 26.0; x += cos(a).toFloat() * 2 + 0.5f; y += sin(a * 0.7).toFloat() * 2; Walked.Dot(at(9) + i * 16_000L, x, y, if (i % 60 < 38) 0 else 1) }
        val pages = listOf(3 to 4, 8 to 2, 12 to 3, 17 to 5, 21 to 4, 25 to 5).mapIndexed { i, (d, m) -> JournalPage(i + 2L, at(20, d = day.withDayOfMonth(d)), "A day", m) } + JournalPage(1, at(20, 10), "Took the river path home. The light was unreal, and I finally worked out the ending of the story.", 5)
        return DayFacts(day, listOf(Shift(at(9), at(13), minutes = List(240) { 30 + it % 50 }) to Walked(dots, listOf("Pushing carts" to 14, "Walking" to 20))), listOf(Keepsake(at(14, 5), "Two herons by the bridge", "Riverside", bpm = 84)), listOf(Shot(photo(900, 1600), at(8, 20)), Shot(photo(1600, 900), at(15, 40))), pages.filter { it.id == 1L }, pages) }

    /** Every kind of scene, as it is filmed, side by side. */
    @Test fun `every scene, filmed`() { val c = ApplicationProvider.getApplicationContext<android.content.Context>(); val f = facts(); val steps = Episode.of(f.copy(shifts = f.shifts.map { it.first to null }), zone).filterIsInstance<Scene.Steps>(); val l = Episode.of(f, zone) + steps; val fonts = EpisodeReader.fonts(c); val w = 360; val h = 640
        val sheet = Bitmap.createBitmap((w + 10) * 5, (h + 10) * 2, Bitmap.Config.ARGB_8888); val on = Canvas(sheet); assertTrue(l.size <= 10)
        l.forEachIndexed { i, s -> val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val long = Episode.seconds(s); val a = SceneArt(s, zone, fonts.first, fonts.second, kotlinx.coroutines.runBlocking { EpisodeReader.picture(c, s) }); SceneArt.paint(b, a, long * 0.72f, long); on.drawBitmap(b, i % 5 * (w + 10f), i / 5 * (h + 10f), null)
            SceneArt.paint(b, a, 0f, long); assertEquals("${s.id} begins in the dark", 0xFF000000.toInt(), b.getPixel(w / 2, h / 2)); SceneArt.paint(b, a, long, long); assertEquals("${s.id} ends in the dark", 0xFF000000.toInt(), b.getPixel(w / 2, h / 2)) }
        System.getProperty("screenshots.dir")?.let(::File)?.let { d -> d.mkdirs(); d.resolve("episode-scenes.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    @Test fun `watching, leaving one out, and filming`() { compose.mainClock.autoAdvance = false; var made: List<Scene>? = null; var export: Boolean? = null; val said = ArrayList<String>(); val f = facts()
        fun go(ms: Long) { compose.mainClock.advanceTimeBy(ms); Thread.sleep(150); compose.mainClock.advanceTimeBy(60) }; fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
        compose.setContent { UltimateTheme { EpisodeScreen(day, day, {}, zone, { if (it == day) f else DayFacts(it) }, speak = { said += it }, make = { _, s, _, _ -> made = s; StudioProject() }, done = { _, e -> export = e }) } }; go(600); go(300); save("episode")
        compose.onNodeWithContentDescription("Your shift").performClick(); go(300); compose.onNodeWithContentDescription("Your shift").performClick(); go(300)
        compose.onNodeWithText("Save film").performClick(); go(500); assertTrue(made!!.none { it is Scene.Way }); assertEquals(Episode.of(f, zone).size - 1, made!!.size); assertEquals(true, export)
        compose.onNodeWithContentDescription("Opening").performClick(); go(200); compose.onNode(hasClickAction() and SemanticsMatcher("play") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Play" }).performClick(); go(2_000); save("episode-playing"); assertEquals(1, said.size); go(3_500); assertTrue("on to the next scene", said.size >= 2)
        compose.onNodeWithContentDescription("Day before").performClick(); go(500); compose.onNodeWithText("No story yet").assertExists() }
}

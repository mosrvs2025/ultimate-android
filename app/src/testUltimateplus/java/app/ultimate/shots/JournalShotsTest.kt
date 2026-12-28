package app.ultimate.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.ultimate.core.UltimateTheme
import app.ultimate.journal.*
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
import java.time.LocalDateTime
import java.time.ZoneId

/** The journal, with made-up days. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-night-xhdpi", application = android.app.Application::class)
class JournalShotsTest {
    @get:Rule val compose = createComposeRule(); @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.systemDefault(); private fun at(d: Int, h: Int = 20, mo: Int = 12) = LocalDateTime.of(2026, mo, d, h, 40).atZone(zone).toInstant().toEpochMilli(); private val now = at(28, 19)
    private fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun go(ms: Long) { compose.mainClock.advanceTimeBy(ms); Thread.sleep(150); compose.mainClock.advanceTimeBy(60) }
    private fun store(full: Boolean = true): JournalStore { val s = JournalStore(tmp.newFolder()) { now }; if (!full) return s
        val pic = s.keep { f -> val b = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888); Canvas(b).drawRect(0f, 0f, 900f, 600f, Paint().apply { shader = LinearGradient(0f, 0f, 0f, 600f, 0xFF35507A.toInt(), 0xFFFFB27A.toInt(), Shader.TileMode.CLAMP) }); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        listOf(1 to 3, 3 to 4, 4 to 2, 6 to 4, 8 to 5, 9 to 4, 12 to 1, 13 to 2, 15 to 3, 18 to 4, 20 to 5, 22 to 3, 24 to 5).forEach { (d, m) -> s.put(JournalPage(0, at(d), "Day $d\n" + "Something small happened. ".repeat(d % 5 * 6), m)) }
        s.put(JournalPage(0, at(27, 17), "# The long way home\nTook the river path instead of the bus. The light was **unreal**, and I finally worked out the ending of the story. #walks #ideas\n\n- [x] call Sam back\n- [ ] print the photos\n- Two herons by the bridge", 5, listOf(pic), "Home", true)); s.put(JournalPage(0, at(28, 9, 11), "First frost\nThe whole field was white.", 4)); return s }
    private fun show(s: JournalStore, first: Long? = null) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { JournalScreen(s, {}, first, now, live = false, day = { listOf("7 h 40 min of sleep", "9,120 steps", "At Home from 6:10 PM") }, place = { "Home" }) } }; go(900); go(300) }
    private fun tap(m: SemanticsMatcher) { compose.onNode(m).performClick(); go(700) }

    @Test fun `the sky, and a day in one tap`() {
        val s = store(); show(s); save("journal-sky"); compose.onNodeWithText("14 stars").assertExists(); compose.onNodeWithText("A month ago").assertExists(); tap(hasContentDescription("Good")); assertEquals(4, s.load().first().mood); compose.onNodeWithText("15 stars").assertExists()
        tap(hasContentDescription("Search")); compose.onNode(hasSetTextAction()).performTextReplacement("herons"); go(500); compose.onNodeWithText("The long way home").assertExists(); compose.onNodeWithText("Day 24").assertDoesNotExist()
    }
    @Test fun `writing a page`() {
        val s = store(false); show(s); compose.onNodeWithText("Waiting for its first star").assertExists(); tap(hasText("Write", substring = true) and hasClickAction()); save("journal-blank")
        compose.onNodeWithContentDescription("Your page").performTextReplacement("A quiet one"); go(700); assertEquals("A quiet one", s.load().single().text); assertEquals("Home", s.load().single().place)
        tap(hasText("My day")); tap(hasText("9,120 steps")); save("journal-write"); assertTrue(s.load().single().text.endsWith("- 9,120 steps")); tap(hasContentDescription("Great")); tap(hasContentDescription("Back")); compose.onNodeWithText("A quiet one").assertExists(); assertEquals(5, s.load().single().mood)
    }
    @Test fun `reading, ticking and throwing away`() {
        val s = store(); val p = s.load().first { it.star }; show(s, p.id); go(400); save("journal-page"); tap(hasText("print the photos")); assertTrue("- [x] print the photos" in s.load().first { it.id == p.id }.text)
        tap(hasContentDescription("Delete")); assertTrue(s.load().none { it.id == p.id }); compose.onNodeWithText("Undo").performClick(); go(500); assertTrue(s.load().any { it.id == p.id })
    }
    @Test fun `taking it along`() { val s = store(); show(s); tap(hasContentDescription("More")); tap(hasText("Export or bring in")); compose.onNodeWithText("Everything \u00b7 15").assertExists(); save("journal-export") }
    /** The book's own pages, drawn on pictures instead of paper. */
    @Test fun `the book`() { val s = store(); s.put(JournalPage(0, at(26), "A long one\n" + (1..60).joinToString("\n") { "Line $it of a page that goes on and on, further than one sheet of paper can take." })); val pages = ArrayList<Bitmap>()
        Book.draw(s.load(), s, zone) { Bitmap.createBitmap(Book.W, Book.H, Bitmap.Config.ARGB_8888).also { it.eraseColor(-1); pages += it }.let(::Canvas) }; assertTrue("${pages.size}", pages.size in 6..20)
        System.getProperty("screenshots.dir")?.let(::File)?.let { d -> val x = Bitmap.createBitmap(Book.W * 4 + 60, Book.H + 40, Bitmap.Config.ARGB_8888); val c = Canvas(x); c.drawColor(0xFF555555.toInt()); (listOf(0, 1) + listOf(pages.size - 2, pages.size - 1)).forEachIndexed { i, n -> c.drawBitmap(pages[n], 12f + i * (Book.W + 12), 20f, null) }; d.mkdirs(); d.resolve("journal-book.png").outputStream().use { x.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    @Test fun `finding by meaning`() {
        class Topics(var has: Boolean) : app.ultimate.alfie.Meaning { override fun can(c: android.content.Context) = true; override fun ready(c: android.content.Context) = has; override fun get(c: android.content.Context, anyNetwork: Boolean) { has = true }; override fun getting(c: android.content.Context) = false
            override suspend fun follow(c: android.content.Context, part: (Float, Boolean) -> Unit): String? = null; override suspend fun remove(c: android.content.Context) { }
            override suspend fun vectors(c: android.content.Context, texts: List<String>, each: (Int) -> Unit) = texts.map { t -> floatArrayOf(if (Regex("bird|heron").containsMatchIn(t)) 1f else 0f, if (Regex("bird|heron").containsMatchIn(t)) 0.1f else 1f) } }
        try { app.ultimate.alfie.Meaning.forTests = Topics(false); show(store()); tap(hasContentDescription("Search")); compose.onNode(hasSetTextAction()).performTextReplacement("birds I saw"); go(700); compose.onNodeWithText("Find it by what it means").assertExists(); save("journal-meaning-offer")
            tap(hasText("Get it on Wi-Fi")); repeat(4) { go(600) }; compose.onNodeWithText("Close in meaning").assertExists(); compose.onNodeWithText("The long way home").assertExists(); compose.onNodeWithText("Nothing found").assertDoesNotExist(); save("journal-meaning")
        } finally { app.ultimate.alfie.Meaning.forTests = null }
    }
}

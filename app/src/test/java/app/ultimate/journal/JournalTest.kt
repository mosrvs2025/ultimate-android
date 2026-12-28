package app.ultimate.journal

import android.app.Application
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.zip.ZipInputStream

/** The journal's words, its files, and that what goes out can come back in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class JournalTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("America/Los_Angeles"); private var id = 0L
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun page(s: String, text: String, mood: Int? = null, star: Boolean = false, place: String = "") = JournalPage(++id, at(s), text, mood, star = star, place = place)

    @Test fun `a page is taken apart into what it means`() {
        val p = page("2026-03-02T21:10", "# A good day\nWalked with **Sam** by the *river*. #walks\n\n- [ ] call mom\n- [x] pay rent\n- milk\n2. second\nsnake_case_name and 3*4*5 stay")
        assertEquals("A good day", p.title); assertEquals(listOf("walks"), p.tags); assertTrue(p.more.startsWith("Walked with Sam by the river. #walks call mom"))
        assertEquals(listOf(Block.Head(0, "A good day", 1), Block.Words(1, "Walked with **Sam** by the *river*. #walks"), Block.Todo(3, "call mom", false), Block.Todo(4, "pay rent", true), Block.Dot(5, "milk"), Block.Num(6, "second", "2"), Block.Words(7, "snake_case_name and 3*4*5 stay")), Journal.blocks(p.text))
        assertEquals(listOf(Run("snake_case_name and 3*4*5 stay")), Journal.runs("snake_case_name and 3*4*5 stay")); assertEquals(emptyList<String>(), page("2026-03-02T21:10", "see http://a.b/#top, C# and #1").tags)
        assertTrue("- [x] call mom" in Journal.tick(p.text, 3)); assertEquals(p.text, Journal.tick(Journal.tick(p.text, 3), 3)); assertEquals(p.text, Journal.tick(p.text, 1)); assertEquals(p.text, Journal.tick(p.text, 99))
    }

    @Test fun `enter goes on with a list, and out of it`() {
        fun enter(t: String, c: Int = t.length) = Journal.entered(t, t.substring(0, c) + "\n" + t.substring(c), c + 1)
        assertEquals("- milk\n- " to 9, enter("- milk")); assertEquals("- [x] a\n- [ ] " to 14, enter("- [x] a")); assertEquals("a\n9. b\n10. " to 11, enter("a\n9. b")); assertEquals("- milk\n" to 7, enter("- milk\n- ")); assertNull(enter("just words"))
        // Pasting or deleting isn't Enter.
        assertNull(Journal.entered("- a", "- a\nb", 5)); assertNull(Journal.entered("- a\n", "- a", 3))
        assertEquals("one\n- [ ] two" to 13, Journal.mark("one\ntwo", 7, "- [ ] ")); assertEquals("one\ntwo" to 7, Journal.mark("one\n- [ ] two", 13, "- [ ] ")); assertEquals("- two" to 5, Journal.mark("## two", 6, "- "))
    }

    @Test fun `finding a page by words, mood, place, tag or date`() {
        val all = listOf(page("2026-03-02T21:10", "Pizza with Sam #food", 5), page("2026-03-05T08:00", "Rain all day", 2, true, "Work"), page("2025-12-28T12:00", "Snow! #food #winter")); fun f(w: String = "", t: String? = null, s: Boolean = false) = Journal.find(all, w, t, s, null, zone).map { it.id }
        assertEquals(listOf(2L, 1L, 3L), f()); assertEquals(listOf(1L), f("sam PIZZA")); assertEquals(listOf(1L), f("great")); assertEquals(listOf(2L), f("work")); assertEquals(listOf(2L, 1L), f("march 2026")); assertEquals(listOf(1L), f("march 2 sam")); assertEquals(listOf(1L, 3L), f(t = "food")); assertEquals(listOf(2L), f(s = true)); assertEquals(emptyList<Long>(), f("pasta"))
        assertEquals(listOf("food", "winter"), Journal.tags(all)); assertEquals(mapOf(2 to 5, 5 to 2), Journal.month(all, YearMonth.of(2026, 3), zone))
        assertEquals(listOf("A year ago" to 3L), Journal.back(all, LocalDate.of(2026, 12, 28), zone).map { it.first to it.second.id }); assertEquals(listOf(1L), Journal.recall(all, "When did I last have pizzas with Sam?").map { it.id }); assertEquals(emptyList<Long>(), Journal.recall(all, "what did I write about").map { it.id })
    }

    @Test fun `better days are higher stars, and a touch finds the nearest`() {
        val all = listOf(page("2026-03-02T21:10", "a", 5), page("2026-03-10T08:00", "b", 1), page("2026-03-20T08:00", "c")); val s = SkyMap.stars(all, YearMonth.of(2026, 3), zone)
        assertEquals(listOf(2, 10, 20), s.map { it.day }); assertTrue(s[0].y < s[2].y && s[2].y < s[1].y); assertTrue((1..5).all { m -> (1..31).all { d -> SkyMap.stars(listOf(JournalPage(1, at("2026-03-01T12:00") + (d - 1) * 86_400_000L, "x", m)), YearMonth.of(2026, 3), zone).all { it.y in 0.05f..0.95f } } })
        assertEquals(10, SkyMap.near(s, androidx.compose.ui.geometry.Offset(s[1].x * 300 + 5, s[1].y * 300 - 5), 300f, 300f, 30f)?.day); assertNull(SkyMap.near(s, androidx.compose.ui.geometry.Offset(299f, 5f), 300f, 300f, 20f))
    }

    @Test fun `kept a file each, and one bad file takes nothing with it`() {
        val d = tmp.newFolder(); var now = at("2026-03-02T21:10"); val s = JournalStore(d) { now }
        val a = s.put(s.blank().copy(text = "One", mood = 4, star = true, place = "Home"))!!; val b = s.put(s.blank().copy(text = "Two"))!!; assertNotEquals(a.id, b.id); now += 5_000; val a2 = s.put(a.copy(text = "One, changed"))!!; assertEquals(a.id, a2.id)
        assertEquals(s.load(), JournalStore(d) { now }.load()); java.io.File(d, "77.json").writeText("{broken"); val again = JournalStore(d) { now }; assertEquals(2, again.load().size); assertEquals(1, again.unread); assertTrue(java.io.File(d, "77.json").exists())
        val gone = again.remove(b.id)!!; assertEquals(1, JournalStore(d) { now }.load().size); again.put(gone); assertEquals(2, JournalStore(d) { now }.load().size)
    }

    @Test fun `a photo nobody uses goes after a day, never while a page can't be read`() {
        val d = tmp.newFolder(); val s = JournalStore(d); val used = s.keep { it.writeText("x") }; val lost = s.keep { it.writeText("y") }; s.put(s.blank().copy(photos = listOf(used))); s.photo(lost).setLastModified(1_000); s.photo(used).setLastModified(1_000)
        java.io.File(d, "5.json").writeText("?"); JournalStore(d).load(); assertTrue(s.photo(lost).exists()); java.io.File(d, "5.json").delete(); JournalStore(d).load(); assertFalse(s.photo(lost).exists()); assertTrue(s.photo(used).exists())
    }

    @Test fun `an open page writes itself down, and an empty one leaves nothing`() {
        val s = JournalStore(tmp.newFolder()); val p = s.blank(); val d = Draft(s, p); assertTrue(d.save(p)); assertEquals(0, s.load().size); d.save(p.copy(text = "H")); d.save(p.copy(text = "Hello")); assertEquals(listOf("Hello"), s.load().map { it.text })
        d.leave(p.copy(text = "")); assertEquals(0, s.load().size); val e = Draft(s, p); e.leave(p.copy(mood = 3)); assertEquals(3, s.load().single().mood)
    }

    @Test fun `everything that goes out as notes comes back the same`() {
        val a = JournalStore(tmp.newFolder()); val pic = a.keep { f -> f.outputStream().use { android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
        a.put(page("2026-03-02T21:10", "# A \"good\" day: really\n\n- [x] rent\n\nLine --- with dashes #walks", 5, true, "Mom's \"place\"").copy(id = 0, photos = listOf(pic))); a.put(page("2026-03-02T21:10", "# A \"good\" day: really\nsame minute, same title").copy(id = 0)); a.put(page("2024-02-29T00:05", "Leap", 1).copy(id = 0))
        val out = ByteArrayOutputStream(); JournalExport.write(JournalAs.Notes, a.load(), a, zone, out); val names = ZipInputStream(ByteArrayInputStream(out.toByteArray())).let { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertEquals(listOf("2024-02-29 0005 Leap.md", "2026-03-02 2110 A good day really.md", "2026-03-02 2110 A good day really (2).md", "photos/$pic"), names)
        val b = JournalStore(tmp.newFolder()); fun read() = JournalExport.read("j.zip", ByteArrayInputStream(out.toByteArray()), 1, b, zone)
        assertEquals(JournalExport.Came(3, 0), read()); assertEquals("a second time adds nothing", JournalExport.Came(0, 3), read())
        fun k(s: JournalStore) = s.load().map { listOf(it.at / 1000, it.text, it.mood, it.star, it.place, it.photos.size) }.sortedBy { it.toString() }
        assertEquals(k(a), k(b))
    }

    @Test fun `notes from other apps come in with their date and tags`() {
        val p = Journal.page("x.md", "---\r\ncreated: 2023-05-06\r\ntags: [Road Trip, sun]\r\n---\r\n\r\nHello #sun\r\n", 5, zone); assertEquals("Hello #sun\n\n#road-trip", p.text); assertEquals(LocalDate.of(2023, 5, 6), p.day(zone))
        assertEquals(LocalDate.of(2022, 1, 9), Journal.page("Daily/2022-01-09.md", "Hi", 5, zone).day(zone)); assertEquals(5L, Journal.page("note.txt", "Hi", 5, zone).at); assertEquals("--- not a top\nHi", Journal.page("a.txt", "--- not a top\nHi", 5, zone).text)
    }

    @Test fun `the web page can't be broken by what you wrote`() {
        val s = JournalStore(tmp.newFolder()); val l = listOf(page("2026-03-02T21:10", "<script>alert(1)</script> & **bold**\n- [x] done\nafter", 4)); val out = ByteArrayOutputStream(); JournalExport.write(JournalAs.Web, l, s, zone, out); val h = out.toString()
        assertFalse("<script>" in h); assertTrue("&lt;script&gt;alert(1)&lt;/script&gt; &amp; <b>bold</b>" in h); assertTrue("<ul><li class=\"d\">\u2611 done</li></ul><p>after</p>" in h)
        assertEquals("Monday, March 2, 2026, 9:10 PM\nGood\n<script>alert(1)</script> & **bold**\n- [x] done\nafter\n", Journal.plain(l, zone))
    }

    @Test fun `saying it`() {
        val p = VoiceParser(emptyList()); mapOf("Dear diary, today was wild" to "Today was wild", "Write in my journal that Sam called" to "Sam called", "add I found my keys to my journal" to "I found my keys", "journal this: new idea" to "New idea").forEach { (s, t) -> assertEquals(s, Say.Journal(t), p.parse(s)) }
        listOf("open my journal", "my diary", "dear diary", "new journal entry").forEach { assertEquals(it, Say.Journal(), p.parse(it)) }; listOf("take a note buy milk", "remind me to write in my journal at 9 pm", "save this moment").forEach { assertFalse(it, p.parse(it) is Say.Journal) }
    }
}

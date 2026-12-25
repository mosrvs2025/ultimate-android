package app.ultimate

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultimate.backup.Backup
import app.ultimate.backup.Contents
import app.ultimate.backup.Locked
import app.ultimate.backup.NotABackup
import app.ultimate.backup.PrefsText
import app.ultimate.backup.Sealed
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>(); private val root get() = c.filesDir
    private val pass get() = "correct horse".toCharArray(); private fun backup(code: Int = 10) = Backup(c, "3.49.0", code)
    private fun prefs(n: String) = c.getSharedPreferences(n, Context.MODE_PRIVATE)
    private fun lock(b: ByteArray) = ByteArrayOutputStream().also { o -> Sealed.lock(o, pass, 1_000).use { it.write(b) } }.toByteArray()
    private fun open(b: ByteArray, p: CharArray = pass) = Sealed.open(ByteArrayInputStream(b), p).readBytes()
    private fun made(b: Backup = backup()) = ByteArrayOutputStream().also { b.write(it, pass, 5_000, 1_000) }.toByteArray()
    private inline fun <reified T : Throwable> fails(f: () -> Unit) { try { f() } catch (e: Throwable) { assertTrue("$e", e is T); return }; fail("nothing was wrong") }

    @Before fun fresh() { root.listFiles()!!.forEach { it.deleteRecursively() }
        prefs("orb").edit().clear().putBoolean("on", true).putInt("x", 7).putLong("t", 5_000_000_000L).putFloat("s", 1.25f).putString("n", "Alfie \"\u2665\"").putStringSet("set", setOf("a", "b")).commit()
        File(root, "keepsakes.json").writeText("[1]"); File(root, "keepsakes").mkdirs(); File(root, "keepsakes/5.m4a").writeBytes(ByteArray(200_000) { it.toByte() }); File(root, "you_journal.enc.json").writeText("private"); File(root, "ssh").mkdirs(); File(root, "ssh/key").writeText("secret") }

    @Test fun `what is locked opens with its password and nothing else`() {
        listOf(0, 1, 65_535, 65_536, 65_537, 300_000).forEach { n -> val b = ByteArray(n) { (it * 31).toByte() }; assertArrayEquals("$n", b, open(lock(b))) }
        val l = lock("hello there".toByteArray()); fails<Locked> { open(l, "wrong horse".toCharArray()) }; assertFalse(String(l, Charsets.ISO_8859_1).contains("hello"))
        fails<NotABackup> { open("just a text file, nothing more than that".toByteArray()) }; fails<NotABackup> { open(ByteArray(3)) }
        assertFalse(lock(ByteArray(9)).contentEquals(lock(ByteArray(9))))
    }
    @Test fun `any change, cut or swap is noticed`() {
        val l = lock(ByteArray(200_000) { it.toByte() }); val piece = 5 + 65_536 + 16
        for (at in listOf(9, 20, 30, 33, 1_000, l.size - 1)) fails<java.io.IOException> { open(l.copyOf().also { it[at] = (it[at] + 1).toByte() }) }
        // Cut in the middle, and cut exactly between two pieces.
        fails<Locked> { open(l.copyOf(l.size - 40)) }; fails<Locked> { open(l.copyOf(28 + piece)) }
        val swapped = l.copyOf(); System.arraycopy(l, 28, swapped, 28 + piece, piece); System.arraycopy(l, 28 + piece, swapped, 28, piece); fails<Locked> { open(swapped) }
    }
    @Test fun `it all comes back, and undo brings back what it replaced`() {
        val file = made(); prefs("orb").edit().clear().putString("n", "Newer").commit(); File(root, "keepsakes.json").writeText("[2]"); File(root, "keepsakes/5.m4a").delete(); File(root, "keepsakes/9.m4a").writeText("later")
        val b = backup(); val i = b.check(ByteArrayInputStream(file), pass); assertEquals(5_000L, i.at)
        // Opening it changes nothing yet, and neither does saying no.
        assertEquals("Newer", prefs("orb").getString("n", "")); b.decline(); assertFalse(b.accept()); assertFalse(b.start())
        b.check(ByteArrayInputStream(file), pass); assertTrue(b.accept()); assertTrue(backup().start())
        assertEquals(mapOf("on" to true, "x" to 7, "t" to 5_000_000_000L, "s" to 1.25f, "n" to "Alfie \"\u2665\"", "set" to setOf("a", "b")), prefs("orb").all)
        assertEquals("[1]", File(root, "keepsakes.json").readText()); assertEquals(200_000L, File(root, "keepsakes/5.m4a").length()); assertFalse(File(root, "keepsakes/9.m4a").exists()); assertEquals("secret", File(root, "ssh/key").readText())
        assertFalse(backup().start())
        assertNotNull(backup().undoable); assertTrue(backup().undo()); assertTrue(backup().start()); assertEquals("Newer", prefs("orb").getString("n", "")); assertEquals("[2]", File(root, "keepsakes.json").readText()); assertEquals("later", File(root, "keepsakes/9.m4a").readText()); assertFalse(File(root, "keepsakes/5.m4a").exists())
    }
    @Test fun `cut off half way, it finishes at the next start and the undo is still the old state`() {
        val file = made(); File(root, "keepsakes.json").writeText("[2]"); val b = backup(); b.check(ByteArrayInputStream(file), pass); b.accept(); b.start()
        // As if the phone had died right after the first half: the checked copy is there, and so is the note of what was before.
        b.check(ByteArrayInputStream(file), pass); b.accept(); File(root, "restore/kept").createNewFile(); File(root, "keepsakes.json").writeText("half"); assertTrue(backup().start())
        assertEquals("[1]", File(root, "keepsakes.json").readText()); backup().undo(); backup().start(); assertEquals("[2]", File(root, "keepsakes.json").readText())
    }
    @Test fun `a restore that cannot finish puts back what was there`() {
        val file = made(); File(root, "keepsakes.json").writeText("[2]"); val b = backup(); b.check(ByteArrayInputStream(file), pass); b.accept(); File(root, "restore/next/prefs/orb").writeText("{broken")
        prefs("orb").edit().putString("n", "Mine").commit(); assertFalse(backup().start()); assertFalse(backup().start()); assertEquals("Mine", prefs("orb").getString("n", "")); assertEquals("[2]", File(root, "keepsakes.json").readText()); assertFalse(File(root, "restore/ready").exists())
    }
    @Test fun `private things stay out, and nothing gets in that should not`() {
        val file = made(); val names = java.util.zip.ZipInputStream(Sealed.open(ByteArrayInputStream(file), pass)).use { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertTrue("files/keepsakes/5.m4a" in names); assertTrue(names.none { "journal.enc" in it || "ssh" in it }); listOf("ai", "mesh", "friends", "you_lock", "mood_log", "you_privacy", "inbox", "terminal", "send").forEach { assertFalse(it, Contents.parts.any { p -> it in p.prefs }) }
        listOf("../databases/x", "keepsakes/../ssh/key", "ssh/key", "", "keepsakes//x", "/keepsakes.json", "keepsakes.json2").forEach { assertFalse(it, Contents.allows(it)) }; assertTrue(Contents.allows("keepsakes/5.m4a"))
        val bad = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(Sealed.lock(o, pass, 1_000)).use { z -> fun e(n: String, t: String) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
            e("about.json", """{"at":1,"code":1,"parts":["keeps"]}"""); e("files/../evil", "x"); e("files/ssh/key", "x"); e("prefs/ai", "{}"); e("files/keepsakes.json", "[3]") } }.toByteArray()
        val b = backup(); b.check(ByteArrayInputStream(bad), pass); b.accept(); backup().start(); assertEquals("secret", File(root, "ssh/key").readText()); assertEquals("[3]", File(root, "keepsakes.json").readText()); assertFalse(File(root, "restore/evil").exists())
        // Only what that backup covers is touched.
        assertEquals("Alfie \"\u2665\"", prefs("orb").getString("n", ""))
    }
    @Test fun `one from a newer version or with a wrong password changes nothing`() { val f = made(backup(11)); fails<NotABackup> { backup(10).check(ByteArrayInputStream(f), pass) }; fails<Locked> { backup(11).check(ByteArrayInputStream(f), "nope nope".toCharArray()) }; assertFalse(backup().accept()) }
    @Test fun `every kind of setting survives being written down`() { val m = mapOf("a" to -1L, "b" to Float.MIN_VALUE, "c" to "", "d" to emptySet<String>(), "e" to Int.MAX_VALUE); assertEquals(m, PrefsText.read(PrefsText.write(m))) }
    @Test fun `no two parts claim the same thing`() { listOf(Contents.parts.flatMap { it.prefs }, Contents.parts.flatMap { it.files }).forEach { all -> assertEquals(all.size, all.toSet().size) } }
}

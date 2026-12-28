package app.ultimate.alfie

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stands in for the model: a sentence is as many numbers as there are topics in it. */
internal class TopicMeaning(var has: Boolean = true) : Meaning {
    val read = ArrayList<String>(); private val topics = listOf("leg|knee", "dog|rex|sneaker", "car|parked", "sad|down")
    override fun can(c: Context) = true; override fun ready(c: Context) = has; override fun get(c: Context, anyNetwork: Boolean) { has = true }; override fun getting(c: Context) = false; override suspend fun follow(c: Context, part: (Float, Boolean) -> Unit): String? = null; override suspend fun remove(c: Context) { has = false }
    override suspend fun vectors(c: Context, texts: List<String>, each: (Int) -> Unit): List<FloatArray>? = if (!has) null else texts.map { t -> read += t; FloatArray(5) { i -> if (i == 4) 0.3f else if (Regex(topics[i]).containsMatchIn(t.lowercase())) 1f else 0f } }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MeaningTest {
    private val c: Context = ApplicationProvider.getApplicationContext(); @After fun done() { Meaning.forTests = null; runBlocking { MeaningIndex.clear(c) } }
    private val pages = listOf(1L to "My knee is killing me.", 2L to "Rex chewed up my left sneaker.", 3L to "Parked on level 3.")

    @Test fun `it finds what you meant, and reads each page once`() = runBlocking {
        val m = TopicMeaning(); Meaning.forTests = m; assertEquals(listOf(1L), MeaningIndex.closest(c, "t", pages, "when did my leg hurt")); assertEquals(4, m.read.size)
        assertEquals(listOf(2L), MeaningIndex.closest(c, "t", pages, "what did the dog do")); assertEquals("only the question is new", 5, m.read.size)
        assertEquals(listOf(4L), MeaningIndex.closest(c, "t", pages.drop(1) + (4L to "Felt really down."), "when was I sad")); assertEquals("and the new page", 7, m.read.size)
        MeaningIndex.closest(c, "t", pages, "leg"); assertTrue("a page that was gone is read anew", m.read.count { "knee" in it } == 2)
    }
    @Test fun `without the model there is no answer, not a wrong one`() = runBlocking { Meaning.forTests = TopicMeaning(false); assertEquals(null, MeaningIndex.closest(c, "t", pages, "leg")) }
    @Test fun `what you delete is forgotten`() = runBlocking {
        val m = TopicMeaning(); Meaning.forTests = m; MeaningIndex.closest(c, "t", pages, "leg"); MeaningIndex.trim(c, "t", pages.drop(1).map { it.second }); m.read.clear(); MeaningIndex.closest(c, "t", pages, "leg"); assertEquals(listOf("My knee is killing me.", "leg"), m.read)
        MeaningIndex.trim(c, "t", emptyList()); assertTrue(java.io.File(c.noBackupFilesDir, "meanings").listFiles().orEmpty().none { it.name.startsWith("t.") })
    }
    @Test fun `only what stands out is shown`() {
        fun v(a: Float, b: Float) = MeaningMath.small(floatArrayOf(a, b))
        val q = v(1f, 0f)
        assertEquals(listOf(1L, 2L), MeaningMath.closest(q, mapOf(1L to listOf(v(1f, 0.05f)), 2L to listOf(v(0f, 1f), v(1f, 0.3f)), 3L to listOf(v(1f, 0.8f))), 5)); assertEquals(emptyList<Long>(), MeaningMath.closest(q, mapOf(3L to listOf(v(0.2f, 1f))), 5)); assertEquals(emptyList<Long>(), MeaningMath.closest(q, emptyMap(), 5))
    }
    @Test fun `a long page is read in pieces`() {
        val p = MeaningMath.pieces("# A day\n- [ ] call Sam\n![](pic.jpg)\n" + "This is a sentence about something. ".repeat(30)); assertTrue(p.size in 4..6 && p.all { it.length <= 300 }); assertTrue(p[0].startsWith("A day call Sam")); assertEquals(emptyList<String>(), MeaningMath.pieces(" \n ")); assertTrue(MeaningMath.pieces("x".repeat(100_000)).size <= 40)
        val m = mapOf("a" to byteArrayOf(1, -2), "b" to byteArrayOf(3)); val r = MeaningIndex.read(MeaningIndex.write(m)); assertEquals(m.keys, r.keys); assertArrayEquals(m["a"], r["a"])
    }
}

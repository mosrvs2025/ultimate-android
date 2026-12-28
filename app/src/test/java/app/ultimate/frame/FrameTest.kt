package app.ultimate.frame

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class FrameTest {
    private val z = ZoneId.of("UTC"); private fun at(s: String) = LocalDateTime.parse(s).atZone(z).toInstant().toEpochMilli(); private val now = at("2026-12-28T10:00"); private val old = now - 90 * 86_400_000L
    private fun pic(n: Int, taken: Long = 0, added: Long = old, from: String? = null) = FramePic("$n.jpg", added, taken, from); private fun names(l: List<Slide>) = l.filterIsInstance<Slide.Pic>().map { it.pic.name }

    @Test fun `every picture once, the new and the old ones of today first`() {
        val l = (1..12).map { pic(it) } + pic(20, at("2023-12-28T08:00")) + pic(30, added = now - 60_000, from = "Flip"); val r = FramePlan.round(l, FrameLook(), now, z, 5)
        assertEquals(listOf("30.jpg", "20.jpg"), names(r).take(2)); assertEquals(l.map { it.name }.toSet(), names(r).toSet()); assertEquals(l.size, names(r).size); assertEquals(2, r.count { it == Slide.Sky })
        assertNotEquals("another order next time", names(r), names(FramePlan.round(l, FrameLook(), now, z, 6)))
        repeat(40) { s -> assertNotEquals("not the same one twice in a row", "3.jpg", names(FramePlan.round((1..4).map { pic(it) }, FrameLook(), now, z, s.toLong(), last = "3.jpg")).first()) }
    }
    @Test fun `without pictures there is still the sky`() { assertEquals(listOf(Slide.Sky), FramePlan.round(emptyList(), FrameLook(sky = false), now, z, 1)); assertEquals(listOf(Slide.Sky), FramePlan.round(emptyList(), FrameLook(), now, z, 1)) }
    @Test fun `stars only when you want them and there are some`() { val l = (1..3).map { pic(it) }
        assertFalse(Slide.Stars in FramePlan.round(l, FrameLook(), now, z, 1, starry = true)); assertFalse(Slide.Stars in FramePlan.round(l, FrameLook(stars = true), now, z, 1, starry = false)); assertEquals(1, FramePlan.round(l, FrameLook(stars = true), now, z, 1, starry = true).count { it == Slide.Stars }) }
    @Test fun `what stands under a picture`() { fun w(p: FramePic) = FramePlan.words(p, now, z, Locale.US)
        assertEquals("A year ago today", w(pic(1, at("2025-12-28T22:00")))); assertEquals("3 years ago today", w(pic(1, at("2023-12-28T22:00"), now - 1_000, "Flip"))); assertEquals("From Flip", w(pic(1, 0, now - 1_000, "Flip"))); assertNull(w(pic(1, 0, old, "Flip")))
        assertEquals("Yesterday", w(pic(1, at("2026-12-27T23:00")))); assertEquals("Thursday", w(pic(1, at("2026-12-24T12:00")))); assertEquals("July 4", w(pic(1, at("2026-07-04T12:00")))); assertEquals("June 2021", w(pic(1, at("2021-06-04T12:00")))); assertNull("a wrong date says nothing", w(pic(1, at("2030-01-01T00:00")))) }
    @Test fun `the 29th of February`() = assertEquals(1, FramePlan.yearsAgo(pic(1, at("2024-02-29T12:00")), LocalDate.of(2025, 2, 28), z))
    @Test fun `a wide picture on a tall screen isn't cut to pieces`() { assertTrue(FramePlan.fills(1080, 1920, 1080f, 2300f)); assertTrue(FramePlan.fills(1440, 1920, 1080f, 1920f)); assertFalse(FramePlan.fills(1920, 1080, 1080f, 2300f)); assertTrue(FramePlan.fills(1920, 1080, 2300f, 1080f)) }
    @Test fun `it rests in a dark room and wakes with the light`() { val r = FramePlan.Room(); assertFalse(r.lux(1f, 0)); assertFalse(r.lux(1f, 19_000)); assertFalse("a hand over it", r.lux(50f, 19_500)); assertFalse(r.lux(1f, 20_500)); assertTrue(r.lux(0f, 41_000)); assertTrue("a passing car", r.lux(60f, 42_000)); assertTrue(r.lux(1f, 43_000)); assertTrue(r.lux(60f, 50_000)); assertFalse(r.lux(60f, 53_100)) }
    @Test fun `when it was taken`() { assertEquals(at("2024-05-06T07:08:09"), FrameStore.taken("2024:05:06 07:08:09", z)); assertNull(FrameStore.taken(null)); assertNull(FrameStore.taken("0000:00:00 00:00:00")) }

    private fun jpeg(w: Int, h: Int, color: Int) = ByteArrayOutputStream().also { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    @Test fun `keeping and taking off`() { val d = File.createTempFile("frame", "").apply { delete() }; var t = 1_000L; val s = FrameStore(d) { t++ }
        assertEquals(0, s.load().size); val a = s.put(jpeg(40, 30, 0xFFAA0000.toInt()), 500, "Flip")!!; val b = s.put(jpeg(40, 30, 0xFF00AA00.toInt()), 0, null)!!; s.put(jpeg(40, 30, 0xFFAA0000.toInt()), 500, "Flip"); assertEquals("the same one is one", listOf(a.name, b.name), s.load().map { it.name })
        assertEquals("still there next time", s.load(), FrameStore(d).load()); assertTrue(s.remove(a.name)); assertFalse(s.file(a.name).exists()); assertEquals(listOf(b.name), FrameStore(d).load().map { it.name }); assertEquals("no way out of its folder", d, s.file("../../secret").parentFile) }
    @Test fun `only pictures get in`() = runBlocking { val d = File.createTempFile("frame", "").apply { delete() }; val s = FrameStore(d); assertNull(s.receive("not a picture".toByteArray(), 5, "Flip")); assertEquals(0, s.load().size) }
    @Test fun `there is a limit`() { val d = File.createTempFile("frame", "").apply { delete() }; val s = FrameStore(d); repeat(FramePlan.MOST + 2) { s.put(byteArrayOf(it.toByte(), (it shr 8).toByte()), 0, null) }; assertEquals(FramePlan.MOST, s.load().size); assertEquals(FramePlan.MOST, d.listFiles()!!.count { it.name.endsWith(".jpg") }) }
}

@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class WristPicTest {
    @Test fun `small enough for the watch`() { val f = File.createTempFile("pic", ".jpg"); val r = java.util.Random(4); val b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888); val px = IntArray(1200 * 900) { r.nextInt() or 0xFF000000.toInt() }; b.setPixels(px, 0, 1200, 0, 0, 1200, 900); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val s = WristPic.small(f)!!; assertTrue("${s.size}", s.size <= WristPic.MOST); assertNull(WristPic.small(File("/nowhere"))) }
    @Test fun `words can't break the line`() = assertEquals("1\t2\tFrom a b\n", String(WristPic.encode(1, 2, "From a\tb", null)))
}

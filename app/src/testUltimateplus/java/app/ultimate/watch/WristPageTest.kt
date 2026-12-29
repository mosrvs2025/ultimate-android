package app.ultimate.watch

import app.ultimate.air.PageWire
import app.ultimate.journal.JournalStore
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class WristPageTest {
    @Test fun saidOnceWrittenOnce() { val s = JournalStore(Files.createTempDirectory("pages").toFile()); val (at, w) = PageWire.read(PageWire.write(1_900_000_000_000, " It rained: all day "))!!; assertEquals("It rained: all day", w)
        assertTrue(WatchLink.keepPage(s, at, w)); assertTrue("sent again", WatchLink.keepPage(s, at, w)); assertEquals(listOf("It rained: all day"), s.load().map { it.text }); assertEquals(at, s.load()[0].at); assertEquals(at, PageWire.readKept(PageWire.kept(at))) }
    @Test fun nonsenseIsNotAPage() { for (t in listOf("page:", "page:12:", "page:x:hello", "page:-4:hello", "page-kept:12", "moment:save")) assertNull(t, PageWire.read(t)); assertNull(PageWire.readKept("page:12:a")) }
}

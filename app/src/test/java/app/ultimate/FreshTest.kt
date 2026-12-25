package app.ultimate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.ultimate.files.ReleaseRules
import app.ultimate.files.UpdateRules
import app.ultimate.home.Changelog
import app.ultimate.orb.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** New versions and new things, as the helper brings them up. */
@RunWith(AndroidJUnit4::class)
class FreshTest {
    private val day = 86_400_000L; private val now = 1_000 * day
    private val a = FreshThing("a", "3.44.0", "Do a.", "studio"); private val b = FreshThing("b", "3.44.0", "Do b.", "studio", after = "a"); private val c = FreshThing("c", "3.45.0", "Do c.", "watch", uses = "watch")
    private fun next(m: FreshMemory, current: String = "3.46.0", tools: Set<String> = setOf("studio", "watch"), opened: Set<String> = emptySet()) = Fresh.next(now, current, tools, opened, m, listOf(c, a, b))?.id

    @Test fun `brings a thing up until it is done`() {
        assertEquals("a", next(FreshMemory()))
        // Said yesterday: not again yet. Three days later: again.
        assertNull(next(FreshMemory(told = mapOf("a" to now - day))))
        assertEquals("a", next(FreshMemory(told = mapOf("a" to now - 3 * day))))
        // Done: what builds on it comes next, and when that is done too he is quiet.
        assertEquals("b", next(FreshMemory(done = setOf("a"))))
        assertNull(next(FreshMemory(done = setOf("a", "b"))))
    }

    @Test fun `only what this phone has, uses and is on`() {
        assertEquals("c", next(FreshMemory(), opened = setOf("watch")))
        assertNull(next(FreshMemory(), tools = setOf("squeeze"), opened = setOf("watch")))
        assertNull(next(FreshMemory(), current = "3.43.0", opened = setOf("watch")))
        // The one heard about longest ago goes first.
        assertEquals("a", next(FreshMemory(told = mapOf("c" to now - 4 * day, "a" to now - 9 * day)), opened = setOf("watch")))
    }

    @Test fun `every thing names a version there was`() { val v = Changelog.entries.map { it.version }.toSet(); Fresh.all.forEach { assertTrue(it.id, it.version in v) }; assertEquals(Fresh.all.size, Fresh.all.map { it.id }.toSet().size); Fresh.all.mapNotNull { it.after }.forEach { x -> assertTrue(Fresh.all.any { it.id == x }) } }

    @Test fun `he never calls himself your helper when he thanks you`() { val t = UpdateTalk.thanks("3.46.0", Changelog.entries.first().notes); assertFalse(t, "helper" in t) }

    @Test fun `using it marks it done and it stays done`() {
        val x = ApplicationProvider.getApplicationContext<Context>(); assertFalse("scan" in Fresh.memory(x).done)
        Fresh.did(x, "scan"); Fresh.did(x, "film"); Fresh.told(x, "voice", 5)
        assertEquals(setOf("scan", "film"), Fresh.memory(x).done); assertEquals(mapOf("voice" to 5L), Fresh.memory(x).told)
    }

    private fun facts(hour: Int = 12, update: String? = null, arrived: String? = null, mayAsk: Boolean = false, fresh: FreshThing? = null, date: String = "2026-12-28") = DayFacts(now, date, hour, update = update, arrived = arrived, notes = listOf("Alfie looks for updates. More words."), mayAsk = mayAsk, fresh = fresh, version = "3.46.0")

    @Test fun `a new version is offered once a day until it is on`() {
        val t = Thoughts.pick(facts(update = "3.47.0"), ThoughtMemory(), Chatty.Some)!!
        assertEquals(ThoughtKind.Update, t.kind); assertTrue(t.text, "3.47.0" in t.text); assertEquals(ThoughtDo.Update, t.choices.first().what)
        val said = ThoughtMemory().said(t, facts())
        assertNotEquals(ThoughtKind.Update, Thoughts.pick(facts(update = "3.47.0"), said, Chatty.Some)?.kind)
        assertEquals(ThoughtKind.Update, Thoughts.pick(facts(update = "3.47.0", date = "2026-12-29"), said, Chatty.Some)?.kind)
        // Not at night, and not when he was told to be quiet.
        assertNull(Thoughts.pick(facts(hour = 2, update = "3.47.0"), ThoughtMemory(), Chatty.Some)); assertNull(Thoughts.pick(facts(update = "3.47.0"), ThoughtMemory(), Chatty.Quiet))
    }

    @Test fun `after an update he says thanks once`() {
        val t = Thoughts.pick(facts(hour = 2, arrived = "3.46.0"), ThoughtMemory(), Chatty.Some)!!
        assertTrue(t.text, "3.46.0" in t.text && t.text.endsWith("Alfie looks for updates.")); assertNull(Thoughts.pick(facts(hour = 2, arrived = "3.46.0"), ThoughtMemory().said(t, facts()), Chatty.Some))
    }

    @Test fun `he asks before looking online, and new things come once a day`() {
        assertEquals(ThoughtDo.Watch, Thoughts.pick(facts(mayAsk = true), ThoughtMemory(), Chatty.Some)!!.choices.first().what)
        val t = Thoughts.pick(facts(hour = 19, fresh = a), ThoughtMemory(), Chatty.Lots)!!
        assertEquals(ThoughtKind.Fresh, t.kind); assertEquals("New since 3.44.0: Do a.", t.text); assertEquals(listOf(ThoughtDo.Try, ThoughtDo.Tried), t.choices.map { it.what })
        assertNotEquals(ThoughtKind.Fresh, Thoughts.pick(facts(hour = 19, fresh = b), ThoughtMemory().said(t, facts()).copy(lastAt = 0), Chatty.Lots)?.kind)
    }

    private fun release(tag: String = "v3.47.0", name: String = "Ultimate-Plus-3.47.0.apk", digest: String = "sha256:" + "ab".repeat(32), url: String = "https://github.com/x/y/releases/download/v/a.apk", pre: Boolean = false) =
        """{"tag_name":"$tag","draft":false,"prerelease":$pre,"assets":[{"name":"Ultimate-Plus-Watch-3.47.0.apk","size":2000000,"digest":"$digest","browser_download_url":"$url"},{"name":"$name","size":137000000,"digest":"$digest","browser_download_url":"$url"}]}"""

    @Test fun `reads the newest version from GitHub and nothing else`() {
        val p = ReleaseRules.read(release(), "3.46.0")!!; assertEquals("3.47.0", p.version); assertEquals(137_000_000L, p.bytes)
        assertNull("the same version", ReleaseRules.read(release(), "3.47.0")); assertNull("an older one", ReleaseRules.read(release(), "3.50.0")); assertNull("not finished", ReleaseRules.read(release(pre = true), "3.46.0"))
        assertNull("no fingerprint", ReleaseRules.read(release(digest = ""), "3.46.0")); assertNull("another app", ReleaseRules.read(release(name = "Squeeze-3.47.0.apk"), "3.46.0"))
        assertNull("another site", ReleaseRules.read(release(url = "https://example.com/a.apk"), "3.46.0")); assertNull("not encrypted", ReleaseRules.read(release(url = "http://github.com/a.apk"), "3.46.0")); assertNull(ReleaseRules.read("<html>", "3.46.0"))
        listOf("https://github.com.evil.com/a", "https://evilgithubusercontent.com/a", "https://github.com@evil.com/a", "file:///a").forEach { assertFalse(it, ReleaseRules.mayLoad(it)) }
        assertTrue(ReleaseRules.mayLoad("https://release-assets.githubusercontent.com/x"))
    }

    @Test fun `a file signed by someone else is never taken`() { assertFalse(UpdateRules.isUpdate("app.ultimate.plus", 999, setOf("them"), "app.ultimate.plus", 1, setOf("me"))); assertFalse(UpdateRules.isUpdate("other.app", 999, setOf("me"), "app.ultimate.plus", 1, setOf("me"))) }
}

package app.ultimate.alfie

import app.ultimate.insights.KnownFixes
import app.ultimate.orb.Fresh
import app.ultimate.orb.FreshMemory
import app.ultimate.orb.Temper
import app.ultimate.orb.Tries
import app.ultimate.orb.TryState
import app.ultimate.orb.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTalkTest {
    private val tools = Fresh.all.mapTo(HashSet()) { it.tool }

    @Test fun `he knows when it is about him`() {
        listOf("No I was just testing on this new feature", "I'm just testing out new features", "I just updated you", "what should I try next?", "so what can you do now that you couldn't before?", "just testing", "did you get smarter?", "checking out the new stuff").forEach { assertTrue(it, AppTalk.about(it)) }
        listOf("I'm pretty tired, long day at work", "nothing much, just chilling", "I'm eating pizza", "I have a math test tomorrow", "Samsung pushed an update for my tablet", "my blood test came back", "what's 15 percent of 86?", "how far is the moon").forEach { assertFalse(it, AppTalk.about(it)) }
    }
    @Test fun `a short line after it still is`() {
        assertTrue(AppTalk.about("which one is best?", "I'm testing new features")); assertFalse(AppTalk.about("which one is best?", "I'm eating pizza")); assertFalse(AppTalk.about("I'm so tired", "I'm testing new features"))
    }
    @Test fun `he tells apart what you used, what you haven't and what didn't work`() {
        val r = AppTalk.recent("3.83.0", tools); assertEquals("weather", r.first().id)
        val broken = Tries.answer(TryState(), "episode", Verdict.No, "3.83.0", 1)
        val p = AppTalk.prompt("Ultimate+", "3.83.0", 20 * 60_000L, r, FreshMemory(setOf("journal")), broken)
        assertTrue(p, "version 3.83.0 20 minutes ago" in p); assertTrue(p, "not tried yet: the real sky" in p); assertTrue(p, "already used: the journal" in p); assertTrue(p, "did not work: Today's Episode" in p)
        assertTrue("it stays short: ${p.length}", p.length < 1_000)
        assertFalse(AppTalk.recent("3.79.0", tools).any { it.id == "weather" }); assertTrue(AppTalk.recent("3.83.0", emptySet()).isEmpty())
    }
    @Test fun `it only gets in when asked for`() {
        assertFalse("You live in the app" in BrainTalk.self("Alfie", Temper.Cheeky, "now", 50, emptyList())); assertTrue("NEWS" in BrainTalk.self("Alfie", Temper.Cheeky, "now", 50, emptyList(), "NEWS"))
    }
    @Test fun `the button goes to what he named`() {
        val open = AppTalk.recent("3.83.0", tools)
        assertEquals("stage", AppTalk.named("Have you seen my dressing room yet?", open)?.id); assertEquals("episode", AppTalk.named("Try Today's Episode next.", open)?.id); assertNull(AppTalk.named("Sounds good to me.", open))
    }
    @Test fun `how long ago`() { assertEquals("just now", AppTalk.ago(5_000)); assertEquals("20 minutes ago", AppTalk.ago(20 * 60_000)); assertEquals("5 hours ago", AppTalk.ago(5 * 3_600_000)); assertEquals("3 days ago", AppTalk.ago(3 * 86_400_000L)) }
    @Test fun `new things have a name he can say`() { val now = Fresh.all.maxWithOrNull { a, b -> KnownFixes.compare(a.version, b.version) }!!.version; val minor = now.split('.')[1].toInt()
        Fresh.all.filter { it.version.startsWith("3.") && it.version.split('.')[1].toInt() > minor - 6 }.forEach { assertTrue(it.id, !it.name.isNullOrBlank()) } }
}

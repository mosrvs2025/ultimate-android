package app.ultimate.alfie

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What he may keep of a chat. The raw answers are what his brain really wrote in scripts/brain/recall.py. All made up. */
@RunWith(RobolectricTestRunner::class)
class PicksTest {
    private val d = LocalDate.of(2026, 6, 10); private fun kept(raw: String, vararg said: String) = Picks.read(raw, said.toList()).map { it.first }
    private fun p(t: String, n: Long = 1) = Pick(d, t, t, n)

    @Test fun `what you said about you is kept, with your words`() {
        assertEquals(listOf("Your girlfriend's name is Priya." to "my girlfriend\u2019s name is Priya"), Picks.read("[1] Your girlfriend's name is Priya.", listOf("my girlfriend\u2019s name is Priya", "what should I get her")))
        assertEquals("the wrong number doesn't matter", listOf("Eli is into dinosaurs."), kept("[1] Eli is into dinosaurs.", "what's a good gift for a five year old", "my nephew Eli is turning five, he's into dinosaurs"))
    }
    @Test fun `questions, play and what isn't yours are not`() {
        assertEquals(emptyList<String>(), kept("[1] Your dog needs shots every year.", "does my dog need shots every year", "he's a beagle called Biscuit"))
        assertEquals(emptyList<String>(), kept("[1] You would be a pirate.\n[2] Your name is Captain Hook.", "imagine I was a pirate, what would my name be", "lol I'm captain hook now"))
        assertEquals("he added Paris", emptyList<String>(), kept("[1] You live in Paris with Tom.", "I live with my friend Tom")); assertEquals(emptyList<String>(), kept("[1] She loves plants.", "she loves plants a lot")); assertEquals(emptyList<String>(), kept("NONE", "thanks", "good night"))
    }
    @Test fun `a secret never gets to him`() { for (s in listOf("my wifi password is tulip4821", "my card is 4111 1111 1111 1111", "the door code is 4471")) { assertTrue(s, Picks.secret(s)); assertFalse(Picks.says(s)) }; assertFalse(Picks.secret("my knee surgery was in 2024")) }
    @Test fun `what you can't stand is caught without him`() {
        assertEquals(listOf("You said: \u201CI can't stand fish\u201D"), kept("NONE", "no fish please, I can\u2019t stand fish")); assertEquals(listOf("You said: \u201CI don't drink alcohol\u201D"), kept("NONE", "I don't drink alcohol", "find me a bar nearby"))
        assertEquals("said once is enough", listOf("You hate Mondays."), kept("[1] You hate Mondays.", "I hate mondays")); assertEquals(emptyList<String>(), kept("NONE", "I love it when you do that", "do you think I hate fish"))
    }
    @Test fun `each thing once, the newest counts, and what you took out stays out`() {
        var l = Picks.add(emptyList(), listOf(p("Your boss is Dave.")), emptySet()); l = Picks.add(l, listOf(p("Dave is your boss.")), emptySet()); assertEquals(1, l.size)
        l = Picks.add(l, listOf(p("Your boss is Kim.")), emptySet()); assertEquals(listOf("Your boss is Kim."), l.map { it.text })
        l = Picks.add(l, listOf(p("Your boss is Kim from Ohio.")), emptySet()); assertEquals("the fuller one takes its place", listOf("Your boss is Kim from Ohio."), l.map { it.text })
        assertEquals(1, Picks.add(l, listOf(p("You hate Mondays.")), setOf(Picks.key("you hate mondays"))).size); assertEquals(1, Picks.add(l, listOf(p("Your dog is called Rex.")), emptySet(), listOf("my dog is called Rex")).size)
        assertEquals(2, Picks.add(l, listOf(p("Your sister is called Ana.")), emptySet()).size)
    }
    @Test fun `he thinks of it when it comes up`() {
        val l = listOf(p("Your girlfriend's name is Priya."), p("Priya loves plants."), p("You work nights on Fridays.")); assertEquals(2, Picks.near(l, "I'm seeing Priya tonight").size); assertEquals(emptyList<Pick>(), Picks.near(l, "good morning"))
        assertTrue(Picks.asks("What did you learn about me?")); assertTrue(Picks.asks("what have you picked up from our chats")); assertFalse(Picks.asks("what do you know about me")); assertFalse(Picks.asks("what did you learn in school about cats"))
        assertTrue(Picks.tell(l, true).contains("Priya loves plants. You work nights on Fridays.")); assertTrue("Learn from our chats" in Picks.tell(emptyList(), false))
    }
    @Test fun `it comes back as it was written`() { val l = listOf(p("a \"b\"", 7)); assertEquals(l to mapOf(7L to 4), PickStore.read(PickStore.text(l, mapOf(7L to 4)))) }

    /** Stands in for his brain. */
    private class Reads(val says: (List<String>) -> String?) : LocalChat {
        val asked = ArrayList<List<String>>(); override fun ready(context: android.content.Context) = true; override fun wake(context: android.content.Context, history: Conversation?) { }; override fun wakeEyes(context: android.content.Context) { }
        override suspend fun meant(context: android.content.Context, input: String): String? = null; override suspend fun answer(context: android.content.Context, input: String, history: Conversation, grows: (String) -> Unit): String? = null; override suspend fun plan(context: android.content.Context, message: String): String? = null
        override suspend fun page(context: android.content.Context, facts: List<Note>, week: Boolean): String? = null; override suspend fun look(context: android.content.Context, picture: String, question: String, history: Conversation, grows: (String) -> Unit): String? = null; override suspend fun read(context: android.content.Context, picture: String): String? = null
        override suspend fun recall(context: android.content.Context, said: List<String>): String? { asked += said; return says(said) }
    }
    @Test fun `a night over your chats`() = kotlinx.coroutines.runBlocking {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); ChatStore.clear(c); PickStore.without(c, null)
        val e = Reads { if (it.any { m -> "Ana" in m }) "[1] Your sister is called Ana." else "NONE" }; LocalChat.forTests = e
        try {
            ChatStore.add(c, 1, "my sister Ana is coming over", "Nice!", emptyList()); ChatStore.add(c, 1, "my wifi password is tulip4821", "Okay.", emptyList()); ChatStore.add(c, 2, "how tall is the Eiffel tower", "Tall.", emptyList())
            assertTrue(PickStore.left(c)); assertEquals(1, PickStore.go(c)); assertEquals("the password and the question stay out", listOf(listOf("my sister Ana is coming over")), e.asked); assertFalse("nothing left", PickStore.left(c)); assertEquals(0, PickStore.go(c)); assertEquals(1, e.asked.size)
            ChatStore.add(c, 1, "I live near the old harbor", "Lovely.", emptyList()); assertEquals("only what is new", 0, PickStore.go(c)); assertEquals(listOf("I live near the old harbor"), e.asked.last())
            val p = PickStore.load(c).single(); PickStore.forget(c, p); ChatStore.add(c, 3, "my sister Ana called", "Oh?", emptyList()); assertEquals("taken out stays out", 0, PickStore.go(c)); assertEquals(0, PickStore.load(c).size)
            ChatStore.add(c, 4, "I hate fish and always did", "Noted.", emptyList()); assertEquals(1, PickStore.go(c)); ChatStore.delete(c, 4); assertEquals("a deleted chat takes it along", 0, PickStore.load(c).size)
            LocalChat.forTests = Reads { null }; ChatStore.add(c, 5, "I work at the bakery", "Yum.", emptyList()); assertEquals("he couldn't, so he tries again", null, PickStore.go(c)); assertTrue(PickStore.left(c))
        } finally { LocalChat.forTests = null; ChatStore.clear(c) }
    }
}

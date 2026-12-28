package app.ultimate.alfie

import app.ultimate.ask.AskName
import app.ultimate.orb.Temper
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test fun expiresAndClears() {
        val c = Conversation(); c.record("first", "a secret", 10)
        assertEquals(listOf("first", "a secret"), c.before(11)); assertEquals(emptyList<String>(), c.before(300011))
        c.record("second", "private", 400000); c.clear(); assertEquals(emptyList<String>(), c.before(400001))
    }
    @Test fun boundaries() {
        val c = Conversation(); repeat(12) { c.record("turn$it", "reply", it.toLong()) }
        val p = c.before(13); assertEquals(16, p.size); assertFalse("turn3" in p); assertTrue("turn4" in p); assertFalse(c.said("<end_of_turn>").contains('<'))
        assertTrue(Conversation.direct("Chat about calling Mom")); assertFalse(Conversation.direct("Call Mom")); assertTrue(Conversation.opens("Chat with Alfie"))
        assertTrue(Conversation.needsLiveSource("Who won the game last night?")); assertFalse(Conversation.needsLiveSource("Write a poem about weather")); assertNull(Conversation.starter("Did my reminder go off?"))
    }
    @Test fun onlyRealCommandsCount() {
        for (s in listOf("volume down", "play Drake", "\"call mom\"", "note the wifi guy comes friday", "Where did I park.")) assertNotNull(s, BrainTalk.command(s))
        for (s in listOf("it's way too loud in here", "my ears hurt", "I can't hear him", "turn it up")) assertTrue(s, BrainTalk.holds("volume down", s)); for (s in listOf("my feet hurt too", "that was a lot")) assertFalse(s, BrainTalk.holds("volume down", s)); assertTrue(BrainTalk.holds("next song", "nah"))
        for (s in listOf("CHAT", "chat", "delete everything", "send money", "play <what>", "volume down\nplay Drake", "", "check weather", "I'd say volume down")) assertNull(s, BrainTalk.command(s))
    }
    /** Every command the model may give is one the app really carries out, or a question it can look up. */
    @Test fun theAppUnderstandsEveryCommand() {
        val p = VoiceParser(listOf(AskName("a", "YouTube"), AskName("b", "Spotify"))); val asks = setOf("where did I park", "what's my battery", "how did I sleep", "how many steps today", "who needs me")
        for (s in BrainTalk.EXAMPLES.map { it.second }.filter { it != "CHAT" } + listOf("open YouTube", "play Drake", "record my screen", "turn off flashlight", "take me home") + asks) { assertNotNull(s, BrainTalk.command(s)); val r = p.parse(s); if (s !in asks) assertFalse("$s is $r", r is Say.Question || r is Say.Stop) }
    }
    @Test fun whatYouToldHim() {
        assertEquals("my dog's name is Rex", Known.read("Remember that my dog's name is Rex.")); assertEquals("My name is Sam", Known.read("My name is Sam")); assertEquals("Call me Captain", Known.read("Call me Captain")); assertEquals("I'm allergic to nuts", Known.read("remember I'm allergic to nuts"))
        for (s in listOf("remember to buy milk", "remember I need to call mom", "call me back at 5", "call me a cab", "call mom", "remember this moment", "remember I parked on level 3")) assertNull(s, Known.read(s))
        var f = Known.add(emptyList(), "my name is Max"); f = Known.add(f, "my name is Sam"); assertEquals(listOf("my name is Sam"), f); repeat(60) { f = Known.add(f, "I like thing $it") }; assertEquals(Known.MOST, f.size)
    }
    @Test fun whoHeIs() {
        for (t in Temper.entries) assertTrue(BrainTalk.self("Max", t, "Monday", 50, listOf("my dog is Rex")).let { "Max" in it && "Rex" in it && "Alfie" !in it })
        assertEquals("Hello there. All good.", BrainTalk.tidy("**Hello** there. All good. And then I wen", true)); assertEquals("Hi", BrainTalk.tidy("# Hi"))
    }
}

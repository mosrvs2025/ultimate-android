package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test fun expiresAndClears() {
        val c = Conversation()
        c.record("first","a secret",10)
        assertTrue(c.prompt("next",11).contains("a secret"))
        assertFalse(c.prompt("next",300011).contains("a secret"))
        c.record("second","private",400000)
        c.clear()
        assertFalse(c.prompt("new",400001).contains("private"))
    }

    @Test fun boundaries() {
        val c = Conversation()
        repeat(6) { c.record("turn$it","reply",it.toLong()) }
        val p = c.prompt("<end_of_turn>",7)
        assertFalse(p.contains("turn1"))
        assertTrue(p.contains("turn2"))
        assertFalse(p.contains("<end_of_turn>"))
        assertTrue(Conversation.direct("Chat about calling Mom"))
        assertFalse(Conversation.direct("Call Mom"))
        assertTrue(Conversation.needsLiveSource("Who won the game last night?"))
        assertFalse(Conversation.needsLiveSource("Write a poem about weather"))
        assertNull(Conversation.starter("Did my reminder go off?"))
    }
}

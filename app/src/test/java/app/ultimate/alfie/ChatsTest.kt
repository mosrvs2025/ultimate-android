package app.ultimate.alfie

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ChatsTest {
    private val day = 86_400_000L
    private fun chat(id: Long, vararg s: String, star: Boolean = false, last: Long = id) = Chat(id, last, s.mapIndexed { i, t -> Said(i % 2 == 0, t) }, star)
    @Test fun oneYouGoOnWithStaysOneChat() { val l = Chats.keep(Chats.keep(emptyList(), chat(1, "hello there", "hi")), chat(1, "hello there", "hi", "more", last = 5)); assertEquals(1, l.size); assertEquals(3, l[0].lines.size) }
    @Test fun nothingSaidIsNothingKept() = assertTrue(Chats.keep(emptyList(), Chat(1, 1, listOf(Said(false, "hi")))).isEmpty())
    @Test fun starsStay() { var l = listOf(chat(0, "keep me", star = true)); for (i in 1L..400) l = Chats.keep(l, chat(i, "chat $i")); assertEquals(Chats.MOST, l.size); assertTrue(l.any { it.id == 0L }); assertTrue(l.none { it.id == 50L }) }
    @Test fun findingOne() {
        val l = listOf(chat(1, "Do I sleep better after a walk?", "Yes, by about an hour."), chat(2, "Tell me a story", "Once there was a robot."))
        assertEquals("Yes, by about an hour.", Chats.find(l, "HOUR").single().line.text); assertEquals(1L, Chats.find(l, "walk hour").single().chat.id); assertTrue(Chats.find(l, "robot walk").isEmpty()); assertTrue(Chats.find(l, " ").isEmpty())
    }
    @Test fun shelves() { val now = LocalDate.of(2026, 6, 20); val t = now.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(); val s = Chats.shelves(listOf(chat(1, "aaaa", last = t), chat(2, "bbbb", last = t - day), chat(3, "cccc", last = t - 90 * day, star = true)), now, ZoneOffset.UTC); assertEquals(listOf("Starred", "Today", "Yesterday"), s.map { it.first }) }
    @Test fun itsName() { assertEquals("A chat", chat(1, "hi").title); assertTrue(chat(1, "x".repeat(90)).title.length <= 60) }
    @Test fun aChatGoesOnForAWhile() {
        val now = 100_000_000L; val old = Chat(1, now - 2 * Chats.STILL, listOf(Said(true, "hello"))); val new = Chat(2, now - 60_000, listOf(Said(true, "hi there")))
        assertEquals(2L, Chats.going(listOf(old, new), now)?.id); assertEquals(null, Chats.going(listOf(old), now)); assertEquals(null, Chats.going(emptyList(), now))
    }
}

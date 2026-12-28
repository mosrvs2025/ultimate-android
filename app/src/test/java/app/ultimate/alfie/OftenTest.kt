package app.ultimate.alfie

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class OftenTest {
    private val z = ZoneId.of("America/Los_Angeles"); private val today = LocalDate.of(2027, 3, 24)
    private fun chat(back: Long, h: Int, vararg said: String) = today.minusDays(back).atTime(h, 5).atZone(z).toInstant().toEpochMilli().let { Chat(it, it, said.flatMap { s -> listOf(Said(true, s), Said(false, "What a day!")) }) }
    private val now = today.atTime(21, 0).atZone(z).toInstant().toEpochMilli()

    @Test fun `what you ask on most evenings`() {
        val l = listOf(chat(1, 21, "Do I need to leave early tomorrow?"), chat(2, 20, "do i need to leave early tomorrow"), chat(4, 22, "Hey Alfie, do I need to leave early tomorrow?", "I had a long day"), chat(5, 21, "I had a long day"), chat(6, 21, "I had a long day"))
        assertEquals(listOf("Do I need to leave early tomorrow?"), Often.now(l, now, z)); assertEquals("not in the morning", emptyList<String>(), Often.now(l, now - 12 * 3_600_000L, z))
    }
    @Test fun `twice, or three times in one day, isn't often`() { assertTrue(Often.now(listOf(chat(1, 21, "How did I sleep?"), chat(2, 21, "How did I sleep?")), now, z).isEmpty()); assertTrue(Often.now(listOf(chat(1, 20, "How did I sleep?"), chat(1, 21, "How did I sleep?"), chat(1, 22, "How did I sleep?")), now, z).isEmpty()) }
    @Test fun `something you ask all day long isn't about now`() { val l = (1L..3).map { chat(it, 21, "What time is it?") } + (1L..9).map { chat(it, 9, "What time is it?") }; assertTrue(Often.now(l, now, z).isEmpty()) }
    @Test fun `old chats and long ones don't count`() { assertTrue(Often.now((70L..75).map { chat(it, 21, "How did I sleep?") }, now, z).isEmpty()); assertTrue(Often.now((1L..5).map { chat(it, 21, "What " + "very ".repeat(20) + "long?") }, now, z).isEmpty()) }
}

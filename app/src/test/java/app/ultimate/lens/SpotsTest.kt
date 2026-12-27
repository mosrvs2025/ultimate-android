package app.ultimate.lens

import org.junit.Assert.assertEquals
import org.junit.Test

class SpotsTest {
    private val all = listOf(Spot(1, "charger behind the couch"), Spot(2, "spare house keys, kitchen drawer"), Spot(3, "my charger"), Spot(4, "passport"))
    private fun ask(s: String) = Spots.find(s, all).map { it.at }
    @Test fun findsWhatYouShowedIt() {
        assertEquals("the latest first", listOf(3L, 1L), ask("Where did I leave my charger?")); assertEquals(listOf(2L), ask("where are my house keys")); assertEquals(listOf(2L), ask("find my keys")); assertEquals(listOf(4L), ask("I lost my passport"))
    }
    @Test fun nothingWhenItIsAboutSomethingElse() { for (s in listOf("where is my car", "what's my battery", "where is my charger cable bag", "where is it")) assertEquals(s, emptyList<Long>(), ask(s)) }
}

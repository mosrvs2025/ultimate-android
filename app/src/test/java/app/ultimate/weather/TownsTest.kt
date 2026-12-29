package app.ultimate.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TownsTest {
    private val paris = Town("Paris", "Île-de-France", "FR", 48.85, 2.35, 2139); private val texas = Town("Paris", "Texas", "US", 33.66, -95.56, 25); private val big = Town("Phoenix", "Arizona", "US", 33.45, -112.07, 1608)
    private val side = Town("Tempe", "Arizona", "US", 33.41, -111.91, 180); private val sao = Town("São Paulo", "São Paulo", "BR", -23.55, -46.64, 12400); private val hill = Town("Parish Hill", "", "US", 41.0, -72.0, 6); private val fiji = Town("Labasa", "Northern", "FJ", -16.42, 179.38, 28)
    private val all = listOf(sao, paris, big, side, fiji, texas, hill); private fun s() = all.asSequence()

    @Test fun saysWhichTownYouAreIn() {
        assertEquals(big to true, Towns.near(s(), 33.50, -112.02)); assertEquals(side to true, Towns.near(s(), 33.42, -111.93)); assertEquals("out in the desert", big to false, Towns.near(s(), 33.70, -112.35)); assertNull(Towns.near(s(), 0.0, -30.0))
        assertEquals("over the date line", fiji.copy(lon = 179.95) to false, Towns.near(sequenceOf(fiji.copy(lon = 179.95)), -16.42, -179.80))
    }
    @Test fun findsWhatYouType() {
        assertEquals(listOf(paris, texas, hill), Towns.like(s(), "Paris")); assertEquals(listOf(texas), Towns.like(s(), "paris, te")); assertEquals(listOf(sao), Towns.like(s(), "sao pau")); assertTrue(Towns.like(s(), "p").isEmpty()); assertTrue(Towns.like(s(), "zzz").isEmpty())
        assertEquals(paris, Towns.find(s(), "paris")); assertEquals(texas, Towns.find(s(), "Paris, Texas")); assertEquals(paris, Towns.find(s(), "paris france")); assertNull(Towns.find(s(), "pari")); assertNull(Towns.find(s(), "paris tomorrow"))
    }
    @Test fun surviveBeingWritten() { all.forEach { assertEquals(it, Towns.read(it.line())) }; assertNull(Towns.read("x\ty")); assertNull(Towns.read("A\tB\tUS\t100\t5\t1")); assertEquals("Paris, Texas", texas.label("US")); assertEquals("Paris, France", paris.label("US")) }
    @Test fun readsTheServicesAnswer() { assertEquals(listOf(Town("Springfield", "Missouri", "US", 37.21, -93.29, 170)), Towns.parse("{\"results\":[{\"name\":\"Springfield\",\"latitude\":37.21,\"longitude\":-93.29,\"country_code\":\"US\",\"population\":170188,\"admin1\":\"Missouri\"}]}"))
        assertEquals(emptyList<Town>(), Towns.parse("{\"generationtime_ms\":0.5}")); assertNull(Towns.parse(null)); assertTrue(Towns.url("São P&x=1").endsWith("name=S%C3%A3o+P%26x%3D1")) }
    @Test fun hearsAnotherPlace() {
        mapOf("what's the weather in Paris" to "paris", "what's the weather like in paris texas tomorrow?" to "paris texas", "is it going to rain in Phoenix right now" to "phoenix", "how hot is it in tempe" to "tempe", "weather for phoenix this weekend" to "phoenix").forEach { (q, a) -> assertEquals(q, a, WeatherTalk.where(q)) }
        for (q in listOf("will it rain in the morning", "is it hot in here", "how warm is it in my room", "will it rain in 2 hours", "will it snow in january", "what's the weather", "take me to paris", "is it cold in this house")) assertNull(q, WeatherTalk.where(q))
    }
    /** The list that is really in the app. */
    @Test fun theListItselfIsGood() { val f = java.io.File("src/vision/assets/towns.txt"); val l = f.readLines(); val t = l.mapNotNull(Towns::read); assertEquals(l.size, t.size); assertTrue(t.size > 60_000); assertEquals("FR", Towns.find(t.asSequence(), "paris")?.country); assertEquals("Texas", Towns.find(t.asSequence(), "paris texas")?.region); assertEquals("Phoenix" to true, Towns.near(t.asSequence(), 33.45, -112.07)?.let { it.first.name to it.second }) }
}

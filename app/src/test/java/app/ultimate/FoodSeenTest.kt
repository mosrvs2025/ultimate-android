package app.ultimate

import app.ultimate.health.Food
import app.ultimate.health.FoodEntry
import app.ultimate.health.FoodJournal
import app.ultimate.health.FoodSeen
import app.ultimate.health.Foods
import app.ultimate.health.Nudge
import app.ultimate.health.shown
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FoodSeenTest {
    private val foods by lazy { Foods(listOf(File("src/vision/assets/foods.txt"), File("app/src/vision/assets/foods.txt")).first { it.exists() }.readLines().asSequence()) }
    @Test fun aPhotoBecomesASentence() { assertEquals("2 fried eggs, 1 slice of toast, coffee", FoodSeen.words("Here is what I see:\n- 2 fried eggs\n* **1 slice of toast** (buttered)\n3. Coffee.\n- Coffee")); assertNull(FoodSeen.words("NONE")); assertNull(FoodSeen.words("  \n")); assertNull("no essay", FoodSeen.words("This looks like a really nice picture of a table by the window with nothing on it")) }
    @Test fun whatHeSeesCanBeCounted() { val p = foods.read(FoodSeen.words("- 2 fried eggs\n- 1 slice of toast\n- 1 cup of coffee")!!); assertEquals(3, p.bites.size); assertTrue("${p.kcal}", p.kcal in 180.0..350.0) }
    @Test fun friedMeansFriedInSomething() { val e = foods.bite("two fried eggs")!!; assertTrue(e.food.name, e.food.kcal > 165); assertEquals("Egg, whole, fried", e.food.shown); assertEquals("Butter", foods.bite("butter")!!.food.shown); assertTrue(foods.bite("fried egg no added fat")!!.food.name.contains("no added fat")) }
    @Test fun aWholeBagelIsNotAMini() { val b = foods.bite("a bagel")!!; assertTrue("${b.food.name} ${b.grams}", b.grams > 70) }
    @Test fun aNudgeChangesTheAmountAndAScaleSettlesIt() { val b = foods.bite("1 cup of rice")!!; val more = Nudge(grams = b.grams * 2).on(b); assertEquals(b.kcal * 2, more.kcal, 0.5); assertFalse(more.weighed); val w = Nudge(grams = 150.0, weighed = true).on(b); assertTrue(w.weighed && w.high - w.low < more.high - more.low); val f: Food = foods.find("quinoa").first(); assertEquals(f.name, Nudge(food = f).on(b).food.name) }
    @Test fun whatYouAlwaysHaveComesFirst() { fun e(d: Long, m: String, t: String) = FoodEntry("$d$t", d, d * 1000, m, t, 100)
        val all = listOf(e(90, "Breakfast", "Oatmeal"), e(95, "Breakfast", "oatmeal"), e(96, "Dinner", "Pizza"), e(97, "Dinner", "Pizza"), e(98, "Lunch", "Once"), e(10, "Breakfast", "Old"), e(11, "Breakfast", "Old"))
        assertEquals(listOf("oatmeal", "Pizza"), FoodJournal.usual(all, "Breakfast", 100).map { it.text }); assertEquals("Pizza", FoodJournal.usual(all, "Dinner", 100).first().text); assertEquals("Snack", FoodJournal.mealAt(23)); assertEquals("Snack", FoodJournal.mealAt(2)) }
}

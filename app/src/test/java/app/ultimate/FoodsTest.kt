package app.ultimate

import app.ultimate.health.Foods
import app.ultimate.health.Plate
import java.io.File
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class FoodsTest { private val foods by lazy { Foods(File(listOf("src/vision/assets/foods.txt", "app/src/vision/assets/foods.txt").first { File(it).exists() }).readLines().asSequence()) }
    /** What people say, the kcal a careful person would find for it, and how far off it may be. */
    private val said = listOf("a banana" to 110, "two fried eggs" to 185, "a big mac" to 535, "slice of cheese pizza" to 285, "2 slices of pepperoni pizza" to 600, "a cup of white rice" to 205, "a can of coke" to 150, "large fries" to 480, "a cheeseburger" to 490, "an apple" to 95, "bowl of oatmeal" to 160, "a glass of orange juice" to 112, "100 g chicken breast" to 165, "coffee" to 5, "a latte" to 150, "peanut butter and jelly sandwich" to 370, "mac and cheese" to 380, "a slice of toast" to 80, "a tablespoon of butter" to 100, "a chicken burrito" to 480, "spaghetti with meat sauce" to 380, "a beef taco" to 190, "caesar salad" to 200, "a glazed donut" to 260, "greek yogurt" to 130, "a bagel" to 280, "3 strips of bacon" to 130, "ramen" to 380, "a hot dog" to 300, "half an avocado" to 160, "6 oz salmon" to 350, "a cup of milk" to 125, "chocolate chip cookie" to 80, "a beer" to 150, "sushi roll" to 300, "8 oz steak" to 550, "baked potato" to 265, "a cup of blueberries" to 85, "a handful of almonds" to 170, "ice cream" to 270)
    @Test fun everydayFood() { var good = 0; val off = ArrayList<Double>(); for ((s, want) in said) { val p = foods.read(s); val k = p.kcal; val ok = p.bites.size == 1 && p.unknown.isEmpty() && abs(k - want) <= maxOf(60.0, want * 0.35); if (ok) good++; off += abs(k - want) / want; println("${if (ok) "  " else "X "}$s: ${k.toInt()} (about $want) ${p.bites.joinToString { "${it.food.name} ${it.grams.toInt()} g" }}") }; println("$good of ${said.size}, middle error ${(off.sorted()[off.size / 2] * 100).toInt()}%"); assertTrue("$good", good >= 34) }
    @Test fun aWholeMeal() { val p = foods.read("I had two fried eggs, toast with butter and a coffee for breakfast"); println(p.bites.joinToString("\n") { "${it.asked}: ${it.food.name}, ${it.grams.toInt()} g, ${it.kcal.toInt()}" }); println("${p.kcal} ${p.range} ask ${p.ask?.asked}"); assertEquals(4, p.bites.size); assertTrue(p.unknown.isEmpty()); assertTrue(p.kcal.toInt() in p.range); assertTrue(p.protein > 12) }
    @Test fun nonsenseIsntFood() { val p = foods.read("a wrench and xylophone"); assertTrue(p.bites.toString(), p.bites.isEmpty()); assertEquals(2, p.unknown.size); assertTrue(foods.read("").bites.isEmpty()) }
    @Test fun aScaleMakesItSure() { val p = foods.read("pasta"); val b = p.bites.single(); assertTrue(p.range.last - p.range.first > 100); val w = Plate(listOf(b.at(200.0))); assertTrue(w.range.last - w.range.first < p.range.last - p.range.first); assertNull(w.ask); assertEquals(b.food.kcal * 2, w.kcal, 0.01) }
    @Test fun numbers() { assertEquals(1.5, Foods.number("1 1/2")!!, 0.0); assertEquals(0.5, Foods.number("half a")!!, 0.0); assertNull(Foods.number("1/0")); assertTrue(foods.size > 5_000) }
}

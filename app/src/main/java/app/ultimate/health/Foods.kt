package app.ultimate.health

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** What 100 grams of something hold. */
data class Food(val name: String, val also: String, val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double, val sugar: Double, val salt: Double, /** Grams people usually have. */ val usual: Double, val portions: List<Pair<String, Double>>)

/** Something on the plate. [grams] is the best guess, [low] to [high] what it could well be. [asked] is what was said or seen. */
data class Bite(val asked: String, val food: Food, val grams: Double, val low: Double, val high: Double, /** You gave the amount yourself, by weight. */ val weighed: Boolean = false) {
    val kcal get() = food.kcal * grams / 100
    fun at(g: Double) = copy(grams = g, low = g * 0.95, high = g * 1.05, weighed = true) }

/** A sum that says how sure it is. */
data class Plate(val bites: List<Bite>, /** Said or seen, but not in the table. */ val unknown: List<String> = emptyList()) {
    private fun sum(f: (Food) -> Double) = bites.sumOf { f(it.food) * it.grams / 100 }
    val kcal get() = sum { it.kcal }; val protein get() = sum { it.protein }; val carbs get() = sum { it.carbs }; val fat get() = sum { it.fat }; val fiber get() = sum { it.fiber }
    /** Guesses miss both ways, so together they miss by less than each one alone. The table itself is a tenth off for a real kitchen. */
    val range: IntRange get() { fun off(f: (Bite) -> Double) = kotlin.math.sqrt(bites.sumOf { b -> val d = f(b) * b.food.kcal / 100; d * d } + kcal * kcal * 0.01)
        return round(kcal - off { it.grams - it.low }).coerceAtLeast(0)..round(kcal + off { it.high - it.grams }) }
    /** The one thing worth asking about: what would change the sum most. Null when nothing matters much. */
    val ask: Bite? get() = bites.filter { !it.weighed }.maxByOrNull { (it.high - it.low) * it.food.kcal }?.takeIf { (it.high - it.low) * it.food.kcal / 100 > 120 }
    companion object { fun round(k: Double) = (k / 10).roundToInt() * 10 } }

/** The name without the table's own shorthand: "NFS" is "not further specified", "NS as to fat" that nobody said which. */
val Food.shown: String get() = name.replace(Regex(",? (?:NFS|NS as to [^,]*)"), "").trim().trimEnd(',')

/** Finds foods in the USDA's table of meals as people eat them (FNDDS, public domain), offline. Pure. */
class Foods(lines: Sequence<String>) {
    private class Row(val food: Food, val name: List<String>, val also: Set<String>, val first: String)
    private val rows = lines.mapNotNull(::parse).map { f -> val w = words(f.name); Row(f, w, words(f.also).toSet(), w.firstOrNull().orEmpty()) }.toList()
    private val rare: Map<String, Double> = HashMap<String, Int>().also { m -> rows.forEach { r -> (r.name.toSet() + r.also).forEach { m.merge(it, 1, Int::plus) } } }.mapValues { ln(1.0 + rows.size.toDouble() / it.value) }
    val size get() = rows.size

    /** Said one way, listed another: the longest saying wins, and nothing is replaced twice. */
    private fun called(said: String): String { var s = " ${said.lowercase(Locale.ROOT)} "; val put = ArrayList<String>(); for ((a, b) in LONGEST) if (" $a " in s) { s = s.replace(" $a ", " \u0001${put.size} "); put += b }; put.forEachIndexed { i, b -> s = s.replace("\u0001$i ", "$b ") }; return s }

    /** The best fits, best first. Empty when what was said isn't in it. */
    fun find(said: String, most: Int = 6): List<Food> { val lean = Regex("\\b(?:no|without|dry)\\b").containsMatchIn(said.lowercase(Locale.ROOT)); val q = words(called(said)).distinct(); if (q.isEmpty()) return emptyList(); val all = q.sumOf { weight(it) }
        return rows.mapNotNull { r -> var hit = 0.0; var inName = 0; for (w in q) { if (w in r.name) { hit += weight(w); inName++ } else if (w in r.also) hit += weight(w) * 0.72 }; if (hit < all * 0.5 || q.none { it in r.name || it in r.also }) return@mapNotNull null
            // What people say first is mostly what it is; words nobody said make it something else.
            val extra = r.name.count { it !in q && it !in PLAIN }; var s = hit / all; if (r.first in q) s += 0.22; if (q.last() == r.first || q.last() in r.name.take(2)) s += 0.12; s -= 0.055 * extra; if (r.name.any { it in PLAIN && it !in q }) s += 0.03; if (ODD.any { it in r.name && it !in q }) s -= 0.2; if ("no added fat" in r.food.name && !lean) s -= 0.15; r to s }.sortedWith(compareByDescending<Pair<Row, Double>> { it.second }.thenBy { it.first.name.size }).filter { it.second > 0.42 }.take(most).map { it.first.food } }
    private fun weight(w: String) = rare[w] ?: 7.0

    /** "two eggs, toast with butter and a large coffee". Each piece by itself; a dish with "and" in its name stays one when the table knows it. */
    fun read(said: String): Plate { val bites = ArrayList<Bite>(); val lost = ArrayList<String>()
        for (part in said.lowercase(Locale.ROOT).replace(Regex("\\b(?:i (?:just )?(?:had|ate|drank)|for (?:breakfast|lunch|dinner|a snack)|this morning|tonight|today|some|my)\\b"), " ").split(Regex("[,;\\n+]|\\bplus\\b|\\bthen\\b")).map { it.trim().trim('.', ' ').removePrefix("and ") }.filter { it.isNotBlank() }) { val whole = bite(part); val pieces = part.split(Regex("\\band\\b|\\bwith\\b")).map { it.trim() }.filter { it.isNotBlank() }
            if (pieces.size < 2 || SAME.keys.any { part.endsWith(it) && (" and " in it || " with " in it) } || whole != null && known(part, whole.food)) { if (whole != null) bites += whole else lost += part; continue }
            for (p in pieces) bite(p)?.let { bites += it } ?: run { lost += p } }
        return Plate(bites, lost) }
    private fun known(said: String, f: Food): Boolean { val q = words(said); val n = words(f.name) + words(f.also); return q.all { it in n } && words(f.name).firstOrNull() in q }

    /** One thing with its amount. */
    fun bite(said: String): Bite? { val t = said.lowercase(Locale.ROOT).trim().replace("½", "1/2").replace("¼", "1/4").replace("¾", "3/4"); val m = AMOUNT.find(t); val n = m?.let { number(it.groupValues[1]) }; var rest = if (m != null && n != null) t.substring(m.range.last + 1).trim() else t
        val unit = UNIT.find(rest)?.groupValues?.get(1); if (unit != null) rest = rest.removePrefix(unit).trim().trimStart('.').trim().removePrefix("of ").trim()
        val size = SIZES.keys.firstOrNull { Regex("\\b$it\\b").containsMatchIn(rest) }; val f = find(size?.let { rest.replace(Regex("\\b$it\\b"), " ") } ?: rest).firstOrNull() ?: find(rest).firstOrNull() ?: return null
        return amount(said.trim(), f, n, unit, size) }

    fun amount(asked: String, f: Food, n: Double?, unit: String?, size: String?): Bite { val k = (n ?: 1.0).coerceIn(0.05, if (unit?.removeSuffix("s") in WEIGHT) 3_000.0 else 50.0); val u = unit?.removeSuffix("s")
        WEIGHT[u]?.let { g -> return Bite(asked, f, k * g, k * g * 0.95, k * g * 1.05, true) }
        val by = u?.let { if (it == "piece" || it == "slice" || it == "strip") PIECE else listOf(ALIKE[it] ?: it) }; var g: Double? = null
        if (by != null) { val l = f.portions.filter { (w, _) -> by.any { b -> Regex("\\b$b", RegexOption.IGNORE_CASE).containsMatchIn(w) } }; g = (l.firstOrNull { size != null && size in it.first.lowercase() } ?: l.firstOrNull { "medium" in it.first } ?: l.firstOrNull())?.let { it.second / lead(it.first) } ?: LIQUID[u] }
        // "Two eggs": the portion that is one of it, not a cup of it.
        if (g == null && (n != null || size != null)) { val own = f.portions.filterNot { (w, _) -> Regex("cup|inch|slice|fl oz|ounce|tablespoon|teaspoon", RegexOption.IGNORE_CASE).containsMatchIn(w) }; g = (own.firstOrNull { size != null && size in it.first.lowercase() } ?: own.filter { !TINY.containsMatchIn(it.first) && words(it.first).any { w -> w == words(f.name).first() } }.let { l -> l.firstOrNull { "medium" in it.first } ?: l.firstOrNull { !it.first.contains("large|small|slice|piece".toRegex()) } } ?: own.firstOrNull { "medium" in it.first || "small/regular" in it.first } ?: own.filterNot { TINY.containsMatchIn(it.first) }.minByOrNull { abs(it.second - f.usual) } ?: own.firstOrNull())?.let { it.second / lead(it.first) } }
        val sized = size != null && f.portions.any { size in it.first.lowercase() }; val one = g ?: f.usual; val grams = one * k * (if (sized) 1.0 else SIZES[size] ?: 1.0); val loose = when { g != null && n != null -> 0.15; n != null || size != null -> 0.25; else -> 0.4 }
        return Bite(asked, f, grams, grams * (1 - loose), grams * (1 + loose * 1.25)) }
    private fun lead(w: String) = number(Regex("^[\\d/. ]+").find(w)?.value?.trim().orEmpty())?.takeIf { it > 0 } ?: 1.0

    companion object {
        fun parse(l: String): Food? { val p = l.split('\t'); if (p.size < 11) return null; val n = p.subList(2, 10).map { it.toDoubleOrNull() ?: return null }; return Food(p[0], p[1], n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], p[10].split('|').mapNotNull { q -> val i = q.lastIndexOf('='); if (i < 1) null else q.substring(i + 1).toDoubleOrNull()?.let { q.substring(0, i) to it } }) }
        internal fun words(s: String) = Regex("[a-z0-9']+").findAll(s.lowercase(Locale.ROOT)).map { it.value.replace("'", "") }.filter { it !in SMALL }.map(::one).toList()
        private fun one(w: String) = when { w.length < 4 || w.endsWith("ss") -> w; w.endsWith("ies") -> if (w.length < 6) w.dropLast(1) else w.dropLast(3) + "y"; w.endsWith("oes") || w.endsWith("ches") || w.endsWith("shes") -> w.dropLast(2); w.endsWith("s") -> w.dropLast(1); else -> w }
        fun number(s: String): Double? { val t = s.trim(); NUMBERS[t]?.let { return it }; Regex("^(?:(\\d+) )?(\\d+)/(\\d+)$").find(t)?.let { val (a, b, c) = it.destructured; return if (c.toDouble() == 0.0) null else (a.toDoubleOrNull() ?: 0.0) + b.toDouble() / c.toDouble() }; return t.toDoubleOrNull() }
        private val NUMBERS = mapOf("a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "twelve" to 12.0, "half" to 0.5, "half a" to 0.5, "half an" to 0.5, "a couple of" to 2.0, "a couple" to 2.0, "a few" to 3.0, "a dozen" to 12.0)
        private val AMOUNT = Regex("^(\\d+ \\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?|half an?|a couple of|a couple|a few|a dozen|${listOf("half", "an", "a", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "twelve").joinToString("|")})(?![a-z])\\s*(?:x\\s+)?")
        private val UNIT = Regex("^(cups?|slices?|strips?|pieces?|bowls?|glass(?:es)?|cans?|bottles?|tablespoons?|tbsp|teaspoons?|tsp|ounces?|oz|grams?|g|kg|pounds?|lbs?|scoops?|servings?|handfuls?|ml)\\b")
        private val WEIGHT = mapOf("g" to 1.0, "gram" to 1.0, "kg" to 1000.0, "ounce" to 28.35, "oz" to 28.35, "pound" to 453.6, "lb" to 453.6, "ml" to 1.0)
        private val ALIKE = mapOf("tbsp" to "tablespoon", "tsp" to "teaspoon", "bowl" to "cup"); private val PIECE = listOf("slice", "piece", "strip"); private val TINY = Regex("cocktail|\\bmini|\\bthin\\b|bite|surface|hole", RegexOption.IGNORE_CASE)
        private val LIQUID = mapOf("glasse" to 240.0, "glass" to 240.0, "can" to 355.0, "bottle" to 500.0, "bowl" to 300.0, "handful" to 30.0)
        private val SIZES = linkedMapOf("extra large" to 1.6, "large" to 1.35, "big" to 1.35, "medium" to 1.0, "small" to 0.7, "little" to 0.7, "tiny" to 0.5)
        private val SMALL = setOf("a", "an", "of", "the", "or", "to", "as", "in", "on", "ns", "nfs", "with", "and", "from", "no", "added", "not", "further", "specified", "type", "kind", "s", "for", "made", "is")
        /** Words the table adds to the ordinary kind. */ private val PLAIN = setOf("raw", "cooked", "regular", "plain", "restaurant", "fast", "food", "source", "fat", "crust", "medium", "fresh", "brewed", "whole", "ready", "eat")
        /** Kinds you would have mentioned. */ private val ODD = setOf("baby", "toddler", "diet", "decaffeinated", "free", "light", "low", "reduced", "powdered", "dry", "substitute", "bit", "slider", "bowl", "vegetarian", "meatless", "gluten", "sandwich", "salad", "soup", "gravy", "stuffed", "pie", "frozen", "canned", "dried", "chip", "flavored", "sauce", "bread", "roll", "cake", "juice")
        /** Said one way, listed another. */ private val LONGEST by lazy { SAME.entries.sortedByDescending { it.key.length } }
        private val SAME = mapOf("spaghetti" to "pasta", "spaghetti with meat sauce" to "pasta with tomato based sauce and meat", "hot dog" to "hot dog sandwich nfs on bun", "caesar salad" to "caesar salad dressing", "bacon" to "pork bacon cooked", "donut" to "doughnut", "coke" to "soft drink cola", "soda" to "soft drink", "pop" to "soft drink", "fries" to "french fries", "oj" to "orange juice", "pb&j" to "peanut butter and jelly sandwich", "mac and cheese" to "macaroni noodles with cheese", "burger" to "hamburger", "toast" to "bread white toasted", "steak" to "beef steak", "coffee" to "coffee brewed", "latte" to "coffee latte", "chicken breast" to "chicken breast baked broiled roasted skin not eaten", "chicken" to "chicken", "yoghurt" to "yogurt", "oatmeal" to "oatmeal", "ramen" to "soup ramen noodle", "eggs" to "egg", "avocado toast" to "avocado toast", "protein shake" to "nutritional drink shake protein") } }

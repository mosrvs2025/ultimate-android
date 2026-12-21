package app.ultimate.ask

import java.util.Locale
import kotlin.math.abs

/** Phone controls that can sit right in the search results. [words] are what people type for them. */
enum class PhoneControl(val label: String, val words: List<String>) {
    Brightness("Brightness", listOf("brightness", "bright", "brighter", "dim", "dimmer", "screen brightness")),
    Volume("Media volume", listOf("volume", "media volume", "sound", "louder", "quieter", "mute")),
    Flashlight("Flashlight", listOf("flashlight", "flash light", "torch", "light")),
    Wifi("Wi-Fi", listOf("wifi", "wi fi", "internet", "mobile data", "data")),
    Bluetooth("Bluetooth", listOf("bluetooth", "headphones", "pair")),
    Vibrate("Vibrate only", listOf("vibrate", "ringer", "silent")),
    Dnd("Do Not Disturb", listOf("do not disturb", "dnd", "silent")),
    Rotation("Auto-rotate", listOf("rotation", "rotate", "auto rotate", "autorotate", "landscape")),
    BatterySaver("Battery saver", listOf("battery saver", "power saving", "power saver", "low power")),
}

/** Things typed in search that have an answer without looking anything up. Pure, so they are tested. */
sealed interface Quick {
    /** The controls that match, with the value asked for ("brightness 40"), if one was given: 0..100. */
    data class Controls(val list: List<PhoneControl>, val value: Int? = null, val on: Boolean? = null, /** Typed in full, not just the start of the word. */ val exact: Boolean = false) : Quick
    data class Sum(val question: String, val answer: String) : Quick
    data class Timer(val seconds: Int) : Quick
    data class Alarm(val hour: Int, val minute: Int) : Quick
}

object QuickAsk {
    fun of(text: String): Quick? {
        val t = text.lowercase(Locale.ROOT).trim().trimEnd('?', '!').replace('-', ' ').replace(Regex("\\s+"), " ")
        if (t.length < 2) return null
        return timer(t) ?: alarm(t) ?: sum(text.trim()) ?: controls(t)
    }

    /**
     * A control by its name or the start of it (three letters or more), alone or with what to do: "bri", "volume 30",
     * "turn on the flashlight". A longer sentence is a question, not a control.
     */
    fun controls(t: String): Quick.Controls? {
        val value = Regex("\\b(\\d{1,3}) ?(%|percent)?$").find(t)?.groupValues?.get(1)?.toInt()?.takeIf { it <= 100 }
            ?: when { Regex("\\b(max|full|all the way up)\\b").containsMatchIn(t) -> 100; Regex("\\b(min|lowest|all the way down)\\b").containsMatchIn(t) || t == "mute" -> 0; else -> null }
        val on = when { Regex("\\bon\\b").containsMatchIn(t) -> true; Regex("\\boff\\b").containsMatchIn(t) -> false; else -> null }
        val name = t.replace(Regex("\\b(turn|switch|set|put|make|the|my|to|on|off|up|down|max|full|min|lowest|all|way|it|phone|percent|please|\\d+)\\b|%"), " ").replace(Regex("\\s+"), " ").trim()
        if (name.length < 3 || name.count { it == ' ' } > 2) return null
        // Whole names first; the start of one only while it can still become that name.
        val list = PhoneControl.entries.filter { c -> name in c.words || c.words.any { it.startsWith(name) } }
            .sortedBy { c -> if (name in c.words) c.words.indexOf(name) else 10 }.take(2)
        return if (list.isEmpty()) null else Quick.Controls(list, value, on, name in list[0].words)
    }

    private fun timer(t: String): Quick.Timer? {
        val m = Regex("^(?:set |start )?(?:a |an )?(?:timer (?:for )?|(?=\\d.*timer$))(.+?)(?: timer)?$").find(t) ?: return null
        val parts = Regex("(\\d+(?:\\.\\d+)?) ?(h|hr|hrs|hour|hours|m|min|mins|minute|minutes|s|sec|secs|second|seconds)?\\b").findAll(m.groupValues[1]).toList()
        val s = parts.sumOf { p -> p.groupValues[1].toDouble() * when (p.groupValues[2].firstOrNull()) { 'h' -> 3600; 's' -> 1; else -> 60 } }.toInt()
        return if (s in 1..86_400) Quick.Timer(s) else null
    }

    private fun alarm(t: String): Quick.Alarm? {
        val m = Regex("^(?:set |start )?(?:an? )?(?:alarm|wake me(?: up)?)(?: for| at)? (\\d{1,2})(?::(\\d{2}))? ?(am|pm|a|p)?$").find(t) ?: return null
        var h = m.groupValues[1].toInt(); val min = m.groupValues[2].toIntOrNull() ?: 0
        val half = m.groupValues[3].take(1)
        if (half.isNotEmpty() && h !in 1..12) return null
        if (half == "p" && h < 12) h += 12 else if (half == "a" && h == 12) h = 0
        return if (h in 0..23 && min in 0..59) Quick.Alarm(h, min) else null
    }

    /** Sums ("12*4.5", "15% of 80") and a few everyday conversions ("5 miles in km"). */
    fun sum(q: String): Quick.Sum? {
        val t = q.lowercase(Locale.ROOT).trimEnd('=', '?', ' ').replace("what is ", "").replace("what's ", "").trim()
        Regex("^([\\d.,]+) ?% of ([\\d.,]+)$").find(t)?.let { m -> val a = num(m.groupValues[1]); val b = num(m.groupValues[2]); if (a != null && b != null) return Quick.Sum(q, show(a * b / 100)) }
        Regex("^(-?[\\d.,]+) ?([a-z°]+) (?:in|to|into|as) ([a-z°]+)$").find(t)?.let { m ->
            val v = num(m.groupValues[1]) ?: return@let; val a = unit(m.groupValues[2]); val b = unit(m.groupValues[3])
            if (a == "c" && b == "f") return Quick.Sum(q, show(v * 9 / 5 + 32) + " °F"); if (a == "f" && b == "c") return Quick.Sum(q, show((v - 32) * 5 / 9) + " °C")
            val x = UNITS[a]; val y = UNITS[b]; if (x != null && y != null && x.first == y.first && a != b) return Quick.Sum(q, "${show(v * x.second / y.second)} $b")
        }
        val e = t.replace('×', '*').replace('÷', '/').replace(Regex("(?<=\\d) ?x ?(?=\\d)"), "*").replace(",", "")
        // Something to work out, and not a date or a phone number.
        if (!Regex("[\\d.+\\-*/()^ ]+").matches(e) || !Regex("\\d ?[+*/^] ?[\\d(-]|\\d - \\d|^\\d+-\\d+$|\\)").containsMatchIn(e) || Regex("^\\d+([-/])\\d+\\1\\d+$").matches(e)) return null
        val v = runCatching { Calc(e.replace(" ", "")).all() }.getOrNull() ?: return null
        return if (v.isNaN() || v.isInfinite()) null else Quick.Sum(q, show(v))
    }

    private fun num(s: String) = s.replace(",", "").toDoubleOrNull()
    private fun show(v: Double): String = if (abs(v) < 1e15 && abs(v - Math.rint(v)) < 1e-9) "%,d".format(Locale.US, Math.rint(v).toLong()) else "%,.4f".format(Locale.US, v).trimEnd('0').trimEnd('.')
    private fun unit(u: String) = when (u) { "mile", "miles" -> "mi"; "kilometer", "kilometers", "kms" -> "km"; "feet", "foot" -> "ft"; "inch", "inches" -> "in"; "meter", "meters" -> "m"; "pound", "pounds", "lbs" -> "lb"; "kilogram", "kilograms", "kilos", "kgs" -> "kg"
        "ounce", "ounces" -> "oz"; "grams", "gram" -> "g"; "fahrenheit", "°f" -> "f"; "celsius", "°c" -> "c"; "gallon", "gallons" -> "gal"; "liter", "liters", "litre", "litres" -> "l"; "hour", "hours" -> "hr"; "minutes", "minute" -> "min"; "centimeters", "centimeter" -> "cm"; else -> u }
    private val UNITS = mapOf("mi" to ("l" to 1609.344), "km" to ("l" to 1000.0), "m" to ("l" to 1.0), "cm" to ("l" to 0.01), "ft" to ("l" to 0.3048), "in" to ("l" to 0.0254), "lb" to ("w" to 453.59237), "kg" to ("w" to 1000.0), "oz" to ("w" to 28.349523125), "g" to ("w" to 1.0),
        "gal" to ("v" to 3.785411784), "l" to ("v" to 1.0), "hr" to ("t" to 60.0), "min" to ("t" to 1.0), "tb" to ("b" to 1e6), "gb" to ("b" to 1000.0), "mb" to ("b" to 1.0))

    /** + - * / ^ and brackets, by precedence. */
    private class Calc(val s: String) {
        var i = 0
        fun all(): Double { val v = add(); require(i == s.length); return v }
        fun add(): Double { var v = mul(); while (i < s.length && s[i] in "+-") { val o = s[i++]; val r = mul(); v = if (o == '+') v + r else v - r }; return v }
        fun mul(): Double { var v = sign(); while (i < s.length && s[i] in "*/") { val o = s[i++]; val r = sign(); v = if (o == '*') v * r else v / r }; return v }
        fun sign(): Double = if (i < s.length && s[i] == '-') { i++; -sign() } else pow()
        fun pow(): Double { val v = atom(); return if (i < s.length && s[i] == '^') { i++; Math.pow(v, sign()) } else v }
        fun atom(): Double {
            if (s[i] == '(') { i++; val v = add(); require(s[i++] == ')'); return v }
            val from = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(from, i).toDouble()
        }
    }
}

/**
 * What search offers before you type, from what the phone senses at that moment. Each says why. Pure, so it is tested.
 * [lux] is the light on the screen side (null: no sensor or no reading yet).
 */
data class Around(val lux: Float?, val hour: Int, val battery: Int?, val charging: Boolean, val headphones: String?)

data class Hint(val why: String, val controls: List<PhoneControl>)

object AroundMath {
    const val DARK_LUX = 5f
    const val SUN_LUX = 8_000f
    fun hint(a: Around): Hint? = when {
        a.battery != null && a.battery <= 20 && !a.charging -> Hint("${a.battery}% battery left", listOf(PhoneControl.BatterySaver, PhoneControl.Brightness))
        a.headphones != null -> Hint("${a.headphones} connected", listOf(PhoneControl.Volume))
        a.lux != null && a.lux < DARK_LUX -> Hint("It's dark around you", listOf(PhoneControl.Flashlight, PhoneControl.Brightness))
        a.lux != null && a.lux > SUN_LUX -> Hint("Bright light on your screen", listOf(PhoneControl.Brightness))
        else -> null
    }
}

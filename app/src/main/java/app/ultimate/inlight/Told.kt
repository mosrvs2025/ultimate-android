package app.ultimate.inlight

import java.util.Locale

/** What people see behind closed eyes, by the words they use for it. */
enum class Shape(val word: String, val words: String) {
    Spiral("spirals", "spiral|swirl|vortex|whirl|twirl|twist|galax"), Tunnel("a tunnel", "tunnel|tube|hole|corridor|portal|falling into|zoom"), Rings("rings", "ring|circle|ripple|bubble|orb|bullseye"), Honey("honeycombs", "honeycomb|hexagon|hive|beehive"),
    Grid("grids", "grid|checker|chess|square|tile|mesh|matrix|pixel|net\\b|lattice"), Rays("rays", "ray|star\\b|burst|beam|sun|spoke|fan\\b|explo|firework"), Petals("flowers", "flower|petal|mandala|kaleidoscop|lotus|rose|snowflake|symmetr"),
    Waves("waves", "wave|water|ocean|sea\\b|flow|liquid|river|lava|smoke"), Dots("stars and dots", "dots?\\b|stars\\b|spark|point|speck|snow\\b|glitter|confetti|rain\\b"), Lines("zigzags", "zig|triangle|line|crystal|lightning|jagged|shard|diamond|pyramid"), Eyes("eyes", "eyes?\\b|faces?\\b") }

enum class Ink(val word: String, val words: String, val argb: Long) { Red("red", "red|crimson|scarlet", 0xFFFF4D5E), Orange("orange", "orange|amber|copper", 0xFFFF9A3D), Gold("gold", "yellow|gold|golden", 0xFFFFD75E), Green("green", "green|emerald|lime", 0xFF43E08B), Teal("turquoise", "teal|turquoise|cyan|aqua", 0xFF35E0DC), Blue("blue", "blue|navy|indigo|azure", 0xFF4D8DFF), Violet("purple", "purple|violet|lavender|magenta", 0xFFA66BFF), Pink("pink", "pink|rose", 0xFFFF7AC6), White("white", "white|silver|bright light", 0xFFF4F1FF) }

/** What you told after a session, understood without a model: enough to paint it, to compare it with last time, and to notice when it wasn't good for you. */
data class Told(val shapes: List<Shape>, val inks: List<Ink>, /** A word for something that means: no more flashing. */ val bad: String?) {
    companion object { private val BAD = listOf("seizure" to "seizure|convuls|fit\\b", "twitching" to "twitch|jerk(ed|ing)|spasm|body shook", "passing out" to "pass(ed)? out|faint|black(ed)? out", "a headache" to "headache|migraine|head hurts|head ache", "feeling sick" to "nause|sick\\b|vomit|threw up|throw up", "dizziness" to "dizz|lightheaded|vertigo", "being scared" to "scared|terrif|panick?|frighten|anxi", "confusion" to "confused|didn't know where", "trouble seeing" to "still (see|seeing)|can't see|blurr|blind spot", "eye pain" to "eyes? (hurt|pain|burn)|painful")
        // Only what stands right before the word: "no headache", but not "no idea why, headache".
        private val NOT = Regex("(\\bno|\\bnot|n't|\\bnever|\\bwithout|\\bzero)(\\s+(a|any|at all|even|really|feel|feeling|get|got|have|be|been|one|bit|of|or|the|that|was|so))*\\s*$")
        private fun first(t: String, w: String, whole: Boolean = false) = Regex("\\b(?:$w)" + if (whole) "\\b" else "").findAll(t).firstOrNull { !NOT.containsMatchIn(t.substring(maxOf(0, it.range.first - 40), it.range.first)) }?.range?.first
        fun of(text: String): Told { val t = text.lowercase(Locale.ROOT).replace('\u2019', '\''); return Told(Shape.entries.mapNotNull { s -> first(t, s.words)?.let { it to s } }.sortedBy { it.first }.map { it.second }, Ink.entries.mapNotNull { s -> first(t, s.words, true)?.let { it to s } }.sortedBy { it.first }.map { it.second }, BAD.firstOrNull { first(t, it.second) != null }?.first) }

        /** What can be said for certain about it, from this and the times before, newest first. Never what it means. */
        fun line(now: Told, before: List<Told>): String? { val s = now.shapes.firstOrNull(); val had = before.filter { it.shapes.isNotEmpty() || it.inks.isNotEmpty() }
            if (s != null) { val n = had.count { s in it.shapes }; if (n > 0) return "That's ${s.word} for the ${nth(n + 1)} time." ; if (had.size >= 2) return "${s.word.replaceFirstChar { it.uppercase() }} are new. You never told me about those before." }
            val i = now.inks.firstOrNull() ?: return null; val n = had.count { i in it.inks }; return if (n > 0) "${i.word.replaceFirstChar { it.uppercase() }} again. That's the ${nth(n + 1)} time." else if (had.size >= 2) "The first time you saw ${i.word}." else null }
        private fun nth(n: Int) = when (n) { 2 -> "second"; 3 -> "third"; 4 -> "fourth"; 5 -> "fifth"; else -> "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" } }

        /** What Alfie's brain is asked. It answers like a friend who listened, and makes nothing of it. */
        const val SELF = "You are Alfie, a warm, curious little friend living in a phone. Your friend just sat with closed eyes in front of a gentle flickering light and tells you what they saw or felt. Answer in two short sentences, then one short question about it. Pick up their own words and one detail. Do not explain what it means, do not give medical or spiritual advice, do not praise, do not make up things they did not say. Plain words, no lists, no emoji."
        fun bad(what: String) = "You mentioned $what. Please stop here for today, and rest. I've turned the flashing off. If it doesn't pass or feels serious, call a doctor. In an emergency, call for help now." } }

package app.ultimate.keys

import kotlin.math.hypot

enum class Act { Type, Shift, Delete, Symbols, More, Letters, Emoji, Enter, Space, Digits }
enum class Page { Letters, Symbols, More, Digits }

/** A key as it is planned: [id] names the place on the board, so a change you make to a key stays with that place. [width] is in letter keys. */
data class Key(val id: String, val out: String, val act: Act = Act.Type, val width: Float = 1f, val hold: List<String> = emptyList()) {
    val isLetter get() = act == Act.Type && out.length == 1 && out[0] in 'a'..'z'
}

/** A key where it is drawn, in pixels. A touch between two keys belongs to the nearer one, so there are no dead gaps. */
class Placed(val key: Key, val x: Float, val y: Float, val w: Float, val h: Float) {
    val cx get() = x + w / 2; val cy get() = y + h / 2
    fun off(px: Float, py: Float): Float { val dx = maxOf(x - px, 0f, px - x - w); val dy = maxOf(y - py, 0f, py - y - h); return hypot(dx, dy) }
}

/** What you changed about one key: how wide, its colour, what holding it types, and which key it swapped places with. */
data class Tweak(val width: Float = 1f, val color: Int? = null, val hold: String? = null, val swap: String? = null) { val plain get() = this == Tweak() }

object KeyPlan {
    private val HOLD = mapOf('a' to "àáâäæãå", 'c' to "çć", 'e' to "èéêë€", 'i' to "îïíì", 'l' to "ł", 'n' to "ñń", 'o' to "ôöòóœø", 's' to "ßś$", 'u' to "ûüùú", 'y' to "ÿ", 'z' to "žźż")
    private fun row(s: String, id: String) = s.mapIndexed { i, c -> Key("$id$i", c.toString()) }

    fun rows(page: Page, s: KeySettings, place: Place): List<List<Key>> {
        val digits = "1234567890"
        val number = digits.mapIndexed { i, c -> Key("n$i", c.toString(), hold = listOf("!@#$%^&*()"[i].toString())) }
        val rows = when (page) {
            Page.Letters -> buildList {
                if (s.numbers) add(number)
                add("qwertyuiop".mapIndexed { i, c -> letter(c, if (s.numbers) null else digits[i].toString()) })
                add("asdfghjkl".mapIndexed { i, c -> letter(c, "@#$&*()'\""[i].toString()) })
                add(listOf(Key("shift", "", Act.Shift, 1.5f)) + "zxcvbnm".mapIndexed { i, c -> letter(c, "%-+=/;:"[i].toString()) } + Key("del", "", Act.Delete, 1.5f))
                add(bottom(Key("sym", "?123", Act.Symbols, 1.5f), place, s))
            }
            Page.Symbols -> listOf(number, row("@#$&_-()=%", "s"), listOf(Key("more", "{&=", Act.More, 1.5f)) + row("\"*':/!?", "t") + Key("del", "", Act.Delete, 1.5f), bottom(Key("abc", "ABC", Act.Letters, 1.5f), place, s))
            Page.More -> listOf(row("[]{}<>^~`|", "m"), row("€£¥¢°•…√π÷", "o"), listOf(Key("sym2", "?123", Act.Symbols, 1.5f)) + row("\\+×¿¡©™", "p") + Key("del", "", Act.Delete, 1.5f), bottom(Key("abc", "ABC", Act.Letters, 1.5f), place, s))
            Page.Digits -> listOf("123-", "456/", "789+").mapIndexed { i, r -> r.mapIndexed { j, c -> Key("d$i$j", c.toString(), width = if (j < 3) 2.8f else 1.6f) } } +
                listOf(listOf(Key("abc", "ABC", Act.Letters, 1.6f), Key("dstar", "*", width = 1.2f, hold = listOf("#", ",")), Key("d0", "0", width = 2.8f), Key("ddot", ".", width = 1.2f, hold = listOf(",", ":")), Key("del", "", Act.Delete, 1.6f), Key("enter", "", Act.Enter, 1.6f)))
        }
        return if (page == Page.Letters) swapped(rows, s.tweaks) else rows
    }

    private fun letter(c: Char, sign: String?) = Key(c.toString(), c.toString(), hold = listOfNotNull(sign) + HOLD[c].orEmpty().map { it.toString() })
    private fun bottom(first: Key, place: Place, s: KeySettings): List<Key> {
        val left = when (place) { Place.Email -> Key("comma", "@", hold = listOf(",", ".com")); Place.Web -> Key("comma", "/", hold = listOf(",", ".com", "www.")); else -> Key("comma", ",", hold = listOf("!", "?", ";", ":")) }
        return listOf(first, Key("emoji", "", Act.Emoji), left, Key("space", " ", Act.Space, 4f), Key("dot", ".", hold = listOf("?", "!", ",", "'", "-", "…")), Key("enter", "", Act.Enter, 1.5f))
    }

    /** Two keys that traded places: what they do moves, the places and their widths stay. */
    private fun swapped(rows: List<List<Key>>, t: Map<String, Tweak>): List<List<Key>> {
        val all = rows.flatten().associateBy { it.id }
        return rows.map { r -> r.map { k -> t[k.id]?.swap?.let { all[it] }?.let { o -> k.copy(out = o.out, act = o.act, hold = o.hold) } ?: k } }
    }

    /**
     * Lays the rows out in a box. Every row fills the width except the one that is meant to be shorter (a to l). [split] leaves a gap in the
     * middle for two thumbs on a big screen; the space bar is then on both sides.
     */
    fun place(rows: List<List<Key>>, s: KeySettings, left: Float, top: Float, width: Float, rowHeight: Float, split: Boolean): List<Placed> {
        val out = ArrayList<Placed>()
        rows.forEachIndexed { r, row ->
            val y = top + r * rowHeight
            val wide = row.map { it.width * (s.tweaks[it.id]?.width ?: 1f) }; val sum = wide.sum()
            // The short row keeps its half key on each side until its own keys are made wider.
            val across = if (row.sumOf { it.width.toDouble() } in 8.5..9.5) maxOf(10f, sum) else sum
            if (!split) { val u = width / across; var x = left + (across - sum) * u / 2; row.forEachIndexed { i, k -> out += Placed(k, x, y, wide[i] * u, rowHeight); x += wide[i] * u } }
            else {
                val side = width * 0.41f; val u = side * 2 / across; var x = left + (across - sum) * u / 2; var gone = (across - sum) / 2; val half = across / 2; var over = false
                row.forEachIndexed { i, k ->
                    val w = wide[i]
                    if (k.act == Act.Space) {
                        val l = (half - gone).coerceAtLeast(0.6f); out += Placed(k, x, y, l * u, rowHeight)
                        val rx = left + width - side; out += Placed(k, rx, y, (gone + w - half).coerceAtLeast(0.6f) * u, rowHeight); x = rx + (gone + w - half).coerceAtLeast(0.6f) * u; over = true
                    } else { if (!over && gone + w / 2 > half + 0.01f) { x += width - side * 2; over = true }; out += Placed(k, x, y, w * u, rowHeight); x += w * u }
                    gone += w
                }
            }
        }
        return out
    }

    /** Where the letters ended up, in key widths, for the word finder. */
    fun map(keys: List<Placed>): Pair<LetterMap, Float> {
        val letters = keys.filter { it.key.isLetter }; if (letters.isEmpty()) return LetterMap.Qwerty to 1f
        val u = letters.map { it.w }.sorted()[letters.size / 2]; val x = FloatArray(26) { Float.NaN }; val y = FloatArray(26) { Float.NaN }
        letters.forEach { val i = it.key.out[0] - 'a'; x[i] = it.cx / u; y[i] = it.cy / u }
        return LetterMap(x, y) to u
    }

    fun at(keys: List<Placed>, x: Float, y: Float): Placed? = keys.minByOrNull { it.off(x, y) }
}

/** What sort of field is being typed in. */
enum class Place { Text, Email, Web, Digits, Secret, Raw }

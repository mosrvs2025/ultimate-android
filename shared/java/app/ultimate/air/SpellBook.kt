package app.ultimate.air

/** What each spell does, from the phone, so the watch can say it. [Book.able] is the phone's "Watch controls the phone". Pure, on both. */
object SpellBook {
    const val ASK = "wand:book?"; private const val BOOK = "spellbook:"
    data class Book(val able: Boolean, val spells: Map<String, String>) { fun does(key: String) = spells[key] }
    fun write(b: Book) = BOOK + (if (b.able) "1" else "0") + b.spells.entries.joinToString("") { (k, v) -> "\t$k=" + v.replace('\t', ' ').replace('\n', ' ').take(40) }
    fun read(text: String): Book? { val p = text.takeIf { it.startsWith(BOOK) }?.removePrefix(BOOK)?.split('\t') ?: return null; if (p[0] != "0" && p[0] != "1") return null
        return Book(p[0] == "1", p.drop(1).mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()) }
}

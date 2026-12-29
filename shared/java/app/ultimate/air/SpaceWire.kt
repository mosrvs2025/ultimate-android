package app.ultimate.air

/** One of the phone's home screens, as the watch needs it. */
data class WristSpace(val id: String, val name: String, val colour: Int)

/** The phone's spaces on the watch. [may]: the watch is allowed to control the phone. Pure, on both. */
data class WristSpaces(val now: String, val all: List<WristSpace>, val may: Boolean)

object SpaceWire {
    const val ASK = "spaces?"
    private const val SAY = "spaces:"; private const val GO = "space-go:"
    fun write(s: WristSpaces) = SAY + (if (s.may) "1" else "0") + "\n" + s.now + s.all.joinToString("") { "\n${it.id}|${it.colour}|${it.name.replace('\n', ' ')}" }
    fun read(t: String): WristSpaces? { val l = t.removePrefix(SAY).takeIf { it != t }?.split('\n')?.takeIf { it.size >= 2 } ?: return null
        return WristSpaces(l[1], l.drop(2).mapNotNull { r -> r.split('|', limit = 3).takeIf { it.size == 3 }?.let { p -> p[1].toIntOrNull()?.let { WristSpace(p[0], p[2], it) } } }, l[0] == "1") }
    fun go(id: String) = GO + id
    fun readGo(t: String): String? = t.removePrefix(GO).takeIf { it != t && it.isNotBlank() }
}

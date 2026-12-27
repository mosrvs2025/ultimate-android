package app.ultimate.find

/**
 * What the watch feels while the phone leads you to something: one long buzz is right, two short ones left, a tap straight ahead
 * (faster when you are closer), three long ones "it's here". The phone decides, the watch only plays it. Pure, on both devices.
 */
object FindWire {
    enum class Way { Left, Right, Ahead, Behind, Here }
    fun send(way: Way, steps: Int) = "find:${way.name}:${steps.coerceIn(0, 99)}"
    fun read(text: String): Pair<Way, Int>? { val p = text.split(':'); if (p.size != 3 || p[0] != "find") return null
        return (Way.entries.firstOrNull { it.name == p[1] } ?: return null) to (p[2].toIntOrNull()?.takeIf { it in 0..99 } ?: return null) }
    /** Off and on times in milliseconds, starting with a wait. */
    fun buzz(way: Way): LongArray = when (way) {
        Way.Right -> longArrayOf(0, 260); Way.Left -> longArrayOf(0, 70, 90, 70); Way.Ahead -> longArrayOf(0, 35)
        Way.Behind -> longArrayOf(0, 70, 70, 260); Way.Here -> longArrayOf(0, 220, 110, 220, 110, 320) }
}

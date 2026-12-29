package app.ultimate.air

/** When you usually leave, for the watch: asked for while its globe is open. Pure, on both. */
object LeaveWire {
    const val ASK = "leave?"; private const val SAY = "leave:"
    /** Nothing to say is an answer too, so an old one doesn't stay. */
    fun write(line: String?) = SAY + line.orEmpty().replace('\n', ' ').take(60)
    /** Null when it isn't about this; empty when there is nothing to say. */
    fun read(text: String): String? = if (text.startsWith(SAY)) text.removePrefix(SAY) else null
}

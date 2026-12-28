package app.ultimate.air

/** The phone's recorder, for the watch: asked for while the watch shows it, never sent by itself. Pure, on both. */
object TapeWire {
    const val ASK = "tape?"; const val GO = "tape:go"; const val MARK = "tape:mark"; const val STOP = "tape:stop"; /** With the phone's Rewind on: save the last while of its screen. */ const val KEEP = "tape:keep"; private const val NOW = "tape:now:"
    enum class Is { Idle, On, Paused, Saving, /** The phone wants a tap there first. */ TapPhone,
        /** Nothing records, but the last [Tape.ms] of the phone's screen can still be saved; [Tape.marks] is how often you did. */ Rewind }
    /** [level] is how loud it is, 0 to 100; [able] is the phone's "Watch controls the phone". */
    data class Tape(val at: Is, val ms: Long = 0, val marks: Int = 0, val level: Int = 0, val able: Boolean = true, /** The newest recording's name, after stopping. */ val saved: String = "")
    fun write(t: Tape) = NOW + listOf(t.at.name, "${t.ms}", "${t.marks}", "${t.level.coerceIn(0, 100)}", if (t.able) "1" else "0", t.saved.replace('\t', ' ').replace('\n', ' ').trim().take(60)).joinToString("\t")
    fun read(text: String): Tape? { val p = text.removePrefix(NOW).takeIf { it != text }?.split('\t') ?: return null; if (p.size != 6) return null
        return Tape(Is.entries.firstOrNull { it.name == p[0] } ?: return null, p[1].toLongOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3].toIntOrNull()?.coerceIn(0, 100) ?: return null, p[4] == "1", p[5]) }
    fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
}

package app.ultimate.air

/** One of the commands you let your watch run. [where] is empty for the phone itself. */
data class WristCommand(val id: String, val name: String, val where: String)

/** [may]: the watch is allowed to control the phone. */
data class WristCommands(val all: List<WristCommand>, val may: Boolean)

/** [code] is null when it was stopped because it took too long. */
data class WristRan(val id: String, val code: Int?, val seconds: Int, val text: String)

/** Only names travel to the watch, and only a name's id comes back: the watch can never send a command of its own. Pure, on both. */
object CommandWire {
    const val ASK = "cmds?"
    private const val SAY = "cmds:"; private const val RUN = "cmd-run:"; private const val RAN = "cmd-ran:"; private const val BUSY = "cmd-busy:"
    /** A message to a watch may not be large, and nobody reads more on a wrist. */
    const val MOST = 2_000
    private fun one(s: String) = s.replace('\n', ' ').replace('|', '/')
    fun write(c: WristCommands) = SAY + (if (c.may) "1" else "0") + c.all.joinToString("") { "\n${it.id}|${one(it.where)}|${one(it.name)}" }
    fun read(t: String): WristCommands? { val l = t.removePrefix(SAY).takeIf { it != t }?.split('\n') ?: return null
        return WristCommands(l.drop(1).mapNotNull { r -> r.split('|', limit = 3).takeIf { it.size == 3 }?.let { WristCommand(it[0], it[2], it[1]) } }, l[0] == "1") }
    fun run(id: String) = RUN + id
    fun readRun(t: String): String? = t.removePrefix(RUN).takeIf { it != t && it.isNotBlank() }
    fun busy(id: String) = BUSY + id
    fun readBusy(t: String): String? = t.removePrefix(BUSY).takeIf { it != t && it.isNotBlank() }
    fun write(r: WristRan) = "$RAN${r.id}\n${r.code ?: "-"}\n${r.seconds}\n${r.text.takeLast(MOST)}"
    fun readRan(t: String): WristRan? { val p = t.removePrefix(RAN).takeIf { it != t }?.split('\n', limit = 4)?.takeIf { it.size == 4 } ?: return null
        return WristRan(p[0], if (p[1] == "-") null else p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3]) }
}

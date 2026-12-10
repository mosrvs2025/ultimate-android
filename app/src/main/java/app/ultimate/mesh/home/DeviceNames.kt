package app.ultimate.mesh.home

/**
 * Names people recognise for their devices. The mesh knows each device by its model number ("SM-F741U"), which nobody says out loud:
 * this turns the common ones into "Galaxy Z Flip6", and a name the owner gave a device ("Desk cam") always wins over both.
 * Unknown models are shown exactly as they are, never guessed.
 */
object DeviceNames {
    const val MAX_NICKNAME = 24

    private val samsung = mapOf(
        "F721" to "Galaxy Z Flip4", "F731" to "Galaxy Z Flip5", "F741" to "Galaxy Z Flip6", "F766" to "Galaxy Z Flip7",
        "F936" to "Galaxy Z Fold4", "F946" to "Galaxy Z Fold5", "F956" to "Galaxy Z Fold6", "F966" to "Galaxy Z Fold7",
        "G970" to "Galaxy S10e", "G973" to "Galaxy S10", "G975" to "Galaxy S10+",
        "G981" to "Galaxy S20", "G986" to "Galaxy S20+", "G988" to "Galaxy S20 Ultra",
        "G991" to "Galaxy S21", "G996" to "Galaxy S21+", "G998" to "Galaxy S21 Ultra",
        "S901" to "Galaxy S22", "S906" to "Galaxy S22+", "S908" to "Galaxy S22 Ultra",
        "S911" to "Galaxy S23", "S916" to "Galaxy S23+", "S918" to "Galaxy S23 Ultra",
        "S921" to "Galaxy S24", "S926" to "Galaxy S24+", "S928" to "Galaxy S24 Ultra",
        "S931" to "Galaxy S25", "S936" to "Galaxy S25+", "S938" to "Galaxy S25 Ultra",
        "N970" to "Galaxy Note10", "N975" to "Galaxy Note10+", "N981" to "Galaxy Note20", "N986" to "Galaxy Note20 Ultra",
    )
    private val samsungModel = Regex("^SM-([A-Z]\\d{3})[A-Z0-9]*$")

    /** "SM-F741U" → "Galaxy Z Flip6"; anything not known is returned as given. */
    fun friendly(model: String): String {
        val m = model.trim()
        samsungModel.matchEntire(m.uppercase())?.let { r -> samsung[r.groupValues[1]]?.let { return it } }
        return m
    }

    /** What to call a device: the owner's name for it if there is one, else its friendly model name. */
    fun label(nickname: String?, model: String): String = clean(nickname) ?: friendly(model)

    /** A name as typed, made safe to keep and show; null when there is nothing left (which means "use the model name"). */
    fun clean(nickname: String?): String? = nickname?.filterNot(Char::isISOControl)?.trim()?.take(MAX_NICKNAME)?.trim()?.ifEmpty { null }

    /** Nicknames are kept as lines of "id\tname"; ids and names never contain tabs or newlines once cleaned. */
    fun encode(names: Map<String, String>): String = names.entries.mapNotNull { (id, n) ->
        val c = clean(n) ?: return@mapNotNull null
        if (id.isBlank() || '\t' in id || '\n' in id) null else "$id\t${c.replace('\t', ' ')}"
    }.joinToString("\n")

    fun decode(text: String): Map<String, String> = text.lineSequence().mapNotNull { l ->
        val i = l.indexOf('\t'); if (i <= 0) null else clean(l.substring(i + 1))?.let { l.substring(0, i) to it }
    }.toMap()
}

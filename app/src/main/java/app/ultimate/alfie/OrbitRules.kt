package app.ultimate.alfie

internal object OrbitRules {
    fun matches(query: String, text: String) =
        query.trim().split(" ").all { text.contains(it, ignoreCase = true) }

    private val machine = Regex("[a-z0-9-]{1,63}[.][a-z0-9-]{1,63}[.]ts[.]net")
    private val token = Regex("[A-Za-z0-9_-]{32}")
    fun canSend(host: String, key: String, prompt: String) =
        machine.matches(host) && token.matches(key) && prompt.isNotBlank() && prompt.length <= 1200

    fun page(input: String, network: Boolean): String? = when (input.trim().lowercase()) {
        "alfie lab", "open lab", "show tools" -> "Tools"
        "my routine", "show routines" -> "Routines"
        // "What do you remember about me?" is a question, and he answers it himself.
        "show memories" -> "Memory"
        "voice pad" -> "Voice"
        "ask my pc" -> if (network) "PC" else null
        else -> null
    }
}

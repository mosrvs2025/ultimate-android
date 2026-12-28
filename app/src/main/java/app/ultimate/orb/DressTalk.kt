package app.ultimate.orb

/** Something you said about how he looks, what he is called or how he talks. */
data class Dress(val name: String? = null, val paint: Paint? = null, val top: Topper? = null, val specs: Specs? = null, val neck: Neck? = null, val temper: Temper? = null, val set: String? = null, val shuffle: Boolean = false) {
    fun on(s: Style): Style {
        val from = when { shuffle -> Style.shuffle(s); set != null -> Style.SETS.first { it.first == set }.second.copy(temper = s.temper); else -> s }
        return from.copy(paint = paint ?: from.paint, top = top ?: from.top, specs = specs ?: from.specs, neck = neck ?: from.neck, temper = temper ?: from.temper)
    }
}

/** Reads "wear a wizard hat", "dress up as a pirate", "your name is Max now" and "be grumpy". Lower case, without marks. Whole sentences only. Pure. */
object DressTalk {
    private val NAME = Regex("(?:(?:from now on )?your (?:new )?name is|(?:i m going to|i m gonna|i will|i ll|i want to|i wanna|let me|can i) (?:call|name) you|(?:change|set) your name to|rename yourself(?: to)?|you are called|you re called) (.+?)(?: (?:now|from now on))?")
    private val ON = Regex("(?:can you |please )?(?:wear|put on|try on|try) (?:a |an |the |your |some )?(.+?)(?: please)?")
    private val OFF = Regex("(?:can you |please )?(?:take off|lose|remove|take) (?:the |your )(.+?)(?: off)?(?: please)?")
    private val AS = Regex("(?:dress(?: up)?(?: as| like)|be|turn into|become) (?:a |an |the )?(.+?)(?: please)?")
    private val NEW = Regex("(?:change|switch)(?: up)? your (?:clothes|outfit|look|style)|(?:put on|wear|try) (?:something|a) (?:new|different|else)(?: outfit)?|(?:wear|try|put on) (?:a )?new outfit|dress up|get dressed|surprise me with (?:an|your) outfit")
    private val BARE = Regex("(?:take off|lose|remove) (?:your|all your) (?:clothes|outfit|costume)|undress|just be yourself|be yourself")

    fun read(t: String): Dress? {
        NAME.matchEntire(t)?.let { m -> val n = m.groupValues[1].trim(); return if (n.split(' ').size > 2 || n in setOf("back", "later", "tomorrow", "what", "that")) null else Dress(name = n.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }) }
        if (NEW.matches(t)) return Dress(shuffle = true)
        if (BARE.matches(t)) return Dress(set = "No outfit")
        OFF.matchEntire(t)?.let { m -> when (m.groupValues[1]) {
            "hat", "cap", "crown", "ears", "horns", "halo", "beanie", "helmet", "space helmet", "horn", "nightcap", "propeller" -> return Dress(top = Topper.None)
            "glasses", "sunglasses", "shades", "eye patch", "patch", "monocle", "mustache", "moustache" -> return Dress(specs = Specs.None)
            "tie", "bow tie", "scarf", "cape", "cloak", "bandana", "chain", "bell", "medal", "wings", "jetpack" -> return Dress(neck = Neck.None) } }
        ON.matchEntire(t)?.let { m -> item(m.groupValues[1])?.let { return it } }
        AS.matchEntire(t)?.let { m -> val w = m.groupValues[1]
            Style.SETS.drop(1).firstOrNull { it.first.lowercase() == w || w == "king" && it.first == "Royal" || w == "superhero" && it.first == "Hero" }?.let { return Dress(set = it.first) }
            val how = w.removePrefix("more ").removePrefix("less serious").trim(); Temper.entries.firstOrNull { it.label.lowercase() == how || it == Temper.Hype && how == "hyped" || it == Temper.Sweet && how == "nice" }?.let { return Dress(temper = it) }
            if (w in setOf("sun", "moon", "sun and moon", "sun or moon")) return Dress(paint = Paint.Heaven)
            Paint.entries.firstOrNull { it.label.lowercase() == w }?.let { return Dress(paint = it) } }
        return null
    }
    private fun item(w: String): Dress? {
        Topper.entries.drop(1).firstOrNull { it.label.lowercase() == w || it.name.lowercase() == w }?.let { return Dress(top = it) }
        if (w == "shades" || w == "sunglasses") return Dress(specs = Specs.Shades); if (w == "glasses") return Dress(specs = Specs.Round); if (w == "moustache") return Dress(specs = Specs.Mustache)
        Specs.entries.drop(1).firstOrNull { it.label.lowercase() == w }?.let { return Dress(specs = it) }
        if (w == "cape") return Dress(neck = Neck.Cape)
        return Neck.entries.drop(1).firstOrNull { it.label.lowercase() == w }?.let { Dress(neck = it) }
    }
    fun said(d: Dress): Pair<String, String> = when {
        d.name != null -> "Call me ${Called.tidy(d.name)}" to "I like it."
        d.temper != null -> "${d.temper.label} it is" to d.temper.says
        d.set == "No outfit" -> "Just me" to ""
        d.top == Topper.None || d.specs == Specs.None || d.neck == Neck.None -> "Off it goes" to ""
        else -> "How do I look?" to ""
    }
}

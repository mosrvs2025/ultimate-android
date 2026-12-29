package app.ultimate.make

/** Which of your files: always the newest of its sort. */
enum class MakeOf(val says: String) { Video("video"), Screen("screen recording"), Voice("recording"), Photo("photo") }

sealed interface MakeDo {
    /** To a size in MB; [place] is where it has to fit, when you named one. */
    data class Fit(val mb: Int, val place: String? = null) : MakeDo
    data object Smaller : MakeDo
    data object Sound : MakeDo
    data object Words : MakeDo
    /** Wind and noise out of the talking. */ data object Clean : MakeDo
    /** What was said, in a few lines, by his brain. */ data object Sum : MakeDo
}

data class Make(val what: MakeDo, val of: MakeOf) {
    companion object {
        private const val OBJ = "(?:the |that |this |my )*(?:last |latest |newest |most recent |new |recent )?(video|clip|movie|screen recording|screen video|screen record|voice recording|voice memo|voice note|recording|memo|photo|picture|pic|selfie)(?: (?:that )?i (?:just )?(?:took|made|shot|recorded|filmed|got))?"
        private const val END = "(?: (?:for me|please|now))*"
        private const val GLUE = "(?:to|so|it|that|can|small|enough|ready|fits?|smaller|down|able|be|for|on|in|into|under|below|less|than|within|size|limit|around|about|the|a|an|post|send|share)"
        private val fit = Regex("(?:make|get|have|fit|shrink|squeeze|compress|cut|bring|prepare|resize) $OBJ (?:$GLUE )+(discord|e ?mail|gmail|(\\d{1,4}) ?(?:mb|megabytes?|megs?))(?: s)?(?: (?:limit|size|or less|or smaller|or under|attachment))?$END")
        private val smaller = Regex("(?:make|get) $OBJ (?:a (?:bit|lot|little|little bit) |much )?(?:smaller|tiny|small)$END")
        private val shrink = Regex("(?:shrink|compress|squeeze) $OBJ(?: down| a bit| a little)?$END")
        private val pull = Regex("(?:pull|take|get|rip|extract|grab|save|give)(?: me)?(?: just)?(?: the| an?)? (?:sound|audio|music|song|mp ?3)(?: file)? (?:out |off )?(?:of|from) $OBJ$END")
        private val turn = Regex("(?:turn|convert|change|make) $OBJ (?:in)?to (?:an? |just )?(?:the )?(?:mp ?3|audio|sound|song)(?: file)?$END")
        private val words = Regex("(?:transcribe|(?:write|type)(?: down| out| up)?) (?:(?:what|everything)(?: (?:i|we|they|he|she|was|is|s|being|that|gets))* (?:said|say|saying|says) (?:in|on) |the words (?:in|of|from|on) )?$OBJ$END")

        private fun of(w: String) = when { "screen" in w -> MakeOf.Screen; w in setOf("video", "clip", "movie") -> MakeOf.Video; w in setOf("photo", "picture", "pic", "selfie") -> MakeOf.Photo; else -> MakeOf.Voice }
        private val named = Regex("(?<![a-z])(?=(?:the|that|this|my|last|latest|newest|recent) )$OBJ(?![a-z])")
        /** Which of your files a sentence is about, and the sentence with "it" in its place. */
        internal fun thing(t: String): Pair<MakeOf, String>? = named.find(t)?.let { m -> of(m.groupValues[1]) to t.replaceRange(m.range, "it") }

        /** [t] is what was said without its politeness, in small letters. Only a sentence that names one of your files counts. */
        fun parse(t: String): Make? {
            fit.matchEntire(t)?.let { m -> val o = of(m.groupValues[1]); val mb = m.groupValues[3].toIntOrNull()
                return when { o == MakeOf.Voice -> null; o == MakeOf.Photo -> Make(MakeDo.Smaller, o); mb != null -> if (mb in 1..4000) Make(MakeDo.Fit(mb), o) else null; m.groupValues[2] == "discord" -> Make(MakeDo.Fit(10, "Discord"), o); else -> Make(MakeDo.Fit(25, "email"), o) } }
            (smaller.matchEntire(t) ?: shrink.matchEntire(t))?.let { m -> return of(m.groupValues[1]).takeIf { it != MakeOf.Voice }?.let { Make(MakeDo.Smaller, it) } }
            (pull.matchEntire(t) ?: turn.matchEntire(t))?.let { m -> return of(m.groupValues[1]).takeIf { it != MakeOf.Photo }?.let { Make(MakeDo.Sound, it) } }
            words.matchEntire(t)?.let { m -> return of(m.groupValues[1]).takeIf { it != MakeOf.Photo }?.let { Make(MakeDo.Words, it) } }
            return null
        }
    }
}

/** What came of it, in words that are only ever about what really happened. Pure, so it is tested. */
object MakeTalk {
    /** The room a file has: Discord and mail count in 1024s; the encoder aims a little under. */
    fun limit(f: MakeDo.Fit) = f.mb * 1024L * 1024
    fun aim(f: MakeDo.Fit) = when { f.mb == 10 -> 9; f.mb >= 20 -> f.mb - f.mb / 10; else -> f.mb }.coerceAtLeast(1)

    fun size(b: Long): String { val m = b / 1024.0 / 1024; return when { m >= 100 -> "${Math.round(m)} MB"; m >= 1 -> String.format(java.util.Locale.US, "%.1f MB", m).replace(".0 ", " "); else -> "${(b / 1024).coerceAtLeast(1)} KB" } }

    /** [after] null: it was left as it was, because it was small already or would not get smaller. */
    fun done(m: Make, before: Long, after: Long?): String {
        val it = m.of.says; val now = after ?: before
        return when (val d = m.what) {
            is MakeDo.Fit -> { val to = d.place ?: "${d.mb} MB"
                when {
                    now > limit(d) -> if (after == null) "Your $it is ${size(before)} and wouldn't get smaller, so it won't fit $to." else "I got your $it down to ${size(now)}, but that's still over ${d.place?.let { p -> "$p's ${d.mb} MB" } ?: to}. A shorter clip would fit."
                    after == null -> "Your $it already fits $to. It's ${size(before)}."
                    d.place != null -> "Your $it fits $to now: ${size(now)}, from ${size(before)}."
                    else -> "Your $it is ${size(now)} now, from ${size(before)}."
                } }
            else -> if (after == null) "Your $it is as small as it'll get without looking bad. It's ${size(before)}." else "Your $it is ${size(now)} now, from ${size(before)}."
        }
    }
    fun words(m: Make, text: String): String = text.trim().replace(Regex("\\s+"), " ").let { t -> if (t.isEmpty()) "I didn't hear anyone talking in your ${m.of.says}." else "Here's your ${m.of.says} in words: \u201c${if (t.length > 110) t.take(110).substringBeforeLast(' ') + "\u2026" else t}\u201d" }
    fun ago(at: Long, now: Long): String { val min = (now - at) / 60_000; return when { min < 2 -> "from just now"; min < 60 -> "from $min minutes ago"; min < 120 -> "from an hour ago"; min < 24 * 60 -> "from ${min / 60} hours ago"; min < 48 * 60 -> "from yesterday"; else -> "from ${min / (24 * 60)} days ago" } }
}

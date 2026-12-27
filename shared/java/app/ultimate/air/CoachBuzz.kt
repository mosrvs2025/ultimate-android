package app.ultimate.air

/** What the watch feels during a set, so you needn't look at the phone: a tick for every rep, and four things worth knowing. The phone decides, the watch only plays it. Pure, on both. */
enum class CoachBuzz(val wave: LongArray) {
    Rep(longArrayOf(0, 35)), Ahead(longArrayOf(0, 60, 70, 60)), Behind(longArrayOf(0, 260)), Best(longArrayOf(0, 90, 70, 90, 70, 320)), Done(longArrayOf(0, 180, 100, 180));
    fun wire() = "coach:$name"
    companion object { fun read(text: String) = text.removePrefix("coach:").takeIf { it != text }?.let { n -> entries.firstOrNull { it.name == n } } }
}

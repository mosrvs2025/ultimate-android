package app.ultimate.glance

/** What the phone tells the watch when it asks who needs you: how many matter, how many can wait, and the names. Shared by both, so they always agree. */
data class Glance(val matter: Int, val rest: Int, val names: List<String>) {
    fun pack() = "glance:$matter:$rest" + names.take(3).joinToString("") { "\n" + it.replace('\n', ' ').take(30) }

    /** Felt on the wrist: one short tap for each, five at most and then a long one for "and more". One long soft one means nothing needs you. */
    fun buzz(): LongArray = if (matter == 0) longArrayOf(0, 260) else {
        val taps = matter.coerceAtMost(5)
        LongArray(taps * 2 + if (matter > 5) 2 else 0) { i -> if (i % 2 == 0) (if (i == 0) 0 else 190) else if (i / 2 >= taps) 320 else 65 }
    }

    companion object {
        const val ASK = "glance:ask"
        /** The phone may not see notifications, so it can't say. Never shown as "nothing". */
        const val OFF = "glance:off"
        fun read(t: String): Glance? {
            val m = Regex("^glance:(\\d{1,4}):(\\d{1,4})$").find(t.substringBefore('\n')) ?: return null
            return Glance(m.groupValues[1].toInt(), m.groupValues[2].toInt(), t.split('\n').drop(1).filter { it.isNotBlank() }.take(3))
        }
    }
}

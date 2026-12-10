package app.ultimate.mesh

/** Small rules behind the device remote (the card for each of your other devices on the Mesh screen). */
object RemoteMath {
    /** How long a button you just tapped trusts your tap over what the other device last reported (its report takes a moment to arrive). */
    const val TRUST_TAP_MS = 6_000L
    /** How often one device may ask another to start its camera. */
    const val ASK_EVERY_MS = 20_000L

    /** Whether to show the flashlight lit: what you just asked for, for a few seconds, then what the device itself says. */
    fun torchLit(reported: Boolean, tapped: Pair<Boolean, Long>?, now: Long): Boolean =
        if (tapped != null && now - tapped.second in 0 until TRUST_TAP_MS) tapped.first else reported

    /** Remembers when each device last asked, and says whether a new ask should be shown (so asking can't be used to spam a phone). */
    class AskLimiter(private val everyMs: Long = ASK_EVERY_MS) {
        private val last = HashMap<String, Long>()
        @Synchronized fun allow(from: String, now: Long): Boolean {
            val prev = last[from]
            if (prev != null && now - prev < everyMs) return false
            last[from] = now
            if (last.size > 64) last.entries.removeIf { now - it.value > everyMs }
            return true
        }
    }

    /** The clipboard text to send, trimmed and capped like any text fling; null when there is nothing worth sending. */
    fun clip(text: CharSequence?): String? = text?.toString()?.trim()?.take(4_000)?.takeIf { it.isNotEmpty() }
}

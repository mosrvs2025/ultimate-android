package app.ultimate.orb

/** One thing at a time: what comes up by itself while he is saying something, or while you talk with him, waits its turn. Pure. */
class InTurn(private val keepMs: Long = 5 * 60_000) {
    private class Kept(val t: Thought, val forMs: Long, val at: Long)
    private val line = ArrayList<Kept>()
    val size get() = line.size

    /** Whether [next] has to wait. [answer]: it is what he says back to your tap, so it comes at once. */
    fun waits(now: Thought?, next: Thought, talking: Boolean, answer: Boolean): Boolean = when {
        answer || light(next) || AT_ONCE.any { next.key.startsWith(it) } -> false
        talking -> true
        now == null || light(now) -> false
        else -> now.key.removeSuffix(":ok") != next.key.removeSuffix(":ok")
    }
    fun add(t: Thought, forMs: Long, at: Long) { line.removeAll { it.t.key == t.key }; line += Kept(t, forMs, at) }
    /** The next one, if there is one worth saying still. A reminder never gets lost. */
    fun next(at: Long): Pair<Thought, Long>? {
        line.removeAll { at - it.at > keepMs && it.t.kind != ThoughtKind.Reminder }
        val k = line.firstOrNull { it.t.kind == ThoughtKind.Reminder } ?: line.firstOrNull() ?: return null; line.remove(k); return k.t to k.forMs
    }
    fun drop(prefix: String) { line.removeAll { it.t.key.startsWith(prefix) } }
    private fun light(t: Thought) = t.kind == ThoughtKind.Play || t.kind == ThoughtKind.Vibe
    private companion object { val AT_ONCE = listOf("woke:", "park:", "away:", "game:") }
}

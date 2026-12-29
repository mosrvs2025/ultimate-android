package app.ultimate.air

/** A page for the journal, said on the watch. Its moment is also its number, so the phone writes it once however often it is sent. Pure, on both. */
object PageWire {
    private const val SAY = "page:"; private const val KEPT = "page-kept:"
    const val MOST = 4_000
    fun write(at: Long, words: String) = SAY + at + ":" + words.trim().take(MOST)
    fun read(t: String): Pair<Long, String>? { val p = t.removePrefix(SAY).takeIf { it != t } ?: return null; val at = p.substringBefore(':').toLongOrNull()?.takeIf { it > 0 } ?: return null; val w = p.substringAfter(':', "").trim(); return if (w.isEmpty()) null else at to w }
    fun kept(at: Long) = KEPT + at
    fun readKept(t: String): Long? = t.removePrefix(KEPT).takeIf { it != t }?.toLongOrNull()
}

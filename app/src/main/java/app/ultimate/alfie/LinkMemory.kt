package app.ultimate.alfie

import android.content.Context
import android.os.SystemClock
import app.ultimate.orb.Fresh
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What goes with what in your days, and what you told him isn't so. Links are worked out when asked for; only the ones you crossed out are kept, on this phone, and your days when you ask for that ([DayBook]). */
internal object LinkMemory {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("links", Context.MODE_PRIVATE)
    fun wrong(c: Context): Set<String> = prefs(c).getStringSet("wrong", emptySet()).orEmpty().toSet()
    fun cross(c: Context, l: Link, out: Boolean = true) { prefs(c).edit().putStringSet("wrong", if (out) wrong(c) + l.key else wrong(c) - l.key).apply() }
    fun forgive(c: Context) { prefs(c).edit().remove("wrong").apply() }

    @Volatile private var last: Pair<Link, Long>? = null
    /** Answers a why, or takes back the last one when you say it is wrong. Null: it is neither, or your days don't say. Needs no brain. */
    suspend fun tell(c: Context, said: String): Pair<String, List<Note>>? = withContext(Dispatchers.Default) {
        last?.takeIf { SystemClock.elapsedRealtime() - it.second < 120_000 && Why.denies(said) }?.let { (l, _) -> last = null; cross(c, l); return@withContext "Okay, I won't blame ${l.cause} for ${l.effect} again. What do you think it was?" to emptyList() }
        if (Why.of(said) == null) return@withContext null
        val b = Why.answer(said, DaysReader.untilNow(c), LocalDate.now(), wrong(c)) ?: return@withContext null
        last = b.blamed to SystemClock.elapsedRealtime(); Fresh.did(c, "why"); b.words to listOf(b.from)
    }

    /** Everything that goes together, and from how many days. */
    suspend fun all(c: Context): Pair<List<Link>, Int> = withContext(Dispatchers.Default) { val d = DaysReader.long(c); Links.all(Links.Web(d, wrong(c))) to d.size }
}

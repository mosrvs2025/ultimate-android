package app.ultimate.orb

import android.content.Context
import app.ultimate.launcher.NowReader

/** Offering to record a walk your watch noticed: he asks, instead of a card on home, whenever he is out. */
object WalkAsk {
    /** Not again for two hours, so a day on your feet isn't a day of questions; six after "Not now". */
    const val GAP = 2 * 3_600_000L
    const val AFTER_NO = 6 * 3_600_000L
    fun may(now: Long, askedAt: Long, noAt: Long) = now - askedAt >= GAP && now - noAt >= AFTER_NO

    fun ask(kind: String, now: Long) = Thought(ThoughtKind.Walk, "walk:$now", if (kind == "running") "You're running! Want me to record it?" else "Looks like you're walking. Want me to record it?",
        listOf(Choice("Record it", ThoughtDo.Walk, "go"), Choice("Not now", ThoughtDo.Walk, "no")), Mood.Happy)
    fun starting() = Thought(ThoughtKind.Walk, "walk:starting", "On it! Starting…", mood = Mood.Working)
    fun started() = Thought(ThoughtKind.Walk, "walk:on", "I'm recording this. Off you go!", listOf(Choice("See it", ThoughtDo.Walk, "open"), Choice("Stop", ThoughtDo.Walk, "stop")), Mood.Happy)
    fun failed(why: String) = Thought(ThoughtKind.Walk, "walk:failed", "I couldn't start recording" + (if (why.isBlank()) "." else ": ${why.trimEnd('.')}."), listOf(Choice("Open Movement", ThoughtDo.Walk, "open"), Choice("Okay", ThoughtDo.Close)), Mood.Puzzled)
    fun saved() = Thought(ThoughtKind.Walk, "walk:saved", "Saved! Want to see how it went?", listOf(Choice("See it", ThoughtDo.Walk, "open"), Choice("Later", ThoughtDo.Close)), Mood.Happy)
    fun short() = Thought(ThoughtKind.Walk, "walk:short", "That was under 15 seconds, so I didn't keep it.", mood = Mood.Calm)

    private fun prefs(c: Context) = c.getSharedPreferences("walkask", Context.MODE_PRIVATE)
    fun asked(c: Context, now: Long) = prefs(c).edit().putLong("asked", now).apply()
    fun no(c: Context, now: Long) = prefs(c).edit().putLong("no", now).apply()
    /** He looks after this: he is out, may speak up, and you haven't waved this kind of thing away. */
    fun his(c: Context) = OrbService.out(c) && ThoughtStore.chatty(c) != Chatty.Quiet && (ThoughtStore.memory(c).rest[ThoughtKind.Walk] ?: 0L) < System.currentTimeMillis()
    /** The same switch as the watch's own offer, in Movement. */
    private fun wanted(c: Context) = c.getSharedPreferences("movement", Context.MODE_PRIVATE).getBoolean("offer_from_watch", true)
    fun due(c: Context, now: Long) = his(c) && wanted(c) && NowReader.canRecord(c) && !NowReader.recording(c) && prefs(c).let { may(now, it.getLong("asked", 0), it.getLong("no", 0)) }
}

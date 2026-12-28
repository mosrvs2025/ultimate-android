package app.ultimate.orb

/** What he says once he is awake: that he was asleep, one thing worth knowing if there is one, and what he can do for you. Pure. */
internal object WakeTalk {
    /** How long after one waking the next one is "again". */
    const val AGAIN = 10 * 60_000L
    /** Landing somewhere he was thrown, or only moved, stroked or put down. */
    fun how(p: Play, sinceLast: Long?): Play = when { sinceLast != null && sinceLast < AGAIN -> Play.WokenAgain; p == Play.Woken || p == Play.Petted -> Play.Woken; else -> Play.ThrownAwake }

    /** The one thing that matters most right now, or null. Only what the phone really knows. */
    fun news(f: DayFacts?, waiting: Int): String? {
        val next = f?.let { d -> listOfNotNull(d.event, d.firstToday).filter { it.at in d.now..d.now + 3 * 3_600_000L }.minByOrNull { it.at } }
        return when {
            next != null -> "Since I'm up: ${next.title} at ${next.time}."
            f?.battery != null && f.battery <= 20 && !f.charging -> "Also, we're down to ${f.battery}%."
            waiting > 0 -> if (waiting == 1) "One thing came in while I was out." else "$waiting things came in while I was out."
            else -> null
        }
    }
    fun thought(line: String, news: String?, waiting: Int, talks: Boolean, key: String) = Thought(ThoughtKind.Play, key, listOfNotNull(line, news).joinToString(" "),
        listOfNotNull(Choice("Talk", ThoughtDo.Talk).takeIf { talks }, Choice("What came in", ThoughtDo.News).takeIf { waiting > 0 }, Choice("Go back to sleep", ThoughtDo.Nap)), Mood.Whoa)
}

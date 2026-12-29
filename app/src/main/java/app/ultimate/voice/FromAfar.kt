package app.ultimate.voice

import app.ultimate.make.ChainEnd

/** What he does for you when you ask on your wrist. Pure. */
object FromAfar {
    fun fits(s: Say): Boolean = when (s) {
        is Say.Question, is Say.Note, is Say.Remind, Say.Reminders, is Say.Tell, is Say.Fact, is Say.Media, is Say.Volume, Say.News, is Say.Space -> true
        // Made on the phone while it stays in your pocket. Sending needs a tap there, so that is asked for there.
        is Say.Do -> true
        is Say.Steps -> s.chain.end.let { it == null || it == ChainEnd.Copy || it == ChainEnd.Journal || it == ChainEnd.Note }
        else -> false
    }

    /** As much as a watch shows: whole sentences when they fit. */
    fun short(title: String, detail: String, most: Int = 230): String {
        val all = listOf(title, detail).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"); if (all.length <= most) return all
        val cut = all.take(most); val end = Regex("[.!?](?=\\s)").findAll(cut).lastOrNull()?.range?.last
        return if (end != null && end > most / 3) cut.take(end + 1) else cut.substringBeforeLast(' ').trimEnd(',', ';', ':') + "\u2026"
    }
}

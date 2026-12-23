package app.ultimate.homebase.ears

import java.time.LocalDate
import java.time.ZonedDateTime

enum class Cue { HEY_ALFIE, ALARM_LIKE, GLASS, DOORBELL, KNOCK, DOG, CRY, WATER, BEEP }

/** Starting hypotheses only. Use one score per cue per model hop. */
data class Gate(val threshold: Float, val hits: Int, val maxStepMs: Long,
                val mergeMs: Long, val cooldownMs: Long) {
    init {
        require(threshold in 0f..1f && hits > 0 && maxStepMs > 0)
        require(mergeMs >= 0 && cooldownMs >= mergeMs)
    }

    companion object {
        fun initial(cue: Cue) = when (cue) {
            Cue.HEY_ALFIE -> Gate(.87f, 2, 160, 800, 2500)
            Cue.GLASS, Cue.KNOCK, Cue.BEEP -> Gate(.8f, 1, 650, 1800, 5000)
            Cue.WATER -> Gate(.55f, 5, 650, 4000, 60000)
            else -> Gate(.6f, 2, 650, 2500, 15000)
        }
    }
}

data class QuietHours(val startMinute: Int, val endMinute: Int) {
    init { require(startMinute in 0..1439 && endMinute in 0..1439) }
    fun contains(minute: Int): Boolean {
        require(minute in 0..1439)
        return if (startMinute <= endMinute) minute in startMinute until endMinute
        else minute >= startMinute || minute < endMinute
    }
}

/** Replace the prior event for this cue on an extension. Only a new event can request a cue. */
data class EarEvent(val cue: Cue, val confirmed: ZonedDateTime, val last: ZonedDateTime,
                    val peak: Float, val observations: Int)
data class Change(val event: EarEvent, val extension: Boolean, val mayNotify: Boolean)

/** Single producer. Discard the instance on microphone stop or elapsed-clock reset.
 * No history, audio, transcript or speaker identity is needed. */
class EarEvents(private val quiet: QuietHours? = null,
                private val gateFor: (Cue) -> Gate = Gate.Companion::initial) {
    private class State(val gate: Gate) {
        var previous = -1L
        var streak = 0
        var peak = 0f
        var lastHit = -1L
        var notified = -1L
        var active: EarEvent? = null
    }

    private val states = mutableMapOf<Cue, State>()

    fun accept(cue: Cue, score: Float, elapsedMs: Long, local: ZonedDateTime): Change? {
        val s = states.getOrPut(cue) { State(gateFor(cue)) }
        if (elapsedMs <= s.previous) return null
        val g = s.gate
        val gap = elapsedMs - s.previous
        s.previous = elapsedMs
        val high = score in g.threshold..1f
        if (!high || gap > g.maxStepMs) {
            s.streak = 0
            s.peak = 0f
        }
        if (!high) return null

        val old = s.active
        if (old != null && elapsedMs - s.lastHit <= g.mergeMs) {
            val updated = old.copy(last = local, peak = maxOf(old.peak,score), observations = old.observations+1)
            s.active = updated
            s.lastHit = elapsedMs
            return Change(updated, extension = true, mayNotify = false)
        }
        s.peak = maxOf(s.peak, score)
        if (++s.streak < g.hits) return null
        val event = EarEvent(cue,local,local,s.peak,s.streak)
        s.streak = 0
        s.peak = 0f
        s.active = event
        s.lastHit = elapsedMs
        val allowed = quiet?.contains(local.hour*60 + local.minute) != true &&
            (s.notified < 0 || elapsedMs - s.notified >= g.cooldownMs)
        if (allowed) s.notified = elapsedMs
        return Change(event, extension = false, mayNotify = allowed)
    }
}

data class Noticed(val cue: Cue, val count: Int, val latest: ZonedDateTime)

/** Consume changes once, in arrival order. A continuing event belongs to its confirmation day. */
fun noticedToday(day: LocalDate, changes: Iterable<Change>): List<Noticed> =
    changes.filter { !it.extension && it.event.confirmed.toLocalDate() == day }
        .groupBy { it.event.cue }
        .map { (cue, rows) -> Noticed(cue, rows.size, rows.last().event.confirmed) }
        .sortedByDescending { it.latest }

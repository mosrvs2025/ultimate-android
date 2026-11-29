package app.ultimate.identities

import app.ultimate.core.Senses
import app.ultimate.core.Signal
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure mapper from [IdentityTransition] to senses-bus [Signal]s.
 *
 * Emits enter/leave semantics consistent with Rules' Sensed trigger and undo-when-it-ends:
 *  - Leaving a non-Unknown identity emits `identity:left_<slug>` (e.g. `identity:left_home`).
 *  - Entering any identity emits `identity:<slug>` (e.g. `identity:home`, `identity:car`,
 *    `identity:sleeping`, `identity:kitchen_at_night`, or `identity:unknown`).
 *  - Never attaches raw SSIDs, MACs or coordinates in [Signal.data].
 */
object IdentityBusPublisher {
    const val SOURCE = "identity"

    fun signalsFor(transition: IdentityTransition): List<Signal> {
        val out = ArrayList<Signal>(2)
        val prev = transition.previous
        val next = transition.current

        if (prev.kind != IdentityKind.Unknown) {
            out += Signal(
                source = SOURCE,
                kind = "left_${prev.slug}",
                label = "Left ${prev.label}",
                data = mapOf(
                    "identity" to prev.slug,
                    "label" to prev.label,
                    "phase" to "leave",
                ),
                at = transition.atMs,
            )
        }

        val pct = (transition.decision.confidence * 100.0).roundToInt().coerceIn(0, 100)
        val enterLabel = if (next.kind == IdentityKind.Unknown) {
            "Identity unknown"
        } else {
            "${next.label} ($pct%)"
        }
        out += Signal(
            source = SOURCE,
            kind = next.slug,
            label = enterLabel,
            data = mapOf(
                "identity" to next.slug,
                "label" to next.label,
                "confidence" to String.format(Locale.US, "%.2f", transition.decision.confidence),
                "phase" to "enter",
            ),
            at = transition.atMs,
        )
        return out
    }

    /** Publishes every transition signal onto [senses] and returns the published signals. */
    fun publish(senses: Senses, transition: IdentityTransition): List<Signal> {
        val signals = signalsFor(transition)
        signals.forEach(senses::publish)
        return signals
    }
}

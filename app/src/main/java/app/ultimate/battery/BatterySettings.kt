package app.ultimate.battery

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.ultimate.tune.IntentCandidate
import app.ultimate.tune.TuneIntents
import app.ultimate.tune.TuneTarget

/**
 * Opens Android's battery screens from places outside Tune (the Home battery card). It only opens pages for you to look at
 * or decide on; it never writes a setting and never asks to ignore battery optimisation.
 */
object BatterySettings {
    /** Tries each candidate in order and stops at the first one that launches; returns it, or null if none did. */
    fun launchFirst(candidates: List<IntentCandidate>, launch: (IntentCandidate) -> Boolean): IntentCandidate? = candidates.firstOrNull(launch)

    private fun intent(c: IntentCandidate) = Intent(c.action).apply {
        c.dataUri?.let { data = Uri.parse(it) }
        c.extras.forEach { (k, v) -> putExtra(k, v) }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun open(context: Context, target: TuneTarget): IntentCandidate? = launchFirst(TuneIntents.candidates(target)) { c ->
        try { context.startActivity(intent(c)); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    }

    /** Android's own battery usage screen (or the nearest page this phone has). */
    fun openBatteryUsage(context: Context) = open(context, TuneTarget.BatteryUsage)
}

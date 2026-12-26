package app.ultimate.echo

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import app.ultimate.orb.Fresh
import app.ultimate.rules.Rule
import app.ultimate.rules.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * What your hand does while Echo runs: turns the volume or the brightness, or plays notes. It lives with the tool and not with its screen, so
 * the dial can go on working in another app when you ask for that. The notification with Stop is there the whole time.
 */
class EchoHands(context: Context, private val sonar: SonarEngine) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs = app.getSharedPreferences("echo_hands", Context.MODE_PRIVATE)
    private val works = HandWorks(app); private val voice = AirVoice(scope)
    val job = MutableStateFlow(HandJob.entries.firstOrNull { it.name == prefs.getString("job", null) } ?: HandJob.See)
    val dial = MutableStateFlow(AirDial.State()); val note = MutableStateFlow<Int?>(null)
    /** Keep the dial working after leaving Echo. Never remembered: each time is a choice of its own. */
    val stay = MutableStateFlow(false)
    private var turn = AirDial(least = HandWorks.least(job.value)); private var lastHand = 0L

    init { scope.launch { sonar.state.collect { s -> runCatching { hear(s) } } } }

    fun canLight() = works.canLight()
    fun pick(j: HandJob) { prefs.edit().putString("job", j.name).apply(); stay.value = false; voice.stop(); note.value = null; turn = AirDial(least = HandWorks.least(j)); dial.value = AirDial.State(); job.value = j }

    private fun hear(s: SonarState) {
        if (s is SonarState.Off || s is SonarState.Failed) { voice.stop(); note.value = null; turn.reset(); dial.value = AirDial.State(); stay.value = false; sonar.busy = false; lastHand = 0L; return }
        val f = (s as? SonarState.Running)?.frame ?: return
        val now = System.currentTimeMillis(); val d = if (f.phoneMoving || f.fix.interference) Double.NaN else f.fix.rangeM
        if (!d.isNaN() || lastHand == 0L) lastHand = now
        when (val j = job.value) {
            HandJob.See -> sonar.busy = false
            HandJob.Play -> { sonar.busy = true; voice.start(); val n = AirNotes.at(d, note.value)
                // A gap of a frame or two isn't the hand leaving.
                if (n != null) { voice.hz = AirNotes.hz(n); voice.loud = 1f; note.value = n } else if (now - lastHand > 220) { voice.loud = 0f; note.value = null } }
            HandJob.Volume, HandJob.Light -> {
                val was = turn.state
                val st = turn.feed(d, now, works.read(j)); sonar.busy = st.phase != AirDial.Phase.Idle
                if (st.phase == AirDial.Phase.Held || was.phase == AirDial.Phase.Held) if (st.level != was.level || st.phase != was.phase) works.set(j, st.level)
                // Felt when it takes hold and when it lets go, and at no other time: a buzz shakes the very thing that is listening.
                if (st.phase != was.phase && (st.phase == AirDial.Phase.Held || was.phase == AirDial.Phase.Held)) buzz()
                if (st.phase == AirDial.Phase.Set && was.phase != st.phase) Fresh.did(app, "airdial")
                dial.value = st
            }
        }
        // Left on in another app and forgotten: it ends by itself.
        if (stay.value && now - lastHand > FORGOTTEN) sonar.stop()
    }

    private fun buzz() { sonar.buzzing(); runCatching { app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) } }

    companion object {
        const val FORGOTTEN = 20 * 60_000L
        /** Whether a rule that is on listens to Echo itself. A rule about your watch or a place is no reason to keep the microphone open. */
        fun needed(rules: List<Rule>) = rules.any { it.enabled && it.trigger.type == TriggerType.Sensed && it.trigger.contains.startsWith("echo:") }
    }
}

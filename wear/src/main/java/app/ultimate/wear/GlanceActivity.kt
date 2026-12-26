package app.ultimate.wear

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import app.ultimate.glance.Glance

/** What the phone said, or that it hasn't, or couldn't. */
sealed interface GlanceState { data object Asking : GlanceState; data class Told(val g: Glance) : GlanceState; data object Off : GlanceState; data object Lost : GlanceState }

/**
 * Who needs me? Opening it is the asking, and it has its own icon, so a watch button can open it. You feel the number before you see it: one tap for
 * each, or one long soft one when nothing needs you.
 */
class GlanceActivity : ComponentActivity() {
    private val state = mutableStateOf<GlanceState>(GlanceState.Asking); private val main = Handler(Looper.getMainLooper()); private var stop: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val link = PhoneLink(this)
        stop = link.listen { t -> if (state.value == GlanceState.Asking) { if (t == Glance.OFF) told(GlanceState.Off) else Glance.read(t)?.let { told(GlanceState.Told(it)) } } }
        link.send(Glance.ASK) { ok -> if (!ok) told(GlanceState.Lost) }
        main.postDelayed({ told(GlanceState.Lost) }, 9_000)
        setContent { WatchPage(0.15f) { GlanceFace(state.value) } }
    }
    private fun told(s: GlanceState) {
        if (state.value != GlanceState.Asking || isFinishing) return
        state.value = s; main.removeCallbacksAndMessages(null); main.postDelayed({ finish() }, 12_000)
        if (s is GlanceState.Told) runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(s.g.buzz(), -1)) }
    }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); stop?.invoke(); super.onDestroy() }
}

@Composable
internal fun GlanceFace(s: GlanceState) {
    Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        AlfieEyes(Modifier.size(44.dp))
        @Composable fun say(t: String, big: Boolean = false) = Text(t, fontSize = if (big) 20.sp else 14.sp, fontWeight = if (big) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = if (big) 2 else 4, overflow = TextOverflow.Ellipsis)
        when (s) {
            GlanceState.Asking -> say("Asking your phone…")
            GlanceState.Lost -> say("Your phone didn't answer")
            GlanceState.Off -> say("Your phone can't see notifications. Open Inbox in Ultimate+ there and allow it")
            is GlanceState.Told -> {
                if (s.g.matter == 0) say("Nothing needs you", true) else { Text("${s.g.matter}", fontSize = 44.sp, fontWeight = FontWeight.Bold); s.g.names.forEach { say(it) } }
                if (s.g.rest > 0) Text(if (s.g.rest == 1) "1 other can wait" else "${s.g.rest} others can wait", fontSize = 12.sp, color = MaterialTheme.colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

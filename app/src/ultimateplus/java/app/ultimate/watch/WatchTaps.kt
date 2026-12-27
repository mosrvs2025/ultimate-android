package app.ultimate.watch

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.air.AirActions
import app.ultimate.air.Finger
import app.ultimate.air.PhoneActions
import app.ultimate.air.TapModel
import app.ultimate.air.TapWire
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.Signal
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * The phone's end of finger taps. The watch works out the finger by itself and says only its name; what it does is chosen here, behind the same
 * "Watch controls the phone" switch as every other wrist gesture. What was taught is numbers about knocks, kept on both and nowhere else.
 */
object WatchTaps {
    val on = MutableStateFlow(false)
    /** The page is open on the watch. */
    val open = MutableStateFlow(false)
    val model = MutableStateFlow<TapModel?>(null)
    val last = MutableStateFlow<Finger?>(null)
    /** The lesson, while there is one. Called on the main thread. */
    @Volatile var ear: ((TapWire.Felt) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private fun prefs(c: Context) = c.getSharedPreferences("watch_link", Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.filesDir, "taps.txt")
    private val DEFAULTS = mapOf(Finger.Index to "playpause", Finger.Middle to "next", Finger.Ring to "previous")
    fun load(c: Context) { on.value = prefs(c).getBoolean("taps", false); if (model.value == null) model.value = runCatching { TapWire.readModel(file(c).readText()) }.getOrNull()?.takeIf { it.fingers.isNotEmpty() } }
    fun action(c: Context, f: Finger) = (DEFAULTS[f] ?: "none").let { prefs(c).getString("t.${f.label}", it) ?: it }
    fun setAction(c: Context, f: Finger, action: String) = prefs(c).edit().putString("t.${f.label}", action).apply()
    /** Keeps it here and gives it to the watch. Null forgets it on both. */
    fun keep(c: Context, m: TapModel?) { val t = TapWire.model(m ?: TapModel(emptyList())); runCatching { if (m == null) file(c).delete() else file(c).writeText(t) }; model.value = m; WatchLink.sendToWatch(c, t) }

    fun receive(app: UltimateApp, text: String, send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }, act: (String) -> Unit = { a -> main.post { PhoneActions.perform(app, a) { app.shell.showHome() } } }): Boolean {
        if (!text.startsWith("taps:")) return false
        TapWire.readKnock(text)?.let { k -> open.value = true; main.post { ear?.invoke(k) }; return true }
        when (text) { TapWire.OPEN -> open.value = true; TapWire.CLOSE -> open.value = false; TapWire.ON, TapWire.OFF -> { on.value = text == TapWire.ON; prefs(app).edit().putBoolean("taps", on.value).apply() } }
        val f = TapWire.readDid(text) ?: return true
        if (!WatchLink.enabled(app)) { send(TapWire.LOCKED); return true }
        last.value = f; app.senses.publish(Signal("watch", f.label, "You tapped your ${f.words.lowercase()} twice"))
        val a = action(app, f); if (a != "none") act(a); send(TapWire.DONE); return true
    }
}

@Composable
internal fun TapsCard(enabled: Boolean, onTeach: () -> Unit) {
    val c = LocalContext.current; LaunchedEffect(Unit) { WatchTaps.load(c) }
    val on by WatchTaps.on.collectAsStateWithLifecycle(); val model by WatchTaps.model.collectAsStateWithLifecycle(); val last by WatchTaps.last.collectAsStateWithLifecycle(); var sure by remember { mutableStateOf(false) }
    GlassCard(title = "Finger taps", live = on && enabled && model != null, accent = Liquid.teal) {
        val m = model
        Text(if (m == null) "Tap a table with one finger, twice, and your phone does something. Your camera teaches your watch what each finger feels like. It takes about three minutes." else "Lift your wrist so the watch lights up, then tap the same finger twice.", style = MaterialTheme.typography.bodyMedium)
        if (m != null) {
            Text(when { !on -> "Now turn on Finger taps on your watch: Ultimate+, Magic."; !enabled -> "Turn on the switch at the top of this page, so your watch may control the phone."; last != null -> "Last: ${last!!.words}"; else -> "Ready." }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            m.fingers.forEach { f -> var menu by remember { mutableStateOf(false) }; var act by remember { mutableStateOf(WatchTaps.action(c, f)) }
                Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.words, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text(AirActions.CHOICES.firstOrNull { it.first == act }?.second ?: "Nothing", color = MaterialTheme.colorScheme.primary)
                    DropdownMenu(menu, { menu = false }) { AirActions.CHOICES.forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { act = k; WatchTaps.setAction(c, f, k); menu = false }) } }
                } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onTeach) { Text(if (m == null) "Teach my watch" else "Teach it more") }
            if (m != null) TextButton({ if (sure) { WatchTaps.keep(c, null); sure = false } else sure = true }) { Text(if (sure) "Tap again to forget it" else "Forget it") }
        }
    }
}

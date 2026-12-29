package app.ultimate.wear

import android.content.Context
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import app.ultimate.air.Drain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything of this app that goes on after you close it, the thirstiest first, and what each one uses. */
internal enum class Runs(val label: String, val uses: String, val key: String) {
    Taps("Finger taps", "Motion at full speed while the watch is lit", "taps"), Wand("Magic wand", "Motion while the watch is lit", "wand"), Wave("Wave at Alfie", "Motion while your phone is lit", "wave_hi"),
    Near("How close you are", "Bluetooth, all the time", "beacon"), Heart("Heart rate", "The sensor, 25 seconds in 5 minutes", "share_heart"), Walking("Walking", "The step counter, very little", "share_walking");
    fun on(c: Context) = Wrist.prefs(c).getBoolean(key, false)
    fun set(c: Context, on: Boolean) { DrainLog.note(c); when (this) { Taps -> TapsService.set(c, on); Wand -> WandService.set(c, on); Wave -> WaveService.set(c, on)
        else -> { Wrist.prefs(c).edit().putBoolean(key, on).apply(); Share.follow(c) } }; DrainLog.note(c) }
}

class BatteryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { WatchPage(0.8f) {
        val c = LocalContext.current; var on by remember { mutableStateOf(Runs.entries.filter { it.on(c) }.toSet()) }; val had = remember { on }
        val level = remember { c.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 } }
        val seen by produceState<Drain.Seen?>(null) { value = withContext(Dispatchers.IO) { DrainLog.note(c)?.let(Drain::seen) } }
        BatteryList(level, had, on, seen, { r, want -> r.set(c, want); on = if (want) on + r else on - r }) { on.forEach { it.set(c, false) }; on = emptySet() }
    } } }
}

/** [had]: what ran when you came in. It stays on the list, so a switch can go back on. */
@androidx.compose.runtime.Composable
internal fun BatteryList(level: Int?, had: Set<Runs>, on: Set<Runs>, seen: Drain.Seen?, onSet: (Runs, Boolean) -> Unit, onNone: () -> Unit) {
    ScalingLazyColumn(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(level?.let { "Battery $it%" } ?: "Battery", Modifier.padding(top = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        item { Text(seen?.all?.let { "About ${Drain.rate(it.perHour)} an hour lately" } ?: "How fast it goes shows here after a day or so.", Modifier.padding(horizontal = 18.dp), fontSize = 13.sp, textAlign = TextAlign.Center, color = Color(0xFFDDE6FF)) }
        item { Text(if (on.isEmpty()) "Nothing of Ultimate runs once you leave the app." else "These go on after you leave the app. The top one uses the most.", Modifier.padding(horizontal = 18.dp), fontSize = 13.sp, textAlign = TextAlign.Center, color = Color(0xFFB8C4E0)) }
        Runs.entries.filter { it in had }.forEach { r -> item { ToggleChip(r in on, { onSet(r, it) }, label = { Text(r.label) }, secondaryLabel = { Text(seen?.parts?.firstOrNull { it.name == r.label }?.let(Drain::words) ?: if (r in on) r.uses else "Off", maxLines = 2) }, toggleControl = { Switch(r in on) }, modifier = Modifier.fillMaxWidth(), colors = glassToggle()) } }
        if (on.size > 1) item { Chip(onClick = onNone, label = { Text("Turn all of it off") }, colors = glassChip(), modifier = Modifier.fillMaxWidth()) }
    }
}

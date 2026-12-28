package app.ultimate.watch

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import app.ultimate.air.PhoneActions
import app.ultimate.air.SpellBook
import app.ultimate.launcher.Whirls
import app.ultimate.air.WandSpells
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.Signal
import app.ultimate.mesh.MeshManager
import app.ultimate.orb.Fresh
import app.ultimate.orb.OrbService
import app.ultimate.room.RoomTrack
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The phone's end of the magic wand. The watch says which spell was cast; what it does is chosen here. Behind the same
 * "Watch controls the phone" switch as every other wrist gesture. With [near] on, the spell lands on whichever of your phones
 * the house map is sure you are standing at, if that phone accepts things from your devices.
 */
object WatchWand {
    val on = MutableStateFlow(false)
    /** The last thing the wand did, and when. */
    val last = MutableStateFlow<Pair<String, Long>?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("watch_link", Context.MODE_PRIVATE)
    fun load(c: Context) { on.value = prefs(c).getBoolean("wand", false) }
    fun action(c: Context, s: WandSpells.Spell) = prefs(c).getString("w.${s.key}", s.first) ?: s.first
    fun setAction(c: Context, s: WandSpells.Spell, action: String) = prefs(c).edit().putString("w.${s.key}", action).apply()
    fun near(c: Context) = prefs(c).getBoolean("wand_near", false)
    fun setNear(c: Context, on: Boolean) = prefs(c).edit().putBoolean("wand_near", on).apply()

    fun receive(app: UltimateApp, text: String, now: Long = System.currentTimeMillis(), send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }): Boolean {
        if (!text.startsWith("wand:")) return false
        if (text == SpellBook.ASK) { send(SpellBook.write(SpellBook.Book(WatchLink.enabled(app), WandSpells.ALL.associate { s -> val a = action(app, s); s.key to (AirActions.CHOICES.firstOrNull { it.first == a }?.second ?: "Nothing") }))); return true }
        val word = WandSpells.parse(text) ?: return true
        if (word == "on" || word == "off") { on.value = word == "on"; prefs(app).edit().putBoolean("wand", on.value).apply(); return true }
        if (!WatchLink.enabled(app)) { if (word != "faded") send("wand:locked"); return true }
        when (word) {
            // While you make your move there is time to work out which phone you are standing at.
            "awake" -> { OrbService.spell(app, null); if (near(app)) MeshManager.get(app).run { loadHouse(); keepYouFor(8_000) } }
            "faded" -> Unit
            else -> cast(app, WandSpells.of(word)!!, now, send)
        }
        return true
    }

    private fun cast(app: UltimateApp, s: WandSpells.Spell, now: Long, send: (String) -> Unit) {
        Fresh.did(app, "wand"); last.value = s.label to now
        app.senses.publish(Signal("watch", "wand_${s.key}", "You cast a spell: ${s.label.lowercase()}"))
        Whirls.cast(s.key)
        val action = action(app, s)
        val there = RoomTrack.pointed() ?: if (near(app)) MeshManager.get(app).standingAt() else null
        if (there != null) MeshManager.get(app).wand(there, action) { ok -> if (ok) send("wand:done") else here(app, action, send) } else here(app, action, send)
    }

    private fun here(app: UltimateApp, action: String, send: (String) -> Unit) { perform(app, action); send("wand:done") }

    /** Also how a spell cast at this phone from another one lands. */
    fun perform(app: UltimateApp, action: String) {
        Handler(Looper.getMainLooper()).post { OrbService.spell(app, action); if (action != "none") PhoneActions.perform(app, action) { app.shell.showHome() } }
    }
}

@Composable
internal fun WandCard(enabled: Boolean) {
    val c = LocalContext.current
    val on by WatchWand.on.collectAsStateWithLifecycle(); val last by WatchWand.last.collectAsStateWithLifecycle()
    val chosen = remember { mutableStateMapOf<String, String>().apply { WandSpells.ALL.forEach { put(it.key, WatchWand.action(c, it)) } } }
    var open by remember { mutableStateOf(false) }; var near by remember { mutableStateOf(WatchWand.near(c)) }
    GlassCard(title = "Magic wand", live = on && enabled, accent = Liquid.teal) {
        Text("Lift your wrist and twist it there, back and there again. It buzzes twice: your next move is the spell. Works with this screen off.", style = MaterialTheme.typography.bodyMedium)
        Text(when {
            !on -> "Turn on Magic wand on your watch: Ultimate+, Magic."
            !enabled -> "Turn on the switch at the top of this page, so your watch may control the phone."
            last != null -> "Last spell: ${last!!.first}"
            else -> "Ready."
        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)) {
            Text("Your spells", Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Text(if (open) "Hide" else "Show", color = MaterialTheme.colorScheme.primary)
        }
        if (open) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            WandSpells.ALL.forEach { s ->
                var menu by remember { mutableStateOf(false) }
                val act = chosen[s.key] ?: "none"
                Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(s.label, fontWeight = FontWeight.Medium); Text(s.how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(AirActions.CHOICES.firstOrNull { it.first == act }?.second ?: "Nothing", color = MaterialTheme.colorScheme.primary)
                    DropdownMenu(menu, { menu = false }) { AirActions.CHOICES.forEach { (k, name) -> DropdownMenuItem({ Text(name) }, { chosen[s.key] = k; WatchWand.setAction(c, s, k); menu = false }) } }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Cast at the phone I'm nearest", fontWeight = FontWeight.Medium)
                    Text("Needs a map of your devices in Octopus Mesh and the watch's proximity beacon. When it isn't sure, this phone answers.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(near, { near = it; WatchWand.setNear(c, it) })
            }
        }
    }
}

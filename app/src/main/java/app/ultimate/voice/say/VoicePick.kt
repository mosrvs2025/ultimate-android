package app.ultimate.voice.say

import app.ultimate.core.alive.LinearProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import app.ultimate.core.alive.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.voice.VoiceMouth

/** Choose how the helper sounds: a tap says hello in that voice and keeps it. Below it, the download that lets the voice say anything. */
@Composable
fun VoicePick(ink: Color, dim: Color, accent: Color, onAccent: Color, tile: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current; if (!remember { Spoken.has(context) }) return
    val mouth = remember { VoiceMouth.get(context) }; val talking by mouth.speaking.collectAsState()
    var on by remember { mutableStateOf(AlfieVoice.chosen(context)) }
    // Leaving the page doesn't leave it talking.
    DisposableEffect(Unit) { onDispose { if (mouth.speaking.value) mouth.hush() } }
    VoiceTiles(on, talking, ink, dim, accent, onAccent, tile, modifier, onPick = { v -> on = v; AlfieVoice.choose(context, v); mouth.hear(v) }) {
        if (on != AlfieVoice.Phone) { val model = remember { VoiceModel.get(context) }; val s by model.state.collectAsState(); val all by model.forAll.collectAsState(); ModelRow(s, all, on, ink, dim, accent, onAccent, tile, model::get, model::remove, model::setForAll) }
    }
}

@Composable
internal fun VoiceTiles(on: AlfieVoice, talking: Boolean, ink: Color, dim: Color, accent: Color, onAccent: Color, tile: Color, modifier: Modifier = Modifier, onPick: (AlfieVoice) -> Unit, below: @Composable () -> Unit = {}) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlfieVoice.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { v ->
                    val mine = v == on; val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 64.dp).clip(shape).background(tile).then(if (mine) Modifier.border(2.dp, accent, shape) else Modifier)
                            .clickable(role = Role.RadioButton, onClickLabel = "Hear and use this voice") { onPick(v) }.semantics { selected = mine; contentDescription = "${v.label}. ${v.blurb}" }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(if (mine) accent else accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Icon(if (mine && talking) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, null, tint = if (mine) onAccent else accent, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f)) { Text(v.label, color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium); Text(v.blurb, color = dim, fontSize = 12.sp, lineHeight = 16.sp) }
                    }
                }
            }
        }
        below()
    }

@Composable
internal fun ModelRow(s: VoiceModel.State, forAll: Boolean, v: AlfieVoice, ink: Color, dim: Color, accent: Color, onAccent: Color, tile: Color, get: () -> Unit, remove: () -> Unit, all: (Boolean) -> Unit) {
    @Composable fun Say(title: String, sub: String, button: String? = null, act: () -> Unit = {}) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tile).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = if (button != null) 12.dp else 0.dp)) { Text(title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium); Text(sub, color = dim, fontSize = 13.sp, lineHeight = 18.sp) }
        if (button != null) Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(accent).clickable(role = Role.Button, onClick = act).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text(button, color = onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    }
    when (s) {
        VoiceModel.State.Never -> Say("His usual lines", "Answers and other new sentences use your phone's own voice here.")
        VoiceModel.State.Missing -> Say("Let ${v.label} say everything", "His usual lines work now. Answers use your phone's voice until you get this: 92 MB, once. After that nothing he says leaves your phone.", "Get it", get)
        is VoiceModel.State.Getting -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tile).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Getting the voice… ${(s.part * 100).toInt()}%", color = ink, fontSize = 15.sp)
            LinearProgressIndicator(progress = { s.part }, Modifier.fillMaxWidth(), color = accent, trackColor = accent.copy(alpha = 0.18f))
        }
        VoiceModel.State.Trying -> Say("Trying it out…", "He is timing himself on this phone.")
        is VoiceModel.State.Failed -> Say("That didn't work", s.why, "Try again", get)
        is VoiceModel.State.Ready -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tile).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Use it for everything he says", color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(pace(s.pace), color = dim, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Switch(forAll, all)
            }
            Text("Remove the download", color = accent, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = remove).padding(vertical = 10.dp))
        }
    }
}

/** What the timing means for you: how long a usual first sentence, about three seconds, takes to come. */
internal fun pace(p: Float): String { val wait = p * 3f; return if (p <= 0.4f) "This phone is quick with it: about a second before he speaks." else "About ${wait.toInt().coerceAtLeast(1)} seconds before he starts a longer sentence" + if (p > VoiceModel.KEEPS_UP) ", so it is off unless you want it." else "." }

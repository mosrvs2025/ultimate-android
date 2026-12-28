package app.ultimate.orb

import app.ultimate.core.alive.TextButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shuffle
import app.ultimate.core.alive.FilterChip
import androidx.compose.material3.Icon
import app.ultimate.core.alive.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultimate.core.glassFill

private val AHEAD = Turned()

enum class Rack(val label: String) { Sets("Outfits"), Color("Color"), Hat("Hat"), Face("Face"), Neck("Neck"), Manner("Personality") }

/** His name, his clothes and his manners. Everything is shown on him, and a tap puts it on him everywhere at once. */
@Composable
internal fun WardrobeCard(look: BuddyLook, first: Rack = Rack.Sets, onWorn: () -> Unit) {
    val c = LocalContext.current; val kept by Buddy.style.collectAsState(); val now = kept ?: remember { Buddy.style(c) }; val haptic = LocalHapticFeedback.current; val focus = LocalFocusManager.current
    fun wear(s: Style) { Buddy.setStyle(c, s); Fresh.did(c, "wardrobe"); haptic.performHapticFeedback(HapticFeedbackType.LongPress); onWorn() }
    var rack by remember { mutableStateOf(first) }; val called by Called.flow.collectAsState(); var name by remember(called) { mutableStateOf(called) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it.take(Called.MOST) }, Modifier.weight(1f), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }),
                trailingIcon = if (name.trim() != called) ({ TextButton({ Called.set(c, name); name = Called.now; focus.clearFocus(); onWorn() }) { Text("Save") } }) else null)
            IconButton({ wear(Style.shuffle(now)) }) { Icon(Icons.Rounded.Shuffle, "Surprise me with an outfit") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Rack.entries.forEach { r -> FilterChip(r == rack, { rack = r }, { Text(r.label, maxLines = 1) }) } }
        AnimatedContent(rack, label = "rack") { r ->
            val things: List<Triple<String, Style, Boolean>> = when (r) {
                Rack.Sets -> Style.SETS.map { (n, s) -> s.copy(temper = now.temper).let { Triple(n, it, it == now) } }
                Rack.Color -> Paint.entries.map { Triple(it.label, now.copy(paint = it), it == now.paint) }
                Rack.Hat -> Topper.entries.map { Triple(it.label, now.copy(top = it), it == now.top) }
                Rack.Face -> Specs.entries.map { Triple(it.label, now.copy(specs = it), it == now.specs) }
                Rack.Neck -> Neck.entries.map { Triple(it.label, now.copy(neck = it), it == now.neck) }
                Rack.Manner -> Temper.entries.map { Triple(it.label, now.copy(temper = it), it == now.temper) }
            }
            if (r == Rack.Manner) Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { things.forEachIndexed { i, (n, s, on) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable { wear(s) }.semantics { selected = on }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Column { Text(n, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); Text("“${Temper.entries[i].says}”", style = MaterialTheme.typography.bodySmall) } } } }
            else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { things.forEach { (n, s, on) ->
                val edge = if (on) MaterialTheme.colorScheme.primary else Color.Transparent
                Column(Modifier.width(88.dp).clip(RoundedCornerShape(20.dp)).border(2.dp, edge, RoundedCornerShape(20.dp)).clickable { wear(s) }.semantics(mergeDescendants = true) { selected = on; contentDescription = n }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BuddyFace(look, Mood.Happy, Modifier.size(66.dp), turned = AHEAD, follows = false, style = s)
                    Text(n, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } } }
        }
    } }
}

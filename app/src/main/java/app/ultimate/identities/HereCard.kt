package app.ultimate.identities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.launcher.LocalLook
import app.ultimate.rules.Action
import app.ultimate.rules.ActionType
import app.ultimate.rules.Rule
import app.ultimate.rules.Trigger
import app.ultimate.rules.TriggerType

/** What the phone can do for you at a place, each one tap: an ordinary rule that puts things back when you leave. */
enum class HereDo(val label: String, val action: Action, /** Android has to allow it first. */ val quiet: Boolean = false) {
    Vibrate("Switch to vibrate", Action(ActionType.Ringer, value = 1)),
    Quiet("Turn on Do Not Disturb", Action(ActionType.Dnd, value = 1), quiet = true),
    Hush("Turn the media sound off", Action(ActionType.Volume, value = 0));

    fun id(where: IdentityId) = "here:${where.slug}:$name"
    fun rule(where: IdentityId) = Rule(id(where), "${where.label}: ${label.replaceFirstChar { it.lowercase() }}", true, Trigger(TriggerType.Sensed, contains = where.enterKey), true, listOf(action))
}

object HereTalk {
    fun title(d: IdentityDecision) = when (d.identity.kind) {
        IdentityKind.Unknown -> "I don't know this place yet"
        IdentityKind.Home -> "You're at home"; IdentityKind.Work -> "You're at work"; IdentityKind.Gym -> "You're at the gym"; IdentityKind.Car -> "You're in the car"
        IdentityKind.Sleeping -> "You're asleep, it seems"; IdentityKind.Walking -> "You're walking"
        IdentityKind.Custom -> "You're at ${d.identity.label}"
    }
    fun sure(confidence: Double) = when { confidence >= 0.75 -> "I'm sure"; confidence >= 0.5 -> "I think so"; else -> "I'm guessing" }
    /** One line for Home's card. */
    fun short(d: IdentityDecision) = if (d.identity.kind == IdentityKind.Unknown) "New place? Tap to tell me where you are" else title(d)
    fun arriving(i: IdentityId) = when (i.kind) { IdentityKind.Home -> "When I get home"; IdentityKind.Work -> "When I get to work"; IdentityKind.Gym -> "When I get to the gym"; IdentityKind.Car -> "When I get in the car"
        IdentityKind.Sleeping -> "When I fall asleep"; IdentityKind.Walking -> "When I start walking"; else -> "When I get to ${i.label}" }
}

private fun icon(k: IdentityKind) = when (k) { IdentityKind.Home -> Icons.Rounded.Home; IdentityKind.Work -> Icons.Rounded.Work; IdentityKind.Car -> Icons.Rounded.DirectionsCar; IdentityKind.Gym -> Icons.Rounded.FitnessCenter
    IdentityKind.Sleeping -> Icons.Rounded.Bed; IdentityKind.Walking -> Icons.Rounded.DirectionsWalk; IdentityKind.Unknown -> Icons.Rounded.QuestionMark; IdentityKind.Custom -> Icons.Rounded.Place }

/** The one thing to do here: say where you are. One tap teaches it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HereCard(decision: IdentityDecision, onRight: () -> Unit, onPlace: (IdentityKind) -> Unit, onOther: () -> Unit, onLocate: (() -> Unit)? = null) {
    val look = LocalLook.current; val known = decision.identity.kind != IdentityKind.Unknown
    var wrong by rememberSaveable(decision.identity.slug) { mutableStateOf(false) }; var said by rememberSaveable(decision.identity.slug) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.pulse.copy(alpha = 0.14f)).border(1.dp, look.pulse.copy(alpha = 0.4f), RoundedCornerShape(26.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon(decision.identity.kind), null, Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(look.pulse.copy(alpha = 0.25f)).padding(12.dp), tint = look.fg)
            Column(Modifier.weight(1f)) {
                Text(HereTalk.title(decision), color = look.fg, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
                Text(if (known) HereTalk.sure(decision.confidence) else "Tell me once and I'll know it next time", color = look.dim, fontSize = 14.sp, fontFamily = look.face)
            }
        }
        if (known && !wrong) {
            if (said) Text("Good, thanks", color = look.fg, fontSize = 15.sp, fontFamily = look.face)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Tap("That's right", true) { said = true; onRight() }; Tap("No, somewhere else") { wrong = true } }
        } else {
            Text("Where are you?", color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in listOf(IdentityKind.Home, IdentityKind.Work, IdentityKind.Car, IdentityKind.Gym)) if (k != decision.identity.kind) Tap(k.defaultLabel) { onPlace(k) }
                Tap("Another place") { onOther() }
            }
        }
        if (onLocate != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onLocate).padding(vertical = 6.dp)) {
            Text("Use my location too", color = look.pulse, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
            Text("Tells Work from Home even without Wi-Fi. Rounded to about 500 m, scrambled, and kept on this phone.", color = look.dim, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = look.face)
        }
    }
}

/** What knowing the place is for. */
@Composable
internal fun HereDoCard(where: IdentityId, on: Set<HereDo>, onSet: (HereDo, Boolean) -> Unit, onMore: () -> Unit) {
    val look = LocalLook.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(look.fg.copy(alpha = 0.06f)).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(HereTalk.arriving(where), color = look.fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
        Text("From the next time on. It goes back to how it was when that ends.", Modifier.padding(top = 2.dp, bottom = 4.dp), color = look.dim, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = look.face)
        HereDo.entries.forEach { d ->
            Row(Modifier.fillMaxWidth().toggleable(d in on, role = Role.Switch) { onSet(d, it) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d.label, Modifier.weight(1f), color = look.fg, fontSize = 16.sp, fontFamily = look.face); Switch(d in on, null, colors = SwitchDefaults.colors(checkedThumbColor = if (look.light) Color.White else look.sheet, checkedTrackColor = look.pulse, uncheckedThumbColor = look.dim, uncheckedTrackColor = look.grid, uncheckedBorderColor = look.dim))
            }
        }
        Text("Something else", Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onMore).padding(vertical = 13.dp), color = look.pulse, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
    }
}

@Composable
internal fun Tap(text: String, strong: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(if (strong) look.pulse else look.fg.copy(alpha = 0.10f)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        color = if (strong) (if (look.light) Color.White else look.sheet) else look.fg, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
}

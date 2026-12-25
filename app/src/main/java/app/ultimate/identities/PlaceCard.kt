package app.ultimate.identities

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.orSay
import app.ultimate.core.relativeTime
import app.ultimate.launcher.LocalLook
import java.util.Locale

/** What is known about a place, in words. Only what was really noticed. */
object PlaceWords {
    fun unnamed(p: LearnedPlace) = p.label.startsWith(PlaceLearner.UNNAMED)

    /** A place without a name is called after the network that is strongest there, which says more than a number. */
    fun title(p: LearnedPlace, b: Blueprint?): String = if (!unnamed(p)) p.label else
        b?.regulars?.filter { it.kind == RadioKind.Wifi && it.name != "Hidden network" }?.maxByOrNull { it.dbm }?.let { "Near \u201c${it.name}\u201d" } ?: p.label.replace(PlaceLearner.UNNAMED, "Unnamed place ")

    fun hour(h: Int) = String.format(Locale.US, "%02d:00", h % 24)
    /** The shortest stretch of the day that holds most of it, or null when it is spread out or there is too little to say. */
    fun usual(hours: List<Int>): String? {
        val all = hours.sum(); if (hours.size != 24 || all < 6) return null
        for (len in 1..9) { val (from, n) = (0..23).map { s -> s to (0 until len).sumOf { hours[(s + it) % 24] } }.maxBy { it.second }; if (n * 10 >= all * 7) return "mostly ${hour(from)}\u2013${hour(from + len)}" }
        return null
    }
    fun days(week: Int, end: Int): String? { val n = week + end; return if (n < 6) null else if (end == 0) "only on weekdays so far" else if (week == 0) "only at weekends so far" else if (week >= end * 5) "nearly always on weekdays" else if (end * 5 >= week * 4) "a lot at weekends" else null }
    fun light(mean: Double?): String? = when { mean == null -> null; mean < 0.7 -> "usually dark"; mean < 1.8 -> "usually dim"; mean < 3.0 -> "usually well lit"; else -> "usually as bright as outside" }
    fun still(f: Double): String? = when { f >= 0.8 -> "you mostly sit or stand still"; f <= 0.35 -> "you're mostly on the move"; else -> null }
    fun often(m: Mark, scans: Int) = if (scans < 2) "" else if (m.seen >= scans) "every time" else "${m.seen} of $scans times"

    /** Everything heard there. Without the names, what is left is how strong each coded network was. */
    fun heard(p: LearnedPlace, b: Blueprint?): List<Heard> = b?.marks?.map { Heard(it.kind, it.key, it.name, it.dbm, often(it, b.scans)) }
        ?: p.wifiCentroid.map { (k, v) -> Heard(RadioKind.Wifi, k, "A network, name not kept", v.toInt(), named = false) }.sortedByDescending { it.dbm }
}

class PlaceActs(val name: (String) -> Unit = {}, val join: (String) -> Unit = {}, val confirm: () -> Unit = {}, val forget: () -> Unit = {}, val forgetDetails: () -> Unit = {}, val keepDetails: () -> Unit = {})

private fun icon(k: IdentityKind) = when (k) { IdentityKind.Home -> Icons.Rounded.Home; IdentityKind.Work -> Icons.Rounded.Work; IdentityKind.Car -> Icons.Rounded.DirectionsCar; IdentityKind.Gym -> Icons.Rounded.FitnessCenter; else -> Icons.Rounded.Place }

/** A place, and everything that was picked up there once it is opened. */
@Composable
internal fun PlaceCard(p: LearnedPlace, b: Blueprint?, here: Boolean, named: List<LearnedPlace>, keeping: Boolean, open: Boolean, onOpen: () -> Unit, act: PlaceActs) {
    val look = LocalLook.current; val turn by animateFloatAsState(if (open) 180f else 0f, label = "turn"); val title = PlaceWords.title(p, b); val nameless = PlaceWords.unnamed(p)
    HudCard(borderColor = if (here) look.ok.copy(alpha = 0.6f) else null) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = if (open) "Close" else "See what it picked up", onClick = onOpen).semantics { stateDescription = if (open) "Open" else "Closed" }.padding(vertical = 4.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(look.pulse.copy(alpha = if (nameless) 0.08f else 0.18f)), Alignment.Center) { Icon(icon(p.identityKind), null, Modifier.size(22.dp), if (nameless) look.dim else look.pulse) }
            Column(Modifier.weight(1f)) {
                Text(title, color = look.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(if (here) "You're here" else relativeTime(p.lastSeenMs).toString().replaceFirstChar { it.uppercase() }, if (p.sampleCount == 1) "seen once" else "seen ${p.sampleCount} times", PlaceWords.usual(p.hourHistogram)).joinToString(" \u00b7 "), color = if (here) look.ok else look.dim, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = look.face)
            }
            Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(turn), look.dim)
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(14.dp)) {
            Where(p, b, title, keeping)
            PickedUp(p, b, keeping, act)
            When(p)
            Doing(p, b, here, named, nameless, act)
        } }
    }
}

@Composable private fun Head(t: String) { val look = LocalLook.current; Text(t, color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face) }
@Composable private fun Small(t: String) { val look = LocalLook.current; Text(t, color = look.dim, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = look.face) }

@Composable
private fun Where(p: LearnedPlace, b: Blueprint?, title: String, keeping: Boolean) {
    val c = LocalContext.current; val s = b?.spot
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Head("Where it is")
        if (s == null) Small(if (keeping) "The phone hasn't had a good fix here yet. It fills in the next time you're there." else "The spot wasn't kept, so I can't show it. Turn on the names below and it fills in the next time you're there.")
        else {
            Small(String.format(Locale.US, "%.5f, %.5f \u00b7 within about %d m \u00b7 %s", s.lat, s.lon, s.within, relativeTime(s.at)))
            HudSecondaryButton("Open in Maps", { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", s.lat, s.lon, s.lat, s.lon, Uri.encode(title)))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(c) }, icon = Icons.Rounded.Map)
        }
    }
}

@Composable
private fun PickedUp(p: LearnedPlace, b: Blueprint?, keeping: Boolean, act: PlaceActs) {
    val all = remember(p, b) { PlaceWords.heard(p, b) }; var chosen by rememberSaveable(p.id) { mutableStateOf<String?>(null) }; var only by rememberSaveable(p.id) { mutableStateOf<RadioKind?>(null) }; var more by rememberSaveable(p.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Head("What it picked up")
        if (all.isEmpty()) { Small("Nothing on the radio here. It knows this place in other ways."); return@Column }
        RadarView(ScanState(heard = all), false, chosen, emptySet(), only) { chosen = it }
        if (b == null) {
            Small("${all.size} network${if (all.size == 1) "" else "s"}. Each dot is one, and the middle is where it was strongest. Only codes were kept, and a code can't be turned back into a name.")
            if (keeping) Small("The names fill in the next time you're there.") else HudActionButton("Show me names from now on", Icons.Rounded.Visibility, act.keepDetails)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { RadioKind.entries.forEach { k -> val n = all.count { it.kind == k }; if (n > 0) KindPill(k, n, only == k, Modifier.weight(1f)) { only = if (only == k) null else k; chosen = null } } }
        val list = all.filter { only == null || it.kind == only }.sortedByDescending { Nearness.of(it.kind, it.dbm) }
        (if (more) list else list.take(6)).forEach { h -> HeardRow(h, h.key == chosen, false) { chosen = if (chosen == h.key) null else h.key } }
        if (list.size > 6) HudSecondaryButton(if (more) "Show fewer" else "Show all ${list.size}", { more = !more })
        Small("${b.scans} look${if (b.scans == 1) "" else "s"}, last ${relativeTime(b.lastMs)}. Devices that hide their name aren't kept, since most of them just walk past.")
    }
}

@Composable
private fun When(p: LearnedPlace) {
    val look = LocalLook.current; val most = p.hourHistogram.maxOrNull() ?: 0; if (most == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Head("When you're there")
        Row(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = "Through the day: " + (PlaceWords.usual(p.hourHistogram) ?: "spread out") }, Arrangement.spacedBy(2.dp), Alignment.Bottom) {
            p.hourHistogram.forEach { n -> Box(Modifier.weight(1f).fillMaxHeight(if (n == 0) 0.05f else 0.12f + 0.88f * n / most).clip(RoundedCornerShape(3.dp)).background(if (n == 0) look.grid else look.pulse.copy(alpha = 0.45f + 0.55f * n / most))) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("00", "06", "12", "18", "24").forEach { Text(it, color = look.dim, fontSize = 10.sp, fontFamily = look.face) } }
        listOfNotNull(PlaceWords.usual(p.hourHistogram), PlaceWords.days(p.weekdayCount, p.weekendCount), PlaceWords.light(p.lightMeanLog), PlaceWords.still(p.stillFraction).takeIf { p.sampleCount >= 6 }).takeIf { it.isNotEmpty() }?.let { l -> Small(l.joinToString(", ").replaceFirstChar { it.uppercase() } + ".") }
    }
}

@Composable
private fun Doing(p: LearnedPlace, b: Blueprint?, here: Boolean, named: List<LearnedPlace>, nameless: Boolean, act: PlaceActs) {
    val look = LocalLook.current; var naming by rememberSaveable(p.id) { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }; var draft by rememberSaveable(p.id, p.label) { mutableStateOf(if (nameless) "" else p.label) }
    val others = named.filter { it.id != p.id }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (nameless || naming) {
            Head(if (nameless) "What is this place?" else "Give it another name")
            if (nameless) Pills(listOf("Home", "Work", "Gym").filter { k -> others.none { it.label.equals(k, true) } }) { act.name(it) }
            OutlinedTextField(draft, { draft = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Its name") }, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = look.fg, unfocusedTextColor = look.fg, focusedBorderColor = look.pulse, unfocusedBorderColor = look.grid, focusedLabelColor = look.pulse, unfocusedLabelColor = look.dim))
            if (draft.isNotBlank() && draft.trim() != p.label) HudSecondaryButton("Save the name", { act.name(draft.trim()); naming = false })
            if (nameless && others.isNotEmpty()) { Small("Or is it part of one you've already named?"); Pills(others.map { it.label }) { l -> others.firstOrNull { it.label == l }?.let { act.join(it.id) } } }
        }
        if (sure) {
            Small("Forget ${if (nameless) "this place" else p.label} and everything picked up there? This can't be undone.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { HudSecondaryButton("Yes, forget it", act.forget, tint = look.hazard); HudSecondaryButton("Keep it", { sure = false }) }
        } else Pills(buildList { if (here && !nameless) add("Yes, I'm here"); if (!nameless && !naming) add("Rename"); if (b != null) add("Forget the names"); add("Forget this place") }) { when (it) { "Yes, I'm here" -> act.confirm(); "Rename" -> naming = true; "Forget the names" -> act.forgetDetails(); else -> sure = true } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Pills(all: List<String>, on: (String) -> Unit) { val look = LocalLook.current; FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { HudSecondaryButton(it, { on(it) }, tint = if (it == "Forget this place") look.hazard else null) } } }

/** The switch for keeping names and spots. Off until asked for, and it says exactly what is kept. */
@Composable
internal fun DetailsCard(on: Boolean, set: (Boolean) -> Unit) {
    val look = LocalLook.current
    HudCard { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Head("Keep what it picks up")
            Small(if (on) "Each place keeps its network, tower and Bluetooth names and its spot on the map. Only on this phone. Open a place to see them." else "Turn this on to see the names of the networks at each place, and where it is on the map. They're kept on this phone and nowhere else.")
        }
        Switch(on, set)
    } }
}

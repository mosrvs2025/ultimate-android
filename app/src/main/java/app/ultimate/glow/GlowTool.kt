package app.ultimate.glow

import app.ultimate.core.glassFill
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import app.ultimate.core.alive.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.BackBar
import app.ultimate.core.GooeySwitch
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.motionOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GlowTool : Tool {
    override val id = "glow"
    override val title = "Charging animation"
    override val tagline = "What happens when you plug in"
    override val icon = Icons.Rounded.Bolt
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Seven animations to pick from").asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = GlowPage(onExit)
}

@Composable
internal fun GlowPage(onExit: () -> Unit) = Scaffold(topBar = { BackBar(onExit, "Charging animation") }) { pad ->
    Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) { GlowControls() }
}

/** Everything about the charging animation. The tool shows it, and so does home's settings. */
@Composable
internal fun GlowControls() {
    val c = LocalContext.current
    var g by remember { mutableStateOf(GlowChoice.load(c)) }
    fun set(n: GlowChoice) { g = n; GlowChoice.save(c, n) }
    var over by remember { mutableStateOf(Settings.canDrawOverlays(c)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { over = Settings.canDrawOverlays(c) }
    val facts = remember { PlugFacts.read(c) }
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // The real animation, on a small phone.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.height(270.dp).aspectRatio(0.5f).clip(RoundedCornerShape(26.dp)).background(Brush.verticalGradient(listOf(Color(0xFF10151F), Color(0xFF1B2233)))), contentAlignment = Alignment.Center) {
                if (motionOn()) GlowPlay(g, facts.level, Modifier.fillMaxSize(), 26.dp, loop = true)
                Text("${facts.level}%", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(g.style.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(g.style.blurb, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ if (over) GlowShow.play(c, g) else GlowShow.inside.value++ }) { Text("Play it") }
            }
        }
        Row(card, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Play when I plug in", fontWeight = FontWeight.SemiBold); Text(if (over) "Over any app" else "On home and in Ultimate", style = MaterialTheme.typography.bodySmall) }
            GooeySwitch(g.on, { set(g.copy(on = it)) })
        }
        if (g.on && !over) Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Want it over every app and on the lock screen? Android calls that \u201cDisplay over other apps\u201d."); OutlinedButton({ c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))) }) { Text("Allow it") }
        }
        StyleTile(GlowStyle.Electric, g, facts.level, Modifier.fillMaxWidth(), 2.6f) { set(g.copy(style = GlowStyle.Electric)) }
        (GlowStyle.entries - GlowStyle.Electric).chunked(3).forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { s -> StyleTile(s, g, facts.level, Modifier.weight(1f)) { set(g.copy(style = s)) } } } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { GlowColor.entries.forEach { x -> Swatch(x, x == g.color, facts.level) { set(g.copy(color = x)) } } }
        if (g.style == GlowStyle.Electric) Column(card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Buzz with it", Modifier.weight(1f), fontWeight = FontWeight.SemiBold); GooeySwitch(g.feel, { set(g.copy(feel = it)) }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Zap sound", fontWeight = FontWeight.SemiBold); Text("Not when the phone is on silent, on a call, or playing something", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(g.sound, { set(g.copy(sound = it)) }) }
        }
        Row(card, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.height(120.dp).aspectRatio(0.5f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF10151F))) { if (motionOn()) MomentPlay(Moment.Low(20), g, 20, Modifier.fillMaxSize(), 14.dp, loop = true) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("When it runs low", Modifier.weight(1f), fontWeight = FontWeight.SemiBold); GooeySwitch(g.low, { set(g.copy(low = it)) }) }
                Text("Your animation in red, draining away. Once each at 50, 20, 10 and 5%", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ GlowShow.play(c, g, Moment.Low(20)) }) { Text("Play it") }
            }
        }
        if (Surroundings.sees(c)) Row(card, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Wi-Fi waves", fontWeight = FontWeight.SemiBold); Text("When Wi-Fi comes or goes", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(g.link, { set(g.copy(link = it)) })
        }
        Column(card) {
            Text("Plays for ${g.seconds} seconds", fontWeight = FontWeight.SemiBold); Slider(g.seconds.toFloat(), { g = g.copy(seconds = kotlin.math.round(it).toInt()) }, valueRange = 3f..15f, onValueChangeFinished = { set(g) })
        }
        Column(card, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Keep a soft glow on home", fontWeight = FontWeight.SemiBold); Text("For as long as it charges", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(g.stay, { set(g.copy(stay = it)) }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Also when it's locked", fontWeight = FontWeight.SemiBold); Text(if (over) "Lights up the screen, with how full it is" else "Needs Display over other apps", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(g.locked && over, { set(g.copy(locked = it)) }) }
            if (g.locked && over) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Stay on the lock screen", fontWeight = FontWeight.SemiBold); Text("Clock, battery and your helper until you unplug. It dims after a minute. Tap to put it away, swipe up to unlock", style = MaterialTheme.typography.bodySmall) }; GooeySwitch(g.hold, { set(g.copy(hold = it)) }) }
        }
        Text("Your phone's maker may show its own charging animation too. On a Samsung you can turn that one off in Settings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun StyleTile(s: GlowStyle, g: GlowChoice, level: Int, m: Modifier, shape: Float = 0.85f, onClick: () -> Unit) {
    val on = s == g.style; val big by animateFloatAsState(if (on) 1f else 0.95f, spring(0.5f, 400f), label = "tile")
    Column(m.scale(big).clip(RoundedCornerShape(22.dp)).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(shape).clip(RoundedCornerShape(20.dp)).background(Color(0xFF10151F)).border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))) { GlowStill(s, g.color, level, Modifier.fillMaxSize().padding(8.dp), at = if (s == GlowStyle.Electric) 0.34f else 2.1f) }
        Text(s.label, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable private fun Swatch(x: GlowColor, on: Boolean, level: Int, onClick: () -> Unit) {
    val r by animateDpAsState(if (on) 44.dp else 34.dp, spring(0.5f, 400f), label = "swatch")
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(r).clip(CircleShape).background(Brush.linearGradient(x.at(level))).border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)) }
        Text(x.label, fontSize = 10.sp, maxLines = 1)
    }
}

package app.ultimate.orb

import app.ultimate.core.alive.FilledTonalButton
import app.ultimate.core.alive.TextButton
import app.ultimate.core.alive.Switch
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.AssistChip
import app.ultimate.core.alive.RadioButton
import app.ultimate.UltimateApp
import app.ultimate.BuildConfig
import app.ultimate.core.glassFill
import androidx.compose.foundation.clickable
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.BubbleChart
import app.ultimate.core.alive.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.ultimate.core.alive.Scaffold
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.core.BackBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import app.ultimate.core.GooeySwitch

class OrbTool : Tool {
    override val id = "orb"
    /** Called what you call him. */
    override val title get() = Called.now
    override val tagline = "His outfits, name and personality, and what he does over your apps"
    override val icon = Icons.Rounded.BubbleChart
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Tools over any app").asStateFlow()
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow<List<LibraryItem>>(emptyList()).asStateFlow()
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = true
    override suspend fun refresh() = Unit
    @Composable override fun Screen(onExit: () -> Unit, launch: ToolLaunch) = OrbScreen(onExit)
}

@Composable
private fun OrbScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var on by remember { mutableStateOf(OrbService.on(context)) }
    val crashed = remember { OrbService.crashed(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = Settings.canDrawOverlays(context); on = OrbService.on(context)
        // Coming back from the permission screen with it granted finishes what the switch started.
        if (allowed && on) OrbService.resume(context)
    }
    Scaffold(topBar = { BackBar(onExit, Called.flow.collectAsState().value) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            var look by remember { mutableStateOf(Buddy.look(context)) }
            // His dressing room comes first: he is in it.
            if (look != BuddyLook.Plain) WardrobeCard(look) {}
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (look == BuddyLook.Plain) Box(Modifier.size(110.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF8E7CFF), Color(0xFF4FC3F7)))), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(40.dp), tint = Color.White) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { BuddyLook.entries.forEach { l -> FilterChip(l == look, { look = l; Buddy.setLook(context, l) }, { Text(l.label, maxLines = 1) }, Modifier.weight(1f)) } }
            }
            // Talking about anything: his own page, where he gets his brain first.
            app.ultimate.alfie.LocalChat.engine?.let { mind ->
                var has by remember { mutableStateOf(mind.ready(context)) }; val name by Called.flow.collectAsState()
                androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { has = mind.ready(context) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).clickable { runCatching { context.startActivity(Intent().setClassName(context, "app.ultimate.alfie.ChatActivity")) } }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(if (has) "Talk with $name" else "Give $name a brain", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(if (has) "About anything. It all stays on this phone." else "Then you can talk about anything, with no internet. A 2.6 GB download.", style = MaterialTheme.typography.bodySmall) }
                    Icon(Icons.Rounded.AutoAwesome, null)
                }
            }
            if (app.ultimate.lens.Lens.here) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).clickable { app.ultimate.lens.Lens.open(context) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Camera", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Takes photos, reads codes and text, and remembers where you put things.", style = MaterialTheme.typography.bodySmall) }
                Icon(Icons.Rounded.PhotoCamera, null)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.secondaryContainer).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Keep it on screen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(if (allowed) "Floats over every app" else "Needs “Display over other apps”", style = MaterialTheme.typography.bodySmall)
                }
                GooeySwitch(on && allowed, { want ->
                    on = want
                    if (want && !Settings.canDrawOverlays(context)) {
                        context.getSharedPreferences("orb", android.content.Context.MODE_PRIVATE).edit().putBoolean("on", true).apply()
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } else OrbService.set(context, want)
                })
            }
            // Appear by itself when you leave the app, so it never has to be switched on first.
            var auto by remember { mutableStateOf(OrbSettings.auto(context)) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bring it back when I leave the app", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Even after you put it away. It hides while you are in Ultimate.", style = MaterialTheme.typography.bodySmall)
                }
                GooeySwitch(auto && allowed, { want -> auto = want; OrbSettings.setAuto(context, want); if (want && !Settings.canDrawOverlays(context)) context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) })
            }
            var tapTalks by remember { mutableStateOf(Buddy.tapTalks(context)) }
            if (look != BuddyLook.Plain) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Tap to talk", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(if (tapTalks) "Hold for tools" else "Tap for tools, hold to talk", style = MaterialTheme.typography.bodySmall) }
                GooeySwitch(tapTalks, { tapTalks = it; Buddy.setTapTalks(context, it) })
            }
            var steers by remember { mutableStateOf(Buddy.steers(context)) }
            if (look != BuddyLook.Plain) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Be the cursor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Steer this phone from your watch or with your hand in the air, and it's him you drive", style = MaterialTheme.typography.bodySmall) }
                GooeySwitch(steers, { steers = it; Buddy.setSteers(context, it) })
            }
            var tosses by remember { mutableStateOf(Buddy.tosses(context)) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Throw it around", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(if (tosses) "Let go fast and it bounces off the sides" else "Letting go puts it down", style = MaterialTheme.typography.bodySmall) }
                GooeySwitch(tosses, { tosses = it; Buddy.setTosses(context, it) })
            }
            // The game: how hard you throw is what you score.
            if (tosses) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var meter by remember { mutableStateOf(Power.on(context)) }; var wall by remember { mutableStateOf(Power.wall(context)) }; var best by remember { mutableStateOf(Power.best(context)) }; val through = if (best == 0) 0 else Power.through(context)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Power ring and points", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(if (best == 0) "The harder you throw it, the more points" else "Your best is $best points" + if (through > 0) ". Through the wall ${if (through == 1) "once" else "$through times"}" else "", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(meter, { meter = it; Power.set(context, it) })
                }
                Text("Breaking through the screen. A flick only makes him bounce. Swing him a little first, until you feel a click, and a hard throw splats him on the edge. Wound up all the way, he goes right through it.", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Wallness.entries.forEach { w -> FilterChip(w == wall, { wall = w; Power.setWall(context, w) }, { Text(w.label, maxLines = 1) }) } }
                if (best > 0) TextButton({ Power.forget(context); best = 0 }) { Text("Start my best over") }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Goodnight", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("The best bit of your day, what's first tomorrow, an alarm, and quiet until morning. Or just tell him goodnight.", style = MaterialTheme.typography.bodyMedium)
                AssistChip({ NightActivity.open(context) }, { Text("Say goodnight", maxLines = 1) })
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var games by remember { mutableStateOf(Buddy.games(context)) }
                Text("Play with your apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { app.ultimate.play.GameKind.entries.forEach { k -> AssistChip({ app.ultimate.play.PlayActivity.open(context, k) }, { Text(k.label, maxLines = 1) }) } }
                if (tosses) Row(verticalAlignment = Alignment.CenterVertically) { Text("Offer a game after three throws in a row", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); GooeySwitch(games, { games = it; Buddy.setGames(context, it) }) }
            }
            var senses by remember { mutableStateOf(Buddy.senses(context)) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Feels the phone move", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Jerk the phone and it flies. Cover the phone for a game of peekaboo. It glows in the dark, wears shades in the sun, and notices lifts and the fold. Not while driving", style = MaterialTheme.typography.bodySmall) }
                GooeySwitch(senses, { senses = it; Buddy.setSenses(context, it) })
            }
            if (look != BuddyLook.Plain) { var dresses by remember { mutableStateOf(Buddy.dresses(context)) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Dresses up", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("A hat around Christmas, New Year and Halloween", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(dresses, { dresses = it; Buddy.setDresses(context, it) })
                } }
            if (look != BuddyLook.Plain) { var watches by remember { mutableStateOf(Buddy.watches(context)) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Always looks at you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Tilt the phone and it turns its head to you. It feels the tilt; the camera stays off", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(watches, { watches = it; Buddy.setWatches(context, it) })
                } }
            var banter by remember { mutableStateOf(Buddy.banter(context)) }; var aloud by remember { mutableStateOf(Buddy.aloud(context)) }
            if (tosses && look != BuddyLook.Plain) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Talks back", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Has something to say when you throw it", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(banter, { banter = it; Buddy.setBanter(context, it) })
                }
                if (banter) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Out loud", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Not on silent, in a call or over your music", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(aloud, { aloud = it; Buddy.setAloud(context, it) })
                }
            }
            if (remember { app.ultimate.voice.say.Spoken.has(context) }) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("His voice", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Tap one to hear it. The last one you tap is his.", style = MaterialTheme.typography.bodySmall)
                MaterialTheme.colorScheme.let { app.ultimate.voice.say.VoicePick(it.onSurface, it.onSurfaceVariant, it.primary, it.onPrimary, it.surfaceContainerHighest.copy(alpha = 0.6f)) }
            }
            if (app.ultimate.BuildConfig.HAS_ORB) { var cheers by remember { mutableStateOf(CheerNews.on(context)) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Tells you who liked your stuff", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Likes, comments and new followers, counted from your notification history on this phone. Or ask: \u201cwho liked my video?\u201d", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(cheers, { cheers = it; CheerNews.set(context, it) })
                } }
            if (look != BuddyLook.Plain) { var vibes by remember { mutableStateOf(Buddy.vibes(context)) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Has feelings about your phone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(if (app.ultimate.glow.Surroundings.sees(context)) "Plugging in, a low battery, Wi-Fi, headphones, heat" else "Plugging in, a low battery, headphones, heat", style = MaterialTheme.typography.bodySmall) }
                    GooeySwitch(vibes, { vibes = it; Buddy.setVibes(context, it) })
                } }
            TravelCard()
            CheckIns()
            // Where it rests after you move it.
            var place by remember { mutableStateOf(OrbSettings.place(context)) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Where it rests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OrbMath.Place.entries.forEach { p ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { place = p; OrbSettings.setPlace(context, p) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(place == p, { place = p; OrbSettings.setPlace(context, p) })
                        Column { Text(p.label, fontWeight = FontWeight.Medium); Text(p.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            if (crashed) Text("The orb stopped unexpectedly last time, so it was turned off. Turn it on to try again.", color = MaterialTheme.colorScheme.error)
            if (!allowed) Button({ context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }) { Text("Allow display over other apps") }
            Text("How it works", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            listOf(
                (if (tapTalks) "Tap" else "Hold") to "Talk to it. It listens only while its card is open.",
                (if (tapTalks) "Hold" else "Tap") to "Your tools bloom out around it. The ones you use most come first.",
                "Drag" to "Put it anywhere. Where it rests is your choice above.",
                "Throw it" to "It falls, bounces and settles on the side it landed on. Touch it in the air to catch it. Swing it a little first, throw it hard, and it sticks to the wall; tap it to get it off.",
                "The number" to "Notifications waiting that you haven't looked at. Tap the number to see them.",
                "Into the side" to "Push it half off the screen and it stays there, peeking. Tap to bring it out.",
                "Say \u201chide\u201d" to "It goes away. Open the microphone on home and say \u201ccome back\u201d.",
                "Drag to ✕" to "Puts it away too.",
                "Media and quick" to "A petal with play, skip, volume and a few shortcuts (torch, Internet, sound, display).",
                "Drop text on it" to "Keeps it in your clipboard history and copies it.",
                "While working" to "It breathes, with a ring showing progress. A card peeks out when the job is done; tap the card to open it.",
            ).forEach { (k, v) ->
                Row { Text(k, Modifier.weight(0.35f), fontWeight = FontWeight.SemiBold); Text(v, Modifier.weight(0.65f), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** How much it speaks up by itself, your reminders, and how you said your days went. */
@Composable
private fun CheckIns() {
    val context = LocalContext.current
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)
    var chatty by remember { mutableStateOf(ThoughtStore.chatty(context)) }
    Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Check in on me", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chatty.entries.forEach { c -> FilterChip(c == chatty, { chatty = c; ThoughtStore.setChatty(context, c) }, { Text(c.label, maxLines = 1) }) } }
        Text(chatty.blurb + ". Never while you drive, in a call or in Do Not Disturb. Close the same kind three times and it stops for a week.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    var hunch by remember { mutableStateOf(HunchStore.on(context)) }
    Row(card, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Notice when today is different", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("No alarm on a night you always have one, a battery much lower than usual, the sound still off. He needs a week or two to know what's usual. Kept only on this phone; turning it off forgets it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        app.ultimate.core.alive.Switch(hunch, { hunch = it; HunchStore.set(context, it) })
    }
    if (app.ultimate.files.UpdateLook.able) {
        var look by remember { mutableStateOf(app.ultimate.files.UpdateLook.on(context)) }
        Row(card, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Look for new versions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Checks GitHub over Wi-Fi and downloads them. Nothing installs until you say yes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(look, { look = it; app.ultimate.files.UpdateLook.set(context, it) })
        }
    }
    val store = remember { Reminders.get(context) }; val all by store.all.collectAsState()
    var gone by remember { mutableStateOf<Reminder?>(null) }
    Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Reminders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (all.isEmpty()) Text("Tap the helper and say \u201cremind me to call Mom at 5\u201d or \u201cevery morning to stretch\u201d.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val now = java.time.LocalDateTime.now(); val h24 = android.text.format.DateFormat.is24HourFormat(context)
        all.forEach { r -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.text, fontWeight = FontWeight.Medium)
                Text(if (r.rang > 0 && r.again == Again.Once) "Waiting for you" else RemindWhen.say(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.at), java.time.ZoneId.systemDefault()), r.again, now, h24), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton({ gone = store.remove(r.id) }) { Text("Remove") }
        } }
        gone?.let { g -> TextButton({ store.restore(g); gone = null }) { Text("Undo: ${g.text}", maxLines = 1) } }
        if (all.isNotEmpty() && !Reminders.canNotify(context)) Button({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Allow notifications") }
    }
    var days by remember { mutableStateOf(ThoughtStore.feelings(context)) }
    if (days.isNotEmpty()) Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("How your days went", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        days.entries.sortedByDescending { it.key }.take(7).forEach { (d, f) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BuddyFace(BuddyLook.Dots, when (f) { Feeling.Good -> Mood.Happy; Feeling.Okay -> Mood.Calm; Feeling.Rough -> Mood.Tired }, Modifier.size(32.dp), style = Style())
            Text(java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMM d")), Modifier.weight(1f)); Text(f.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        Text("Kept only on this phone.", style = MaterialTheme.typography.bodySmall); TextButton({ ThoughtStore.forget(context); days = emptyMap() }) { Text("Forget these") }
    }
}

/** Going to your other phones. Only where the phones can reach each other. */
@Composable
private fun TravelCard() {
    if (app.ultimate.mesh.DeviceFling.provider == null) return
    val context = LocalContext.current; var on by remember { mutableStateOf(Travel.on(context)) }; val away by Travel.away.collectAsState()
    var phones by remember { mutableStateOf(Travel.phones()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { phones = Travel.phones(); kotlinx.coroutines.delay(3_000) } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Visits my other screens", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("Phones, watch, computer. Throw him through the edge and he comes out on the other one", style = MaterialTheme.typography.bodySmall) }
            GooeySwitch(on, { on = it; Travel.set(context, it) })
        }
        val gone = away
        if (gone != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("He's on your ${gone.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); FilledTonalButton({ OrbService.home(context) }) { Text("Call him back") } }
        else if (on && phones.isEmpty()) Text("No other phone is connected now. Turn on Octopus Mesh on both, with the same code.", style = MaterialTheme.typography.bodyMedium)
        else if (on && OrbService.on(context)) phones.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); FilledTonalButton({ OrbService.go(context, p.id, p.name) }) { Text("Send him") } } }
        if (on && BuildConfig.HAS_SEND) Computer()
    }
}

/** The page he can live on in a browser: your phone serves it to your own Wi-Fi. */
@Composable
private fun Computer() {
    val server = (LocalContext.current.applicationContext as UltimateApp).sendServer; val st by server.state.collectAsState(); val at = st.address
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("My computer", style = MaterialTheme.typography.bodyMedium)
            if (at == null) Text(st.error ?: "He can live in its browser. Your phone makes the page, on this Wi-Fi only.", style = MaterialTheme.typography.bodySmall)
            else androidx.compose.foundation.text.selection.SelectionContainer { Text("Open there: ${at.removePrefix("http://")}/alfie", style = MaterialTheme.typography.bodySmall) }
        }
        if (at == null) FilledTonalButton({ server.start() }) { Text("Get the link") }
    }
}

package app.ultimate.orb

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import app.ultimate.core.GooeySwitch
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.Button
import app.ultimate.core.orSay
import app.ultimate.keeps.Keeps
import app.ultimate.voice.VoiceMouth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime

enum class NightStep { Tidy, Asleep, Morning }

/** Goodnight: the day's best bit, tomorrow's first thing, an alarm, and quiet. Then he sleeps on the screen until you're up. */
class NightActivity : ComponentActivity() {
    private var facts by mutableStateOf<NightFacts?>(null); private var step by mutableStateOf(NightStep.Tidy)
    private var quiet by mutableStateOf(true); private var able by mutableStateOf(false); private var reading: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); quiet = NightQuiet.wanted(this)
        if (savedInstanceState?.getBoolean("asleep") == true) sleep(false)
        setContent { UltimateTheme { val f = facts ?: return@UltimateTheme Box(Modifier.fillMaxSize().background(NightSky))
            BackHandler(step == NightStep.Asleep) { up() }
            NightScreen(f, step, quiet, able, look = Buddy.look(this).let { if (it == BuddyLook.Plain) BuddyLook.Dots else it },
                onBest = { note -> if (Keeps.get(this).save(note) == null) Toast.makeText(this, Keeps.LOST, Toast.LENGTH_SHORT).show() else read() },
                onAlarm = ::alarm, onQuiet = { quiet = it; NightQuiet.want(this, it) },
                onAllow = { runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }.orSay(this) },
                onSleep = { sleep(true) }, onUp = ::up, onClose = { finish() }) } }
    }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putBoolean("asleep", step == NightStep.Asleep) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (step == NightStep.Morning) step = NightStep.Tidy; read() }
    override fun onStart() { super.onStart(); Buddy.playing.value = true }
    override fun onStop() { reading?.cancel(); Buddy.playing.value = false; super.onStop() }
    override fun onResume() { super.onResume(); able = NightQuiet.allowed(this); read() }

    private fun read(after: Long = 0) { reading?.cancel(); reading = lifecycleScope.launch { delay(after); while (true) { facts = withContext(Dispatchers.IO) { night(this@NightActivity) }; screenOn(); delay(30_000) } } }

    private fun alarm(t: LocalTime) {
        runCatching { startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, t.hour).putExtra(AlarmClock.EXTRA_MINUTES, t.minute).putExtra(AlarmClock.EXTRA_MESSAGE, Called.now).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) }
            .onFailure { Toast.makeText(this, "No clock app here can set one", Toast.LENGTH_SHORT).show() }
        // The clock is asked what it now has, so what is shown is really set.
        read(1_200)
    }

    private fun sleep(say: Boolean) {
        val f = facts
        if (say && f != null) { if (quiet && able) NightQuiet.begin(this, NightTalk.until(f)); if (Buddy.aloud(this)) VoiceMouth.get(this).say(NightTalk.bye(f), 0.6f); Fresh.did(this, "night") }
        step = NightStep.Asleep; setShowWhenLocked(true); screenOn()
    }
    /** On all night only on a charger, and barely lit. Otherwise the screen goes off as it always does. */
    private fun screenOn() {
        val asleep = step == NightStep.Asleep; val on = asleep && facts?.charging == true
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = if (asleep) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }
    private fun up() {
        if (step == NightStep.Morning) return
        NightQuiet.end(this); step = NightStep.Morning; screenOn()
        lifecycleScope.launch { delay(2_600); setShowWhenLocked(false); getSystemService(KeyguardManager::class.java).let { if (it.isKeyguardLocked) it.requestDismissKeyguard(this@NightActivity, null) }; finish() }
    }

    companion object {
        fun open(c: Context) { c.startActivity(Intent(c, NightActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

        internal fun night(c: Context): NightFacts {
            val b = c.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val charging = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0; val now = System.currentTimeMillis(); val zone = java.time.ZoneId.systemDefault()
            val d = DayReader.read(c, level.takeIf { it >= 0 }?.let { it * 100 / scale.coerceAtLeast(1) }, charging, 0); val m = NightTalk.morning(now, zone)
            val first = listOfNotNull(d.firstToday, d.firstTomorrow, d.event).filter { it.at > now && Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == m && Instant.ofEpochMilli(it.at).atZone(zone).hour >= 4 }.minByOrNull { it.at }
            return NightFacts(now, zone, android.text.format.DateFormat.is24HourFormat(c), Keeps.get(c).all.value, first, d.calendar, d.alarmAt, d.battery, charging)
        }
    }
}

internal val NightSky = Brush.verticalGradient(listOf(Color(0xFF070A1F), Color(0xFF131238), Color(0xFF2A1B4A)))
private val Soft = Color(0xFFB9BCDD)

@Composable
internal fun NightScreen(f: NightFacts, step: NightStep, quiet: Boolean, able: Boolean, look: BuddyLook, onBest: (String) -> Unit, onAlarm: (LocalTime) -> Unit, onQuiet: (Boolean) -> Unit, onAllow: () -> Unit, onSleep: () -> Unit, onUp: () -> Unit, onClose: () -> Unit) {
    Crossfade(step, animationSpec = tween(900), label = "night") { s -> when (s) {
        NightStep.Tidy -> Tidy(f, quiet, able, look, onBest, onAlarm, onQuiet, onAllow, onSleep, onClose)
        NightStep.Asleep -> Asleep(f, look, onUp)
        NightStep.Morning -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B3A7A), Color(0xFFB8688F), Color(0xFFF3A86B)))), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) { BuddyFace(look, Mood.Happy, Modifier.size(150.dp)); Text("Good morning!", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) } }
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tidy(f: NightFacts, quiet: Boolean, able: Boolean, look: BuddyLook, onBest: (String) -> Unit, onAlarm: (LocalTime) -> Unit, onQuiet: (Boolean) -> Unit, onAllow: () -> Unit, onSleep: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(NightSky), Alignment.TopCenter) {
        Stars(Modifier.fillMaxSize(), 1f)
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            BuddyFace(look, Mood.Calm, Modifier.padding(top = 12.dp).size(104.dp))
            Text("Ready for bed?", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            NightCard("The best bit of today") {
                val best = NightTalk.best(f)
                if (best != null) Text(NightTalk.bestLine(best), color = Color.White, fontSize = 18.sp, lineHeight = 25.sp)
                else { var note by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("What was it?") }, shape = RoundedCornerShape(18.dp))
                    if (note.isNotBlank()) NightPill("Keep it") { onBest(note.trim()) } }
            }
            NightCard("First thing in the morning") { Text(NightTalk.first(f), color = Color.White, fontSize = 18.sp, lineHeight = 25.sp) }
            NightCard("Alarm") {
                val at = NightTalk.alarm(f)
                if (at != null) { Text(NightTalk.time(at, f), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold); Text(if (NightTalk.late(f)) "That's after your first thing starts." else "That's ${NightTalk.sleep(at - f.now)} from now.", color = if (NightTalk.late(f)) Color(0xFFFFB86B) else Soft, fontSize = 14.sp) }
                if (at == null || NightTalk.late(f)) { if (at == null) Text("None set for the morning. Tap one to set it.", color = Soft, fontSize = 14.sp)
                    val m = NightTalk.morning(f.now, f.zone)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { NightTalk.offers(f).forEach { t -> NightPill(NightTalk.time(m.atTime(t).atZone(f.zone).toInstant().toEpochMilli(), f)) { onAlarm(t) } } } }
            }
            NightCard("Keep it quiet") {
                if (able) Row(verticalAlignment = Alignment.CenterVertically) { Text(if (quiet) "Quiet until ${NightTalk.time(NightTalk.until(f), f)}. Alarms still ring." else "Everything rings as usual.", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, lineHeight = 22.sp); GooeySwitch(quiet, onQuiet) }
                else { Text("Android asks you to allow this once.", color = Soft, fontSize = 14.sp); NightPill("Allow", onAllow) }
            }
            NightTalk.battery(f)?.let { Text(it, color = Color(0xFFFFB86B), fontSize = 15.sp, textAlign = TextAlign.Center) }
            Button(onSleep, Modifier.widthIn(max = 520.dp).fillMaxWidth()) { Text("Goodnight, ${Called.now}") }
            TextButton(onClose) { Text("Not yet", color = Soft) }
        }
    }
}

/** Only a clock and him: nothing of yours shows, since this can be over the lock screen. It creeps about so nothing burns in. */
@Composable
private fun Asleep(f: NightFacts, look: BuddyLook, onUp: () -> Unit) {
    var awake by remember { mutableStateOf(false) }; LaunchedEffect(awake) { if (awake) { delay(8_000); awake = false } }
    val turn = (f.now / 60_000 % 12).toInt(); val x = (turn % 4 - 1.5f) * 14; val y = (turn / 4 - 1) * 26f
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Show the buttons") { awake = true }, Alignment.Center) {
        Stars(Modifier.fillMaxSize(), 0.35f)
        Column(Modifier.offset(x.dp, y.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            BuddyFace(look, Mood.Sleepy, Modifier.size(128.dp))
            Text(NightTalk.time(f.now, f), color = Color(0xFF8C8FB5), fontSize = 44.sp, fontWeight = FontWeight.Light)
            NightTalk.alarm(f)?.let { Text("Alarm at ${NightTalk.time(it, f)}", color = Color(0xFF6C6F96), fontSize = 15.sp) }
            Box(Modifier.heightIn(min = 56.dp), Alignment.Center) { if (awake) NightPill("I'm up", onUp) else Text("Tap when you're up", color = Color(0xFF50537A), fontSize = 13.sp) }
        }
    }
}

@Composable
private fun NightCard(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF1E1D40)).padding(18.dp), Arrangement.spacedBy(10.dp)) { Text(title, color = Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold); content() }

@Composable
private fun NightPill(label: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(Color(0xFF8E8BFF).copy(alpha = 0.22f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), Alignment.Center) { Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) }

@Composable
private fun Stars(modifier: Modifier, light: Float) {
    val dots = remember { val r = kotlin.random.Random(7); List(70) { Triple(Offset(r.nextFloat(), r.nextFloat()), 0.6f + r.nextFloat() * 1.3f, 0.2f + r.nextFloat() * 0.6f) } }
    Canvas(modifier) { dots.forEach { (p, s, a) -> drawCircle(Color.White.copy(alpha = a * light), s.dp.toPx(), Offset(p.x * size.width, p.y * size.height)) } }
}

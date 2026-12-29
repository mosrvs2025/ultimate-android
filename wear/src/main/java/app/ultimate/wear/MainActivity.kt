package app.ultimate.wear

import app.ultimate.air.LeaveWire
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Calendar
import kotlinx.coroutines.delay

/**
 * Ultimate+ on the watch: everything it does on one globe, with Alfie on top. It reaches the phone over Bluetooth or, when the
 * phone is further away, Wi-Fi. Flicks start off on every visit and only listen while a page that uses them is showing.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = PhoneLink(this)
        // Say which version is here, so the phone can offer an update.
        link.send(WatchUpdateService.hello(this))
        setContent { val sky = remember { WatchSky() }; WatchPage(0.35f, sky, rings = false) { WatchScreen(link, sky) } }
    }

    override fun onResume() {
        super.onResume()
        // An update that waits for a tap comes first; it used to be easy to miss.
        if (UpdateNews.needsYou(UpdateNews.now.value)) { startActivity(android.content.Intent(this, UpdateActivity::class.java)); return }
        if (UpdateNews.now.value == null) Thread { if (WatchUpdateService.waiting(applicationContext) != null) runOnUiThread { if (!isFinishing) startActivity(android.content.Intent(this, UpdateActivity::class.java)) } }.start()
    }
}

@Composable
private fun WatchScreen(link: PhoneLink, sky: WatchSky) {
    val c = LocalContext.current; LaunchedEffect(Unit) { Alfie.load(c); Share.follow(c); if (WaveService.on(c)) WaveService.start(c); if (WandService.on(c)) WandService.start(c); if (TapsService.on(c)) TapsService.start(c) }
    WristEngine(link, hears = true)
    var asked by remember { mutableIntStateOf(0) }; val now = rememberNow(link, asked); val recording by StepActivity.phoneRecording.collectAsState(); val until by Wrist.streamUntil.collectAsState(); val felt by Wrist.last.collectAsState()
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { time = System.currentTimeMillis(); delay(60_000 - time % 60_000 + 50) } }; val hour = remember(time) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    // Which phone is in reach, checked every few seconds so the screen says when the link drops.
    var phone by remember { mutableStateOf<String?>(null) }; var looked by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { while (true) { link.phoneName { phone = it; looked++ }; delay(5_000) } }
    // The phone answers our hello with the newer version, if it has one.
    val mine = remember { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode }.getOrDefault(0L) }; var newer by remember { mutableStateOf(UpdateNews.offer(c, mine)) }; LaunchedEffect(Unit) { while (newer == null) { delay(2_000); newer = UpdateNews.offer(c, mine) } }
    var lit by remember { mutableStateOf<String?>(null) }; LaunchedEffect(lit) { if (lit != null) { delay(2_500); lit = null } }; var flick by remember { mutableStateOf<String?>(null) }; LaunchedEffect(felt) { val f = felt ?: return@LaunchedEffect; if (System.currentTimeMillis() - f.second < 1_500) { flick = f.first; delay(2_500); flick = null } }
    // When you usually leave, if the phone knows and may say.
    var leave by remember { mutableStateOf<String?>(null) }; DisposableEffect(Unit) { val stop = link.listen { t -> LeaveWire.read(t)?.let { leave = it.ifEmpty { null } } }; onDispose { stop() } }; LaunchedEffect(time) { link.send(LeaveWire.ASK) }
    val planets = remember(newer != null) { Planet.entries.filter { (it != Planet.Update || newer != null) && (it != Planet.Face || FaceActivity.here) } }; val uses = remember(hour) { Habit.uses(c, hour) }; 
    // The face is an app of its own: it only changes when you tap Update there, so say that one waits.
    var face by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { face = FaceActivity.here && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FaceActivity.state(c) } == FaceActivity.State.Update }
    val front = if (face && newer == null) Planet.Face else Front.pick(newer != null, now?.playing == true, uses)
    GlobeHome(planets, front, android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(time)), lit ?: flick ?: news(looked >= 2 && phone == null, recording, until > time, leave ?: if (face && newer == null) "Your watch face has an update" else null), sky, moves(c), { c.startActivity(android.content.Intent(c, AlfieActivity::class.java)) },
        { link.send("button:torch") { ok -> lit = if (!ok) "Your phone is out of reach" else if (now?.able == false) "Allow it on your phone, in Watch" else "Sent to your phone" }; asked++ }, { p -> Habit.used(c, p, hour); openPlanet(c, p) }, if (now?.playing == true) now.title.takeIf { it.isNotBlank() } else null)
}

/** The one thing worth saying in the middle, instead of what the front planet does. */
internal fun news(alone: Boolean, rec: PhoneRecording?, streaming: Boolean, leave: String? = null): String? = when {
    alone -> "Looking for your phone…"
    rec != null -> "Phone is recording, " + (if (rec.metres >= 1000) "%.1f km".format(rec.metres / 1000) else "%.0f m".format(rec.metres)) + ", %d:%02d".format(rec.seconds / 60, rec.seconds % 60)
    streaming -> "Showing live sensors on your phone"; else -> leave }

private fun moves(c: Context) = android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

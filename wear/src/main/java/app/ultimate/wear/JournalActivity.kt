package app.ultimate.wear

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.air.PageWire
import kotlinx.coroutines.flow.MutableStateFlow

/** Pages you said here. Each stays on the watch until the phone says it is in the journal. */
internal object Pages {
    /** The moments of the ones that still have to go over. Null until looked at. */ val waits = MutableStateFlow<Set<Long>?>(null)
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("pages", Context.MODE_PRIVATE)
    private fun all(c: Context) = prefs(c).all.mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v as String } }.sortedBy { it.first }
    @Synchronized private fun look(c: Context) { waits.value = all(c).mapTo(LinkedHashSet()) { it.first } }
    /** Written down here first, then sent. */
    @Synchronized fun say(c: Context, words: String, now: Long = System.currentTimeMillis()): Long { var at = now; val had = all(c).map { it.first }; while (at in had) at++; prefs(c).edit().putString("$at", words.take(PageWire.MOST)).commit(); send(c); PagesJob.later(c); return at }
    /** Sends what the phone doesn't have yet. */
    fun send(c: Context) { look(c); val l = all(c); if (l.isNotEmpty()) PhoneLink(c).let { p -> l.forEach { (at, w) -> p.send(PageWire.write(at, w)) } } }
    fun fromPhone(c: Context, text: String) { val at = PageWire.readKept(text) ?: return; prefs(c).edit().remove("$at").apply(); look(c) }
}

/** Tries again now and then until the phone has every page, and then stops. */
class PagesJob : JobService() {
    private val main = Handler(Looper.getMainLooper())
    override fun onStartJob(p: JobParameters): Boolean { Pages.send(this); main.postDelayed({ jobFinished(p, !Pages.waits.value.isNullOrEmpty()) }, 12_000); return true }
    override fun onStopJob(p: JobParameters): Boolean { main.removeCallbacksAndMessages(null); return true }
    companion object { private const val ID = 0x9A6E
        fun later(c: Context) { runCatching { c.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(ID, ComponentName(c, PagesJob::class.java)).setMinimumLatency(60_000).setOverrideDeadline(15 * 60_000).setBackoffCriteria(5 * 60_000, JobInfo.BACKOFF_POLICY_LINEAR).build()) } } }
}

/** Say something and it is a page in your journal on the phone. Without the phone it waits here. */
class JournalActivity : ComponentActivity() {
    private val last = mutableStateOf<Pair<Long, String>?>(null); private val trouble = mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); val fresh = savedInstanceState == null
        setContent {
            val hear = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> heard(r.data) }
            fun ask() { trouble.value = null; runCatching { hear.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "What's on your mind?")) }.onFailure { trouble.value = "This watch has no voice typing" } }
            // Opening it is the asking, so it listens right away.
            LaunchedEffect(Unit) { if (fresh) ask() }
            val waits by Pages.waits.collectAsState()
            WatchPage(0.7f) { JournalFace(last.value, waits.orEmpty(), trouble.value) { ask() } }
        }
    }
    private fun heard(d: Intent?) { val w = d?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return
        last.value = Pages.say(this, w) to w; runCatching { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(30, 140)) } }
    override fun onStart() { super.onStart(); Pages.send(this); if (!Pages.waits.value.isNullOrEmpty()) PagesJob.later(this) }
}

@Composable
internal fun JournalFace(last: Pair<Long, String>?, waits: Set<Long>, trouble: String?, onAsk: () -> Unit) {
    val hue = Color(0xFFFFD27A); val page = rememberScrollState(); val crown = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { page.dispatchRawDelta(it.verticalScrollPixels); true }.focusRequester(crown).focusable(), Alignment.Center) {
        Column(Modifier.padding(horizontal = 26.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Text(trouble ?: when { last == null -> "Your journal"; last.first in waits -> "Kept on your watch"; else -> "In your journal" }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = hue, textAlign = TextAlign.Center)
            if (last != null) Text(last.second, Modifier.heightIn(max = 76.dp).verticalScroll(page), fontSize = 14.sp, textAlign = TextAlign.Center)
            // Only what it knows: the phone hasn't said yes to these.
            val more = waits.size; if (more > 0) Text(if (more == 1) "One page goes over when your phone is near" else "$more pages go over when your phone is near", fontSize = 12.sp, color = Color(0xFFB8C4E0), textAlign = TextAlign.Center)
            Box(Modifier.clip(RoundedCornerShape(50)).background(hue.copy(alpha = 0.22f)).clickable(onClickLabel = "Say something", onClick = onAsk).padding(horizontal = 20.dp, vertical = 11.dp), Alignment.Center) { Text(if (last == null) "Say something" else "Say more", fontSize = 14.sp, color = hue) }
        }
    }
}

package app.ultimate.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.flow.MutableStateFlow

/** What is known on the watch about its own update. */
object UpdateNews {
    /** "receiving", "got:40", "installing", "confirm", "needs-permission", "failed:why", or null when nothing is going on. */
    val now = MutableStateFlow<String?>(null)
    /** Android's own install question, while it waits for an answer. */
    @Volatile var confirm: Intent? = null
    private const val CHANNEL = "updates"; private const val ID = 41

    private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)

    /** "update:offer:<code>:<name>": the phone has a newer version. */
    fun offered(c: Context, text: String) = parse(text)?.let { (code, name) -> prefs(c).edit().putLong("offer", code).putString("offer_name", name).apply() }
    fun parse(text: String): Pair<Long, String>? { val p = text.removePrefix("update:offer:").split(':', limit = 2); return p.getOrNull(0)?.toLongOrNull()?.let { it to p.getOrElse(1) { "" } } }
    /** The newer version's name, or null once this is it. */
    fun offer(c: Context, mine: Long): String? = prefs(c).takeIf { it.getLong("offer", 0) > mine }?.getString("offer_name", null)

    /** Only what needs you may interrupt. */
    fun needsYou(text: String?) = text == "confirm" || text == "needs-permission"

    fun at(c: Context, text: String) {
        now.value = text; val nm = c.getSystemService(NotificationManager::class.java)
        if (!needsYou(text)) { nm.cancel(ID); return }
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Updates", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, ID, Intent(c, UpdateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching { nm.notify(ID, android.app.Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle("Finish the update").setContentText("One tap and it's done").setContentIntent(open).setAutoCancel(true).build()) }
    }
    fun quiet(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(ID)
}

/** The update on the watch: how far it is, and the one thing it needs from you, if any. */
class UpdateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchPage(0.75f) { val st by UpdateNews.now.collectAsState(); UpdateScreen(st, onAllow = ::allow, onInstall = ::finishIt, onAsk = ::ask) } }
        if (intent.getBooleanExtra(ASK, false) && UpdateNews.now.value == null) ask()
    }

    override fun onResume() {
        super.onResume(); UpdateNews.quiet(this)
        // Back from the settings: carry on without another tap.
        if (UpdateNews.now.value.let { it == null || it == "needs-permission" } && packageManager.canRequestPackageInstalls()) carryOn()
    }

    /** Reading and checking the file takes a moment, so not on the screen's thread. */
    private fun carryOn() { Thread { WatchUpdateService.waiting(applicationContext)?.let { WatchUpdateService.install(applicationContext, it) } }.start() }
    private fun allow() { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }.onFailure { WatchUpdateService.tell(this, "unsupported:this watch doesn't let apps install updates; use Install on my watch on the phone") } }
    private fun finishIt() { val i = UpdateNews.confirm; if (i == null || runCatching { startActivity(i) }.isFailure) carryOn() }
    private fun ask() { UpdateNews.now.value = "asking"; PhoneLink(this).send("update:please") { ok -> if (!ok) UpdateNews.now.value = "failed:the phone isn't in reach" } }

    companion object { const val ASK = "ask" }
}

/** The new version's first breath: the old one was closed to make room and couldn't tell the phone. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        DrainLog.start(c)
        java.io.File(c.cacheDir, "update.apk").delete(); UpdateNews.quiet(c); WatchUpdateService.report(c, WatchUpdateService.hello(c))
        if (WaveService.on(c)) WaveService.start(c)
    }
}

@Composable
internal fun UpdateScreen(st: String?, onAllow: () -> Unit, onInstall: () -> Unit, onAsk: () -> Unit) {
    val part = if (st?.startsWith("got:") == true) (st.removePrefix("got:").toIntOrNull() ?: 0) / 100f else null; val filled by animateFloatAsState(part ?: 1f, label = "got")
    val teal = Color(0xFF3DDCD0)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when { part != null -> CircularProgressIndicator(progress = filled, modifier = Modifier.fillMaxSize().padding(4.dp), indicatorColor = teal, strokeWidth = 6.dp); st == "receiving" || st == "asking" || st == "installing" -> CircularProgressIndicator(Modifier.fillMaxSize().padding(4.dp), indicatorColor = teal, strokeWidth = 6.dp) }
        Column(Modifier.padding(horizontal = 26.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val (title, about) = when {
                part != null -> "${(part * 100).toInt()}%" to "Coming from your phone"
                st == "receiving" || st == "asking" -> "Updating" to "Coming from your phone"
                st == "installing" -> "Installing" to "Ultimate+ closes for a moment"
                st == "confirm" -> "Ready" to "One more tap"
                st == "needs-permission" -> "One time only" to "Switch on Ultimate+, then swipe back"
                st?.startsWith("failed:") == true -> "Didn't work" to st.removePrefix("failed:").replaceFirstChar { it.uppercase() }
                st?.startsWith("unsupported:") == true -> "Not this way" to st.removePrefix("unsupported:").replaceFirstChar { it.uppercase() }
                else -> "Up to date" to "Updates come from your phone"
            }
            Text(title, fontSize = if (part != null) 38.sp else 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center); Text(about, fontSize = 14.sp, textAlign = TextAlign.Center, color = MaterialTheme.colors.onSurfaceVariant)
            when { st == "confirm" -> CompactChip(onClick = onInstall, label = { Text("Install") }); st == "needs-permission" -> CompactChip(onClick = onAllow, label = { Text("Allow updates") }); st?.startsWith("failed:") == true -> CompactChip(onClick = onAsk, label = { Text("Try again") }) }
        }
    }
}

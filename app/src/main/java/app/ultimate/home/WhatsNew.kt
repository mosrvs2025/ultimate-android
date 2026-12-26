package app.ultimate.home

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp

/**
 * On a fresh install, what Ultimate is, once. After an update nothing gets in the way: what changed is on the version page in Settings,
 * and the version there, the card on Home and the helper all lead to it.
 */
@Composable
fun Welcome(app: UltimateApp) {
    val edition = AboutInfo.editionName(BuildConfig.FLAVOR)
    var show by remember { mutableStateOf(NewsSeen.last(app) == null) }
    if (!show) return
    fun done() { NewsSeen.saw(app); show = false }
    // Where Alfie lives, he does the welcoming.
    if (BuildConfig.HAS_ORB) { FirstRun(::done); return }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = ::done,
        title = { Text("Welcome to $edition") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(Pitch.text(edition, app.tools.size), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(::done) { Text("Got it") } },
        dismissButton = {
            TextButton({ shareWhatItIs(context, edition, app.tools.size) }) { Text("Share what it is") }
        },
    )
}

fun shareWhatItIs(context: Context, edition: String, tools: Int) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Pitch.text(edition, tools)), "Share what $edition is"))
}

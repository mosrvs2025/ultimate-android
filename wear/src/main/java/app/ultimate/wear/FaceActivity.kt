package app.ultimate.wear

import app.ultimate.orb.Mood
import app.ultimate.orb.AlfieFace
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** Puts the Alfie watch face on the watch. The face is a separate little app because Android wants it that way; it holds no code. */
class FaceActivity : ComponentActivity() {
    private var resumed by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { WatchPage(0.75f) { FaceScreen(resumed) } } }
    override fun onResume() { super.onResume(); resumed++ }

    enum class State(val short: String) { Get("Tap to get it"), Update("An update is ready"), Ready("On your watch") }

    companion object {
        const val FACE = "app.ultimate.face"
        /** What Android's installer last said. */
        val news = MutableStateFlow<String?>(null)
        /** Faces in this format need Wear OS 5. */
        val here get() = android.os.Build.VERSION.SDK_INT >= 34

        fun file(c: Context): File = File(c.cacheDir, "face.apk").also { f -> c.assets.open("face.apk").use { i -> f.outputStream().use { i.copyTo(it) } } }
        fun state(c: Context): State = runCatching {
            val on = c.packageManager.getPackageInfo(FACE, 0).longVersionCode
            val mine = runCatching { c.packageManager.getPackageArchiveInfo(file(c).path, 0)?.longVersionCode }.getOrNull() ?: on
            if (mine > on) State.Update else State.Ready
        }.getOrDefault(State.Get)
    }
}

@Composable
private fun FaceScreen(resumed: Int) {
    val c = LocalContext.current; val news by FaceActivity.news.collectAsState()
    val state = remember(resumed, news) { FaceActivity.state(c) }
    ScalingLazyColumn(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { AlfieEyes(Modifier.size(84.dp)) }
        item { Text("Alfie", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        if (state == FaceActivity.State.Ready) item { Text("It's on your watch. To wear it: hold your finger on the watch face, swipe to the end, tap Add, and pick Alfie.", textAlign = TextAlign.Center, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp)) }
        else {
            item { Text(if (state == FaceActivity.State.Update) "What you pick for the corners shows now, and the corners sit at the edge." else "Your heart rate, battery, steps, date and weather around the time. Five more styles inside.", textAlign = TextAlign.Center, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp)) }
            item { Chip(onClick = { FaceActivity.news.value = null; runCatching { WatchUpdateService.install(c, FaceActivity.file(c), FaceActivity.FACE) }.onFailure { FaceActivity.news.value = "failed:${it.message}" } }, label = { Text(if (state == FaceActivity.State.Update) "Update it" else "Get the watch face") }, colors = litChip(), modifier = Modifier.fillMaxWidth()) }
        }
        if (state == FaceActivity.State.Ready) item { Text("To change the style or colours: hold the face, then tap the pencil.", textAlign = TextAlign.Center, fontSize = 13.sp, color = MaterialTheme.colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp)) }
        news?.takeIf { it.startsWith("failed:") }?.let { n -> item { Text(n.removePrefix("failed:"), textAlign = TextAlign.Center, fontSize = 13.sp, color = MaterialTheme.colors.error) } }
    }
}

/** Him, small, in the clothes he wears. */
@Composable
internal fun AlfieEyes(m: Modifier) {
    val me by Alfie.me.collectAsState(); val c = LocalContext.current; LaunchedEffect(Unit) { Alfie.load(c) }
    AlfieFace(me.look, Mood.Calm, m, style = me.style)
}

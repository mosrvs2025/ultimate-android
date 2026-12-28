package app.ultimate.launcher

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import app.ultimate.core.alive.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.motionOn
import app.ultimate.drive.DriveSignal
import app.ultimate.insights.track
import app.ultimate.mesh.MeshDevices
import app.ultimate.moments.DriveFacts
import app.ultimate.moments.Moment
import app.ultimate.moments.MomentAction
import app.ultimate.moments.MomentDo
import app.ultimate.moments.MomentKind
import app.ultimate.moments.MomentReader
import app.ultimate.moments.Moments
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The moment to show now. Read again every quarter minute, only while the home screen is in front, and at once when a drive changes. */
@Composable
internal fun rememberMoment(repo: LauncherRepo, drive: DriveFacts?): Moment? {
    val owner = LocalLifecycleOwner.current
    val facts by repo.momentFacts.collectAsState()
    val memory by repo.moments.memory.collectAsState()
    val apps by repo.apps.collectAsState()
    LaunchedEffect(owner, drive, apps.size) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { repo.refreshMoments(drive); delay(15_000) } }
    }
    return remember(facts, memory) { facts?.let { Moments.pick(it, memory) } }
}

/** Where the moment goes on the home screen: the card comes in with a small spring and leaves no gap when there is none. */
@Composable
internal fun MomentSlot(repo: LauncherRepo, moment: Moment?, onOpenTool: (String, String?) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = motionOn()
    var naming by remember { mutableStateOf<Moment?>(null) }
    LaunchedEffect(moment?.key) { moment?.let { context.track("moment.${it.kind.name.lowercase()}.shown") } }
    AnimatedContent(moment, contentKey = { it?.key }, transitionSpec = {
        if (motion) (fadeIn() + scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), 0.94f)).togetherWith(fadeOut()).using(SizeTransform(clip = false))
        else androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
    }, label = "moment") { m ->
        if (m != null) MomentCard(m, modifier, onDismiss = {
            context.track("moment.${m.kind.name.lowercase()}.dismissed")
            if (m.key.startsWith("stopped:")) DriveSignal.forgetInterrupted(context)
            if (repo.moments.dismiss(m)) Toast.makeText(context, "OK. No \"${m.kind.label}\" moments for two weeks. Turn them back on in Home settings.", Toast.LENGTH_LONG).show()
        }) { a ->
            context.track("moment.${m.kind.name.lowercase()}.${a.what.name.lowercase()}")
            if (a.what == MomentDo.NameIt) naming = m
            else {
                val ok = run(context, repo, a, onOpenTool)
                if (ok) repo.moments.use(m, finish = m.kind.finishes)
                else Toast.makeText(context, "Couldn't open ${a.label}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    naming?.let { m ->
        val id = m.actions.firstOrNull { it.what == MomentDo.NameIt }?.arg.orEmpty()
        NameDialog(onClose = { naming = null }) { typed ->
            naming = null
            scope.launch {
                (context.applicationContext as UltimateApp).recorder.rename(id, typed)
                    .onSuccess { repo.moments.use(m, finish = false); repo.refreshMoments(null) }
                    .onFailure { Toast.makeText(context, it.message ?: "Couldn't rename it", Toast.LENGTH_LONG).show() }
            }
        }
    }
}

@Composable
private fun NameDialog(onClose: () -> Unit, onName: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, title = { Text("Name this recording") },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton({ onName(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

private fun icon(k: MomentKind) = when (k) {
    MomentKind.Driving -> Icons.Rounded.DirectionsCar; MomentKind.Recording -> Icons.Rounded.KeyboardVoice
    MomentKind.BigVideo -> Icons.Rounded.Movie; MomentKind.SmallVideo -> Icons.Rounded.Compress
}

private val RED = Color(0xFFFF4757)
private val INK = Color(0xFF0B0F14)

/** The card itself. While driving everything is bigger, to be hit at a glance. */
@Composable
internal fun MomentCard(m: Moment, modifier: Modifier = Modifier, onDismiss: () -> Unit, onDo: (MomentAction) -> Unit) {
    val look = LocalLook.current
    val th = LocalLauncherTheme.current
    val shape = RoundedCornerShape(24.dp)
    val driving = m.kind == MomentKind.Driving
    Column(modifier.fillMaxWidth().pushAway(m.key, onDismiss).clip(shape)
        .background(Brush.linearGradient(listOf(th.a.copy(alpha = 0.20f), th.b.copy(alpha = 0.12f))))
        .border(1.dp, Brush.linearGradient(listOf(th.a.copy(alpha = 0.5f), th.b.copy(alpha = 0.25f))), shape).sheen(LocalTilt.current, 24.dp)
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (m.urgent) RED else th.a), contentAlignment = Alignment.Center) {
                Icon(icon(m.kind), null, tint = if (m.urgent) Color.White else INK, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(m.title, color = look.fg, fontSize = if (driving) 19.sp else 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                Text(m.because, color = look.dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Put this away", onClick = onDismiss), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Put this away", tint = look.dim, modifier = Modifier.size(20.dp))
            }
        }
        // Two to a row while driving, so each stays wide; everything else fits on one.
        m.actions.chunked(if (driving) 2 else 3).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { i, a ->
                    val main = r == 0 && i == 0
                    val cam = a.what == MomentDo.StartDashCam
                    val bg = if (cam) RED else if (main) th.a else look.fg.copy(alpha = 0.10f)
                    Box(Modifier.weight(1f).heightIn(min = if (driving) 56.dp else 48.dp).clip(RoundedCornerShape(18.dp)).background(bg)
                        .clickable(role = Role.Button) { onDo(a) }.padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(a.label, color = if (cam) Color.White else if (main) INK else look.fg, fontSize = if (driving) 16.sp else 14.sp, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, fontFamily = look.face)
                    }
                }
            }
        }
    }
}

/** Does what a button says. Sharing always ends in the other app's own screen: nothing is sent until you send it there. */
private fun run(context: Context, repo: LauncherRepo, a: MomentAction, onOpenTool: (String, String?) -> Unit): Boolean = when (a.what) {
    MomentDo.OpenDrive -> { onOpenTool("drive", "car"); true }
    MomentDo.StartDashCam -> { onOpenTool("drive", "car+cam"); true }
    MomentDo.OpenMaps -> repo.launch(a.arg)
    MomentDo.OpenMusic -> startMusic(context, repo, a.arg)
    // Starts watching it (or asks that phone to start its camera, if you allowed this one to), then shows it in Drive mode.
    MomentDo.OtherCamera -> {
        val on = MeshDevices.devices.value.firstOrNull { it.id == a.arg }?.camOn == true
        runCatching { MeshDevices.act(a.arg, if (on) MeshDevices.Action.Watch else MeshDevices.Action.StartCamera) }
        onOpenTool("drive", "car"); true
    }
    MomentDo.Transcript -> open(context, "recorder") { putExtra(MainActivity.EXTRA_ITEM, a.arg).putExtra(MainActivity.EXTRA_SOURCE, "transcript") }
    MomentDo.Shrink -> open(context, "squeeze") { putParcelableArrayListExtra(MainActivity.EXTRA_FILES, arrayListOf(Uri.parse(a.arg))) }
    MomentDo.FitDiscord -> open(context, "squeeze") { putParcelableArrayListExtra(MainActivity.EXTRA_FILES, arrayListOf(Uri.parse(a.arg))).putExtra(MainActivity.EXTRA_SOURCE, "discord") }
    MomentDo.ShareDiscord -> share(context, a.arg, "video/mp4", MomentReader.DISCORD)
    MomentDo.ShareVideo -> share(context, a.arg, "video/mp4", null)
    MomentDo.ShareRecording -> share(context, a.arg, "audio/mp4", null)
    MomentDo.NameIt -> true
}

private fun open(context: Context, tool: String, more: Intent.() -> Intent): Boolean = runCatching {
    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, tool).more())
}.isSuccess

private fun share(context: Context, uri: String, mime: String, pkg: String?): Boolean = runCatching {
    val u = Uri.parse(uri)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, u) }
    context.startActivity((if (pkg != null) send.setPackage(pkg) else Intent.createChooser(send, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

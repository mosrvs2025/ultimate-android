package app.ultimate.home

import android.content.Intent
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.core.GlassCard
import app.ultimate.core.Liquid
import app.ultimate.core.orSay
import app.ultimate.launcher.Chip
import app.ultimate.launcher.SettingsPage
import app.ultimate.orb.OrbService
import app.ultimate.orb.Trial
import app.ultimate.orb.Tries
import app.ultimate.orb.TryState
import app.ultimate.orb.Verdict

/** Trying the new things one at a time, at the top of what's new: what to do, a way there, how it went, and one report at the end. */
@Composable
internal fun TryPanel(app: UltimateApp, ink: Color, onPage: (SettingsPage) -> Unit) {
    val c = LocalContext.current; val tools = remember { app.tools.mapTo(HashSet()) { it.id } }
    val kept by remember { Tries.state(c) }.collectAsState(); val s = kept ?: return
    if (Tries.here(tools).isEmpty()) return
    TryCard(s, tools, ink,
        onGo = { t -> app.insights.count("try.start"); Tries.start(c, t); TryIt.open(c, app, TryIt.Go(t.to, t.steps.first().takeIf { !OrbService.running }), onPage) },
        onLater = { Tries.later(c, it) }, onAnswer = { id, v -> Tries.answer(c, id, v) }, onNote = { id, n -> Tries.note(c, id, n) }, onSend = {
            val text = Tries.report(s, tools, AboutInfo.deviceLine(Build.MANUFACTURER, Build.MODEL), Build.VERSION.RELEASE, AboutInfo.editionName(BuildConfig.FLAVOR), BuildConfig.VERSION_NAME)
            runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "How the new things work").putExtra(Intent.EXTRA_TEXT, text), "Send how it went")) }.orSay(c)
        })
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun TryCard(s: TryState, tools: Set<String>, ink: Color, onGo: (Trial) -> Unit, onLater: (Trial) -> Unit, onAnswer: (String, Verdict) -> Unit, onNote: (String, String) -> Unit, onSend: () -> Unit) {
    val open = Tries.open(s, tools); val here = Tries.here(tools); val going = Tries.of(s.now)?.takeIf { it in here }; val t = going ?: open.firstOrNull()
    val answers = here.mapNotNull { x -> s.answers[x.id]?.let { x to it } }
    // The last one that went wrong, until you said what happened or moved on.
    val wrong = answers.maxByOrNull { it.second.at }?.takeIf { going == null && it.second.verdict != Verdict.Works && it.second.note.isEmpty() }
    var list by remember { mutableStateOf(false) }; var shut by remember { mutableStateOf<String?>(null) }
    GlassCard(title = "Try it with me", accent = ink) {
        Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                wrong != null && shut != wrong.first.id -> {
                    var words by remember(wrong.first.id) { mutableStateOf("") }
                    Text("What went wrong with \u201c${wrong.first.title}\u201d?", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    OutlinedTextField(words, { words = it.take(400) }, placeholder = { Text("What you saw") }, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Save", words.isNotBlank(), ink) { if (words.isNotBlank()) onNote(wrong.first.id, words) else shut = wrong.first.id }
                        Chip("Skip", false, ink) { shut = wrong.first.id }
                    }
                }
                t == null -> Text("You've tried them all. Send me how it went?", color = Color.White, fontSize = 14.sp)
                else -> {
                    if (answers.isEmpty() && going == null) Text("${open.size} new things, one at a time. I'll ask how each one went.", color = Liquid.dim, fontSize = 13.sp)
                    Text(t.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    t.need?.let { Text("You need: ${it.replaceFirstChar(Char::lowercase)}", color = ink, fontSize = 13.sp) }
                    t.steps.forEachIndexed { i, x -> Row { Text("${i + 1}", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(20.dp)); Text(x, color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp, lineHeight = 20.sp) } }
                    if (going != null) {
                        Text(t.ask, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Verdict.entries.forEach { v -> Chip(v.label, false, ink) { onAnswer(t.id, v) } } }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(if (going != null) "Take me back" else "Take me there", going == null, ink) { onGo(t) }
                        if (going != null || open.size > 1) Chip("Later", false, ink) { onLater(t) }
                    }
                }
            }
            if (answers.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Send how it went", t == null, ink) { onSend() }
                    Chip(if (list) "Hide answers" else "${answers.size} of ${here.size} tried", false, ink) { list = !list }
                }
                if (list) answers.forEach { (x, a) -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 40.dp)) {
                    val (icon, tint) = when (a.verdict) { Verdict.Works -> Icons.Rounded.CheckCircle to ink; Verdict.Partly -> Icons.Rounded.RemoveCircle to Color(0xFFFFC46B); Verdict.No -> Icons.Rounded.Error to Color(0xFFFF8A8A) }
                    Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { Text(x.title, color = Color.White, fontSize = 14.sp); Text(a.note.ifEmpty { a.verdict.report.replaceFirstChar(Char::uppercase) }, color = Liquid.dim, fontSize = 12.sp) }
                    Chip("Again", false, ink) { onGo(x) }
                } }
            }
        }
    }
}

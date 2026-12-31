package app.ultimate.inlight

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.alive.Button
import app.ultimate.core.alive.FilterChip
import app.ultimate.core.alive.IconButton
import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import app.ultimate.journal.JournalPage
import app.ultimate.journal.JournalStore
import app.ultimate.journal.Photo

internal val Trip.inks get() = hues.map { Color(it) }
@Composable internal fun Head(text: String, onBack: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Pale) }; Text(text, color = Pale, fontSize = 21.sp) }

/** [flash] is false for whoever may not have the flashing ones: they aren't shown. */
@Composable
internal fun PickFace(flash: Boolean, torch: Boolean, taste: LightTaste, past: List<JournalPage>, store: JournalStore?, onExit: () -> Unit, onAsk: () -> Unit, onPick: (Trip) -> Unit) { var open by remember { mutableStateOf<JournalPage?>(null) }
    open?.let { p -> androidx.activity.compose.BackHandler { open = null }; Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) { Head(p.title.removePrefix("Inner light: "), { open = null }); p.photos.firstOrNull()?.let { if (store != null) Photo(store, it, 1_000, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp))) }; if (p.voice.isNotEmpty() && store != null) app.ultimate.journal.HearIt(store.voice(p.voice), Modifier.padding(top = 12.dp)); Text(p.text.lines().drop(1).filter { it.trim() != "#innerlight" }.joinToString("\n").trim(), Modifier.padding(vertical = 14.dp), color = Pale, fontSize = 17.sp, lineHeight = 25.sp) }; return }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 20.dp), Arrangement.spacedBy(12.dp)) { Head("Inner light", onExit)
        val all = Trip.entries.filter { (flash && torch) || !it.flashes }.sortedBy { it == Trip.Speed }
        if (!torch) Text("This phone has no flashlight, so there is only the sound.", Modifier.padding(horizontal = 4.dp), color = Dim, fontSize = 14.sp)
        val rest = if (flash && torch) { Big(all[0], onPick); all.drop(1) } else all
        rest.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { two.forEach { Small(it, if (it == Trip.Speed && taste.known) "Yours is ${taste.best.toInt()} a second" else it.line, Modifier.weight(1f), onPick) }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
        val seen = past.filter { it.photos.isNotEmpty() }.take(20)
        if (seen.isNotEmpty() && store != null) { Text("What you saw", Modifier.padding(start = 4.dp, top = 8.dp), color = Pale, fontSize = 17.sp); Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { seen.forEach { p -> Photo(store, p.photos[0], 300, Modifier.size(104.dp).clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Open") { open = p }) } } }
        TextButton(onAsk) { Text(if (flash) "Health questions" else "The flashing ones are off because of your answers. Change them") } } }

@Composable private fun Frame(t: Trip, modifier: Modifier, onPick: (Trip) -> Unit, content: @Composable BoxScope.() -> Unit) { val shape = RoundedCornerShape(28.dp); Box(modifier.clip(shape).background(Brush.linearGradient(listOf(t.inks[0].copy(alpha = 0.26f), Color(0xFF0D0B1C), t.inks[1].copy(alpha = 0.16f)))).border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.03f))), shape).clickable(onClickLabel = "Choose") { onPick(t) }, content = content) }
@Composable private fun Big(t: Trip, onPick: (Trip) -> Unit) = Frame(t, Modifier.fillMaxWidth().height(230.dp), onPick) { Moving(t.motif.shapes, t.inks, Modifier.align(Alignment.CenterEnd).size(250.dp).offset(x = 36.dp)); Column(Modifier.align(Alignment.BottomStart).background(Brush.verticalGradient(listOf(Color.Transparent, Night.copy(alpha = 0.85f)))).fillMaxWidth().padding(18.dp)) { Text(t.title, color = Pale, fontSize = 28.sp, fontWeight = FontWeight.SemiBold); Text(t.line, color = Dim, fontSize = 15.sp) } }
@Composable private fun Small(t: Trip, line: String, modifier: Modifier, onPick: (Trip) -> Unit) = Frame(t, modifier.height(196.dp), onPick) { Moving(t.motif.shapes, t.inks, Modifier.align(Alignment.TopCenter).size(124.dp).padding(top = 8.dp), if (t == Trip.Rain) 0.7f else 1f); Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) { Text(t.title, color = Pale, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text(line, color = Dim, fontSize = 13.sp, lineHeight = 17.sp, minLines = 2, maxLines = 2) } }

/** All of it on one page, and one tap. */
@Composable
internal fun AskFace(onBack: () -> Unit, onDone: (any: Boolean) -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 18.dp)) { Head("Is flashing safe for you?", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Text("It can set off a seizure, even in people who never had one, and closed eyes don't protect you. Is any of these true for you?", color = Pale, fontSize = 16.sp, lineHeight = 22.sp)
        LightRules.ever.forEach { Row(Modifier.padding(top = 11.dp)) { Box(Modifier.padding(top = 7.dp, end = 11.dp).size(7.dp).background(Gold, RoundedCornerShape(4.dp))); Text(it, color = Pale, fontSize = 15.sp, lineHeight = 20.sp) } }
        Text("Asked once every three months. Your answer stays on this phone. It isn't a medical check: if you aren't sure, ask a doctor first.", Modifier.padding(vertical = 14.dp), color = Dim, fontSize = 13.sp) }
    Button({ onDone(false) }, Modifier.fillMaxWidth()) { Text("None of these") }; OutlinedButton({ onDone(true) }, Modifier.fillMaxWidth().padding(vertical = 10.dp)) { Text("At least one") } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadyFace(t: Trip, first: Boolean, minutes: Int, onMinutes: (Int) -> Unit, sound: Sound, onSound: (Sound) -> Unit, talks: Boolean, onTalks: (Boolean) -> Unit, swells: Boolean, onBack: () -> Unit, onGo: () -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) { Head("", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Moving(t.motif.shapes, t.inks, Modifier.size(230.dp))
        Text(t.title, color = Pale, fontSize = 30.sp, fontWeight = FontWeight.SemiBold); val dark = t == Trip.Rain
        Text(if (first) "A soft minute first, to see how you like it. Then it's all yours." else if (dark) "Lie down and listen." else "Lie back and close your eyes. Hold the phone or prop it up a forearm away, flashlight towards your face.", color = Dim, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
        if (!first && t.lengths.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (t.lengths + t.minutes).distinct().sorted().forEach { m -> FilterChip(minutes == m, { onMinutes(m) }, { Text("$m min") }) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { Sound.entries.forEach { s -> if (!(dark && s == Sound.Quiet)) FilterChip(sound == s, { onSound(s) }, { Text(s.label) }) }; FilterChip(talks, { onTalks(!talks) }, { Text("Alfie's voice") }) }
        when (sound) { Sound.Ears -> "A different low tone in each ear, as far apart as the flashes. It needs headphones."; Sound.Quiet -> "Start your own music before, and it plays on."; else -> null }?.let { Text(it, color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
        if (first) Text("Stop if you twitch, feel sick, dizzy or scared, or your head hurts, and don't do it again. The first times are better with someone near." + if (!swells) " Your flashlight has only one brightness, so start further away." else "", color = Dim, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
        Text(if (dark) "A volume button stops it" else "A volume button stops it, or turn the phone away", color = Gold, fontSize = 14.sp, textAlign = TextAlign.Center) }
    if (t.flashes) Text(LightRules.NOW, Modifier.padding(top = 8.dp), color = Pale, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
    Button(onGo, Modifier.fillMaxWidth().height(76.dp).padding(vertical = 10.dp)) { Text(if (t.flashes) "That's me. Start" else "Start", fontSize = 18.sp) } }

/** Nearly black, because you don't look at it. All of it is one button. */
@Composable
internal fun OnFace(flashes: Boolean, onTap: () -> Unit, onStop: () -> Unit) { val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { onStop(); true }.focusRequester(focus).focusable().pointerInput(Unit) { detectTapGestures { onTap() } }.semantics { onClick("It's strong now") { onTap(); true } }.systemBarsPadding().padding(24.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        Spacer(Modifier.height(1.dp)); Text((if (flashes) "Tap when it gets strong\n\n" else "") + "A volume button stops it", color = Dim, fontSize = 18.sp, textAlign = TextAlign.Center); OutlinedButton(onStop, Modifier.fillMaxWidth().height(72.dp)) { Text("Stop") } } }

/** It hardly began, or it was for falling asleep: nothing to ask. */
@Composable
internal fun ShortFace(end: LightEngine.End, slowed: Boolean, onBack: () -> Unit, onAgain: () -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Moving(listOf(Shape.Rings), listOf(Color(0xFF8FB8FF), Color(0xFFC4B5FD)), Modifier.size(200.dp), 0.7f)
    Text(end.title, color = Pale, fontSize = 28.sp, fontWeight = FontWeight.SemiBold); Text(if (slowed) "Your flashlight couldn't blink evenly, so it breathed instead." else end.more, color = Dim, fontSize = 16.sp, textAlign = TextAlign.Center)
    Button(onAgain, Modifier.fillMaxWidth().padding(top = 14.dp)) { Text("Again") }; TextButton(onBack) { Text("Done") } }

private class Line(val color: Color, val points: MutableList<Offset> = mutableStateListOf())
private val Inks = listOf(Color(0xFFFFFFFF), Color(0xFFFFD166), Color(0xFFFF6B8A), Color(0xFFB07CFF), Color(0xFF4DA3FF), Color(0xFF3DDCB0))

/** Your finger, up to twelve times around. */
@Composable
internal fun DrawFace(onBack: () -> Unit, onDone: (Bitmap) -> Unit) { val lines = remember { mutableStateListOf<Line>() }; var ink by remember { mutableStateOf(Inks[1]) }; var turns by remember { mutableIntStateOf(6) }; var size by remember { mutableStateOf(IntSize.Zero) }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp)) { Head("Draw what you saw", onBack)
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Color.Black).clipToBounds().pointerInput(Unit) { size = this.size; detectDragGestures(onDragStart = { lines += Line(ink).also { l -> l.points += it } }) { ch, _ -> ch.consume(); lines.lastOrNull()?.points?.add(ch.position) } }) {
            if (lines.isEmpty()) for (k in 0 until turns) { val a = Math.toRadians(360.0 * k / turns); drawLine(Color.White.copy(alpha = 0.10f), center, center + Offset((kotlin.math.cos(a) * this.size.width / 2).toFloat(), (kotlin.math.sin(a) * this.size.width / 2).toFloat()), 1.dp.toPx()) }
            for (l in lines) for (k in 0 until turns) { val a = Math.toRadians(360.0 * k / turns); fun at(p: Offset): Offset { val d = p - center; val s = kotlin.math.sin(a).toFloat(); val o = kotlin.math.cos(a).toFloat(); return center + Offset(d.x * o - d.y * s, d.x * s + d.y * o) }; for (i in 1 until l.points.size) drawLine(l.color, at(l.points[i - 1]), at(l.points[i]), 3.dp.toPx(), StrokeCap.Round) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Inks.forEach { q -> Box(Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).background(if (q == ink) q else q.copy(alpha = 0.4f)).pointerInput(q) { detectTapGestures { ink = q } }) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Once", 6 to "Six ways", 12 to "Twelve").forEach { (n, t) -> FilterChip(turns == n, { turns = n }, { Text(t) }) }; if (lines.isNotEmpty()) TextButton({ lines.removeAt(lines.lastIndex) }) { Text("Undo") } }
        Button({ onDone(paint(lines, turns, size)) }, Modifier.fillMaxWidth(), enabled = lines.isNotEmpty() && size.width > 0) { Text("Use this") } } }

private fun paint(lines: List<Line>, turns: Int, size: IntSize): Bitmap { val s = 1_200; val q = s.toFloat() / size.width; val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.BLACK); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 9f; strokeCap = android.graphics.Paint.Cap.ROUND }
    for (k in 0 until turns) { c.save(); c.rotate(360f * k / turns, s / 2f, s / 2f); for (l in lines) { p.color = l.color.toArgb(); for (i in 1 until l.points.size) c.drawLine(l.points[i - 1].x * q, l.points[i - 1].y * q, l.points[i].x * q, l.points[i].y * q, p) }; c.restore() }; return b }

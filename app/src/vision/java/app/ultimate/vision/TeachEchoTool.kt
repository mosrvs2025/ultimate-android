package app.ultimate.vision

import androidx.lifecycle.compose.LifecycleStartEffect
import app.ultimate.core.glassFill
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.School
import app.ultimate.core.alive.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.ultimate.core.alive.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ultimate.core.alive.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ultimate.UltimateApp
import app.ultimate.air.AirGestures
import app.ultimate.air.HandPose
import app.ultimate.core.LibraryItem
import app.ultimate.core.Tool
import app.ultimate.core.ToolLaunch
import app.ultimate.echo.EchoTool
import app.ultimate.echo.GestureBrain
import app.ultimate.echo.GestureModel
import app.ultimate.echo.LearnedNames
import app.ultimate.echo.EchoKnows
import app.ultimate.echo.EchoMeter
import app.ultimate.echo.EchoSight
import app.ultimate.echo.Sight
import app.ultimate.echo.SonarHistory
import app.ultimate.echo.TeachBoard
import app.ultimate.echo.Teaching
import kotlinx.coroutines.launch
import app.ultimate.echo.SonarState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Teach Echo: the camera watches your hand and labels the sonar, so Echo learns your gestures by sound and can then
 * recognise them with the camera off. Nothing is uploaded; the examples stay in the app.
 */
class TeachEchoTool(private val app: UltimateApp) : Tool {
    override val id = "echo-teach"
    override val title = "Teach Echo"
    override val tagline = "Show the camera a few gestures; Echo learns them by sound, for use with the camera off"
    override val icon = Icons.Rounded.School
    override val acceptedMimePrefixes = emptyList<String>()
    override val headline: StateFlow<String> = MutableStateFlow("Gestures without the camera")
    override val library: StateFlow<List<LibraryItem>> = MutableStateFlow(emptyList())
    override fun opensOwnScreen(item: LibraryItem) = false
    override suspend fun remove(id: String, deleteFile: Boolean) = false
    override suspend fun refresh() = Unit

    private sealed interface Step {
        data object Choose : Step
        data class Show(val index: Int) : Step
        data class Rest(val secondsLeft: Int) : Step
        data object Training : Step
        data class Result(val brain: GestureBrain) : Step
        data object Try : Step
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable
    override fun Screen(onExit: () -> Unit, launch: ToolLaunch) {
        val context = LocalContext.current
        val haptics = LocalHapticFeedback.current
        val echo = app.tools.firstOrNull { it.id == "echo" } as? EchoTool
        if (echo == null) { Text("Teach Echo needs Echo, which this edition doesn't have."); return }
        var step by remember { mutableStateOf<Step>(Step.Choose) }
        BackHandler { if (step is Step.Choose) onExit() else step = Step.Choose }
        var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
        var existing by remember { mutableStateOf(echo.sonar.learned) }
        val chosen = remember { mutableStateListOf<String>().apply { addAll(Teaching.next(echo.sonar.learned?.examples)) } }
        val history = remember { SonarHistory() }
        // What this go has taught it so far.
        var teach by remember { mutableStateOf(Teaching(history, existing?.examples)) }
        val sight = remember { Sight() }
        var note by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
        var knows by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
        LaunchedEffect(existing) { knows = existing?.let { b -> withContext(Dispatchers.Default) { b.examples.accuracy() } }.orEmpty() }
        val pose = remember { MutableStateFlow<HandPose?>(null) }
        val hand by pose.collectAsStateWithLifecycle()
        val detector = remember { AirGestures(mirrored = true) }
        fun begin() { teach = Teaching(history, existing?.examples); note = null; detector.reset(); history.clear(); step = Step.Show(0) }
        val sonarState by echo.sonar.state.collectAsStateWithLifecycle()
        val learnedLast by echo.sonar.lastLearned.collectAsStateWithLifecycle()

        val sensing = step !is Step.Choose && step !is Step.Result && step !is Step.Training
        val view = LocalView.current
        // The sonar runs while teaching and trying; its frames go into the short history the camera labels from.
        LifecycleStartEffect(sensing) {
            // Only stop the sonar on the way out if teaching started it; Echo may have been running already.
            var startedHere = false
            if (sensing) {
                view.keepScreenOn = true
                echo.sonar.onFeatures = { t, f -> history.add(t, f) }
                if (!echo.sonar.running) { echo.sonar.start(); startedHere = true }
            }
            onStopOrDispose { echo.sonar.onFeatures = null; view.keepScreenOn = false; if (startedHere) echo.sonar.stop() }
        }

        LaunchedEffect(sensing) { if (sensing) echo.sonar.state.collect { (it as? SonarState.Running)?.let { r -> sight.add(r.frame) } } }
        // The camera labels the sound: a recognised gesture cuts out the sonar around it. One watcher for the whole gesture: a new camera picture must
        // never call off the example that is just being kept.
        LaunchedEffect(step) {
            val s = step as? Step.Show ?: return@LaunchedEffect; val want = chosen.getOrNull(s.index) ?: return@LaunchedEffect
            detector.reset(); detector.wanting = want; note = null; var tip = System.currentTimeMillis(); var lastDid = 0L; var moved = 0L; var palm: Pair<Float, Float>? = null
            fun full() = teach.of(want).size >= PER_GESTURE
            try { kotlinx.coroutines.coroutineScope {
                val room = launch { while (true) { delay(700); val now = System.currentTimeMillis()
                    // Moments with no gesture and no moving hand teach it what nothing sounds like.
                    if (now - lastDid > 1_500 && now - moved > 900) teach.rest(now, PER_GESTURE * chosen.size)
                    if (now - tip > 7_000 && !full() && echo.sonar.state.value is SonarState.Running) { tip = now
                        note = (if (pose.value == null) "Bring your hand into the picture" else if (want == "hold") "Hold it still a bit longer" else "Make it one clear, wide movement") to false } } }
                pose.collect { p ->
                    val now = System.currentTimeMillis(); if (p != null) { val q = p.palm; palm?.let { if (kotlin.math.hypot(it.first - q.first, it.second - q.second) > 0.015f) moved = now }; palm = q }
                    if (full() || detector.feed(p, now) == null) return@collect
                    lastDid = now; tip = now
                    launch {
                        delay(150) // the sound of the gesture's end arrives a moment after the camera sees it
                        if (full()) return@launch
                        note = when (teach.take(want, System.currentTimeMillis())) {
                            Teaching.Outcome.Kept -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); (if (full()) "✓ ${LearnedNames.label(want)} is done" else "✓ Got it. Again") to true }
                            Teaching.Outcome.Unheard -> "I saw it, but Echo didn't hear your hand. Come closer, 15 to 40 cm" to false
                            Teaching.Outcome.Starting -> "One moment, Echo is still starting" to false
                        }
                        if (full()) { room.cancel(); delay(1_100); step = if (s.index + 1 < chosen.size) Step.Show(s.index + 1) else Step.Rest(REST_S) }
                    }
                }
            } } finally { detector.wanting = null }
        }
        // The rest: a few seconds of stillness, sampled twice a second, then the score.
        val resting = step is Step.Rest
        LaunchedEffect(resting) {
            if (!resting) return@LaunchedEffect
            for (left in REST_S downTo 1) {
                step = Step.Rest(left)
                repeat(2) { delay(500); teach.rest(System.currentTimeMillis(), PER_GESTURE * chosen.size + 2 * REST_S) }
            }
            // Your new examples come on top of what it knew, so it gets better each time.
            step = Step.Training
            val merged = GestureBrain.merge(existing?.examples, teach.samples)
            step = Step.Result(withContext(Dispatchers.Default) { GestureBrain.build(merged) })
        }

        Scaffold(topBar = { TopAppBar(title = { Text("Teach Echo") }, navigationIcon = { IconButton({ if (step is Step.Choose) onExit() else step = Step.Choose }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val s = step) {
                    Step.Choose -> {
                        Text("Your phone makes a very high chirp and listens for it bouncing off your hand, like a bat. Show the camera a few gestures and Echo learns what each one sounds like, so it knows them later with the camera off.", style = MaterialTheme.typography.bodyLarge)
                        Text("Prop the phone up facing you, its bottom edge toward your hand, and keep your hand about 15–40 cm away.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Gestures to teach", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LearnedNames.TEACHABLE.forEach { (kind, label) ->
                                FilterChip(kind in chosen, { if (kind in chosen) chosen -= kind else chosen += kind }, { Text(label) })
                            }
                        }
                        existing?.let { b ->
                            Text("What Echo knows", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); EchoKnows(b.examples, knows)
                            val few = LearnedNames.TEACHABLE.filter { b.examples.count(it.first) in 1 until GestureBrain.MIN_PER_GESTURE }
                            if (few.isNotEmpty()) Text("${few.joinToString { it.second }} could use more examples: ${GestureBrain.MIN_PER_GESTURE} or more each. New ones are added to what it knows.", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!allowed) Button({ ask.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") }
                            else Button({ begin() }, enabled = chosen.isNotEmpty()) { Text("Start teaching") }
                            if (existing != null) OutlinedButton({ step = Step.Try }) { Text("Try with the camera off") }
                        }
                        if (existing != null) TextButton({ GestureBrain.forget(context); echo.sonar.learned = null; existing = null }) { Text("Forget what Echo learned") }
                    }
                    is Step.Show -> {
                        val kind = chosen[s.index]
                        TeachBoard(LearnedNames.label(kind), HOW[kind] ?: "Do it clearly, then let your hand rest a moment.", "${s.index + 1} of ${chosen.size}", PER_GESTURE, teach, kind, sight,
                            (sonarState as? SonarState.Failed)?.why ?: note?.first, sonarState !is SonarState.Failed && note?.second == true) { m ->
                            Box(m) { GestureCamera(true, pose); HandLines(hand) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (teach.of(kind).isNotEmpty()) TextButton({ teach.undo(kind); note = null }) { Text("Undo the last one") }
                            TextButton({ teach.drop(kind); step = if (s.index + 1 < chosen.size) Step.Show(s.index + 1) else Step.Rest(REST_S) }) { Text("Skip this one") }
                        }
                    }
                    is Step.Rest -> {
                        Text("Now rest your hand", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Keep still for ${s.secondsLeft} s, so Echo learns what nothing sounds like and doesn't mistake it for a gesture.", style = MaterialTheme.typography.bodyLarge)
                        LinearProgressIndicator({ 1f - s.secondsLeft / REST_S.toFloat() }, Modifier.fillMaxWidth())
                    }
                    Step.Training -> {
                        Text("Learning…", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Echo is comparing its two ways of learning on your examples. This takes a few seconds.", style = MaterialTheme.typography.bodyLarge)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is Step.Result -> {
                        val acc = remember(s.brain) { s.brain.examples.accuracy() }
                        Text("How well Echo tells them apart", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Each example was hidden in turn and recognised from the others, so this is an honest score from your own gestures. Above about 80% works well; lower ones get mixed up.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        acc.entries.sortedBy { it.key == GestureModel.NONE }.forEach { (k, a) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (k == GestureModel.NONE) "Nothing" else LearnedNames.label(k), Modifier.fillMaxWidth(0.32f), fontWeight = FontWeight.SemiBold)
                                LinearProgressIndicator({ a.toFloat() }, Modifier.weight(1f).padding(horizontal = 8.dp),
                                    color = if (a >= 0.8) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                Text("%.0f%%".format(a * 100), Modifier.size(width = 44.dp, height = 20.dp))
                            }
                        }
                        Text(s.brain.report.note, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                            color = if (s.brain.usesNet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ GestureBrain.save(context, s.brain); echo.sonar.learned = s.brain; existing = s.brain; step = Step.Try }) { Text("Keep and try it") }
                            OutlinedButton({ step = Step.Choose }) { Text("Teach again") }
                        }
                    }
                    Step.Try -> {
                        Text("Camera off", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Echo is listening on its own now. Do the gestures you taught; each one it hears shows up here, and can start a Rule (\"When Echo hears a swipe left…\").", style = MaterialTheme.typography.bodyLarge)
                        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(24.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                            val now = System.currentTimeMillis()
                            val shown = learnedLast?.takeIf { now - it.second < 1_500 }
                            val sc by animateFloatAsState(if (shown != null) 1f else 0.8f, label = "heard")
                            Text(shown?.let { LearnedNames.label(it.first) } ?: "Listening…", Modifier.graphicsLayer { scaleX = sc; scaleY = sc },
                                fontSize = if (shown != null) 40.sp else 22.sp, fontWeight = FontWeight.Black)
                            SonarStatus(sonarState, history, Modifier.align(Alignment.BottomCenter).padding(10.dp))
                        }
                        existing?.let { b -> val t = sight.tick
                            val shares = remember(t, b) { history.window(System.currentTimeMillis())?.let { b.shares(it) }.orEmpty() }
                            EchoSight(sight, Modifier.fillMaxWidth().aspectRatio(1.5f))
                            Text("What it sounds like right now", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { (b.labels.filter { it != GestureModel.NONE } + GestureModel.NONE).forEach { k -> val v = shares[k] ?: 0f; EchoMeter(if (k == GestureModel.NONE) "Nothing" else LearnedNames.label(k), v, "${Math.round(v * 100)}%") } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // The last step: make a gesture do something.
                            app.tools.firstOrNull { it.id == "rules" }?.let { rules ->
                                Button({ app.shell.open(rules, ToolLaunch(query = "When Echo hears a swipe left, ")) }) { Text("Make a gesture do something") }
                            }
                            OutlinedButton({ begin() }) { Text("Teach more") }
                            TextButton({ step = Step.Choose }) { Text("Done") }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val PER_GESTURE = 6
        const val REST_S = 5
        val HOW = mapOf(
            "swipe_left" to "Sweep your open hand from right to left across the phone, then rest.",
            "swipe_right" to "Sweep your open hand from left to right across the phone, then rest.",
            "swipe_up" to "Sweep your hand upward past the phone, then rest.",
            "swipe_down" to "Sweep your hand downward past the phone, then rest.",
            "push" to "Move your open palm toward the phone, about 15 cm, then rest.",
            "pull" to "Start close, then draw your palm away from the phone, then rest.",
            "hold" to "Hold your open palm still in front of the phone for a second.",
        )
    }
}

/** The hand as the camera understands it, so you can see that it does. */
@Composable
private fun HandLines(hand: HandPose?) { val h = hand?.takeIf { it.points.size >= 21 } ?: return
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        fun o(p: Pair<Float, Float>) = androidx.compose.ui.geometry.Offset((1 - p.first) * size.width, p.second * size.height)
        app.ultimate.air.HAND_BONES.forEach { (a, b) -> drawLine(Color.White.copy(alpha = 0.85f), o(h.points[a]), o(h.points[b]), 2.5.dp.toPx()) }; h.points.forEach { drawCircle(Color(0xFF3DDC97), 3.dp.toPx(), o(it)) }
    } }

/** Whether the sonar is hearing anything, so a silent microphone is noticed while teaching. */
@Composable
private fun SonarStatus(state: SonarState, history: SonarHistory, modifier: Modifier) {
    val now = System.currentTimeMillis()
    val text = when (state) {
        is SonarState.Failed -> "Echo: ${state.why}"
        SonarState.Off, SonarState.Warming -> "Echo is starting…"
        is SonarState.Running -> if (history.lively(now)) "Echo hears your hand" else "Echo is listening"
    }
    Text(text, modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
}

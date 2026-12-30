package app.ultimate.wear

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import app.ultimate.strings.*
import kotlin.math.pow
import kotlin.math.sqrt

/** Six strings across the watch. Any two of them fit together, wherever the crown puts them. */
internal object WristHarp { const val COUNT = 6; val steps = listOf(0, 2, 4, 7, 9)
    /** The note of string [i], lowest at the bottom, [up] steps higher. */
    fun hz(i: Int, up: Int): Float { val n = i + up; return 261.63f * 2f.pow((Math.floorDiv(n, 5) * 12 + steps[Math.floorMod(n, 5)]) / 12f) }
    fun strung(up: Int) = AirHarp(Notes.Free).apply { for (i in 0 until COUNT) { val y = 0.86f - i * 0.144f; val half = sqrt((0.2f - (y - 0.5f).pow(2)).coerceAtLeast(0.01f)); add(Spot(0.5f - half, y), Spot(0.5f + half, y), hz(i, up)) } }
    val range = -5..7 }

/** A small harp on the wrist: stroke across it, and each string sounds and taps. The crown moves it up and down. */
class StringsActivity : ComponentActivity() { private val out = PluckOut(); private val vib by lazy { getSystemService(Vibrator::class.java) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); val p = getSharedPreferences("strings", MODE_PRIVATE)
        setContent { var up by remember { mutableIntStateOf(p.getInt("up", 0).coerceIn(WristHarp.range)) }; val scene = remember { StringScene() }; val harp = remember(up) { WristHarp.strung(up) }; var frame by remember { mutableLongStateOf(0L) }; var go by remember { mutableIntStateOf(0) }; var fresh by remember { mutableStateOf(true) }
            // Drawn only while something swings.
            LaunchedEffect(go) { var before = 0L; while (scene.moving) { val t = withFrameNanos { it }; if (before != 0L) scene.advance(((t - before) / 1e9f).coerceIn(0.001f, 0.05f)); before = t; frame = t } }
            StringsPage(harp, scene, frame, fresh, { by -> up = (up + by).coerceIn(WristHarp.range); p.edit().putInt("up", up).apply() }) { a, b, ms -> val hit = harp.touch(a, b, ms, System.currentTimeMillis())
                for (x in hit) { out.pluck(x, 1f, Sound.Harp); harp.strings.firstOrNull { it.id == x.id }?.let { scene.struck(x, it) }; runCatching { vib?.vibrate(VibrationEffect.createOneShot(12, (70 + 150 * x.power).toInt())) } }; if (hit.isNotEmpty()) { go++; fresh = false } } } }
    override fun onResume() { super.onResume(); out.start() }
    override fun onPause() { out.stop(); super.onPause() } }

@Composable internal fun StringsPage(harp: AirHarp, scene: StringScene, frame: Long, hint: Boolean, onTurn: (Int) -> Unit, onTouch: (Spot, Spot, Long) -> Unit) { val crown = remember { FocusRequester() }; val u = LocalDensity.current.density; var wound by remember { mutableFloatStateOf(0f) }
    val turn by rememberUpdatedState(onTurn); val touch by rememberUpdatedState(onTouch); LaunchedEffect(Unit) { runCatching { crown.requestFocus() } }
    Box(Modifier.fillMaxSize().onRotaryScrollEvent { e -> wound += e.verticalScrollPixels / (40f * u); val by = wound.toInt(); if (by != 0) { wound -= by; turn(by) }; true }.focusRequester(crown).focusable().semantics { contentDescription = "Six strings. Stroke across them; the crown moves them up and down" }
        .pointerInput(Unit) { fun spot(o: Offset) = Spot(o.x / size.width, o.y / size.height)
            awaitEachGesture { val d = awaitFirstDown(); var was = d.position; var at = d.uptimeMillis
            while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if (e.position != was) { touch(spot(was), spot(e.position), (e.uptimeMillis - at).coerceAtLeast(1)); was = e.position; at = e.uptimeMillis }; if (!e.pressed) break } } }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { @Suppress("UNUSED_EXPRESSION") frame; with(scene) { draw(harp.strings, density * 0.8f) { Offset(it.x * size.width, it.y * size.height) } } }
        if (hint) Text("Stroke up or down", Modifier.offset(y = 1.dp), fontSize = 14.sp, color = Color.White) } }

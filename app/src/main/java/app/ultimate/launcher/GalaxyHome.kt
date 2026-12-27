package app.ultimate.launcher

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import app.ultimate.UltimateApp
import app.ultimate.core.AliveField
import app.ultimate.core.Signal
import app.ultimate.core.AliveHeart
import app.ultimate.core.SkyLook
import app.ultimate.core.sky
import kotlin.math.roundToInt

/** How finely the stars follow a tilt: coarse enough that a hand's tremble doesn't paint the sky again. Pure. */
internal fun starStep(tilt: Offset): Offset = Offset((tilt.x * 40).roundToInt() / 40f, (tilt.y * 40).roundToInt() / 40f)

/**
 * The living sky behind home. It moves freely for a few seconds after you come home or touch it. After that it drifts, ten pictures a second, or with [drifts]
 * off it rests and costs nothing. Its gas takes [accent]'s two colours and its stars move apart with [tilt].
 */
@Composable
internal fun GalaxyHome(field: AliveField, accent: Palette, tilt: Tilt?, homePresses: Int, drifts: Boolean = false) {
    SideEffect { if (field.drifts != drifts) field.drifts = drifts }
    AliveHeart(field)
    LaunchedEffect(homePresses) { field.wake() }
    LaunchedEffect(field) { Whirls.flow.collect { field.whirl(it) } }
    Ripples(field)
    val lean by remember(tilt) { derivedStateOf { tilt?.let { starStep(it.at) } ?: Offset.Zero } }
    val how = remember(accent, tilt) { SkyLook(quiet = 0.22f, a = accent.a, b = accent.b) { lean } }
    Spacer(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.sky(field, how))
}

/** Circles drawn in the air with the watch, on their way to the sky behind home: 1 clockwise, -1 the other way. Nobody home, nothing happens. */
object Whirls {
    internal val flow = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 2)
    /** What the watch's move is for the sky, or null for a move that isn't a circle. */ fun way(spell: String): Int? = when (spell) { "circle_right" -> 1; "circle_left" -> -1; else -> null }
    fun cast(spell: String) { way(spell)?.let { flow.tryEmit(it) } }
}

/** The galaxy behind home, for what lies over it as glass. Null with any other background. */
internal val LocalGalaxy = androidx.compose.runtime.staticCompositionLocalOf<AliveField?> { null }

/** Makes this a pane of glass: the galaxy behind bends towards its edges. It is part of the galaxy's own picture, so it costs no second drawing. [slot]: 0 or 1. */
internal fun Modifier.pane(slot: Int, round: androidx.compose.ui.unit.Dp): Modifier = composed {
    val field = LocalGalaxy.current ?: return@composed Modifier; val r = with(androidx.compose.ui.platform.LocalDensity.current) { round.toPx() }
    androidx.compose.runtime.DisposableEffect(field, slot) { onDispose { field.pane(slot, 0f, 0f, 0f, 0f, 0f) } }
    Modifier.onGloballyPositioned { val o = it.positionInRoot(); val w = it.size.width / 2f; val h = it.size.height / 2f; field.pane(slot, o.x + w, o.y + h, w, h, minOf(r, w, h)) }
}

/** Which side of the sky a sense comes in from, or null for one that isn't worth a ripple. Pure. */
internal fun skySide(s: Signal): Offset? = when {
    s.source == "watch" && s.kind != "disagree" -> Offset(0f, 0.55f)
    s.source == "spatial" -> Offset(0.5f, 1f)
    s.source == "mesh" && s.kind in setOf("device_joined", "device_back", "you_near", "fling_received") -> Offset(1f, 0.45f)
    s.source == "echo" && (s.kind == "push" || s.kind.startsWith("learned_")) -> Offset(0.5f, 0.98f)
    s.source == "recorder" || s.source == "movement" && s.kind == "saved" -> Offset(0.5f, 0.02f)
    else -> null
}

/** What the phone senses while home is in front reaches the sky too: one ring from the side it came from, and never more than one in ten seconds. */
@Composable
private fun Ripples(field: AliveField) {
    val senses = (LocalContext.current.applicationContext as? UltimateApp)?.senses ?: return
    LaunchedEffect(field) { var last = 0L
        senses.signals.collect { s -> val at = skySide(s) ?: return@collect; val now = System.currentTimeMillis()
            if (now - last > 10_000 && field.room.width > 0) { last = now; field.drop(Offset(at.x * field.room.width, at.y * field.room.height), 0.8f) } } }
}

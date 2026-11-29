package app.ultimate.core

import android.os.SystemClock
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp

/**
 * Shared frame-rate throttle for HUD visualisers: caps live drawing at ~30 fps so sensor traces,
 * blueprint pulses and the seconds arc stay smooth without burning battery at 120 Hz.
 */
object HudFrameCap {
    const val MAX_FPS = 30
    /** Slightly under exact 33.33 ms so 60/90/120 Hz Choreographer ticks lock cleanly to 30 fps instead of dropping to 24 fps. */
    const val MIN_FRAME_NS = 1_000_000_000L / MAX_FPS - 500_000L

    /** True when enough time has passed since [lastEmitNs] to emit a new visualiser frame. */
    fun shouldEmit(nowNs: Long, lastEmitNs: Long, minFrameNs: Long = MIN_FRAME_NS): Boolean =
        lastEmitNs == 0L || (nowNs - lastEmitNs) >= minFrameNs

    /** Clamped delta time in seconds between two monotonic timestamps (prevents jumps after pause). */
    fun dtSeconds(nowNs: Long, lastEmitNs: Long, maxDt: Float = 0.1f): Float {
        if (lastEmitNs == 0L || nowNs <= lastEmitNs) return 0f
        return ((nowNs - lastEmitNs) / 1e9f).coerceIn(0f, maxDt)
    }
}

/** State of a critically damped scalar follower: current [value] and [velocity] (units/s). */
data class DampedState(val value: Float, val velocity: Float = 0f)

/**
 * Exact analytical critically damped spring (damping ratio zeta = 1). Live sensor traces and gauges
 * follow real-world readings smoothly without overshooting or shimmering, and snap immediately when
 * reduced motion is enabled.
 */
object CriticallyDamped {
    const val DEFAULT_OMEGA = 14f

    fun step(
        state: DampedState,
        target: Float,
        dt: Float,
        omega: Float = DEFAULT_OMEGA,
        reducedMotion: Boolean = false,
    ): DampedState {
        if (reducedMotion || dt <= 0f || omega <= 0f) return DampedState(target, 0f)
        val clampedDt = dt.coerceAtMost(0.1f)
        val d = state.value - target
        val b = state.velocity + omega * d
        val decay = exp(-omega * clampedDt)
        val nextValue = target + (d + b * clampedDt) * decay
        val nextVelocity = (state.velocity - omega * b * clampedDt) * decay
        return DampedState(nextValue, nextVelocity)
    }
}

/**
 * Calm breath/heartbeat pulse tempo for living surfaces (e.g. Blueprint maps). Strictly clamped to
 * 50-60 cycles/min so surfaces never flash or strobe, and frozen at [STATIC_LEVEL] under reduced motion.
 */
object PulseTempo {
    const val MIN_CPM = 50f
    const val MAX_CPM = 60f
    const val DEFAULT_CPM = 54f
    const val STATIC_LEVEL = 0.55f

    /** Keeps any requested tempo within the safe slow band [MIN_CPM]..[MAX_CPM]. */
    fun clampCpm(cpm: Float): Float = cpm.coerceIn(MIN_CPM, MAX_CPM)

    /** Smooth sinusoidal pulse in 0..1 at [elapsedMs]. Always returns [STATIC_LEVEL] when [reducedMotion] is true. */
    fun level(elapsedMs: Long, cpm: Float = DEFAULT_CPM, reducedMotion: Boolean = false): Float {
        if (reducedMotion) return STATIC_LEVEL
        val safeCpm = clampCpm(cpm)
        val cycles = (elapsedMs / 60_000.0) * safeCpm
        val wave = 0.5 * (1.0 - cos(2.0 * PI * cycles))
        return wave.toFloat().coerceIn(0f, 1f)
    }
}

/** Shared motion specs and reduced-motion/haptic helpers for the Pulse HUD visual language. */
object HudMotion {
    /** True when Android's animator duration scale is 0 (or non-positive). */
    fun reducedMotion(animatorScale: Float): Boolean = !MotionPrefs.on(animatorScale)

    /** Compose spring for discrete UI state changes; snaps when reduced motion is enabled. */
    fun <T> discreteSpring(motion: Boolean): AnimationSpec<T> =
        if (motion) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium) else snap()

    /** Short overshoot spring for meaningful state changes; snaps when reduced motion is enabled. */
    fun <T> overshootSpring(motion: Boolean): AnimationSpec<T> =
        if (motion) spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow) else snap()
}

/**
 * One shared frame clock per HUD surface, driven by [withFrameNanos], capped at ~30 fps, and
 * automatically frozen whenever the screen is paused/backgrounded, inactive, or reduced motion is on.
 * Emits monotonic elapsed milliseconds since the clock started (0L when frozen/reduced motion).
 */
@Composable
fun rememberHudFrameClock(active: Boolean = true, motion: Boolean = motionOn()): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val elapsedMs = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active, motion, resumed) {
        if (!active || !motion || !resumed) return@LaunchedEffect
        var startNs = 0L
        var lastEmitNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (startNs == 0L) startNs = nowNs
                if (HudFrameCap.shouldEmit(nowNs, lastEmitNs)) {
                    lastEmitNs = nowNs
                    elapsedMs.longValue = (nowNs - startNs) / 1_000_000L
                }
            }
        }
    }
    return elapsedMs
}

/**
 * Reuses the app's existing light haptic tick ([LiquidTouch.Pace] + [HapticFeedbackType.TextHandleMove])
 * for meaningful confirmations, paced so rapid actions never turn into a buzz.
 */
@Composable
fun rememberLightTick(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    val last = remember { mutableLongStateOf(0L) }
    return remember(haptic) {
        {
            val now = SystemClock.uptimeMillis()
            if (LiquidTouch.Pace.allow(now, last.longValue)) {
                last.longValue = now
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
        }
    }
}

package app.ultimate.core.alive

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import app.ultimate.core.AliveColors
import app.ultimate.core.GooeyProgress
import app.ultimate.core.GooeySwitch
import app.ultimate.core.LocalAlive
import kotlin.math.PI
import kotlin.math.sin

/*
 * The rest of what you touch: quiet buttons, icons, chips, switches, sliders. Same names and parameters as Material's, so a screen gets
 * them by importing from here. They all follow one rule: glass at rest, light when on, and they give under the finger and spring back.
 * Nothing moves unless it is touched or changes, so a still screen costs nothing. In the phone's own look they are exactly Material's.
 */

private val PILL = RoundedCornerShape(50)
private val EDGE = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)))
private val GLASS = Brush.linearGradient(listOf(AliveColors.teal.copy(alpha = 0.15f), AliveColors.blue.copy(alpha = 0.13f), AliveColors.violet.copy(alpha = 0.22f)))
private val RIM = Brush.linearGradient(listOf(AliveColors.teal.copy(alpha = 0.75f), AliveColors.blue.copy(alpha = 0.45f), AliveColors.violet.copy(alpha = 0.75f)))
internal val OFF = SolidColor(Color.White.copy(alpha = 0.06f))
private val NONE = SolidColor(Color.Transparent)
private const val FADED = 0.38f

/** How far something gives under the finger: it goes down fast and comes back a little past where it was. */
@Composable
private fun Modifier.give(source: MutableInteractionSource, to: Float, pop: () -> Float = { 1f }): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s = animateFloatAsState(if (pressed) to else 1f, if (pressed) spring(0.8f, 1_400f) else spring(0.38f, 480f), label = "give")
    return graphicsLayer { val v = s.value * pop(); scaleX = v; scaleY = v }
}

@Composable
internal fun Shell(onClick: () -> Unit, modifier: Modifier, enabled: Boolean, shape: Shape, fill: Brush, edge: BorderStroke?, ink: Color, source: MutableInteractionSource, padding: PaddingValues, to: Float, content: @Composable RowScope.() -> Unit) =
    Box(modifier.minimumInteractiveComponentSize().give(source, to).clip(shape).drawBehind { drawRect(fill) }.then(if (edge != null) Modifier.border(edge, shape) else Modifier)
        .clickable(source, LocalIndication.current, enabled, role = Role.Button, onClick = onClick), propagateMinConstraints = true) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(alpha = FADED)) { ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            Row(Modifier.defaultMinSize(ButtonDefaults.MinWidth, ButtonDefaults.MinHeight).padding(padding), Arrangement.Center, Alignment.CenterVertically, content) } }
    }

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = PILL, colors: ButtonColors? = null, elevation: ButtonElevation? = null, border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, shape, colors ?: ButtonDefaults.filledTonalButtonColors(), elevation, border, contentPadding, source, content)
    else Shell(onClick, modifier, enabled, shape, if (!enabled) OFF else colors?.let { SolidColor(it.containerColor) } ?: GLASS, border ?: BorderStroke(1.dp, EDGE), colors?.contentColor ?: MaterialTheme.colorScheme.onSurface, source, contentPadding, 0.94f, content)
}

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = PILL, colors: ButtonColors? = null, elevation: ButtonElevation? = null, border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape, colors ?: ButtonDefaults.outlinedButtonColors(), elevation, border ?: ButtonDefaults.outlinedButtonBorder(enabled), contentPadding, source, content)
    else Shell(onClick, modifier, enabled, shape, colors?.let { SolidColor(it.containerColor) } ?: NONE, border ?: BorderStroke(1.dp, if (enabled) RIM else OFF), colors?.contentColor ?: MaterialTheme.colorScheme.onSurface, source, contentPadding, 0.94f, content)
}

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = PILL, colors: ButtonColors? = null, elevation: ButtonElevation? = null, border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding, interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.TextButton(onClick, modifier, enabled, shape, colors ?: ButtonDefaults.textButtonColors(), elevation, border, contentPadding, source, content)
    else Shell(onClick, modifier, enabled, shape, colors?.let { SolidColor(it.containerColor) } ?: NONE, border, colors?.contentColor ?: MaterialTheme.colorScheme.primary, source, contentPadding, 0.93f, content)
}

@Composable
private fun Round(onClick: () -> Unit, modifier: Modifier, enabled: Boolean, shape: Shape, fill: Brush?, edge: Brush?, ink: Color, source: MutableInteractionSource, content: @Composable () -> Unit) =
    Box(modifier.minimumInteractiveComponentSize().size(40.dp).give(source, 0.84f).clip(shape).then(if (fill != null) Modifier.drawBehind { drawRect(fill) } else Modifier).then(if (edge != null) Modifier.border(1.dp, edge, shape) else Modifier)
        .clickable(source, LocalIndication.current, enabled, role = Role.Button, onClick = onClick), Alignment.Center) { CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(alpha = FADED), content = content) }

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: IconButtonColors? = null, interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.IconButton(onClick, modifier, enabled, colors ?: IconButtonDefaults.iconButtonColors(), source, content)
    else Round(onClick, modifier, enabled, CircleShape, colors?.let { SolidColor(it.containerColor) }, null, colors?.contentColor ?: LocalContentColor.current, source, content)
}

@Composable
fun FilledIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CircleShape, colors: IconButtonColors? = null, interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.FilledIconButton(onClick, modifier, enabled, shape, colors ?: IconButtonDefaults.filledIconButtonColors(), source, content)
    else Round(onClick, modifier, enabled, shape, if (!enabled) OFF else colors?.let { SolidColor(it.containerColor) } ?: AliveColors.flow, null, colors?.contentColor ?: if (enabled) AliveColors.ink else MaterialTheme.colorScheme.onSurface, source, content)
}

@Composable
fun FilledTonalIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CircleShape, colors: IconButtonColors? = null, interactionSource: MutableInteractionSource? = null, content: @Composable () -> Unit) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.FilledTonalIconButton(onClick, modifier, enabled, shape, colors ?: IconButtonDefaults.filledTonalIconButtonColors(), source, content)
    else Round(onClick, modifier, enabled, shape, if (!enabled) OFF else colors?.let { SolidColor(it.containerColor) } ?: GLASS, EDGE, colors?.contentColor ?: MaterialTheme.colorScheme.onSurface, source, content)
}

/** A chip. When it is picked the light pours in from its middle and it swells for a moment. [on] is null for a chip that is only a button. */
@Composable
private fun Bead(on: Boolean?, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, lead: (@Composable () -> Unit)?, tail: (@Composable () -> Unit)?, label: @Composable () -> Unit, source: MutableInteractionSource) {
    val p by animateFloatAsState(if (on == true) 1f else 0f, spring(0.75f, 420f), label = "bead"); val q = p.coerceIn(0f, 1f); val c = MaterialTheme.colorScheme
    val act = if (on == null) Modifier.clickable(source, LocalIndication.current, enabled, role = Role.Button, onClick = onClick) else Modifier.selectable(on, source, LocalIndication.current, enabled, Role.Checkbox, onClick)
    val ink = lerp(c.onSurface, AliveColors.ink, q)
    Box(modifier.minimumInteractiveComponentSize().give(source, 0.93f) { 1f + 0.05f * sin(q * PI).toFloat() }.clip(PILL).drawBehind { drawRect(OFF)
        if (q > 0f) { val w = size.width * (0.35f + 0.65f * q); val h = size.height * (0.35f + 0.65f * q); drawRoundRect(AliveColors.flow, Offset((size.width - w) / 2, (size.height - h) / 2), Size(w, h), CornerRadius(h / 2), alpha = q) } }
        .border(1.dp, if (q > 0.5f) NONE else EDGE, PILL).then(act), propagateMinConstraints = true) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(alpha = FADED)) { ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            // The label takes what the icons leave. A row's weight can't be used for that: in a row you scroll there is no end to the room, and a weight would leave the label none.
            androidx.compose.ui.layout.Layout({ Box { lead?.invoke() }; Box { label() }; Box { tail?.invoke() } }, Modifier.defaultMinSize(minHeight = 34.dp).padding(start = if (lead != null) 10.dp else 14.dp, end = if (tail != null) 10.dp else 14.dp)) { m, k ->
                val gap = 8.dp.roundToPx(); val free = k.copy(minWidth = 0, minHeight = 0); val a = m[0].measure(free); val z = m[2].measure(free); val used = (if (a.width > 0) a.width + gap else 0) + (if (z.width > 0) z.width + gap else 0)
                val t = m[1].measure(if (k.hasBoundedWidth) free.copy(maxWidth = (k.maxWidth - used).coerceAtLeast(0)) else free); val all = used + t.width; val w = all.coerceIn(k.minWidth, k.maxWidth); val h = maxOf(a.height, t.height, z.height).coerceIn(k.minHeight, k.maxHeight)
                layout(w, h) { var x = ((w - all) / 2).coerceAtLeast(0); if (a.width > 0) { a.placeRelative(x, (h - a.height) / 2); x += a.width + gap }; t.placeRelative(x, (h - t.height) / 2); x += t.width + gap; if (z.width > 0) z.placeRelative(x, (h - z.height) / 2) } } } }
    }
}

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    colors: SelectableChipColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) androidx.compose.material3.FilterChip(selected, onClick, label, modifier, enabled, leadingIcon, trailingIcon, colors = colors ?: FilterChipDefaults.filterChipColors(), interactionSource = source)
    else Bead(selected, onClick, modifier, enabled, leadingIcon, trailingIcon, label, source)
}

@Composable
fun InputChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null, avatar: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) androidx.compose.material3.InputChip(selected, onClick, label, modifier, enabled, leadingIcon, avatar, trailingIcon, interactionSource = source)
    else Bead(selected, onClick, modifier, enabled, avatar ?: leadingIcon, trailingIcon, label, source)
}

@Composable
fun AssistChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    colors: ChipColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) androidx.compose.material3.AssistChip(onClick, label, modifier, enabled, leadingIcon, trailingIcon, colors = colors ?: AssistChipDefaults.assistChipColors(), interactionSource = source)
    else Bead(null, onClick, modifier, enabled, leadingIcon, trailingIcon, label, source)
}

@Composable
fun SuggestionChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: (@Composable () -> Unit)? = null, colors: ChipColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) androidx.compose.material3.SuggestionChip(onClick, label, modifier, enabled, icon, colors = colors ?: SuggestionChipDefaults.suggestionChipColors(), interactionSource = source)
    else Bead(null, onClick, modifier, enabled, icon, null, label, source)
}

/** The drop that springs across, see [GooeySwitch]. */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, thumbContent: (@Composable () -> Unit)? = null, enabled: Boolean = true, colors: SwitchColors? = null, interactionSource: MutableInteractionSource? = null) =
    if (LocalAlive.current == null || colors != null || thumbContent != null || interactionSource != null) androidx.compose.material3.Switch(checked, onCheckedChange, modifier, thumbContent, enabled, colors ?: SwitchDefaults.colors(), interactionSource)
    else GooeySwitch(checked, onCheckedChange, modifier, enabled)

@Composable
fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true, colors: CheckboxColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) { androidx.compose.material3.Checkbox(checked, onCheckedChange, modifier, enabled, colors ?: CheckboxDefaults.colors(), source); return }
    val p by animateFloatAsState(if (checked) 1f else 0f, spring(0.6f, 520f), label = "check"); val tick = remember { Path() }; val part = remember { Path() }; val measure = remember { PathMeasure() }; val rim = MaterialTheme.colorScheme.outline
    val act = if (onCheckedChange != null) Modifier.minimumInteractiveComponentSize().toggleable(checked, source, null, enabled, Role.Checkbox, onCheckedChange) else Modifier
    Box(modifier.then(act).padding(2.dp).give(source, 0.82f).size(22.dp).drawBehind { val q = p.coerceIn(0f, 1f); val a = if (enabled) 1f else FADED; val r = CornerRadius(7.dp.toPx())
        drawRoundRect(rim, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), r, Stroke(1.6f.dp.toPx()), alpha = a * (1 - q)); if (q <= 0f) return@drawBehind
        val s = size.width * (0.4f + 0.6f * p); drawRoundRect(AliveColors.flow, Offset((size.width - s) / 2, (size.height - s) / 2), Size(s, s), r, alpha = q * a)
        tick.reset(); tick.moveTo(size.width * 0.26f, size.height * 0.52f); tick.lineTo(size.width * 0.44f, size.height * 0.69f); tick.lineTo(size.width * 0.75f, size.height * 0.34f); measure.setPath(tick, false); part.reset(); measure.getSegment(0f, measure.length * q, part, true)
        drawPath(part, AliveColors.ink, a, Stroke(2.4f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) })
}

@Composable
fun RadioButton(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true, colors: RadioButtonColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) { androidx.compose.material3.RadioButton(selected, onClick, modifier, enabled, colors ?: RadioButtonDefaults.colors(), source); return }
    val p by animateFloatAsState(if (selected) 1f else 0f, spring(0.5f, 480f), label = "radio"); val rim = MaterialTheme.colorScheme.outline
    val act = if (onClick != null) Modifier.minimumInteractiveComponentSize().selectable(selected, source, null, enabled, Role.RadioButton, onClick) else Modifier
    Box(modifier.then(act).padding(2.dp).give(source, 0.82f).size(22.dp).drawBehind { val q = p.coerceIn(0f, 1f); val a = if (enabled) 1f else FADED; val w = 1.8f.dp.toPx(); val r = size.minDimension / 2 - w / 2
        drawCircle(rim, r, alpha = a * (1 - q), style = Stroke(w)); drawCircle(AliveColors.flow, r, alpha = a * q, style = Stroke(w)); if (p > 0f) drawCircle(AliveColors.flow, r * 0.56f * p, alpha = a) })
}

/** How full a slider is, 0 to 1. Pure. */
internal fun part(v: Float, r: ClosedFloatingPointRange<Float>): Float = if (r.endInclusive <= r.start || v.isNaN()) 0f else ((v - r.start) / (r.endInclusive - r.start)).coerceIn(0f, 1f)

/** A stream of light that swells while it is held, with a bright drop on its end. Moving, steps and what a screen reader says are Material's. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Slider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors? = null, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null || colors != null) { androidx.compose.material3.Slider(value, onValueChange, modifier, enabled, valueRange, steps, onValueChangeFinished, colors ?: SliderDefaults.colors(), source); return }
    val pressed by source.collectIsPressedAsState(); val dragged by source.collectIsDraggedAsState(); val held = animateFloatAsState(if (pressed || dragged) 1f else 0f, spring(0.5f, 420f), label = "held"); val a = if (enabled) 1f else FADED
    androidx.compose.material3.Slider(value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, onValueChangeFinished = onValueChangeFinished, interactionSource = source, steps = steps, valueRange = valueRange,
        thumb = { Box(Modifier.size(26.dp).drawBehind { val h = held.value; val r = 9.dp.toPx() * (1f + 0.28f * h)
            drawCircle(Brush.radialGradient(listOf(AliveColors.blue.copy(alpha = (0.30f + 0.30f * h.coerceIn(0f, 1f)) * a), Color.Transparent), center, r * 2.4f), r * 2.4f)
            drawCircle(if (enabled) Color.White else Color(0xFF7C8CB2), r); drawCircle(AliveColors.flow, r * (0.5f - 0.12f * h), alpha = a) }) },
        track = { st -> Box(Modifier.fillMaxWidth().height(14.dp).drawBehind { val f = part(st.value, st.valueRange); if (layoutDirection == LayoutDirection.Rtl) rotate(180f) { stream(f, held.value, a, st.steps) } else stream(f, held.value, a, st.steps) }) })
}

private fun DrawScope.stream(f: Float, held: Float, a: Float, steps: Int) {
    val h = 6.dp.toPx() * (1f + 0.7f * held); val y = (size.height - h) / 2; val r = CornerRadius(h / 2); drawRoundRect(Color.White.copy(alpha = 0.12f * a), Offset(0f, y), Size(size.width, h), r)
    if (f > 0f) drawRoundRect(Brush.horizontalGradient(listOf(AliveColors.violet, AliveColors.blue, AliveColors.teal), 0f, (size.width * f).coerceAtLeast(1f)), Offset(0f, y), Size((size.width * f).coerceAtLeast(h), h), r, alpha = a)
    // Where it can stop, when there are few enough to tell apart.
    if (steps in 1..14) for (i in 0..steps + 1) { val x = i / (steps + 1f); drawCircle((if (x <= f) AliveColors.ink else Color.White).copy(alpha = 0.45f * a), 1.4f.dp.toPx(), Offset((size.width * x).coerceIn(h / 2, size.width - h / 2), size.height / 2)) }
}

/** Only flows when its value changes; nothing on it moves by itself. */
@Composable
fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.linearColor, trackColor: Color = ProgressIndicatorDefaults.linearTrackColor) =
    if (LocalAlive.current == null) androidx.compose.material3.LinearProgressIndicator(progress, modifier, color, trackColor)
    else GooeyProgress(progress, modifier.size(240.dp, 6.dp), color, if (trackColor == ProgressIndicatorDefaults.linearTrackColor) Color.White.copy(alpha = 0.12f) else trackColor, live = false)

@Composable
fun LinearProgressIndicator(modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.linearColor, trackColor: Color = ProgressIndicatorDefaults.linearTrackColor) =
    if (LocalAlive.current == null) androidx.compose.material3.LinearProgressIndicator(modifier, color, trackColor)
    else GooeyProgress(modifier.size(240.dp, 6.dp), color, if (trackColor == ProgressIndicatorDefaults.linearTrackColor) Color.White.copy(alpha = 0.12f) else trackColor)

/** A comet going round. */
@Composable
fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.circularColor, strokeWidth: Dp = 3.5.dp) {
    if (LocalAlive.current == null) { androidx.compose.material3.CircularProgressIndicator(modifier, color, strokeWidth); return }
    val own = color != MaterialTheme.colorScheme.primary; val t = rememberInfiniteTransition(label = "comet").animateFloat(0f, 360f, infiniteRepeatable(tween(1_050, easing = LinearEasing), RepeatMode.Restart), label = "comet")
    val tail = remember(color, own) { if (own) listOf(Color.Transparent, color) else listOf(Color.Transparent, AliveColors.violet, AliveColors.blue, AliveColors.teal) }; val stops = remember(tail) { Array(tail.size) { (0.04f + 0.76f * it / (tail.size - 1)) to tail[it] } }
    Box(modifier.progressSemantics().size(40.dp).drawBehind { val w = strokeWidth.toPx(); val r = size.minDimension / 2 - w / 2; val box = Size(r * 2, r * 2); val at = Offset(center.x - r, center.y - r)
        rotate(t.value) { drawArc(Brush.sweepGradient(*stops, center = center), 14f, 274f, false, at, box, style = Stroke(w, cap = StrokeCap.Butt)); val e = Math.toRadians(288.0); drawCircle(tail.last(), w / 2, Offset(center.x + r * kotlin.math.cos(e).toFloat(), center.y + r * sin(e).toFloat())) } })
}

@Composable
fun CircularProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.circularColor, strokeWidth: Dp = 3.5.dp, trackColor: Color = Color.White.copy(alpha = 0.12f)) {
    if (LocalAlive.current == null) { androidx.compose.material3.CircularProgressIndicator(progress, modifier, color, strokeWidth); return }
    val goal = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }; val p = animateFloatAsState(goal, spring(1f, 200f), label = "ring"); val own = color != MaterialTheme.colorScheme.primary
    Box(modifier.progressSemantics(goal).size(40.dp).drawBehind { val w = strokeWidth.toPx(); val r = size.minDimension / 2 - w / 2; val box = Size(r * 2, r * 2); val at = Offset(center.x - r, center.y - r)
        drawCircle(trackColor, r, style = Stroke(w)); if (p.value > 0f) drawArc(if (own) SolidColor(color) else AliveColors.flow, -90f, 360f * p.value, false, at, box, style = Stroke(w, cap = StrokeCap.Round)) })
}

/** A menu of dark glass with a lit edge. */
@Composable
fun DropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, offset: DpOffset = DpOffset(0.dp, 0.dp), scrollState: ScrollState = rememberScrollState(), properties: PopupProperties = PopupProperties(focusable = true),
    containerColor: Color = MenuDefaults.containerColor, content: @Composable ColumnScope.() -> Unit) =
    if (LocalAlive.current == null) androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, modifier, offset, scrollState, properties, containerColor = containerColor, content = content)
    else androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, modifier, offset, scrollState, properties, RoundedCornerShape(22.dp), containerColor, shadowElevation = 14.dp, border = BorderStroke(1.dp, EDGE), content = content)

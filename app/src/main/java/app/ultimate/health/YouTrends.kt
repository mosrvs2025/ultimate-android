package app.ultimate.health

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Pure immutable UI state for [YouTrendsView], directly renderable in screenshot and UI tests. */
data class YouTrendsUiState(
    val today: Long,
    val entries: List<JournalEntry> = emptyList(),
    val healthAvailable: Boolean? = null,
    val healthAllowed: Set<String>? = emptySet(),
    val healthDays: List<HealthDay> = emptyList(),
    val initialRange: TrendRange = TrendRange.Month,
    val initialOverlay: PassiveSignal? = null,
    val drawProgressOverride: Float? = null,
)

internal fun trendSeriesColor(series: TrendSeries, look: LookTokens): Color = when (series) {
    TrendSeries.Mental -> Color(if (look.light) 0xFF3730A3 else 0xFF818CF8)
    TrendSeries.Emotional -> Color(if (look.light) 0xFFC2410C else 0xFFFB923C)
    TrendSeries.Physical -> Color(if (look.light) 0xFFB45309 else 0xFFFBBF24)
    TrendSeries.Spiritual -> Color(if (look.light) 0xFF6D28D9 else 0xFFA78BFA)
    else -> series.chakra?.let { chakraColor(it, look) } ?: look.pulse
}

private fun trendDirectionColor(direction: TrendDirection, look: LookTokens): Color = when (direction) {
    TrendDirection.Rising -> Color(if (look.light) 0xFF047857 else 0xFF34D399)
    // Gentle warm amber/ochre — never red danger styling.
    TrendDirection.Falling -> Color(if (look.light) 0xFF9A5B13 else 0xFFFBBF24)
    TrendDirection.Steady -> look.pulse
    TrendDirection.Unknown -> look.dim
}

private fun overlayTint(look: LookTokens): Color =
    Color(if (look.light) 0xFF0F766E else 0xFF5EEAD4)

/**
 * You > Trends: glowing 7/30/90-day charts for the four dials and seven chakra centers, optional
 * overlay of already-granted Health Connect passive signals (never requesting new permissions),
 * and gentle on-device plain-language observations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun YouTrendsView(
    state: YouTrendsUiState,
    compact: Boolean,
    onBackToToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val look = LocalLook.current
    val tick = rememberLightTick()
    val motion = motionOn()
    val reducedMotion = !motion && state.drawProgressOverride == null

    var range by rememberSaveable(state.initialRange) { mutableStateOf(state.initialRange) }
    val sharedSignals = remember(state.healthAvailable, state.healthAllowed) {
        YouTrendsMath.sharedSignals(state.healthAvailable == true, state.healthAllowed)
    }
    var selectedOverlay by rememberSaveable(state.initialOverlay) {
        mutableStateOf(state.initialOverlay?.takeIf { it in sharedSignals })
    }
    val activeOverlaySignal = selectedOverlay?.takeIf { it in sharedSignals }

    val entries = remember(state.entries, range, state.today) {
        state.entries.filter { it.day in (state.today - range.days + 1)..state.today }
    }
    val dialSummaries = remember(entries, range, state.today) {
        TrendSeries.DIALS.map { YouTrendsMath.summarize(entries, it, range, state.today) }
    }
    val chakraSummaries = remember(entries, range, state.today) {
        TrendSeries.CHAKRAS.map { YouTrendsMath.summarize(entries, it, range, state.today) }
    }
    val activeOverlaySeries = remember(state.healthDays, activeOverlaySignal, range, state.today) {
        activeOverlaySignal?.let { YouTrendsMath.passiveSeries(state.healthDays, it, range, state.today) }
    }
    val insights = remember(entries, state.healthDays, sharedSignals, range, state.today) {
        YouTrendsMath.insights(entries, state.healthDays, sharedSignals, range, state.today)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Range selector + shared passive overlay picker
        YouSurfaceCard(
            title = "Trends",
            look = look,
            trailing = {
                Text(range.label, color = look.dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            },
        ) {
            RangeSelectorBar(
                selectedRange = range,
                look = look,
                compact = compact,
                onSelect = { tick(); range = it },
            )

            // Passive Health Connect overlay picker (ONLY already-granted signals; never requests permissions)
            val unshared = PassiveSignal.entries.filter { it !in sharedSignals }
            if (sharedSignals.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Compare with shared body signal",
                        color = look.dim,
                        fontSize = 11.sp,
                        fontFamily = look.face,
                    )
                    val ovColor = overlayTint(look)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OverlayChip(
                            label = "None",
                            active = activeOverlaySignal == null,
                            accent = look.pulse,
                            look = look,
                            onClick = { tick(); selectedOverlay = null },
                        )
                        PassiveSignal.entries.filter { it in sharedSignals }.forEach { signal ->
                            OverlayChip(
                                label = signal.shortLabel,
                                active = activeOverlaySignal == signal,
                                accent = ovColor,
                                look = look,
                                onClick = {
                                    tick()
                                    selectedOverlay = if (activeOverlaySignal == signal) null else signal
                                },
                            )
                        }
                    }
                }
            }
            if (unshared.isNotEmpty()) {
                Text(
                    unshared.joinToString(" · ") { YouTrendsMath.notSharedLabel(it) },
                    color = look.dim.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontFamily = look.face,
                )
            }
        }

        // Plain-language observations (correlation, never cause)
        TrendInsightsCard(
            insights = insights,
            range = range,
            look = look,
        )

        // Four dials charts
        SectionCaption(
            title = "Four dials",
            subtitle = activeOverlaySeries?.let { ov ->
                val avg = ov.average?.let { YouTrendsMath.formatPassiveValue(ov.signal, it) } ?: "no readings in range"
                "Daily averages · overlaid with ${ov.signal.label} ($avg)"
            } ?: "Daily averages · missing days stay blank, never zero",
            look = look,
        )
        dialSummaries.forEach { summary ->
            TrendChartCard(
                summary = summary,
                overlay = activeOverlaySeries,
                accent = trendSeriesColor(summary.series, look),
                leadingGlyph = null,
                chartHeight = if (compact) 98.dp else 112.dp,
                reducedMotion = reducedMotion,
                drawProgressOverride = state.drawProgressOverride,
                look = look,
            )
        }

        // Seven chakra centers charts
        SectionCaption(
            title = "Seven chakras",
            subtitle = "Reflective ratings over ${range.label} · direct ratings take priority over dial mappings",
            look = look,
        )
        chakraSummaries.forEach { summary ->
            TrendChartCard(
                summary = summary,
                overlay = null,
                accent = trendSeriesColor(summary.series, look),
                leadingGlyph = summary.series.chakra?.glyphSymbol,
                chartHeight = if (compact) 80.dp else 90.dp,
                reducedMotion = reducedMotion,
                drawProgressOverride = state.drawProgressOverride,
                look = look,
            )
        }

        // Honest alignment & on-device footnote + quick return to Today
        YouSurfaceCard(title = "How trends are calculated", look = look) {
            Text(
                "Multiple check-ins on the same day are averaged into one daily point. Days with no check-in stay empty. Health Connect readings pair with the same day’s check-in. Sleep counts on the day you woke up. The dashed line uses its own scale from the lowest to highest reading. All math stays on this phone.",
                color = look.dim,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = look.face,
            )
            OutlinedButton(
                onClick = { tick(); onBackToToday() },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, look.grid),
            ) {
                Text("Back to Today", color = look.fg, fontSize = 13.sp, fontFamily = look.face)
            }
        }
    }
}

@Composable
private fun RangeSelectorBar(
    selectedRange: TrendRange,
    look: LookTokens,
    compact: Boolean,
    onSelect: (TrendRange) -> Unit,
) {
    val barBg = if (look.light) Color(0xFFEDE6D8) else Color(0xFF0A111A)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(barBg)
            .border(BorderStroke(1.dp, look.grid.copy(alpha = 0.55f)), RoundedCornerShape(14.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TrendRange.entries.forEach { r ->
            val isSelected = r == selectedRange
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) look.pulse.copy(alpha = if (look.light) 0.16f else 0.22f) else Color.Transparent)
                    .border(
                        BorderStroke(1.dp, if (isSelected) look.pulse.copy(alpha = 0.65f) else Color.Transparent),
                        RoundedCornerShape(11.dp),
                    )
                    .clickable(role = Role.Tab, onClickLabel = "Show ${r.label} trends") { onSelect(r) }
                    .semantics { selected = isSelected }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (compact) r.shortLabel else r.label,
                    color = if (isSelected) look.fg else look.dim,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFamily = look.face,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun OverlayChip(
    label: String,
    active: Boolean,
    accent: Color,
    look: LookTokens,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = if (look.light) 0.16f else 0.22f) else look.fg.copy(alpha = 0.05f))
            .border(
                BorderStroke(1.dp, if (active) accent.copy(alpha = 0.75f) else look.grid.copy(alpha = 0.45f)),
                RoundedCornerShape(10.dp),
            )
            .clickable(role = Role.RadioButton, onClickLabel = "Overlay $label") { onClick() }
            .semantics { selected = active }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) accent else look.fg.copy(alpha = 0.85f),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = look.face,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendInsightsCard(
    insights: List<TrendInsight>,
    range: TrendRange,
    look: LookTokens,
) {
    YouSurfaceCard(
        title = "Patterns & observations",
        look = look,
        trailing = {
            if (insights.isNotEmpty()) {
                Text(
                    "${insights.size} noted",
                    color = look.dim,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
    ) {
        if (insights.isEmpty()) {
            Text(
                if (range.days < YouTrendsMath.MIN_PAIRED_DAYS) {
                    "Choose 30 or 90 days to see patterns. Each observation needs at least ${YouTrendsMath.MIN_PAIRED_DAYS} paired days."
                } else "No steady patterns in the last ${range.label} yet. Each observation needs at least ${YouTrendsMath.MIN_PAIRED_DAYS} paired days.",
                color = look.dim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = look.face,
            )
        } else {
            insights.take(6).forEach { insight ->
                val accent = trendSeriesColor(insight.series, look)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = if (look.light) 0.07f else 0.10f))
                        .border(BorderStroke(1.dp, accent.copy(alpha = 0.35f)), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                        Text(
                            insight.text,
                            color = look.fg,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontFamily = look.face,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        insight.factors.forEach { factor ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(look.fg.copy(alpha = if (look.light) 0.06f else 0.08f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    factor,
                                    color = look.dim,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            }
            Text(
                "These patterns show how things vary together. They can’t tell you why.",
                color = look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
            )
        }
    }
}

@Composable
private fun SectionCaption(
    title: String,
    subtitle: String,
    look: LookTokens,
) {
    Column(
        Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            color = look.fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = look.face,
        )
        Text(
            subtitle,
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
        )
    }
}

private fun trendPointIndex(x: Float, width: Int, padding: Float, count: Int): Int {
    val fraction = ((x - padding) / (width - 2 * padding).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return (fraction * (count - 1)).roundToInt()
}

@Composable
private fun TrendChartCard(
    summary: TrendSummary,
    overlay: PassiveSeries?,
    accent: Color,
    leadingGlyph: String?,
    chartHeight: Dp,
    reducedMotion: Boolean,
    drawProgressOverride: Float?,
    look: LookTokens,
) {
    val bg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val borderColor = accent.copy(alpha = if (look.light) 0.30f else 0.38f)
    val dirColor = trendDirectionColor(summary.direction, look)
    val ovColor = overlayTint(look)
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }

    var inspectedIdx by remember(summary.series, summary.range) { mutableStateOf<Int?>(null) }

    val drawAnim = remember(summary.series, summary.range, reducedMotion, drawProgressOverride) {
        Animatable(drawProgressOverride ?: if (reducedMotion) 1f else 0f)
    }
    LaunchedEffect(summary.series, summary.range, reducedMotion, drawProgressOverride) {
        if (drawProgressOverride != null) {
            drawAnim.snapTo(drawProgressOverride.coerceIn(0f, 1f))
        } else if (reducedMotion) {
            drawAnim.snapTo(1f)
        } else {
            drawAnim.snapTo(0f)
            drawAnim.animateTo(1f, tween(durationMillis = 620, easing = FastOutSlowInEasing))
        }
    }
    val progress = drawAnim.value.coerceIn(0f, 1f)
    val chartDescription = remember(summary, overlay) {
        YouTrendsMath.overlayContentDescription(summary, overlay)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header: glowing orb dot / chakra glyph, title, average & gentle direction pill
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accent, accent.copy(alpha = 0.25f)),
                        ),
                    ),
            )
            if (leadingGlyph != null) {
                Text(
                    leadingGlyph,
                    color = accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Text(
                summary.series.label,
                color = look.fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (summary.average != null) {
                Text(
                    "${YouTrendsMath.fmt(summary.average)} / 5",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(dirColor.copy(alpha = if (look.light) 0.12f else 0.16f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    summary.direction.badge,
                    color = dirColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                    maxLines = 1,
                )
            }
        }

        // Scrubbed point readout or logged-days summary
        val inspectedPoint = inspectedIdx?.let { summary.points.getOrNull(it) }
        val inspectedOverlay = inspectedIdx?.let { overlay?.points?.getOrNull(it) }
        val readout = if (inspectedPoint != null) {
            val dateLabel = LocalDate.ofEpochDay(inspectedPoint.day).format(dateFmt)
            val valLabel = inspectedPoint.value?.let { "${YouTrendsMath.fmt(it)} / 5" } ?: "no check-in"
            val ovSuffix = if (overlay != null) {
                val ovVal = inspectedOverlay?.value?.let { YouTrendsMath.formatPassiveValue(overlay.signal, it) } ?: "no reading"
                " · ${overlay.signal.shortLabel} $ovVal"
            } else ""
            "$dateLabel · $valLabel$ovSuffix"
        } else {
            val base = if (summary.loggedDays == 0) {
                "No check-ins in the last ${summary.range.label}"
            } else {
                "${summary.loggedDays} of ${summary.range.days} days logged · tap or drag to inspect"
            }
            if (overlay != null && overlay.average != null) {
                "$base · ${overlay.signal.shortLabel} avg ${YouTrendsMath.formatPassiveValue(overlay.signal, overlay.average)}"
            } else base
        }
        Text(
            readout,
            color = look.dim,
            fontSize = 11.sp,
            fontFamily = look.face,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // Glowing line + orb Canvas with TalkBack content description
        Box(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .semantics { contentDescription = chartDescription }
                .pointerInput(summary.points) {
                    val count = summary.points.size
                    if (count <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        inspectedIdx = trendPointIndex(offset.x, size.width, 10.dp.toPx(), count)
                    }
                }
                .pointerInput(summary.points) {
                    val count = summary.points.size
                    if (count <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            inspectedIdx = trendPointIndex(offset.x, size.width, 10.dp.toPx(), count)
                        },
                    ) { change, _ ->
                        inspectedIdx = trendPointIndex(change.position.x, size.width, 10.dp.toPx(), count)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawTrendChart(
                    summary = summary,
                    overlay = overlay,
                    accent = accent,
                    overlayColor = ovColor,
                    gridColor = look.grid.copy(alpha = if (look.light) 0.35f else 0.42f),
                    highlightCore = if (look.light) Color.White else Color(0xFFF8FAFC),
                    light = look.light,
                    progress = progress,
                    inspectedIdx = inspectedIdx,
                )
            }
        }

        // Start / end date anchors
        val firstDay = summary.points.firstOrNull()?.day
        val lastDay = summary.points.lastOrNull()?.day
        if (firstDay != null && lastDay != null) {
            val shortFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    LocalDate.ofEpochDay(firstDay).format(shortFmt),
                    color = look.dim.copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                if (overlay != null) {
                    Text(
                        "— ${summary.series.label}   ┄ ${overlay.signal.shortLabel}",
                        color = look.dim.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Text(
                    "Today",
                    color = look.dim.copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

private fun DrawScope.drawTrendChart(
    summary: TrendSummary,
    overlay: PassiveSeries?,
    accent: Color,
    overlayColor: Color,
    gridColor: Color,
    highlightCore: Color,
    light: Boolean,
    progress: Float,
    inspectedIdx: Int?,
) {
    val pts = summary.points
    if (pts.isEmpty()) return

    val padX = 10.dp.toPx()
    val padTop = 10.dp.toPx()
    val padBottom = 10.dp.toPx()
    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
    val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)
    val n = pts.size
    val revealX = padX + plotW * progress.coerceIn(0f, 1f)

    fun xOf(index: Int): Float =
        if (n <= 1) padX + plotW * 0.5f else padX + (index.toFloat() / (n - 1).toFloat()) * plotW

    fun yOfScore(score: Double): Float {
        val norm = ((score.coerceIn(1.0, 5.0) - 1.0) / 4.0).toFloat()
        return padTop + (1f - norm) * plotH
    }

    // Horizontal reference guides at 5, 3, and 1
    listOf(5.0, 3.0, 1.0).forEach { level ->
        val y = yOfScore(level)
        drawLine(
            color = gridColor.copy(alpha = if (level == 3.0) gridColor.alpha * 0.85f else gridColor.alpha * 0.5f),
            start = Offset(padX, y),
            end = Offset(size.width - padX, y),
            strokeWidth = 0.9.dp.toPx(),
            pathEffect = if (level == 3.0) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()), 0f) else null,
        )
    }

    // Optional passive Health Connect overlay (normalized to its own range min..max, preserving missing-day gaps)
    if (overlay != null && overlay.loggedDays > 0) {
        val ovMin = overlay.min ?: 0.0
        val ovMax = overlay.max ?: ovMin
        val span = (ovMax - ovMin).takeIf { it > 1e-6 }
        val ovPts = overlay.points
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)
        var run = ArrayList<Offset>()

        fun flushOverlayRun() {
            if (run.size >= 2) {
                val path = Path().apply {
                    moveTo(run.first().x, run.first().y)
                    for (i in 1 until run.size) lineTo(run[i].x, run[i].y)
                }
                drawPath(
                    path = path,
                    color = overlayColor.copy(alpha = if (light) 0.55f else 0.62f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash),
                )
            } else if (run.size == 1) {
                drawCircle(overlayColor.copy(alpha = 0.6f), radius = 2.6.dp.toPx(), center = run.first())
            }
            run = ArrayList()
        }

        ovPts.forEachIndexed { i, tp ->
            val v = tp.value
            val x = xOf(i)
            if (v != null && x <= revealX + 0.5f) {
                val norm = if (span != null) ((v - ovMin) / span).toFloat().coerceIn(0f, 1f) else 0.5f
                val y = padTop + (1f - norm) * plotH
                run.add(Offset(x, y))
            } else {
                flushOverlayRun()
            }
        }
        flushOverlayRun()
    }

    // Primary journal series: split into contiguous runs so missing days stay true gaps (never zero)
    val runs = ArrayList<List<Pair<Int, Offset>>>()
    var current = ArrayList<Pair<Int, Offset>>()
    pts.forEachIndexed { i, tp ->
        val v = tp.value
        val x = xOf(i)
        if (v != null && x <= revealX + 0.5f) {
            current.add(i to Offset(x, yOfScore(v)))
        } else if (current.isNotEmpty()) {
            runs.add(current)
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) runs.add(current)

    val bottomY = padTop + plotH
    for (run in runs) {
        if (run.size >= 2) {
            val linePath = Path().apply {
                moveTo(run.first().second.x, run.first().second.y)
                for (i in 1 until run.size) {
                    val prev = run[i - 1].second
                    val cur = run[i].second
                    val midX = (prev.x + cur.x) * 0.5f
                    cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(run.last().second.x, bottomY)
                lineTo(run.first().second.x, bottomY)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = if (light) 0.22f else 0.28f),
                        accent.copy(alpha = 0.02f),
                    ),
                    startY = padTop,
                    endY = bottomY,
                ),
            )
            // Soft outer glow stroke
            drawPath(
                path = linePath,
                color = accent.copy(alpha = if (light) 0.18f else 0.26f),
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Crisp luminous core stroke
            drawPath(
                path = linePath,
                color = accent,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Glowing orb dots: all points on 7d/30d, isolated points & endpoints on 90d
        val drawAllDots = summary.range != TrendRange.Quarter
        run.forEachIndexed { idxInRun, (dayIdx, pos) ->
            val isEndpoint = idxInRun == 0 || idxInRun == run.lastIndex
            val isInspected = dayIdx == inspectedIdx
            if (drawAllDots || run.size == 1 || isEndpoint || isInspected) {
                val baseR = when {
                    isInspected -> 4.6.dp.toPx()
                    summary.range == TrendRange.Week -> 4.0.dp.toPx()
                    else -> 2.8.dp.toPx()
                }
                val glowR = baseR * 2.4f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = if (light) 0.34f else 0.45f), Color.Transparent),
                        center = pos,
                        radius = glowR,
                    ),
                    radius = glowR,
                    center = pos,
                )
                drawCircle(color = accent, radius = baseR, center = pos)
                drawCircle(color = highlightCore.copy(alpha = 0.85f), radius = baseR * 0.42f, center = pos)
            }
        }
    }

    // Vertical meridian guide for inspected day
    if (inspectedIdx != null && inspectedIdx in pts.indices) {
        val gx = xOf(inspectedIdx)
        drawLine(
            color = accent.copy(alpha = 0.55f),
            start = Offset(gx, padTop * 0.5f),
            end = Offset(gx, bottomY + padBottom * 0.4f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f),
        )
    }
}

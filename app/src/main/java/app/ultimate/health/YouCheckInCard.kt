package app.ultimate.health

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.LookTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckInCard(
    state: YouTodayUiState,
    latestMood: Int?,
    compact: Boolean,
    look: LookTokens,
    onSelectMode: (YouCheckInPanelMode) -> Unit,
    onQuickMood: (Int) -> Unit,
    onDraftMental: (Int) -> Unit,
    onDraftEmotional: (Int) -> Unit,
    onDraftFeeling: (String) -> Unit,
    onDraftPhysical: (Int) -> Unit,
    onDraftSoreness: (String) -> Unit,
    onDraftSpiritual: (Int) -> Unit,
    onDraftPractice: (String) -> Unit,
    onDraftNote: (String) -> Unit,
    onSaveFull: () -> Unit,
) {
    val tick = rememberLightTick()
    YouSurfaceCard(
        title = "Quick check-in",
        look = look,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Lock, null, tint = look.dim, modifier = Modifier.size(13.dp))
                Text("Encrypted", color = look.dim, fontSize = 11.sp, fontFamily = look.face)
            }
        },
    ) {
        // Quick mode toggle: Just mood vs Full check-in
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip(
                label = "Just mood",
                active = state.checkInMode == YouCheckInPanelMode.JustMood,
                look = look,
                modifier = Modifier.weight(1f),
                onClick = { tick(); onSelectMode(YouCheckInPanelMode.JustMood) },
            )
            ModeChip(
                label = "Full check-in",
                active = state.checkInMode == YouCheckInPanelMode.FullCheckIn,
                look = look,
                modifier = Modifier.weight(1f),
                onClick = { tick(); onSelectMode(YouCheckInPanelMode.FullCheckIn) },
            )
        }

        if (state.checkInMode == YouCheckInPanelMode.JustMood) {
            Text(
                "One tap logs how you feel right now. You can log again later today.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
                MindCheck.MOODS.forEachIndexed { i, (emoji, name) ->
                    val active = latestMood == i
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) look.pulse.copy(alpha = 0.22f) else look.fg.copy(alpha = 0.06f))
                            .border(
                                BorderStroke(1.dp, if (active) look.pulse else look.grid.copy(alpha = 0.45f)),
                                RoundedCornerShape(14.dp),
                            )
                            .clickable(role = Role.Button, onClickLabel = "Log mood $name") {
                                tick()
                                onQuickMood(i)
                            }
                            .semantics { selected = active }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(emoji, fontSize = if (compact) 22.sp else 26.sp)
                        Text(
                            name,
                            color = if (active) look.fg else look.dim,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = look.face,
                        )
                    }
                }
            }
        } else {
            // Four 1-5 quick dials
            DialRow(
                title = "Mental",
                scaleHint = "Foggy / stressed ↔ Clear",
                value = state.draftMental,
                valueWord = CheckInPresets.mentalWord(state.draftMental),
                accent = Color(if (look.light) 0xFF3730A3 else 0xFF818CF8),
                look = look,
                onSelect = { tick(); onDraftMental(it) },
            )

            DialRow(
                title = "Emotional",
                scaleHint = "Mood",
                value = state.draftEmotional,
                valueWord = CheckInPresets.emotionalWord(state.draftEmotional),
                accent = Color(if (look.light) 0xFFC2410C else 0xFFFB923C),
                look = look,
                onSelect = { tick(); onDraftEmotional(it) },
            )
            TagChipRow(
                label = "Feeling (optional)",
                options = CheckInPresets.FEELINGS,
                selected = state.draftFeeling,
                accent = Color(if (look.light) 0xFFC2410C else 0xFFFB923C),
                look = look,
                onToggle = { tick(); onDraftFeeling(it) },
            )

            DialRow(
                title = "Physical",
                scaleHint = "Energy & body",
                value = state.draftPhysical,
                valueWord = CheckInPresets.physicalWord(state.draftPhysical),
                accent = Color(if (look.light) 0xFFB45309 else 0xFFFBBF24),
                look = look,
                onSelect = { tick(); onDraftPhysical(it) },
            )
            TagChipRow(
                label = "Soreness (optional)",
                options = CheckInPresets.SORENESS,
                selected = state.draftSoreness,
                accent = Color(if (look.light) 0xFFB45309 else 0xFFFBBF24),
                look = look,
                onToggle = { tick(); onDraftSoreness(it) },
            )

            DialRow(
                title = "Spiritual",
                scaleHint = "Disconnected ↔ Connected",
                value = state.draftSpiritual,
                valueWord = CheckInPresets.spiritualWord(state.draftSpiritual),
                accent = Color(if (look.light) 0xFF6D28D9 else 0xFFA78BFA),
                look = look,
                onSelect = { tick(); onDraftSpiritual(it) },
            )
            TagChipRow(
                label = "Practice (optional)",
                options = CheckInPresets.PRACTICES,
                selected = state.draftPractice,
                accent = Color(if (look.light) 0xFF6D28D9 else 0xFFA78BFA),
                look = look,
                onToggle = { tick(); onDraftPractice(it) },
            )

            OutlinedTextField(
                value = state.draftNote,
                onValueChange = onDraftNote,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Short note (optional, encrypted on device)", color = look.dim, fontSize = 13.sp, fontFamily = look.face) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = look.fg,
                    unfocusedTextColor = look.fg,
                    focusedBorderColor = look.pulse,
                    unfocusedBorderColor = look.grid,
                    cursorColor = look.pulse,
                ),
            )

            Button(
                onClick = { tick(); onSaveFull() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = look.pulse,
                    contentColor = if (look.light) Color.White else Color(0xFF07111A),
                ),
            ) {
                Text("Save check-in", fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    active: Boolean,
    look: LookTokens,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) look.pulse.copy(alpha = 0.20f) else look.fg.copy(alpha = 0.05f))
            .border(BorderStroke(1.dp, if (active) look.pulse else look.grid.copy(alpha = 0.45f)), RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) look.fg else look.dim,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = look.face,
            maxLines = 1,
        )
    }
}

@Composable
private fun DialRow(
    title: String,
    scaleHint: String,
    value: Int,
    valueWord: String,
    accent: Color,
    look: LookTokens,
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = look.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
            Text(" · $scaleHint", color = look.dim, fontSize = 11.sp, fontFamily = look.face, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(valueWord, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (n in 1..5) {
                val active = value == n
                val filled = n <= value
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            when {
                                active -> accent.copy(alpha = if (look.light) 0.26f else 0.34f)
                                filled -> accent.copy(alpha = if (look.light) 0.10f else 0.13f)
                                else -> look.fg.copy(alpha = 0.04f)
                            },
                        )
                        .border(
                            BorderStroke(1.dp, if (active) accent else look.grid.copy(alpha = 0.45f)),
                            RoundedCornerShape(11.dp),
                        )
                        .clickable(role = Role.RadioButton, onClickLabel = "$title $n of 5") { onSelect(n) }
                        .semantics {
                            contentDescription = "$title $n of 5"
                            selected = active
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$n",
                        color = if (active) accent else if (filled) look.fg else look.dim,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChipRow(
    label: String,
    options: List<String>,
    selected: String?,
    accent: Color,
    look: LookTokens,
    onToggle: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = look.dim, fontSize = 11.sp, fontFamily = look.face)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { word ->
                val isSelected = selected == word
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) accent.copy(alpha = 0.22f) else look.fg.copy(alpha = 0.05f))
                        .border(BorderStroke(1.dp, if (isSelected) accent else look.grid.copy(alpha = 0.45f)), RoundedCornerShape(10.dp))
                        .clickable(role = Role.Checkbox, onClickLabel = word) { onToggle(word) }
                        .semantics { toggleableState = if (isSelected) ToggleableState.On else ToggleableState.Off }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        word,
                        color = if (isSelected) accent else look.fg.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = look.face,
                    )
                }
            }
        }
    }
}

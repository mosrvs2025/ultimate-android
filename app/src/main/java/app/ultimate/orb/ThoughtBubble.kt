package app.ultimate.orb

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import kotlinx.coroutines.delay

private val CLOUD = Color(0xFFF6F7FF); private val WORDS = Color(0xFF1B2030)

/** A thought: two small puffs rise from the helper, it thinks for a moment, then the words come. [left]: the helper is on its left. */
@Composable
fun ThoughtBubble(t: Thought, shown: Boolean, left: Boolean, onChoice: (Choice) -> Unit, onClose: () -> Unit) {
    val motion = motionOn()
    val grow by animateFloatAsState(if (shown) 1f else 0f, if (motion) spring(0.6f, Spring.StiffnessMediumLow) else tween(0), label = "bubble")
    var thinking by remember(t.key) { mutableStateOf(motion && t.kind != ThoughtKind.Play && t.kind != ThoughtKind.Vibe) }
    LaunchedEffect(t.key) { if (thinking) { delay(1_100); thinking = false } }
    val puffs: @Composable () -> Unit = {
        @Composable fun puff(size: Int, from: Float) = Box(Modifier.size(size.dp).graphicsLayer { val s = ((grow - from) / (1f - from)).coerceIn(0f, 1f); scaleX = s; scaleY = s }.clip(CircleShape).background(CLOUD))
        Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) { if (left) { puff(6, 0f); puff(11, 0.2f) } else { puff(11, 0.2f); puff(6, 0f) } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (left) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.Top) {
        if (left) { puffs(); Spacer(Modifier.width(3.dp)) }
        Column(Modifier.weight(1f, fill = false).graphicsLayer { alpha = grow.coerceIn(0f, 1f); scaleX = 0.5f + 0.5f * grow; scaleY = 0.5f + 0.5f * grow; transformOrigin = TransformOrigin(if (left) 0f else 1f, 0.2f) }
            .clip(RoundedCornerShape(26.dp)).background(CLOUD).then(if (motion) Modifier.animateContentSize(spring(0.8f, Spring.StiffnessMediumLow)) else Modifier)
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            if (thinking) Row(Modifier.padding(top = 12.dp, bottom = 10.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(3) { Dot(it) } }
            else {
                Row(verticalAlignment = Alignment.Top) {
                    Text(t.text, Modifier.weight(1f, fill = false).padding(top = 10.dp), color = WORDS, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 6)
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Close", Modifier.size(16.dp), tint = WORDS.copy(alpha = 0.55f)) }
                }
                if (t.choices.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(top = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    t.choices.forEachIndexed { i, c -> val lead = i == 0 && c.what != ThoughtDo.Feel; Box(Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (lead) Color(0xFF5B4BD6) else Color(0xFFE2E4F6)).clickable(role = Role.Button) { onChoice(c) }.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(c.label, color = if (lead) Color.White else WORDS, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } }
                }
            }
        }
        if (!left) { Spacer(Modifier.width(3.dp)); puffs() }
    }
}

@Composable private fun Dot(i: Int) {
    val up = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(i * 130L); repeat(3) { up.animateTo(1f, tween(180)); up.animateTo(0f, tween(220)) } }
    Box(Modifier.size(8.dp).graphicsLayer { translationY = -5.dp.toPx() * up.value }.clip(CircleShape).background(WORDS.copy(alpha = 0.6f)))
}

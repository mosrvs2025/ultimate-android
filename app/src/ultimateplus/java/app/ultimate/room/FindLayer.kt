package app.ultimate.room

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment as UiAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.LiquidButton
import app.ultimate.core.motionOn
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Mood
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What the search knows right now. [aim] is to the thing itself, [lead] is the way to walk, which can start off elsewhere. [at] and [way] are in the camera's own space; [aim] is null until he has recognised the room. */
internal data class Finding(val name: String, val room: String, val at: P3? = null, val aim: Aim? = null, val lead: Aim? = aim, val lost: Boolean = false, val way: List<P3> = emptyList(), val help: String? = null, val seen: Float = 0f, val sound: Boolean = true, val light: Boolean = false)

/** Over the camera: he stands on the thing, a trail of light runs to it round the furniture, and the words say the same. */
@Composable
internal fun FindLayer(f: Finding, view: FloatArray?, proj: FloatArray?, onSound: () -> Unit, onLight: () -> Unit, onFound: () -> Unit, onGone: () -> Unit) {
    val gold = Color(0xFFFFD27A); val teal = Color(0xFF6FF0DC); val moves = motionOn()
    val flow = if (moves) rememberInfiniteTransition(label = "trail").animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart), label = "flow").value else 0.5f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val spot = if (view != null && proj != null && f.at != null) Depth.toScreen(f.at, view, proj)?.let { Offset(it.first * w, it.second * h) } else null
        val face = 62f; val px = androidx.compose.ui.platform.LocalDensity.current.density; val r = face * px / 2
        val inside = spot != null && spot.x in r..(w - r) && spot.y in (h * 0.17f)..(h * 0.74f)
        // Not in the picture: he waits at the edge on the side it is, with an arrow.
        val aim = f.aim
        // Ahead of you but under or over the picture: at your feet, or up on a shelf.
        val tilt = if (aim != null && !inside && spot != null && spot.x in 0f..w && abs(aim.right) < 40) (if (spot.y > h * 0.74f) 1 else if (spot.y < h * 0.17f) -1 else 0) else 0
        val him = when { aim == null -> Offset(w / 2, h * 0.42f); inside -> spot!!; tilt != 0 -> Offset(spot!!.x.coerceIn(w * 0.19f, w * 0.81f), if (tilt > 0) h * 0.62f else h * 0.30f); else -> { val a = Math.toRadians(aim.right.toDouble().coerceIn(-150.0, 150.0)); Offset(w / 2 + (Math.sin(a) * w * 0.31f).toFloat(), (h * 0.45f - (Math.cos(a) * h * 0.24f).toFloat()).coerceIn(h * 0.2f, h * 0.7f)) } }
        Canvas(Modifier.fillMaxSize()) {
            if (view != null && proj != null) {
                val dots = f.way.mapNotNull { p -> Depth.toScreen(p, view, proj)?.let { Offset(it.first * w, it.second * h) to Guide.eye(view).dist(p) } }
                dots.forEachIndexed { i, (o, far) -> if (o.x in -40f..w + 40 && o.y in 0f..h + 40) {
                    val lit = 1f - abs(((i / 6f - flow) % 1f + 1f) % 1f - 0.5f) * 2f; val rad = (34f / far.coerceAtLeast(0.6f)) * px / 2.6f
                    drawCircle(Brush.radialGradient(listOf(teal.copy(alpha = 0.25f + 0.55f * lit), Color.Transparent), o, rad * 1.9f), rad * 1.9f, o); drawCircle(Color.White.copy(alpha = 0.35f + 0.6f * lit), rad * 0.32f, o) } }
            }
            if (aim != null) {
                drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.55f), Color.Transparent), him, r * 2.3f), r * 2.3f, him)
                if (!inside) { val a = if (tilt != 0) 90f * tilt else Math.toDegrees(atan2((him.y - h * 0.45f).toDouble(), (him.x - w / 2).toDouble())).toFloat()
                    rotate(a, him) { val x = him.x + r * 1.45f; val s = 8 * px; drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, him.y - s); lineTo(x + s * 2f, him.y); lineTo(x, him.y + s); close() }, gold) } }
            }
        }
        val c = LocalContext.current; val look = Buddy.look(c).takeIf { it != BuddyLook.Plain } ?: BuddyLook.Dots
        BuddyFace(look, if (aim == null) Mood.Curious else if (aim.here) Mood.Happy else Mood.Calm, Modifier.offset { IntOffset((him.x - r).roundToInt(), (him.y - r).roundToInt()) }.size(face.dp))
        // One thing to read, big enough to see while you walk.
        Column(Modifier.align(UiAlign.TopCenter).padding(12.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = UiAlign.CenterHorizontally) {
            Text(f.name.replaceFirstChar { it.uppercase() }, color = gold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(f.lead?.words() ?: if (f.lost) "Hold on, I lost my place" else "Look slowly around ${f.room}", color = Color.White, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            (if (aim == null) f.help ?: if (f.lost) "Point me at the walls again" else "Walls and furniture, so I can tell where we are" else f.lead?.far())?.let { Text(it, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center) }
            if (aim == null && !f.lost) Box(Modifier.padding(top = 10.dp).size(150.dp, 6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) { Box(Modifier.fillMaxWidth(f.seen.coerceIn(0.03f, 1f)).size(150.dp, 6.dp).background(teal)) }
        }
        Column(Modifier.align(UiAlign.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, UiAlign.CenterHorizontally)) {
                Toggle("Sound", f.sound, onSound); Toggle("Light", f.light, onLight)
                if (aim != null) Text("It's not there", Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onGone).padding(horizontal = 16.dp, vertical = 13.dp), color = Color.White, fontSize = 14.sp)
            }
            if (aim != null) LiquidButton("Found it", onFound, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, onClick: () -> Unit) = Text(if (on) "$text on" else "$text off",
    Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFF6FF0DC) else Color.White.copy(alpha = 0.14f)).clickable(onClick = onClick).semantics { role = Role.Switch; toggleableState = ToggleableState(on) }.padding(horizontal = 16.dp, vertical = 13.dp),
    color = if (on) Color(0xFF06231F) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)

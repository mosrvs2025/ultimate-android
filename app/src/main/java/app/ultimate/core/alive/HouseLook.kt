package app.ultimate.core.alive

import app.ultimate.core.glassFill
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import app.ultimate.core.LocalAlive
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.HudTokens
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens

/** The colours of a page drawn with look tokens, so it matches every other page of the app. A look given from outside, or the plain style, keeps its own. */
@Composable @ReadOnlyComposable
fun houseLook(): LookTokens {
    val given = LocalLook.current
    if (given != LookTokens.Default) return given
    if (LocalAlive.current == null) return LookTokens.Pulse
    val s = MaterialTheme.colorScheme
    return LookTokens.Pulse.copy(fg = s.onSurface, dim = s.onSurfaceVariant, sheet = s.surface, face = FontFamily.Default,
        hud = HudTokens(glow = s.primary.copy(alpha = 0.28f), grid = Color.White.copy(alpha = 0.12f), pulse = s.primary, hazard = s.error, ok = LookTokens.Pulse.ok))
}

/** What such a page gives its Scaffold: the app's own moving light, or its own backdrop in the plain style. */
@Composable @ReadOnlyComposable
fun houseContainer(): Color = if (LocalAlive.current != null) MaterialTheme.colorScheme.background else Color.Transparent

@Composable @ReadOnlyComposable
fun Modifier.houseBackdrop(look: LookTokens): Modifier = if (LocalAlive.current != null) this else background(Brush.verticalGradient(if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors))

/** A card on such a page: the same glass every other card in the app is made of, or [plain] in the page's own style. [edge] keeps a colour that means something. */
@Composable
fun Modifier.housePane(plain: Color, plainEdge: Color, radius: Dp, edge: Color? = null): Modifier {
    val shape = RoundedCornerShape(radius)
    return if (LocalAlive.current == null) clip(shape).background(plain).border(1.dp, edge ?: plainEdge, shape)
    else clip(shape).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).border(1.dp, edge ?: Color.White.copy(alpha = 0.07f), shape)
}

/** The letters for what speaks up on such a page: its titles, tabs and big numbers. */
@Composable @ReadOnlyComposable
fun houseTitle(look: LookTokens): FontFamily = if (LocalAlive.current != null) MaterialTheme.typography.titleLarge.fontFamily ?: look.face else look.face

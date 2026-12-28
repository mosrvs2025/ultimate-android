package app.ultimate.core.alive

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ultimate.core.AliveColors
import app.ultimate.core.AliveSky
import app.ultimate.core.Liquid
import app.ultimate.core.LocalAlive

/*
 * Material's parts with the same names and parameters, alive in the Alive look and exactly Material's own in the other. A screen uses
 * them by importing from here instead of androidx.compose.material3.
 */

/** A screen. In the Alive look the moving light is behind it, unless the screen asked for a colour of its own. */
@Composable
fun Scaffold(
    modifier: Modifier = Modifier, topBar: @Composable () -> Unit = {}, bottomBar: @Composable () -> Unit = {}, snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {}, floatingActionButtonPosition: FabPosition = FabPosition.End, containerColor: Color = MaterialTheme.colorScheme.background,
    contentColor: Color = contentColorFor(containerColor), contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets, content: @Composable (PaddingValues) -> Unit,
) {
    if (LocalAlive.current == null || (containerColor != MaterialTheme.colorScheme.background && containerColor != Liquid.bg)) {
        androidx.compose.material3.Scaffold(modifier, topBar, bottomBar, snackbarHost, floatingActionButton, floatingActionButtonPosition, containerColor, contentColor, contentWindowInsets, content)
    } else Box(modifier, propagateMinConstraints = true) {
        AliveSky(Modifier.matchParentSize())
        androidx.compose.material3.Scaffold(Modifier, topBar, bottomBar, snackbarHost, floatingActionButton, floatingActionButtonPosition, Color.Transparent, contentColor, contentWindowInsets, content)
    }
}

/** A tool's bar, with the light showing through it. */
@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalMaterial3Api
@Composable
fun TopAppBar(
    title: @Composable () -> Unit, modifier: Modifier = Modifier, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {},
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight, windowInsets: WindowInsets = TopAppBarDefaults.windowInsets, colors: TopAppBarColors? = null, scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val c = if (LocalAlive.current != null && colors?.containerColor == Liquid.bg) colors.copy(containerColor = Color.Transparent) else colors ?: if (LocalAlive.current == null) TopAppBarDefaults.topAppBarColors()
        else TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
    androidx.compose.material3.TopAppBar(title, modifier, navigationIcon, actions, expandedHeight, windowInsets, c, scrollBehavior)
}

private val EDGE = BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f))))

/** Glass is a little see-through, so the light moves behind it. */
@Composable
private fun glassy(c: CardColors): CardColors = if (LocalAlive.current == null) c else c.copy(containerColor = if (c.containerColor in AliveColors.glass) c.containerColor.copy(alpha = 0.72f) else if (c.containerColor in AliveColors.lit) c.containerColor.copy(alpha = 0.66f) else c.containerColor)

@Composable
fun Card(
    modifier: Modifier = Modifier, shape: Shape = CardDefaults.shape, colors: CardColors = CardDefaults.cardColors(), elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null, content: @Composable ColumnScope.() -> Unit,
) = androidx.compose.material3.Card(modifier, shape, glassy(colors), elevation, border ?: if (LocalAlive.current != null) EDGE else null, content)

@Composable
fun Card(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = CardDefaults.shape, colors: CardColors = CardDefaults.cardColors(), elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null, interactionSource: MutableInteractionSource? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    androidx.compose.material3.Card(onClick, modifier.sink(source, 0.975f), enabled, shape, glassy(colors), elevation, border ?: if (LocalAlive.current != null) EDGE else null, source, content)
}

/** Sinks under the finger and springs back, a little too far and then right. */
@Composable
private fun Modifier.sink(source: MutableInteractionSource, to: Float): Modifier {
    if (LocalAlive.current == null) return this
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) to else 1f, spring(0.42f, 520f), label = "sink")
    return graphicsLayer { scaleX = s; scaleY = s }
}

/** The main button of a screen: a pill of light. A button with colours of its own keeps them. */
@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, colors: ButtonColors? = null, elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (LocalAlive.current == null) {
        androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors ?: ButtonDefaults.buttonColors(), elevation, border, contentPadding, source, content)
        return
    }
    if (colors != null || !enabled) {
        Shell(onClick, modifier, enabled, shape, if (!enabled) OFF else androidx.compose.ui.graphics.SolidColor(colors!!.containerColor), border, if (enabled) colors!!.contentColor else MaterialTheme.colorScheme.onSurface, source, contentPadding, 0.95f, content)
        return
    }
    val pressed by source.collectIsPressedAsState()
    val lift by animateDpAsState(if (pressed) 4.dp else 12.dp, label = "lift")
    Box(
        modifier.minimumInteractiveComponentSize().sink(source, 0.95f).shadow(lift, shape, ambientColor = AliveColors.teal, spotColor = AliveColors.violet).background(AliveColors.flow)
            .clickable(source, LocalIndication.current, role = Role.Button, onClick = onClick),
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalContentColor provides AliveColors.ink) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) {
                Row(Modifier.defaultMinSize(ButtonDefaults.MinWidth, ButtonDefaults.MinHeight).padding(contentPadding), Arrangement.Center, Alignment.CenterVertically, content)
            }
        }
    }
}

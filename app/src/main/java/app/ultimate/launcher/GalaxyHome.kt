package app.ultimate.launcher

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import app.ultimate.core.AliveField
import app.ultimate.core.AliveHeart
import app.ultimate.core.SkyLook
import app.ultimate.core.sky
import kotlin.math.roundToInt

/** How finely the stars follow a tilt: coarse enough that a hand's tremble doesn't paint the sky again. Pure. */
internal fun starStep(tilt: Offset): Offset = Offset((tilt.x * 40).roundToInt() / 40f, (tilt.y * 40).roundToInt() / 40f)

/**
 * The living sky behind home. It drifts for a few seconds after you come home or touch it and then rests, holding its picture, so a home you only
 * look at costs nothing. Its gas takes [accent]'s two colours and its stars move apart with [tilt].
 */
@Composable
internal fun GalaxyHome(field: AliveField, accent: Palette, tilt: Tilt?, homePresses: Int) {
    AliveHeart(field)
    LaunchedEffect(homePresses) { field.wake() }
    val lean by remember(tilt) { derivedStateOf { tilt?.let { starStep(it.at) } ?: Offset.Zero } }
    val how = remember(accent, tilt) { SkyLook(quiet = 0.22f, a = accent.a, b = accent.b) { lean } }
    Spacer(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.sky(field, how))
}

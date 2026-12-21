package app.ultimate.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The real home screen, drawn small: the same clock, cards, suggestions, favourites (or home style) and rail that the launcher draws, with your own
 * apps and icons, laid out on a phone-sized canvas and scaled down by [scale]. It is a picture, not a second launcher: nothing in it is touched
 * except as a whole ([onClick], which the settings use to peek at the full-size screen).
 */
@Composable
internal fun HomePreview(
    repo: LauncherRepo, apps: List<HomeApp>, favs: List<String>, settings: LauncherSettings, cards: CardData, now: List<Now>, scale: Float,
    modifier: Modifier = Modifier, description: String = "Preview of your home screen", onClick: (() -> Unit)? = null,
) {
    val s = settings
    val look = s.tokens()
    val styled = s.homeStyle != HomeStyle.Lists
    val centred = s.favLayout == FavLayout.Centered
    val visible = remember(apps, s.hidden) { LauncherMath.visible(apps, s.hidden) }
    val dock = favs.mapNotNull { pkg -> visible.firstOrNull { it.pkg == pkg } }.take(s.favouritesShown)
    val letters = remember(visible) { LauncherMath.letters(visible) }
    val fling = remember { FlingDrag() }
    val full = Modifier.clip(RoundedCornerShape(18.dp)).semantics { contentDescription = description }
    CompositionLocalProvider(LocalFlingDrag provides fling, LocalLauncherTheme provides s.accent, LocalLook provides look, LocalHomePreview provides true) {
        // A phone-sized canvas (360 by 760 dp) laid out as it would be on a phone, then scaled down; the size it takes up is the scaled one.
        Layout(content = {
            Box(Modifier.fillMaxSize().background(
                // The wallpaper itself isn't known here; the colours picked out of it stand in for it.
                if (s.backdrop == Backdrop.Wallpaper) Brush.verticalGradient(listOf(s.accent.a.copy(alpha = 0.55f).compositeOver(Color(0xFF0A0E14)), s.accent.b.copy(alpha = 0.45f).compositeOver(Color(0xFF0A0E14))))
                else Brush.verticalGradient(s.backdrop.colors))) {
                Column(Modifier.fillMaxSize().padding(start = if (styled) 20.dp else 28.dp, end = if (centred || styled) (if (styled) 20.dp else 28.dp) else 96.dp, top = 76.dp, bottom = 24.dp),
                    horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) {
                    val a = if (styled) s.arrange.copy(order = HomePart.entries) else s.arrange
                    val still = remember { ArrangeState() }
                    a.order.forEachIndexed { at, part ->
                        if (at == 1) Spacer(Modifier.height(if (s.cards.isEmpty()) 36.dp else 24.dp))
                        when (part) {
                            HomePart.Clock -> { if (at > 1) Spacer(Modifier.height(20.dp)); ArrangePart(part, still, a, centred, {}, Modifier.fillMaxWidth()) { Column(horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) { ClockBlock({}, s) } } }
                            HomePart.Cards -> ArrangePart(part, still, a, centred, {}, Modifier.fillMaxWidth()) { Column {
                                HomeCardsBlock(s.cards, cards, cards.at) { _, _ -> }
                                if (s.suggestions && now.isNotEmpty()) { NowRow(repo, now); Spacer(Modifier.height(20.dp)) }
                            } }
                            HomePart.Apps -> {
                                val room = Modifier.fillMaxWidth().weight(1f, fill = at == a.order.lastIndex)
                                if (styled) Box(room) { HomeStyleBlock(s.homeStyle, repo, visible, dock, s, onSearch = {}, Modifier.fillMaxSize()) }
                                else ArrangePart(part, still, a, centred, {}, room) { FavouritesBlock(repo, dock, favs.isEmpty() && visible.isNotEmpty(), s, Modifier) }
                            }
                        }
                    }
                }
                if (s.homeStyle == HomeStyle.Lists) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.74f).width(110.dp)) { RailVisual(letters, 0f, 0f, 1f, null, false) }
                // Over everything, so the picture is touched as one thing.
                Box(Modifier.fillMaxSize().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier))
            }
        }, modifier = modifier.then(full)) { measurables, _ ->
            val w = 360.dp.roundToPx(); val h = 760.dp.roundToPx()
            val placeable = measurables.first().measure(Constraints.fixed(w, h))
            layout((w * scale).roundToInt(), (h * scale).roundToInt()) {
                placeable.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f); clip = true }
            }
        }
    }
}

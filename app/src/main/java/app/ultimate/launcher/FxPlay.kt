package app.ultimate.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import app.ultimate.core.motionOn
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A little stage to try the effects on, with pages to turn under it. */
@Composable
internal fun FxPlay(e: Effects, a: Color, b: Color) { FxStage(e, a, b); FxPages(e, a, b) }

/** Touch the water, carry the card, close it. An effect that is picked or switched on shows itself here at once. */
@Composable
internal fun FxStage(set: Effects, a: Color, b: Color, height: androidx.compose.ui.unit.Dp = 250.dp) {
    val e = set.now
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val scope = rememberCoroutineScope()
    val leaving = remember { Leaving(scope) }; val water = remember { Water() }; val wobble = remember { Wobble(scope) }
    val fx by rememberUpdatedState(e)
    var there by remember { mutableStateOf(true) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var home by remember { mutableStateOf<Rect?>(null) }
    val motion = motionOn()
    LaunchedEffect(there) { if (!there) { delay(1_150); at = Offset.Zero; there = true } }
    if (!motion) Text("Animations are off on this phone, so the effects are too. Turn them on in Android's settings, under Accessibility.", color = Color.White, fontSize = 13.sp)
    fun close() = leaving.leave("play", if (motion) fx.goodbye else Goodbye.Fade, home) { there = false }
    var was by remember { mutableStateOf(set) }
    LaunchedEffect(set) {
        val before = was; was = set
        if (!motion || before == set || !set.on) return@LaunchedEffect
        delay(120)
        when {
            set.goodbye != before.goodbye -> if (there) close()
            set.wobble && !before.wobble -> { wobble.hold(0.5f, 0.1f); delay(60); repeat(18) { i -> val d = if (i / 6 % 2 == 0) 12f else -12f; at += Offset(d, 0f); wobble.carry(d, 0f); delay(16) }; wobble.letGo(); at = Offset.Zero }
            set.water && (!before.water || !before.on) -> water.drop(Offset(size.width * 0.25f, size.height * 0.7f))
        }
    }
    val shape = RoundedCornerShape(20.dp)
    CompositionLocalProvider(LocalEffects provides if (motion) e else Effects.Calm, LocalLeaving provides leaving) {
        Box(Modifier.fillMaxWidth().height(height).onSizeChanged { size = it }.clip(shape).border(1.dp, a.copy(alpha = 0.35f), shape).water(water.takeIf { motion })
            .background(Brush.linearGradient(listOf(Color(0xFF0C1524), a.copy(alpha = 0.35f), b.copy(alpha = 0.4f), Color(0xFF0C1524))))) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { if (fx.water) water.drop(it) }) })
            Text(if (e.water) "Touch the water" else "", Modifier.align(Alignment.TopCenter).padding(top = 10.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(26.dp).clip(CircleShape).background(a.copy(alpha = 0.7f)).onGloballyPositioned { home = Rect(it.positionInRoot(), it.size.toSize()) })
            if (there) Column(Modifier.align(Alignment.Center).offset { IntOffset(at.x.roundToInt(), at.y.roundToInt() - 6.dp.roundToPx()) }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { if (fx.wobble && motion) wobble.hold(it.x / this@pointerInput.size.width, it.y / this@pointerInput.size.height) }, onDragEnd = { wobble.letGo() }, onDragCancel = { wobble.letGo() }) { c, d -> c.consume(); at += d; wobble.carry(d.x, d.y) }
                }.canLeave("play").wobbly(wobble).size(190.dp, 122.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(a, b))).padding(14.dp)) {
                Text("A card", color = Color(0xFF07101A), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(if (e.wobble) "Carry me around" else "Drag me", color = Color(0xCC07101A), fontSize = 13.sp)
                Box(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(Color(0x3307101A)).clickable(role = Role.Button) { close() }.padding(horizontal = 14.dp, vertical = 7.dp)) { Text("Close me", color = Color(0xFF07101A), fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
            LeavingLayer(leaving, Modifier.fillMaxSize())
        }
    }
}

/** A few pages to swipe through. Picking another way of turning turns one. */
@Composable
internal fun FxPages(set: Effects, a: Color, b: Color) {
    val motion = motionOn()
    val e = set.now; val shape = RoundedCornerShape(20.dp)
    CompositionLocalProvider(LocalEffects provides if (motion) e else Effects.Calm) {
        val pager = rememberPagerState(initialPage = 1) { 4 }
        var was by remember { mutableStateOf(set.pages) }
        LaunchedEffect(set.pages) { if (was != set.pages) { was = set.pages; if (motion) pager.animateScrollToPage((pager.currentPage + 1) % 4, animationSpec = androidx.compose.animation.core.tween(700)) } }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(96.dp).clip(shape).semantics { contentDescription = "Swipe to see how pages turn" }) { p ->
            Row(Modifier.fillMaxSize().pageTurn(LocalEffects.current.pages) { p - pager.currentPage - pager.currentPageOffsetFraction }
                .background(Brush.linearGradient(if (p % 2 == 0) listOf(a.copy(alpha = 0.55f), b.copy(alpha = 0.3f)) else listOf(b.copy(alpha = 0.6f), a.copy(alpha = 0.3f)))), verticalAlignment = Alignment.CenterVertically) {
                Text("${p + 1}", Modifier.padding(horizontal = 22.dp), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
                Text("Swipe to turn the page", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            }
        }
    }
}

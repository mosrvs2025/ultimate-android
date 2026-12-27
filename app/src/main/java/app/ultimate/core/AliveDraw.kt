package app.ultimate.core

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Off only while the screenshot tests draw: they have no graphics chip and paint shaders black. A phone never sets this property. */
internal object AliveShader {
    val on = System.getProperty("screenshots.dir") == null
    /** Only for those tests: the same shader's picture, drawn beforehand by scripts/galaxy/galaxy.js. */ var picture: androidx.compose.ui.graphics.ImageBitmap? = null
}

@RequiresApi(33)
private class Sky {
    private val shader = RuntimeShader(app.ultimate.sky.GalaxyShader.TEXT)
    fun draw(s: DrawScope, f: AliveField, origin: Offset, how: SkyLook) = with(s) {
        val room = if (f.room.height > 0f) f.room else size; val far = Offset(-9_999f, -9_999f); val l = if (f.light.isSpecified) f.light else far
        shader.setFloatUniform("size", room.width, room.height); shader.setFloatUniform("origin", origin.x, origin.y); shader.setFloatUniform("time", f.clock); shader.setFloatUniform("px", density)
        shader.setFloatUniform("light", l.x, l.y); shader.setFloatUniform("glow", f.glow)
        (how.a ?: f.tintA).let { shader.setFloatUniform("tintA", it.red, it.green, it.blue) }; (how.b ?: f.tintB).let { shader.setFloatUniform("tintB", it.red, it.green, it.blue) }
        val lean = how.lean(); shader.setFloatUniform("lean", lean.x, lean.y); shader.setFloatUniform("quiet", how.quiet)
        f.paneTurn; for (i in 0 until AliveField.PANES) { val k = i * 5; shader.setFloatUniform("glass$i", f.panes[k], f.panes[k + 1], f.panes[k + 2], f.panes[k + 3]) }; shader.setFloatUniform("glassR", f.panes[4], f.panes[9]); shader.setFloatUniform("spin", f.swung, f.swing * AliveMath.WIND)
        for (i in 0 until AliveMath.RINGS) { val k = i * 4; shader.setFloatUniform("r$i", f.rings[k], f.rings[k + 1], f.rings[k + 2], f.rings[k + 3]) }
        drawRect(ShaderBrush(shader))
    }
}

/** How a sky is drawn: how [quiet] it is behind text, its own two colours if it has them, and how the phone is held. */
class SkyLook(val quiet: Float = 0.55f, val a: Color? = null, val b: Color? = null, val lean: () -> Offset = { Offset.Zero })

/** Where the stars of the plain sky are: x and y from 0 to 1, how big and how bright. The same every time. */
private val dots = java.util.Random(7).let { r -> List(110) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.35f + 0.95f * r.nextFloat() * r.nextFloat(), 0.25f + 0.75f * r.nextFloat()) } }

/** The same picture out of plain gradients and dots, for phones before Android 13. */
private fun DrawScope.plainSky(f: AliveField, origin: Offset, how: SkyLook) {
    val room = if (f.room.height > 0f) f.room else size; val t = f.clock * 0.16f; val r = room.maxDimension * 0.62f
    drawRect(AliveColors.night); val dim = 1.25f - 0.6f * how.quiet; val lean = how.lean()
    fun light(at: Offset, radius: Float, c: Color) = drawRect(Brush.radialGradient(listOf(c, Color.Transparent), at - origin, radius))
    light(Offset(room.width * (0.15f + 0.35f * (0.5f + 0.5f * sin(t))), room.height * 0.10f), r, (how.a ?: f.tintA).copy(alpha = 0.24f * dim))
    light(Offset(room.width * (0.95f - 0.4f * (0.5f + 0.5f * cos(t * 0.8f))), room.height * 0.86f), r, (how.b ?: f.tintB).copy(alpha = 0.34f * dim))
    val core = Offset(room.width * 0.66f, room.height * 0.18f)
    light(core, room.minDimension * 0.55f, Color(0xFFB9A8FF).copy(alpha = 0.20f * dim)); light(core, room.minDimension * 0.16f, Color(0xFFFFE9D6).copy(alpha = 0.26f * dim))
    for (d in dots) { val at = Offset(d[0] * room.width, d[1] * room.height) + lean * (d[2] * 14.dp.toPx()) - origin
        if (at.x > -4f && at.y > -4f && at.x < size.width + 4f && at.y < size.height + 4f) drawCircle(Color(0xFFDCE8FF), d[2] * 1.dp.toPx(), at, alpha = (d[3] * dim * 0.8f).coerceIn(0f, 1f)) }
    if (f.glow > 0.01f && f.light.isSpecified) light(f.light, 190.dp.toPx(), AliveColors.blue.copy(alpha = 0.20f * f.glow))
    for (i in 0 until AliveMath.RINGS) { val k = i * 4; val a = f.rings[k + 3]; if (a > 0f) { val p = f.rings[k + 2] / AliveMath.RING_LIFE
        drawCircle(AliveColors.teal.copy(alpha = 0.22f * a * (1 - p) * (1 - p)), 300.dp.toPx() * f.rings[k + 2], Offset(f.rings[k], f.rings[k + 1]) - origin, style = Stroke((10f * (1 - p) + 1f).dp.toPx())) } }
}

/**
 * The moving light behind a page, or plain [otherwise] in the phone's own look. All of them together show one sky: each draws the part
 * that is behind it.
 */
fun Modifier.nightFill(otherwise: Color): Modifier = composed { val field = LocalAlive.current; if (field == null) Modifier.background(otherwise) else Modifier.sky(field, remember { SkyLook() }) }

/** The galaxy of [field], drawn as [how] says. */
fun Modifier.sky(field: AliveField, how: SkyLook): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Shaders need the graphics chip. A window drawn into a picture (for a screenshot or an effect) gets the gradients instead.
    val sky = remember { if (AliveShader.on && Build.VERSION.SDK_INT >= 33) runCatching { Sky() }.getOrNull() else null }
    Modifier.onGloballyPositioned { val o = it.positionInRoot(); if (o != origin) origin = o }
        .drawBehind { val still = AliveShader.picture; if (still != null) { val own = field.room.height <= 0f || field.room == size; val room = if (own) size else field.room; val o = if (own) Offset.Zero else origin
            drawImage(still, dstOffset = androidx.compose.ui.unit.IntOffset(-o.x.toInt(), -o.y.toInt()), dstSize = androidx.compose.ui.unit.IntSize(room.width.toInt(), room.height.toInt())); drawRect(AliveColors.night, alpha = 0.55f * how.quiet) }
            else if (sky != null && Build.VERSION.SDK_INT >= 33 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) sky.draw(this, field, origin, how) else plainSky(field, origin, how) }
}

/** The moving light by itself, for behind a page. Nothing in the phone's own look. */
// A picture of its own (Offscreen): scrolling over it doesn't paint it again.
@Composable
fun AliveSky(modifier: Modifier = Modifier) { if (LocalAlive.current != null) Spacer(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.nightFill(Color.Transparent)) }

/** What a surface of [color] looks like: glass that catches the light from above in the Alive look, the plain colour otherwise. */
fun Modifier.glassFill(color: Color): Modifier = if (color == AliveColors.scheme.primaryContainer || color == AliveColors.scheme.secondaryContainer) drawBehind {
    // Icon tiles and picked things: lit from inside, teal into violet.
    val (a, b) = if (color == AliveColors.scheme.primaryContainer) Color(0xFF17617A) to Color(0xFF2C2C80) else Color(0xFF2B4A8C) to Color(0xFF3A2478)
    drawRect(Brush.linearGradient(listOf(a, b), Offset.Zero, Offset(size.width, size.height)))
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), 0f, size.height * 0.5f))
} else if (color !in AliveColors.glass) background(color) else drawBehind {
    drawRect(Brush.verticalGradient(listOf(lerp(color, Color.White, 0.055f), color)), alpha = 0.74f)
    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.20f), Color.Transparent)), size = Size(size.width, 1.dp.toPx()))
}

/**
 * Opens like a drop of water: [part] of the way (0 closed, 1 open) from [from], with a lit, wobbling edge. Open, it draws nothing extra.
 */
fun Modifier.liquidOpen(from: Offset, part: () -> Float): Modifier = drawWithContent {
    val p = part()
    if (p >= 0.999f) { drawContent(); return@drawWithContent }
    if (p <= 0.001f) return@drawWithContent
    val at = if (from.isSpecified) from else center; val r = AliveMath.reach(at, size) * p * 1.04f; val path = Path(); val n = 60; val loose = 0.05f * (1f - p)
    for (i in 0..n) { val a = i * 6.2831855f / n; val k = r * (1f + loose * sin(a * 5f + p * 9f) + loose * 0.6f * sin(a * 3f - p * 7f)); val o = Offset(at.x + cos(a) * k, at.y + sin(a) * k); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
    path.close()
    clipPath(path) { this@drawWithContent.drawContent() }
    val lit = Brush.linearGradient(listOf(AliveColors.teal, AliveColors.blue, AliveColors.violet), at - Offset(r, r), at + Offset(r, r)); val fade = (1f - p) * (1f - p)
    drawPath(path, lit, alpha = 0.28f * fade + 0.10f * (1f - p), style = Stroke(22.dp.toPx())); drawPath(path, lit, alpha = 0.95f * (1f - p), style = Stroke(2.5.dp.toPx()))
}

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Two slow lights crossing over a night sky, bent by the rings of water that go through it. Android 13 and newer. */
private const val SKY = """
uniform float2 size; uniform float2 origin; uniform float time; uniform float px; uniform float2 light; uniform float glow;
uniform float4 r0; uniform float4 r1; uniform float4 r2; uniform float4 r3;
float2 wave(float2 p, float4 r) {
  if (r.w <= 0.0) return float2(0.0);
  float2 d = p - r.xy; float l = length(d); float x = (l / px - r.z * 300.0) / 30.0;
  return d / max(l, 1.0) * exp(-x * x) * sin(x * 2.6) * r.w * exp(-r.z * 1.9);
}
half4 main(float2 q) {
  float2 p = q + origin; float2 w = wave(p, r0) + wave(p, r1) + wave(p, r2) + wave(p, r3);
  float2 u = (p + w * px * 34.0) / size.y; float t = time * 0.16;
  float a = 0.5 + 0.5 * sin(u.x * 3.4 + t + sin(u.y * 2.5 - t * 0.7) * 1.5);
  float b = 0.5 + 0.5 * sin(u.y * 3.0 - t * 0.8 + 1.3 + sin(u.x * 3.1 + t * 0.6) * 1.8);
  float3 c = mix(float3(0.020, 0.030, 0.058), float3(0.024, 0.032, 0.070), clamp(u.y, 0.0, 1.0));
  c += float3(0.012, 0.105, 0.130) * a * a * a * (1.0 - 0.55 * clamp(u.y, 0.0, 1.0));
  c += float3(0.100, 0.062, 0.225) * b * b * b * (0.30 + 0.70 * clamp(u.y, 0.0, 1.0));
  float l = length(p - light) / px; c += float3(0.045, 0.150, 0.180) * glow * exp(-l * l / 15000.0);
  c += float3(0.20, 0.62, 0.66) * 0.42 * length(w);
  c += (fract(sin(dot(q, float2(12.9898, 78.233))) * 43758.5453) - 0.5) / 160.0;
  return half4(half3(c), 1.0);
}
"""

@RequiresApi(33)
private class Sky {
    private val shader = RuntimeShader(SKY)
    fun draw(s: DrawScope, f: AliveField, origin: Offset) = with(s) {
        val room = if (f.room.height > 0f) f.room else size; val far = Offset(-9_999f, -9_999f); val l = if (f.light.isSpecified) f.light else far
        shader.setFloatUniform("size", room.width, room.height); shader.setFloatUniform("origin", origin.x, origin.y); shader.setFloatUniform("time", f.clock); shader.setFloatUniform("px", density)
        shader.setFloatUniform("light", l.x, l.y); shader.setFloatUniform("glow", f.glow)
        for (i in 0 until AliveMath.RINGS) { val k = i * 4; shader.setFloatUniform("r$i", f.rings[k], f.rings[k + 1], f.rings[k + 2], f.rings[k + 3]) }
        drawRect(ShaderBrush(shader))
    }
}

/** The same picture out of plain gradients, for phones before Android 13. */
private fun DrawScope.plainSky(f: AliveField, origin: Offset) {
    val room = if (f.room.height > 0f) f.room else size; val t = f.clock * 0.16f; val r = room.maxDimension * 0.62f
    drawRect(AliveColors.night)
    fun light(at: Offset, radius: Float, c: Color) = drawRect(Brush.radialGradient(listOf(c, Color.Transparent), at - origin, radius))
    light(Offset(room.width * (0.15f + 0.35f * (0.5f + 0.5f * sin(t))), room.height * 0.10f), r, Color(0xFF0E5563).copy(alpha = 0.50f))
    light(Offset(room.width * (0.95f - 0.4f * (0.5f + 0.5f * cos(t * 0.8f))), room.height * 0.86f), r, Color(0xFF3B2C8A).copy(alpha = 0.52f))
    if (f.glow > 0.01f && f.light.isSpecified) light(f.light, 190.dp.toPx(), AliveColors.blue.copy(alpha = 0.20f * f.glow))
    for (i in 0 until AliveMath.RINGS) { val k = i * 4; val a = f.rings[k + 3]; if (a > 0f) { val p = f.rings[k + 2] / AliveMath.RING_LIFE
        drawCircle(AliveColors.teal.copy(alpha = 0.22f * a * (1 - p) * (1 - p)), 300.dp.toPx() * f.rings[k + 2], Offset(f.rings[k], f.rings[k + 1]) - origin, style = Stroke((10f * (1 - p) + 1f).dp.toPx())) } }
}

/** The moving light, filling its place. All of them together show one sky: each draws the part that is behind it. */
@Composable
fun AliveSky(modifier: Modifier = Modifier) {
    val field = LocalAlive.current ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val sky = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Sky() }.getOrNull() else null }
    Spacer(modifier.onGloballyPositioned { val o = it.positionInRoot(); if (o != origin) origin = o }.graphicsLayer { }.drawBehind { if (sky != null && Build.VERSION.SDK_INT >= 33) sky.draw(this, field, origin) else plainSky(field, origin) })
}

/** What a surface of [color] looks like: glass that catches the light from above in the Alive look, the plain colour otherwise. */
fun Modifier.glassFill(color: Color): Modifier = if (color !in AliveColors.glass) background(color) else drawBehind {
    drawRect(Brush.verticalGradient(listOf(lerp(color, Color.White, 0.055f), color)), alpha = 0.90f)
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

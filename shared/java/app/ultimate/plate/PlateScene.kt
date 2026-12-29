package app.ultimate.plate

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Paint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

enum class PlateLook(val label: String) { Sand("Sand"), Light("Light"), Water("Water") }

/** Listens and hands over what it hears, about forty times a second, until it is cancelled. False when the microphone is taken. Keeps no sound. */
@SuppressLint("MissingPermission")
suspend fun listenForTones(hear: (Heard) -> Unit): Boolean = withContext(Dispatchers.IO) {
    val rate = 44_100; val kind = AudioFormat.ENCODING_PCM_FLOAT; val ear = ToneEar(rate)
    // Voice recognition is the source phones clean up least, so a hum stays a hum.
    val r = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, kind, maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, kind), 16_384)) } catch (_: Exception) { return@withContext false }
    try { if (r.state != AudioRecord.STATE_INITIALIZED) return@withContext false; r.startRecording(); if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext false
        val b = FloatArray(1024); while (currentCoroutineContext().isActive) { val n = r.read(b, 0, b.size, AudioRecord.READ_BLOCKING); if (n < 0) return@withContext false; if (n > 0) hear(ear.hear(b, n)) }; true
    } finally { runCatching { r.stop() }; r.release() }
}

/** One plate with everything on it, moved on by [advance] (away from the main thread) and drawn by [draw]. */
class PlateScene(grains: Int, private val fine: Int = 128) {
    val plate = Plate(); private val sand = Sand(grains)
    private val still = FloatArray(grains * 2); private val low = FloatArray(grains * 2); private val high = FloatArray(grains * 2)
    /** What is drawn now: made whole, then swapped, so a half finished one never shows. */
    private class Shot(val rest: FloatArray, val low: FloatArray, val high: FloatArray, val hz: Float, val loud: Float, val pixels: Bitmap?, val water: Boolean = false)
    @Volatile private var shot = Shot(FloatArray(0), FloatArray(0), FloatArray(0), 220f, 0f, null)
    private val pics = Array(2) { null as Bitmap? }; private var turn = 0; private val field = FloatArray(fine * fine); private val ink = IntArray(fine * fine)
    private var last = Heard.Quiet; private var loud = 0f; private var hz = 220f; private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun scatter() = sand.scatter()

    fun advance(h: Heard, look: PlateLook, t: Float, dt: Float) {
        loud += (h.loud - loud) * 0.25f; if (loud < 0.01f) loud = 0f; if (h.tones.isNotEmpty()) { last = h; hz = h.tones[0].hz }
        if (h.tones.isNotEmpty() && look != PlateLook.Water) plate.shake(h.tones, 0.35f)
        if (look == PlateLook.Sand) { if (last.tones.isNotEmpty()) sand.step(plate, if (h.tones.isEmpty()) 0f else loud, dt); shot = sort(); return }
        if (look == PlateLook.Water) { Water.fill(field, fine, last.tones, t); water() } else light()
        turn = 1 - turn; val b = pics[turn] ?: Bitmap.createBitmap(fine, fine, Bitmap.Config.ARGB_8888).also { pics[turn] = it }; b.setPixels(ink, 0, fine, 0, 0, fine, fine)
        shot = Shot(FloatArray(0), FloatArray(0), FloatArray(0), hz, loud, b, look == PlateLook.Water)
    }
    private fun sort(): Shot { var a = 0; var b = 0; var c = 0
        for (i in 0 until sand.count) { val g = sand.hop[i]; if (g < 0.08f) { still[a++] = sand.x[i]; still[a++] = sand.y[i] } else if (g < 0.35f) { low[b++] = sand.x[i]; low[b++] = sand.y[i] } else { high[c++] = sand.x[i]; high[c++] = sand.y[i] } }
        return Shot(still.copyOf(a), low.copyOf(b), high.copyOf(c), hz, loud, null) }
    private fun light() { val base = tint(hz, 0.75f); val r = base.red * 255; val g = base.green * 255; val b = base.blue * 255; val n = plate.n; val s = plate.swing; val power = 0.35f + 0.65f * loud; val sharp = 90f / last.tones.size.coerceAtLeast(1).let { it * it }.coerceAtMost(5) // Two tones together leave no place quite still, so what stands stillest glows.
        for (y in 0 until fine) for (x in 0 until fine) { val u = x * (n - 1f) / (fine - 1); val v = y * (n - 1f) / (fine - 1); val i = u.toInt().coerceAtMost(n - 2); val j = v.toInt().coerceAtMost(n - 2); val fu = u - i; val fv = v - j; val o = j * n + i
            val a = (s[o] * (1 - fu) + s[o + 1] * fu) * (1 - fv) + (s[o + n] * (1 - fu) + s[o + n + 1] * fu) * fv; val line = glow(a, sharp) * power; val haze = 0.16f * a * loud; val hot = line * line
            ink[y * fine + x] = argb(r * (line + haze) + 160 * hot, g * (line + haze) + 160 * hot, b * (line + haze) + 160 * hot) } }
    private fun water() { val c = tint(hz, 0.7f); val lift = loud * 9f
        for (y in 0 until fine) for (x in 0 until fine) { val o = y * fine + x; val h = field[o] * loud; val dx = (field[if (x < fine - 1) o + 1 else o] - field[if (x > 0) o - 1 else o]) * lift; val dy = (field[if (y < fine - 1) o + fine else o] - field[if (y > 0) o - fine else o]) * lift
            // Lit straight from above, as a lamp over a dish: crests gather the light, slopes stay dark, so the figure keeps its symmetry.
            val slope = dx * dx + dy * dy; val shade = (0.42f + h * 0.75f - slope * 0.10f).coerceIn(0.05f, 1f); val shine = (1f - slope * 2.6f).coerceAtLeast(0f) * (h * 2.4f - 0.35f).coerceIn(0f, 1f)
            ink[o] = argb((10 + c.red * 210) * shade + 230 * shine, (26 + c.green * 210) * shade + 235 * shine, (54 + c.blue * 200) * shade + 240 * shine) } }

    /** [round] cuts the plate to a disc, for a watch. */
    fun DrawScope.draw(area: Rect, round: Boolean) { val s = shot; val side = area.width; val hue = tint(s.hz, 0.6f)
        drawCircle(Brush.radialGradient(listOf(hue.copy(alpha = 0.10f + 0.30f * s.loud), Color.Transparent), area.center, side * 0.86f), side * 0.86f, area.center)
        val disc = round || s.water; val clip = androidx.compose.ui.graphics.Path().apply { if (disc) addOval(area) else addRoundRect(androidx.compose.ui.geometry.RoundRect(area, androidx.compose.ui.geometry.CornerRadius(side * 0.035f))) }
        drawContext.canvas.save(); drawContext.canvas.clipPath(clip)
        drawRect(Brush.linearGradient(listOf(Color(0xFF1B2030), Color(0xFF0B0E18), Color(0xFF171B29)), area.topLeft, area.bottomRight), area.topLeft, area.size)
        if (s.pixels != null) drawImage(s.pixels.asImageBitmap(), dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt()), filterQuality = FilterQuality.High)
        else drawIntoCanvas { c -> val k = c.nativeCanvas; val save = k.save(); k.translate(area.left, area.top); k.scale(side, side); val d = 1f / side
            fun put(p: FloatArray, color: Color, wide: Float) { if (p.isEmpty()) return; dots.color = color.toArgb(); dots.strokeWidth = wide * density * d; k.drawPoints(p, dots) }
            put(s.high, hue.copy(alpha = 0.55f), 1.1f); put(s.low, hue, 1.2f); put(s.rest, Color(0xFFFFE9C4), 1.35f); k.restoreToCount(save) }
        drawContext.canvas.restore()
        val edge = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dpx(this)); val rim = Color.White.copy(alpha = 0.16f)
        if (disc) drawOval(rim, area.topLeft, area.size, style = edge) else drawRoundRect(rim, area.topLeft, area.size, androidx.compose.ui.geometry.CornerRadius(side * 0.035f), edge)
    }
    private fun Double.dpx(d: DrawScope) = (this * d.density).toFloat()

    companion object {
        fun tint(hz: Float, full: Float) = Color.hsv(((Hue.of(hz) + 190f) % 360f), full, 1f)
        private fun argb(r: Float, g: Float, b: Float) = (0xFF shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
        /** The biggest square in the middle of [s]. */
        fun square(s: Size, part: Float = 1f): Rect { val d = minOf(s.width, s.height) * part; return Rect(Offset((s.width - d) / 2, (s.height - d) / 2), Size(d, d)) }
    }
}

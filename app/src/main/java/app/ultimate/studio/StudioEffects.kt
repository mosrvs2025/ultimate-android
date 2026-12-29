package app.ultimate.studio

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Contrast
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import app.ultimate.audio.engine.Hush
import app.ultimate.audio.engine.HushNet
import app.ultimate.audio.engine.HushNets
import java.nio.ByteBuffer

@androidx.annotation.OptIn(UnstableApi::class)
object StudioEffects {
    fun mediaItem(c: StudioClip): MediaItem = MediaItem.Builder().setUri(c.uri)
        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()).build()
    fun video(c: StudioClip, p: StudioProject, exporting: Boolean, clock: ClipClock = ExportClock(c.startMs)): List<Effect> = buildList {
        if (c.rotation != 0) add(ScaleAndRotateTransformation.Builder().setRotationDegrees(c.rotation.toFloat()).build())
        val grade = Grade.of(c)
        if (grade.contrast != 0f) add(Contrast(grade.contrast))
        if (!grade.plain) add(GradeMatrix(grade))
        if (c.brightness != 0f) add(Brightness(c.brightness))
        add(Presentation.createForWidthAndHeight(p.width, p.height, if (p.fillCanvas) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT))
        if (Moves.moves(p, c)) {
            val (into, out) = Moves.joins(p, c)
            val shot = { us: Long -> Moves.at(c, into, out, clock.sourceMs(us)) }
            add(ShotTransform(p.width.toFloat() / p.height, shot))
            if (listOf(into, out).any { it == Join.Fade || it == Join.Flash }) add(ShotLight(shot))
        }
        if (c.title.isNotBlank()) add(OverlayEffect(ImmutableList.of<TextureOverlay>(caption(c, p))))
        if (c.captions.isNotEmpty()) add(OverlayEffect(ImmutableList.of<TextureOverlay>(SpeechCaptions(c, p, clock))))
        if (exporting && c.speed != 1f) add(SpeedChangeEffect(c.speed))
        if (exporting) add(FrameDropEffect.createDefaultFrameDropEffect(30f))
    }
    /** The caption as a text overlay, styled and placed as chosen; preview and export share it. */
    fun caption(c: StudioClip, p: StudioProject): TextOverlay =
        TextOverlay.createStaticTextOverlay(styled(c.title, c), settings(c, p, c.titlePosition))

    fun settings(c: StudioClip, p: StudioProject, position: Int): OverlaySettings {
        val scale = p.width / 2000f * when (c.captionStyle) { CaptionStyle.Bold -> 1.6f; CaptionStyle.Pop -> 1.3f; CaptionStyle.Subtitle -> 0.8f; CaptionStyle.Box -> 1f }
        val y = when (position) { 1 -> 0.65f; 2 -> if (c.captionStyle == CaptionStyle.Subtitle) -0.8f else -0.65f; else -> 0f }
        return OverlaySettings.Builder().setScale(scale, scale).setBackgroundFrameAnchor(0f, y).build()
    }

    fun styled(raw: String, c: StudioClip): SpannableString {
        val width = if (c.captionStyle == CaptionStyle.Subtitle) 34 else 22
        val wrapped = raw.lineSequence().flatMap { line -> wrap(line, width).asSequence() }.joinToString("\n")
        val color = 0xFF000000.toInt() or c.captionColor
        val text = SpannableString(wrapped).apply {
            setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            when (c.captionStyle) {
                CaptionStyle.Box -> setSpan(BackgroundColorSpan(0xA6000000.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                CaptionStyle.Subtitle -> setSpan(BackgroundColorSpan(0x80000000.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                CaptionStyle.Pop -> setSpan(BackgroundColorSpan(0xE6111111.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                CaptionStyle.Bold -> Unit
            }
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return text
    }

    /** Breaks a line at spaces so captions never split a word. */
    fun wrap(line: String, width: Int): List<String> {
        if (line.length <= width) return listOf(line)
        val out = mutableListOf<String>(); var cur = StringBuilder()
        line.split(' ').forEach { w ->
            if (cur.isNotEmpty() && cur.length + 1 + w.length > width) { out += cur.toString(); cur = StringBuilder() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w)
            while (cur.length > width) { out += cur.substring(0, width); cur = StringBuilder(cur.substring(width)) }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    fun audio(speed: Float, volume: Float, clean: AudioProcessor? = null): List<AudioProcessor> = buildList {
        // First of all, so the voice is heard at its own speed.
        clean?.let(::add)
        if (speed != 1f) add(SonicAudioProcessor().apply { setSpeed(speed); setPitch(1f) })
        if (volume != 1f) add(GainProcessor(volume))
    }
    fun effects(context: android.content.Context, c: StudioClip, p: StudioProject) = Effects(audio(c.speed, c.volume, if (c.clean && HushNets.able()) HushProcessor({ HushNets.open(context) }) else null), video(c, p, true))
}

/** Gain applied to interleaved PCM; exports use the same gain shown by the preview slider. */
@androidx.annotation.OptIn(UnstableApi::class)
class GainProcessor(private val gain: Float) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining())
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) while (inputBuffer.remaining() >= 4) out.putFloat((inputBuffer.float * gain).coerceIn(-1f, 1f))
        else while (inputBuffer.remaining() >= 2) out.putShort((inputBuffer.short * gain).toInt().coerceIn(-32768, 32767).toShort())
        out.flip()
    }
}

/**
 * Wind and noise out of a clip's sound ([Hush]). [on] can change while it plays, so the switch is heard at once; as many samples come out as go in,
 * so the picture stays with the sound. With [sure] false a model that won't start leaves the sound as it is instead of stopping it.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class HushProcessor(private val open: () -> HushNet, private val sure: Boolean = true, private val on: () -> Boolean = { true }) : BaseAudioProcessor() {
    private var hush: Hush? = null; private var broken = false
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat; val float = fmt.encoding == C.ENCODING_PCM_FLOAT
        val n = inputBuffer.remaining() / (if (float) 4 else 2); if (n == 0) return
        val x = ShortArray(n) { if (float) (inputBuffer.float * 32768f).toInt().coerceIn(-32768, 32767).toShort() else inputBuffer.short }
        val want = on() && !broken
        if (want && hush == null) hush = runCatching { Hush(fmt.sampleRate, fmt.channelCount, open) }.onFailure { broken = true; if (sure) throw IllegalStateException("The noise cleaner didn't start", it) }.getOrNull()
        val h = hush
        put(when { h == null -> x; want -> h.process(x); else -> (h.process(x) + h.finish()).also { h.close(); hush = null } }, float)
    }
    private fun put(y: ShortArray, float: Boolean) { val out = replaceOutputBuffer(y.size * if (float) 4 else 2); for (v in y) if (float) out.putFloat(v / 32768f) else out.putShort(v); out.flip() }
    override fun onQueueEndOfStream() { hush?.let { h -> put(h.finish(), inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT); h.close(); hush = null } }
    override fun onFlush() { hush?.close(); hush = null }
    override fun onReset() { hush?.close(); hush = null; broken = false }
}

/** Fades a whole film's mixed sound in from silence and out to silence at its end. */
@androidx.annotation.OptIn(UnstableApi::class)
class FadeProcessor(private val fadeInMs: Long, private val fadeOutMs: Long, private val totalMs: Long) : BaseAudioProcessor() {
    private var frame = 0L
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }
    override fun onFlush() { frame = 0 }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val rate = fmt.sampleRate.toLong(); val ch = fmt.channelCount
        val inFrames = fadeInMs * rate / 1000; val outFrames = fadeOutMs * rate / 1000; val total = totalMs * rate / 1000
        val out = replaceOutputBuffer(inputBuffer.remaining())
        val float = fmt.encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = ch * if (float) 4 else 2
        while (inputBuffer.remaining() >= frameBytes) {
            val g = Fades.gain(frame, inFrames, outFrames, total)
            repeat(ch) {
                if (float) out.putFloat(inputBuffer.float * g) else out.putShort((inputBuffer.short * g).toInt().toShort())
            }
            frame++
        }
        out.flip()
    }
}

object Fades {
    /** Linear gain for [frame] of [total], rising over [inFrames] and falling over the last [outFrames]. */
    fun gain(frame: Long, inFrames: Long, outFrames: Long, total: Long): Float {
        var g = 1f
        if (inFrames > 0 && frame < inFrames) g = minOf(g, frame.toFloat() / inFrames)
        if (outFrames > 0 && total > 0 && frame > total - outFrames) g = minOf(g, ((total - frame).toFloat() / outFrames).coerceAtLeast(0f))
        return g
    }
}

/** Speech captions that change with time, at the bottom unless the title already sits there. */
@androidx.annotation.OptIn(UnstableApi::class)
class SpeechCaptions(private val c: StudioClip, p: StudioProject, private val clock: ClipClock) : TextOverlay() {
    private val overlay = StudioEffects.settings(c, p, if (c.title.isNotBlank() && c.titlePosition == 2) 1 else 2)
    private val blank = SpannableString(" ")
    override fun getText(presentationTimeUs: Long): SpannableString =
        app.ultimate.speech.Captions.at(c.captions, clock.sourceMs(presentationTimeUs))?.let { StudioEffects.styled(it, c) } ?: blank
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = overlay
}

/** Draws layers into a transparent bitmap the size of the frame. Preview math and export share positions: centre at (fx, fy), height from [StudioLayer.size]. */
object LayerBitmaps {
    private val pictures = android.util.LruCache<String, android.graphics.Bitmap>(8)
    /** The picture of a picture layer; null when its file is gone. */
    fun picture(l: StudioLayer): android.graphics.Bitmap? = if (l.kind != LayerKind.Picture) null else pictures.get(l.text) ?: android.graphics.BitmapFactory.decodeFile(l.text)?.also { pictures.put(l.text, it) }
    /** How large it is drawn: at size 1 the longer side is half the film's width. */
    fun pictureSize(frameWidth: Int, l: StudioLayer, b: android.graphics.Bitmap): Pair<Float, Float> { val s = frameWidth * 0.5f * l.size / maxOf(b.width, b.height); return b.width * s to b.height * s }

    fun textPx(frameWidth: Int, l: StudioLayer) = frameWidth * 0.07f * l.size

    fun render(l: StudioLayer, width: Int, height: Int): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        if (l.kind == LayerKind.Picture) { picture(l)?.let { p -> val (w, h) = pictureSize(width, l, p); val x = l.fx * width; val y = l.fy * height; c.rotate(l.angle, x, y)
            c.drawBitmap(p, null, android.graphics.RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)) }; return bmp }
        val px = textPx(width, l); val x = l.fx * width; val text = l.kind == LayerKind.Text
        val ink = 0xFF000000.toInt() or l.color
        val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = px; textAlign = android.graphics.Paint.Align.CENTER; if (text) { color = if (l.style == LayerStyle.Label) onLabel(l.color) else ink; isFakeBoldText = true } }
        // Lines are centred on the layer's position.
        val lines = (if (text) l.text.lines() else listOf(l.text)).take(4)
        val lineH = px * 1.15f
        val mid = l.fy * height
        val top = mid - lineH * (lines.size - 1) / 2f + px * 0.35f
        c.rotate(l.angle, x, mid)
        if (text && (l.style == LayerStyle.Box || l.style == LayerStyle.Label)) {
            val half = lines.maxOf { fill.measureText(it) } / 2f + px * 0.35f; val tall = lineH * lines.size / 2f + px * 0.18f
            c.drawRoundRect(x - half, mid - tall, x + half, mid + tall, px * 0.25f, px * 0.25f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = if (l.style == LayerStyle.Box) 0xB3000000.toInt() else ink })
        }
        if (text && l.style == LayerStyle.Glow) fill.setShadowLayer(px * 0.35f, 0f, 0f, ink)
        val edge = if (text && l.style == LayerStyle.Outline) android.graphics.Paint(fill).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = px * 0.12f; color = 0xCC000000.toInt(); strokeJoin = android.graphics.Paint.Join.ROUND } else null
        lines.forEachIndexed { i, s ->
            val y = top + i * lineH
            edge?.let { c.drawText(s, x, y, it) }
            c.drawText(s, x, y, fill)
        }
        return bmp
    }

    /** Black or white, whichever reads better on a label of [color]. */
    fun onLabel(color: Int): Int {
        val lum = 0.299f * (color shr 16 and 255) + 0.587f * (color shr 8 and 255) + 0.114f * (color and 255)
        return if (lum > 140f) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
    }
}

/** A layer as an overlay on the finished film: visible only between its start and end on the output clock, coming and going the way it was asked to. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TimedLayerOverlay(private val layer: StudioLayer, width: Int, height: Int) : androidx.media3.effect.BitmapOverlay() {
    private val shown = LayerBitmaps.render(layer, width, height)
    private val hidden = OverlaySettings.Builder().setAlphaScale(0f).build()
    private val settled = OverlaySettings.Builder().build()
    override fun getBitmap(presentationTimeUs: Long): android.graphics.Bitmap = shown
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val ms = presentationTimeUs / 1000
        if (ms !in layer.startMs until layer.endMs) return hidden
        if (layer.anim == LayerAnim.None) return settled
        val pose = LayerMoves.at(layer, ms)
        // The picture is the size of the frame, so growing it about the layer's own centre means shifting it back by what the growth moved.
        val cx = 2f * layer.fx - 1f; val cy = 1f - 2f * layer.fy
        return OverlaySettings.Builder().setAlphaScale(pose.alpha).setScale(pose.scale, pose.scale)
            .setBackgroundFrameAnchor((cx * (1f - pose.scale)).coerceIn(-1f, 1f), (cy * (1f - pose.scale) - 2f * pose.dy).coerceIn(-1f, 1f)).build()
    }
}

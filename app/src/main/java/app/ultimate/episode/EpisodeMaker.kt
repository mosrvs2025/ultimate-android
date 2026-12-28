package app.ultimate.episode

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.ultimate.R
import app.ultimate.UltimateApp
import app.ultimate.alfie.NoteKind
import app.ultimate.alfie.NotesReader
import app.ultimate.journal.JournalStore
import app.ultimate.keeps.Keeps
import app.ultimate.shift.Feel
import app.ultimate.shift.FeelStore
import app.ultimate.shift.Path
import app.ultimate.shift.Shifts
import app.ultimate.studio.CanvasShape
import app.ultimate.studio.Join
import app.ultimate.studio.StudioClip
import app.ultimate.studio.StudioProject
import app.ultimate.studio.StudioStore
import app.ultimate.voice.say.AlfieVoice
import app.ultimate.voice.say.SpeechSounds
import app.ultimate.voice.say.VoiceModel
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What the phone has of a day, from the tools' own stores. Nothing is copied, and nothing is asked for here. */
internal object EpisodeReader {
    fun mayLook(c: Context): Boolean = needs().all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    fun needs(): List<String> = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    suspend fun read(c: Context, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): DayFacts = withContext(Dispatchers.IO) {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli(); val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(); val feel = FeelStore.get(c); val lessons = feel.state.value.lessons
        val shifts = Shifts.get(c).past.value.filter { it.start in from until to }.sortedBy { it.start }.map { s -> s to runCatching { walked(feel.looks(s.start), lessons) }.getOrNull() }
        // A locked journal stays out of films.
        val pages = if (JournalStore.locked(c)) emptyList() else JournalStore.get(c).load()
        DayFacts(day, shifts, Keeps.get(c).all.value.filter { it.at in from until to }, runCatching { shots(c, from, to) }.getOrDefault(emptyList()), pages.filter { it.day(zone) == day }, pages.filter { YearMonth.from(it.day(zone)) == YearMonth.from(day) })
    }

    internal fun walked(looks: List<app.ultimate.shift.Look>, lessons: Map<String, List<app.ultimate.shift.Look>>): Walked? { val f = app.ultimate.shift.Felts.of(looks, lessons) ?: return null; val names = lessons.keys.sorted(); var i = 0; val step = (f.path.size / 1200).coerceAtLeast(1)
        return Walked(f.path.filterIndexed { n, _ -> n % step == 0 }.map { d -> while (i < f.story.lastIndex && d.at >= f.story[i].to) i++; Walked.Dot(d.at, d.x.toFloat(), d.y.toFloat(), f.story[i].what?.let { names.indexOf(it) } ?: -1) }, f.runs) }

    /** From the camera's own folder, so no screenshots and nothing people sent you. */
    private fun shots(c: Context, from: Long, to: Long): List<Shot> { if (!NotesReader.sees(c, NoteKind.Making)) return emptyList(); val out = ArrayList<Shot>()
        fun look(uri: Uri, video: Boolean) = runCatching { c.contentResolver.query(uri, if (video) arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DURATION) else arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_TAKEN),
            "${MediaStore.MediaColumns.DATE_TAKEN} >= ? AND ${MediaStore.MediaColumns.DATE_TAKEN} < ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE 'DCIM/Camera%'", arrayOf("$from", "$to"), "${MediaStore.MediaColumns.DATE_TAKEN} ASC")?.use { q -> while (q.moveToNext() && out.size < 600) { val ms = if (video) q.getLong(2) else 0L; if (!video || ms >= 1_500) out += Shot(ContentUris.withAppendedId(uri, q.getLong(0)).toString(), q.getLong(1), ms) } } }
        look(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false); look(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true); return out.sortedBy { it.at } }

    /** The picture a scene needs: the photo itself, or a frame of the video. No bigger than a film's frame has use for. */
    suspend fun picture(c: Context, s: Scene): Bitmap? = if (s !is Scene.Picture) null else withContext(Dispatchers.IO) { val u = Uri.parse(s.shot.uri); runCatching {
        if (s.shot.video) MediaMetadataRetriever().let { r -> try { r.setDataSource(c, u); r.getScaledFrameAtTime(start(s.shot) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 720, 1280) } finally { r.release() } }
        else ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, info, _ -> val k = minOf(1f, 1600f / maxOf(info.size.width, info.size.height)); d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    }.getOrNull() }
    /** The middle of a video is rarely someone looking for the button. */
    fun start(s: Shot): Long = ((s.ms - minOf(5_000L, s.ms)) / 2).coerceAtLeast(0)
    fun fonts(c: Context) = runCatching { ResourcesCompat.getFont(c, R.font.outfit_semibold)!! to ResourcesCompat.getFont(c, R.font.outfit_regular)!! }.getOrElse { android.graphics.Typeface.DEFAULT_BOLD to android.graphics.Typeface.DEFAULT }
}

/** Sound as numbers, at the film's own rate. */
internal object Pcm {
    const val RATE = 48_000
    /** From one rate to another, straight lines between: plenty for a voice. */
    fun turn(a: FloatArray, from: Int, to: Int = RATE): FloatArray { if (a.isEmpty() || from == to) return a; val n = (a.size.toLong() * to / from).toInt(); return FloatArray(n) { i -> val p = i.toDouble() * from / to; val k = p.toInt().coerceAtMost(a.lastIndex); val b = a[minOf(k + 1, a.lastIndex)]; a[k] + (b - a[k]) * (p - k).toFloat() } }
    fun wav(a: FloatArray, seconds: Float, lead: Float = 0.45f): ByteArray { val n = (seconds * RATE).toInt(); val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        val off = (lead * RATE).toInt(); for (i in 0 until n) b.putShort(((a.getOrElse(i - off) { 0f }).coerceIn(-1f, 1f) * 32_000).toInt().toShort()); return b.array() }
    /** The sound in a plain 16-bit wave file, and its rate. */
    fun read(w: ByteArray): Pair<FloatArray, Int>? { if (w.size < 44 || String(w, 0, 4) != "RIFF") return null; val b = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN); var p = 12; var rate = 0; var ch = 1; var bits = 16
        while (p + 8 <= w.size) { val id = String(w, p, 4); val n = b.getInt(p + 4).let { if (it < 0) w.size - p - 8 else it }; if (id == "fmt ") { ch = b.getShort(p + 10).toInt().coerceAtLeast(1); rate = b.getInt(p + 12); bits = b.getShort(p + 22).toInt() }
            else if (id == "data") { if (rate <= 0 || bits != 16) return null; val c = minOf(n, w.size - p - 8) / (2 * ch); return FloatArray(c) { i -> b.getShort(p + 8 + i * 2 * ch) / 32768f } to rate }; p += 8 + n + (n and 1) }
        return null }
}

/** Makes the film: each scene is its own little video with its own voice, so in Studio any of them can be moved, cut or thrown out. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class EpisodeMaker(private val c: Context) {
    private val dir = File(c.filesDir, "studio/stills")

    suspend fun make(day: LocalDate, scenes: List<Scene>, voice: Boolean, zone: ZoneId = ZoneId.systemDefault(), progress: (Float) -> Unit = {}): StudioProject {
        val made = ArrayList<File>(); val clips = ArrayList<StudioClip>(); val store = StudioStore(c); val fonts = EpisodeReader.fonts(c); val mouth = if (voice) Narrator(c) else null
        try {
            for ((i, s) in scenes.withIndex()) { fun part(p: Float) { progress((i + p) / scenes.size) }; part(0f)
                if (s is Scene.Picture && s.shot.video) { val v = store.video(Uri.parse(s.shot.uri)); val a = EpisodeReader.start(s.shot).coerceAtMost((v.sourceMs - 500).coerceAtLeast(0)); clips += v.copy(startMs = a, endMs = minOf(v.sourceMs, a + 5_000), join = if (i == 0) Join.Cut else Join.Fade); continue }
                val said = if (s.say.isBlank()) FloatArray(0) else mouth?.say(s.say) ?: FloatArray(0); val long = Episode.seconds(s, said.size / Pcm.RATE.toFloat())
                val f = File(dir.apply { mkdirs() }, "${UUID.randomUUID()}.mp4"); made += f
                film(SceneArt(s, zone, fonts.first, fonts.second, EpisodeReader.picture(c, s)), long, said, f, ::part); clips += store.video(Uri.fromFile(f)).copy(name = s.label) }
            progress(1f); return StudioProject(name = Episode.file(day), shape = CanvasShape.Portrait, fillCanvas = true, shortSide = 720, clips = clips, fadeOutMs = 800)
        } catch (e: Throwable) { made.forEach { it.delete() }; throw e } finally { mouth?.close() }
    }

    internal suspend fun film(art: SceneArt, seconds: Float, said: FloatArray, out: File, progress: (Float) -> Unit = {}) {
        val key = UUID.randomUUID(); val blank = File(c.cacheDir, "scene-$key.png"); val sound = File(c.cacheDir, "scene-$key.wav")
        try {
            withContext(Dispatchers.IO) { Bitmap.createBitmap(SceneArt.W, SceneArt.H, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }.let { b -> blank.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; sound.writeBytes(Pcm.wav(said, seconds)) }
            withContext(Dispatchers.Main.immediate) {
                val picture = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(blank)).setMimeType(MimeTypes.IMAGE_PNG).setImageDurationMs((seconds * 1000).toLong()).build()).setFrameRate(30)
                    .setEffects(Effects(emptyList(), listOf(OverlayEffect(ImmutableList.of<TextureOverlay>(Painted(art, seconds, progress)))))).build()
                val voice = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(sound))).build()
                val whole = Composition.Builder(EditedMediaItemSequence.Builder(picture).build(), EditedMediaItemSequence.Builder(voice).build()).build(); var worker: Transformer? = null
                try { suspendCancellableCoroutine<Unit> { k ->
                    worker = Transformer.Builder(c).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .setEncoderFactory(DefaultEncoderFactory.Builder(c).setEnableFallback(true).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(7_000_000).build()).build())
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (k.isActive) k.resume(Unit) }
                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (k.isActive) k.resumeWithException(exportException) }
                        }).build().also { it.start(whole, out.absolutePath) } } } finally { worker?.cancel() }
            }
        } catch (e: Throwable) { out.delete(); throw e } finally { blank.delete(); sound.delete() }
    }

    /** The scene, drawn afresh for every frame. Two pictures take turns, so a new frame is never taken for the last one. */
    private class Painted(private val art: SceneArt, private val long: Float, private val progress: (Float) -> Unit) : BitmapOverlay() {
        private val two = List(2) { Bitmap.createBitmap(SceneArt.W, SceneArt.H, Bitmap.Config.ARGB_8888) }; private var turn = 0; private var last = -1L
        override fun getBitmap(presentationTimeUs: Long): Bitmap { if (presentationTimeUs != last) { last = presentationTimeUs; turn = 1 - turn; val s = presentationTimeUs / 1_000_000f; SceneArt.paint(two[turn], art, s, long); progress((s / long).coerceIn(0f, 1f)) }; return two[turn] }
    }
}

/** His voice as sound for a film: made on the phone when that voice is there, else the phone's own. Nothing is played. */
internal class Narrator(private val c: Context) {
    private var tts: TextToSpeech? = null
    suspend fun say(text: String): FloatArray? { val v = AlfieVoice.chosen(c); val m = VoiceModel.get(c)
        if (v != AlfieVoice.Phone && m.speaks) suspendCancellableCoroutine<FloatArray?> { k -> m.later { val a = runCatching { val gap = FloatArray(5_000); SpeechSounds.split(text).fold(FloatArray(0)) { all, p -> if (all.isEmpty()) m.say(p, v) else all + gap + m.say(p, v) } }.getOrNull(); if (k.isActive) k.resume(a) } }?.takeIf { it.isNotEmpty() }?.let { return Pcm.turn(it, (24_000 * v.pitch).toInt()) }
        return withTimeoutOrNull(20_000) { phone(text) } }

    private suspend fun phone(text: String): FloatArray? { val t = tts ?: withContext(Dispatchers.Main) { suspendCancellableCoroutine<TextToSpeech?> { k -> var e: TextToSpeech? = null; e = TextToSpeech(c) { ok -> android.os.Handler(android.os.Looper.getMainLooper()).post { if (k.isActive) k.resume(e.takeIf { ok == TextToSpeech.SUCCESS }) } } } }?.also { tts = it } ?: return null
        val f = File(c.cacheDir, "say-${UUID.randomUUID()}.wav")
        try { val ok = suspendCancellableCoroutine<Boolean> { k -> t.setPitch(1.2f); t.setOnUtteranceProgressListener(object : UtteranceProgressListener() { override fun onStart(id: String?) = Unit; override fun onDone(id: String?) { if (k.isActive) k.resume(true) }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (k.isActive) k.resume(false) } }); if (t.synthesizeToFile(text, Bundle(), f, f.name) != TextToSpeech.SUCCESS && k.isActive) k.resume(false) }
            return if (!ok) null else withContext(Dispatchers.IO) { Pcm.read(f.readBytes())?.let { (a, r) -> Pcm.turn(a, r) } }
        } finally { f.delete() } }
    fun close() { tts?.shutdown(); tts = null }
}

/** For the test on a real media pipeline: a made-up shift with a plain tone for a voice. */
@androidx.annotation.VisibleForTesting
object EpisodeMakerProbe { suspend fun film(c: Context, out: File) { val f = EpisodeReader.fonts(c); val s = Scene.Steps(1_772_470_800_000, List(240) { 30 + it % 60 }, 9_600, "steps in 4 h", "")
    EpisodeMaker(c).film(SceneArt(s, ZoneId.of("UTC"), f.first, f.second), 4f, FloatArray(Pcm.RATE * 2) { kotlin.math.sin(it * 0.05f) * 0.4f }, out) } }

package app.ultimate.models

import app.ultimate.speech.EarsFile
import app.ultimate.speech.EarsVadFile
import android.content.Context
import android.net.Uri
import app.ultimate.UltimateApp
import app.ultimate.ai.LocalAi
import app.ultimate.ai.ModelUse
import app.ultimate.alfie.Brain
import app.ultimate.alfie.BrainFile
import app.ultimate.alfie.BrainGet
import app.ultimate.alfie.MeaningFile
import app.ultimate.alfie.Meanings
import app.ultimate.alfie.ModelFile
import app.ultimate.orb.Called
import app.ultimate.orb.Fresh
import app.ultimate.voice.say.VoiceModel
import java.io.File
import java.util.Locale

/** Where one model stands. */
internal sealed interface Stand {
    data object Missing : Stand
    /** [part] is null while Android hasn't said yet. */ data class Getting(val part: Float, val waits: Boolean = false) : Stand
    /** Here, and being checked or tried. */ data object Checking : Stand
    data object Here : Stand
    /** It won't run on this phone. */ data class Never(val why: String) : Stand
}

/** One download as a person sees it: what it is for, who made it, and what goes away with it. Two files that only work together are one. */
internal abstract class Model(val id: String, val name: String, val does: String, val by: String, val bytes: Long, /** What stops working without it. */ val without: String,
    /** The tool to use it in, or null. */ val tool: String? = null) {
    abstract fun stand(c: Context): Stand
    /** What it takes on the phone now, half a download included. */ abstract fun takes(c: Context): Long
    /** Can this edition fetch it itself? */ open val fetches get() = BrainGet.CAN
    /** Where to get it by hand, for the edition that never goes online. */ open val from: List<String> = emptyList()
    abstract fun get(c: Context, anyNetwork: Boolean)
    /** False when it can't be stopped half way. */ open val stops = true
    open fun stop(c: Context) = Unit
    abstract suspend fun remove(c: Context)
    open suspend fun bring(c: Context, from: Uri, part: (Float) -> Unit): Boolean = false
    /** Finishes what Android downloaded. Null when it went well or there was nothing to do, else what went wrong. */ open suspend fun settle(c: Context): String? = null
}

internal open class FileModel(id: String, name: String, does: String, by: String, without: String, private val files: List<ModelFile>, tool: String? = null,
    private val tried: (suspend (Context) -> Boolean)? = null, private val away: (suspend (Context) -> Unit)? = null, private val fresh: String? = null) : Model(id, name, does, by, files.sumOf { it.BYTES }, without, tool) {
    override val from get() = files.map { it.URL }
    override fun stand(c: Context): Stand {
        if (files.all { it.ready(c) }) return Stand.Here
        var got = 0L; var busy = false; var waits = false; var all = true
        for (f in files) if (f.ready(c)) got += f.BYTES else when (val a = BrainGet.at(c, f)) {
            is BrainGet.At.Going -> { busy = true; all = false; waits = waits || a.waits; got += (a.part * f.BYTES).toLong() }
            BrainGet.At.Here -> got += f.BYTES
            else -> all = false
        }
        if (all) return Stand.Checking
        if (busy) return Stand.Getting(got.toFloat() / bytes, waits)
        return files.firstNotNullOfOrNull { it.cant(c) }?.let { Stand.Never(it) } ?: Stand.Missing
    }
    override fun takes(c: Context) = files.sumOf { it.file(c).length() }
    override fun get(c: Context, anyNetwork: Boolean) { files.forEach { if (!it.ready(c)) BrainGet.start(c, anyNetwork, it) } }
    override fun stop(c: Context) { files.forEach { if (!it.ready(c)) { BrainGet.stop(c, it); it.forget(c) } } }
    override suspend fun remove(c: Context) { stop(c); if (away != null) away.invoke(c) else files.forEach { it.forget(c) }; ModelUse.forget(c, id) }

    /** Two pages may look at once; the first one does it. */ @Volatile private var settling = false
    override suspend fun settle(c: Context): String? {
        for (f in files) (BrainGet.at(c, f) as? BrainGet.At.Broke)?.let { b -> stop(c); return b.why }
        if (settling || files.all { it.ready(c) } || files.any { !it.ready(c) && BrainGet.at(c, it) != BrainGet.At.Here }) return null
        settling = true
        try {
            for (f in files) if (!f.ready(c)) { if (!f.check(c)) { stop(c); return "The file didn't arrive whole. Try again." }; BrainGet.done(c, f) }
            return proven(c)
        } finally { settling = false }
    }
    /** Whether this phone really runs it, found out once and at once. */
    private suspend fun proven(c: Context): String? { if (tried?.invoke(c) == false) { remove(c); return "This phone couldn't run it." }; fresh?.let { Fresh.did(c, it) }; return null }
    override suspend fun bring(c: Context, from: Uri, part: (Float) -> Unit) = files.single().bring(c, from, part) && proven(c) == null
}

/** Alfie's natural voice. It is fetched by the voice itself. */
internal class SpeakModel : Model("voice", "${Called.now}'s voice", "He can say anything out loud, in a voice made on this phone. Without it, only what he says most is spoken naturally.",
    "Kokoro 82M by hexgrad, Apache 2.0", VoiceModel.BYTES, "He uses the phone's own voice for whatever isn't recorded.", "orb") {
    override val stops = false
    override fun stand(c: Context) = when (val s = VoiceModel.get(c).state.value) {
        VoiceModel.State.Never -> Stand.Never("This phone's processor can't run it."); VoiceModel.State.Trying -> Stand.Checking
        is VoiceModel.State.Getting -> Stand.Getting(s.part); is VoiceModel.State.Ready -> Stand.Here; else -> Stand.Missing
    }
    override fun takes(c: Context) = VoiceModel.get(c).file.let { it.length() + File(it.path + ".part").length() }
    override fun get(c: Context, anyNetwork: Boolean) = VoiceModel.get(c).get()
    override suspend fun remove(c: Context) { VoiceModel.get(c).remove(); ModelUse.forget(c, id) }
    override suspend fun settle(c: Context) = (VoiceModel.get(c).state.value as? VoiceModel.State.Failed)?.why
}

/** Needle, which turns a typed or spoken wish into a command. */
internal class CommandModel(private val ai: LocalAi) : Model("commands", "Commands in your own words", "Turns what you type or say into something the phone can do, like \"turn the volume down to 20\".",
    "Needle 3 by Cactus", LocalAi.MODEL_BYTES, "Only commands it knows word for word still work.") {
    override val stops = false
    override val fetches get() = ai.canDownload
    override val from = listOf(LocalAi.MODEL_URL)
    override fun stand(c: Context) = when (val s = ai.state.value) {
        LocalAi.State.Unsupported -> Stand.Never("This phone's processor can't run it."); LocalAi.State.Loading -> Stand.Checking
        is LocalAi.State.Downloading -> Stand.Getting(s.fraction); LocalAi.State.Ready -> Stand.Here; else -> Stand.Missing
    }
    override fun takes(c: Context) = File(c.filesDir, "ai").listFiles()?.sumOf { it.length() } ?: 0L
    override fun get(c: Context, anyNetwork: Boolean) = ai.download()
    override suspend fun remove(c: Context) { ai.remove(); ModelUse.forget(c, id) }
    override suspend fun bring(c: Context, from: Uri, part: (Float) -> Unit): Boolean { ai.import(from); return true }
    override suspend fun settle(c: Context) = (ai.state.value as? LocalAi.State.Failed)?.why
}

/** A small one that comes inside the app. [file] is where it is, so only what this edition really has is listed. */
internal class Within(val name: String, val does: String, val by: String, val file: String) {
    fun bytes(c: Context): Long? = runCatching { c.assets.open(file).use { it.available().toLong() } }.getOrNull()?.takeIf { it > 0 }
}

internal object Models {
    /** Everything this edition can use, the largest first. */
    fun all(app: UltimateApp): List<Model> = (listOfNotNull(
        FileModel("brain", "${Called.now}'s brain", "Talk with him about anything. He also looks at pictures, answers from what your phone knows and writes his diary with it.", "Gemma 4 E2B by Google, Apache 2.0",
            "He can't chat, look at pictures or write his diary. Your chats stay.", listOf(BrainFile), "orb", tried = { Brain.tryOut(it) }, away = { Brain.remove(it) }, fresh = "brain"),
        FileModel("meaning", "Finding by meaning", "Finds journal pages, chats and answers without the exact words.", "EmbeddingGemma 2 270M by Google, Apache 2.0",
            "Search finds exact words only. Nothing you wrote is lost.", listOf(MeaningFile), "journal", tried = { Meanings().vectors(it, listOf("hello")) { } != null || !Meanings.failed }, away = { Meanings().remove(it) }),
        FileModel("ears", "${Called.now}'s ears", "Writes recordings down on your phone: your journal, the recorder and what you tell him. English, Russian and Ukrainian.", "TinyASR by Telegram, Apache 2.0, with Silero VAD, MIT",
            "Recordings are written down by your phone's own recognizer, where it has one.", listOf(EarsFile, EarsVadFile), "recorder", fresh = "ears"),
        SpeakModel().takeIf { BrainGet.CAN }, app.localAi?.let { CommandModel(it) },
    ) + MoreModels.all()).sortedByDescending { it.bytes }

    val within = listOf(
        Within("Hands", "Hand signs and air gestures", "MediaPipe by Google, Apache 2.0", "gesture_recognizer.task"),
        Within("Faces", "Winks and smiles, and staying awake at the wheel", "MediaPipe by Google, Apache 2.0", "face_landmarker.task"),
        Within("Bodies", "Workouts, room tracking and Playground", "MediaPipe by Google, Apache 2.0", "pose_landmarker_lite.task"),
        Within("Things", "Room scan and the road watch", "EfficientDet-Lite0 by Google, Apache 2.0", "efficientdet_lite0.tflite"),
        Within("What you touch in a photo", "Cut out and erase", "Magic Touch by Google, Apache 2.0", "magic_touch.tflite"),
        Within("Finding road signs", "Drive", "PP-OCRv3 by PaddlePaddle, Apache 2.0", "signs/find.onnx"),
        Within("Reading road signs", "Drive", "PP-OCRv3 by PaddlePaddle, Apache 2.0", "signs/read.onnx"),
        Within("Clear pictures", "Old photo fixer", "Real-ESRGAN by Xintao Wang and others, BSD 3-Clause", "fix/sharpen.onnx"),
        Within("Clean speech", "Wind and noise out of recordings", "GTCRN, MIT", "hush/gtcrn.onnx"),
    )

    fun size(b: Long): String = when { b >= 1_000_000_000 -> "%.1f GB".format(Locale.US, b / 1e9); b >= 1_000_000 -> "${Math.round(b / 1e6)} MB"; b > 0 -> "under 1 MB"; else -> "0 MB" }
    /** When it last worked, or nothing when that isn't known. */
    fun used(at: Long, now: Long): String? { if (at <= 0) return null; val d = (now - at) / 86_400_000L
        return when { now - at < 3_600_000L -> "Used just now"; d < 1 -> "Used in the last day"; d < 2 -> "Used yesterday"; d < 60 -> "Last used $d days ago"; else -> "Last used ${d / 30} months ago" } }
    /** Whether it takes room without being of use: a month without work. One that was never counted says nothing. */
    fun idle(at: Long, now: Long) = at > 0 && now - at > 30L * 86_400_000L
}

package app.ultimate.speech

import android.content.Context
import androidx.annotation.Keep
import app.ultimate.ai.ModelUse
import app.ultimate.alfie.ModelFile
import app.ultimate.orb.Called
import java.io.File
import java.util.zip.GZIPInputStream

private const val AT = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models"
/** TinyASR's English, Russian and Ukrainian model, by Telegram (Apache 2.0). */
internal object EarsFile : ModelFile("$AT/en-ru-uk.tzf.gz", "en-ru-uk.tzf.gz", 33_400_935L, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", "ears", 3_500_000_000L) {
    override val title get() = "${Called.now}'s ears"; override val why = "So recordings are written down on your phone"
}
/** Silero's voice detector (MIT), as TinyASR ships it: it tells speech from silence. */
internal object EarsVadFile : ModelFile("$AT/silero_vad.onnx.gz", "silero_vad.onnx.gz", 1_936_861L, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13", "ears-vad", 3_500_000_000L) {
    override val title get() = EarsFile.title; override val why get() = EarsFile.why
}

internal object TinyAsrNative {
    /** False in a build made without the engine, or on a processor it wasn't built for. */
    val there by lazy { runCatching { System.loadLibrary("ultimate_tinyasr") }.isSuccess }
    external fun load(asr: ByteArray, vad: ByteArray, threads: Int): Long
    external fun words(models: Long, lang: String, pcm: FloatArray): ByteArray?
    external fun free(models: Long)
}

@Keep
class TinyEars : Ears.Engine {
    override fun ready(c: Context, language: String) = language in setOf("en", "ru", "uk") && EarsFile.ready(c) && EarsVadFile.ready(c) && TinyAsrNative.there
    override fun open(c: Context, language: String): Ears.Open? {
        if (!ready(c, language)) return null
        fun whole(f: File) = GZIPInputStream(f.inputStream()).use { it.readBytes() }
        val m = runCatching { TinyAsrNative.load(whole(EarsFile.file(c)), whole(EarsVadFile.file(c)), Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) }.getOrDefault(0L)
        if (m == 0L) return null
        ModelUse.mark(c, "ears"); app.ultimate.orb.Fresh.did(c, "ears")
        return object : Ears.Open {
            private var held = m
            @Synchronized override fun text(pcm: ShortArray): String {
                if (held == 0L) return ""
                val json = TinyAsrNative.words(held, language, FloatArray(pcm.size) { pcm[it] / 32_768f }) ?: return ""
                return Ears.join(String(json, Charsets.UTF_8))
            }
            @Synchronized override fun close() { if (held != 0L) TinyAsrNative.free(held); held = 0L }
        }
    }
}

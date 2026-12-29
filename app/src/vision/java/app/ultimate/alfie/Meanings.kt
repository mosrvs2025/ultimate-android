package app.ultimate.alfie

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import app.ultimate.ai.ModelUse
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** EmbeddingGemma 2 Text 270M by Google (Apache 2.0), packed for phones by litert-community. */
internal object MeaningFile : ModelFile("https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/resolve/9be6e8b90982095dc05c2bd162e4b954ee4dbac7/embeddinggemma-2-text-270m.litertlm",
    "embeddinggemma-2-text-270m.litertlm", 164_626_432L, "2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb", "meaning", 3_300_000_000L) {
    override val title get() = "Finding by meaning"; override val why = "So you can find what you wrote without the exact words"
}

/** Finding by meaning, tried with scripts/brain/meaning.py. */
@Keep
internal class Meanings : Meaning {
    companion object {
        private val lane = Executors.newSingleThreadExecutor { r -> Thread(null, r, "alfie-meaning", 8L shl 20) }.asCoroutineDispatcher()
        private val timer = CoroutineScope(SupervisorJob() + lane); private var idle: Job? = null; private var on: EmBridge? = null
        private fun let() { runCatching { on?.close() }; on = null }
        /** It failed, rather than there being no room for it. */ @Volatile var failed = false; private set
    }
    override fun can(c: Context) = ready(c) || BrainGet.CAN && MeaningFile.cant(c) == null && MeaningFile.room(c)
    override fun ready(c: Context) = MeaningFile.ready(c)
    override fun get(c: Context, anyNetwork: Boolean) = BrainGet.start(c, anyNetwork, MeaningFile)
    override fun getting(c: Context) = BrainGet.at(c, MeaningFile).let { it is BrainGet.At.Going || it == BrainGet.At.Here }
    override suspend fun follow(c: Context, part: (Float, Boolean) -> Unit): String? {
        while (true) { currentCoroutineContext().ensureActive()
            when (val a = BrainGet.at(c, MeaningFile)) {
                is BrainGet.At.Going -> part(a.part, a.waits)
                is BrainGet.At.Broke -> { BrainGet.stop(c, MeaningFile); return a.why }
                BrainGet.At.None -> return if (ready(c)) null else "The download was stopped."
                BrainGet.At.Here -> { part(1f, false); if (!MeaningFile.check(c)) { BrainGet.stop(c, MeaningFile); MeaningFile.forget(c); return "The file didn't arrive whole. Try again." }; BrainGet.done(c, MeaningFile)
                    // Once, so you know at once whether this phone can. Short of memory just now is no reason to throw it away.
                    failed = false; return if (vectors(c, listOf("hello")) { } != null || !failed) null else { remove(c); "This phone couldn't run it." } }
            }
            delay(700)
        }
    }
    override suspend fun remove(c: Context) { withContext(lane) { idle?.cancel(); let(); MeaningFile.forget(c); File(c.cacheDir, "meaning").deleteRecursively() }; MeaningIndex.clear(c) }

    override suspend fun vectors(c: Context, texts: List<String>, each: (Int) -> Unit): List<FloatArray>? {
        if (!ready(c)) return null
        return withContext(lane) { val here = currentCoroutineContext(); idle?.cancel()
            try {
                // It takes a third of a gigabyte while it works. When that isn't there, finding by words has to do.
                if (on == null) { val m = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; if (m.lowMemory || m.availMem < 700_000_000L) return@withContext null }
                val e = on ?: EmBridge(MeaningFile.file(c).absolutePath, File(c.cacheDir, "meaning").apply { mkdirs() }.absolutePath).also { on = it }
                failed = false; ModelUse.mark(c, "meaning")
                texts.mapIndexed { i, t -> here.ensureActive(); e.vector(t).also { each(i + 1) } }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { failed = true; let(); null } catch (e: LinkageError) { failed = true; let(); null } finally { idle = timer.launch { delay(30_000); let() } }
        }
    }
}

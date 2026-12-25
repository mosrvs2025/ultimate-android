package app.ultimate.alfie

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.Keep
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.Executors

@Keep
internal class Gemma : LocalChat {
    companion object {
        private val lane = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        private val timer = CoroutineScope(SupervisorJob() + lane)
        private var idle: Job? = null
        private var runtime: LlmInference? = null
        fun file(c: Context) = File(c.noBackupFilesDir,"alfie.task")
        private fun release() {
            idle?.cancel()
            runCatching { runtime?.close() }
            runtime = null
        }
        private fun load(c: Context, f: File): LlmInference =
            LlmInference.createFromOptions(c.applicationContext,LlmInference.LlmInferenceOptions.builder()
                .setModelPath(f.absolutePath).setMaxTokens(1024).build())

        suspend fun install(c: Context, uri: Uri) = withContext(lane) {
            val temp = File(c.noBackupFilesDir,"alfie-import.task")
            try {
                require(android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a"))
                c.contentResolver.openInputStream(uri)!!.use { input ->
                    temp.outputStream().use { output ->
                        val bytes = ByteArray(131072)
                        var total = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(bytes)
                            if (n < 0) break
                            total += n
                            require(total <= 580000000)
                            output.write(bytes,0,n)
                        }
                        require(total >= 530000000)
                    }
                }
                release()
                load(c,temp).close()
                ensureActive()
                android.system.Os.rename(temp.path,file(c).path)
            } finally { temp.delete() }
        }
        suspend fun remove(c: Context) = withContext(lane) { release(); file(c).delete() }
    }

    override suspend fun answer(context: Context, input: String, history: Conversation): String? {
        if (!file(context).isFile) return null
        val prompt = history.prompt(input,SystemClock.elapsedRealtime())
        val answer = withContext(lane) {
            if (!file(context).isFile) return@withContext null
            idle?.cancel()
            try {
                val model = runtime ?: load(context,file(context)).also { runtime = it }
                model.generateResponse(prompt).substringBefore("\nUser:").trim().take(700).ifBlank { null }
            } catch (e: Exception) {
                release()
                null
            } catch (e: LinkageError) {
                release()
                null
            } finally { idle = timer.launch { delay(90000); release() } }
        }
        if (answer != null) history.record(input,answer,SystemClock.elapsedRealtime())
        return answer
    }
}

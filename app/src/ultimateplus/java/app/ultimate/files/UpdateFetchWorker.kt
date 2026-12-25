package app.ultimate.files

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.ultimate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Asks GitHub which version is newest and, if it is newer than this one, downloads it for you to say yes to. It sends nothing about you or
 * the phone. A file is kept only if it is the exact one GitHub lists, for this app, and signed with the key this app is signed with.
 */
class UpdateFetchWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        if (!UpdateLook.on(c)) return@withContext Result.success()
        val part = UpdateStash.part(c)
        try {
            val new = ReleaseRules.read(open(LATEST).run { inputStream.use { it.readNBytesUpTo(1_000_000) }.toString(Charsets.UTF_8) }, BuildConfig.VERSION_NAME) ?: return@withContext Result.success()
            if (UpdateWatcher.find(c)?.versionName == new.version) { return@withContext Result.success() }
            if (c.filesDir.usableSpace < new.bytes + 300L * 1024 * 1024) return@withContext Result.success()
            val sum = MessageDigest.getInstance("SHA-256"); var got = 0L
            open(new.url).inputStream.use { i -> part.outputStream().use { o ->
                val b = ByteArray(1 shl 16)
                while (true) { ensureActive(); val n = i.read(b); if (n < 0) break; got += n; check(got <= new.bytes) { "too long" }; sum.update(b, 0, n); o.write(b, 0, n) }
            } }
            check(got == new.bytes && sum.digest().joinToString("") { "%02x".format(it) } == new.sha256) { "not the file GitHub lists" }
            UpdateWatcher.accept(c, part)?.let { UpdateWatcher.notify(c, it) }
            Result.success()
        } catch (e: java.io.IOException) { if (runAttemptCount < 3) Result.retry() else Result.success() } catch (e: IllegalStateException) { Result.success() } finally { part.delete() }
    }

    private fun java.io.InputStream.readNBytesUpTo(max: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); while (o.size() < max) { val n = read(b); if (n < 0) break; o.write(b, 0, n) }; return o.toByteArray() }

    /** Follows GitHub's own redirects by hand, so it can't be led anywhere else. */
    private fun open(from: String): HttpURLConnection {
        var url = from
        repeat(5) {
            check(ReleaseRules.mayLoad(url)) { "not GitHub" }
            val h = (URL(url).openConnection() as HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000; setRequestProperty("User-Agent", "Ultimate") }
            when (val code = h.responseCode) { in 300..399 -> { url = URL(URL(url), h.getHeaderField("Location") ?: error("nowhere")).toString(); h.disconnect() }; 200 -> return h; else -> { h.disconnect(); throw java.io.IOException("HTTP $code") } }
        }
        error("too many redirects")
    }

    private companion object { const val LATEST = "https://api.github.com/repos/mosrvs2025/ultimate-android/releases/latest" }
}

package app.ultimate.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

/** A small JSON array in app-private storage. Reads and replacements share the same lock. */
class JsonFile(private val file: File) {
    @Synchronized
    fun read(): JSONArray {
        if (Files.notExists(file.toPath())) return JSONArray()
        return try {
            JSONArray(file.readText())
        } catch (e: JSONException) {
            preserveCorrupt()
        } catch (e: IOException) {
            if (!file.isFile) throw e
            preserveCorrupt()
        }
    }

    private fun preserveCorrupt(): JSONArray {
        var copy = File(file.path + ".corrupt")
        var index = 1
        while (copy.exists()) copy = File(file.path + ".corrupt." + index++)
        // A failed move must reach the caller before it can mistake the original for an empty store.
        Files.move(file.toPath(), copy.toPath())
        return JSONArray()
    }

    suspend fun write(array: JSONArray) = withContext(Dispatchers.IO) {
        synchronized(this@JsonFile) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            try {
                tmp.writeText(array.toString())
                if (!tmp.renameTo(file)) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                true
            } finally {
                Files.deleteIfExists(tmp.toPath())
            }
        }
    }
}

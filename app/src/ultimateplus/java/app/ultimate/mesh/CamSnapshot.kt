package app.ultimate.mesh

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore

/** Saves the picture on screen from one of your cameras into Pictures/Ultimate, where the gallery finds it. Only when you tap Snapshot. */
object CamSnapshot {
    /** The saved file's name, or null if it could not be saved. */
    fun save(context: Context, device: String, jpeg: ByteArray, now: Long = System.currentTimeMillis()): String? = runCatching {
        val safe = device.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().replace(' ', '-').ifEmpty { "camera" }.take(32)
        val name = "%s-%tY%<tm%<td-%<tH%<tM%<tS.jpg".format(safe, now)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ultimate")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        try {
            r.openOutputStream(uri)?.use { it.write(jpeg) } ?: error("no stream")
            r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { r.delete(uri, null, null); throw e }
        name
    }.getOrNull()
}

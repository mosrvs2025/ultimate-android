package app.ultimate.alfie

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A few of your camera's photos from a week, small, for its story. Nothing is copied or kept, and he only looks when he may see photos. */
internal object WeekPhotos {
    suspend fun of(c: Context, end: LocalDate): List<ImageBitmap> = withContext(Dispatchers.IO) {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (!NotesReader.sees(c, NoteKind.Making) || c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return@withContext emptyList()
        val z = ZoneId.systemDefault(); val days = Weeks.days(end); val from = days.start.atStartOfDay(z).toInstant().toEpochMilli(); val to = days.endInclusive.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        runCatching {
            val all = ArrayList<Pair<LocalDate, Uri>>(); val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            // The camera's own folder, so no screenshots and nothing people sent you.
            c.contentResolver.query(uri, arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN), "${MediaStore.Images.Media.DATE_TAKEN} >= ? AND ${MediaStore.Images.Media.DATE_TAKEN} < ? AND ${MediaStore.Images.Media.RELATIVE_PATH} LIKE 'DCIM/Camera%'", arrayOf("$from", "$to"), "${MediaStore.Images.Media.DATE_TAKEN} ASC")?.use { q ->
                while (q.moveToNext() && all.size < 2_000) all += Instant.ofEpochMilli(q.getLong(1)).atZone(z).toLocalDate() to Uri.withAppendedPath(uri, q.getLong(0).toString()) }
            Weeks.spread(all).mapNotNull { runCatching { c.contentResolver.loadThumbnail(it, Size(360, 360), null).asImageBitmap() }.getOrNull() }
        }.getOrDefault(emptyList())
    }
}

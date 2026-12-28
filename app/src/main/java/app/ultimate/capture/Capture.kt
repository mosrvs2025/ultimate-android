package app.ultimate.capture

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Phase { Idle, Count, Rolling, Paused, Saving }

data class CaptureState(val phase: Phase = Phase.Idle, val mode: Mode = Mode.Screen, val ms: Long = 0, val left: Int = 0, val hears: Boolean = false, val note: String? = null,
    /** Nothing is written: the last [back] seconds wait in memory until you save them. [kept] is how often you did. */ val rewind: Boolean = false, val back: Int = 30, val kept: Int = 0) {
    val busy get() = phase != Phase.Idle
}

data class Clip(val uri: Uri, val name: String, val mode: Mode, val at: Long, val ms: Long, val bytes: Long)

/** Recording the screen, and filming with the screen off: what is going on, and your choices. The work is in [CaptureService]. */
object Capture {
    const val SCREENS = "Movies/Screen recordings"
    const val CAMERA = "Movies/Ultimate Camera"
    val state = MutableStateFlow(CaptureState())
    /** How loud it is right now, 0 to 1. */
    val level = MutableStateFlow(0f)
    /** Goes up when something was saved or deleted. */
    val saved = MutableStateFlow(0)

    private fun prefs(c: Context) = c.getSharedPreferences("capture", Context.MODE_PRIVATE)
    fun look(c: Context): CaptureLook = prefs(c).run {
        val d = CaptureLook()
        fun <T : Enum<T>> one(key: String, all: List<T>, def: T) = getString(key, null)?.let { n -> all.firstOrNull { it.name == n } } ?: def
        CaptureLook(one("hear", Hear.entries, d.hear), one("sharp", Sharp.entries, d.sharp), getBoolean("smooth", d.smooth), getBoolean("face", d.face), getBoolean("tidy", d.tidy),
            getBoolean("front", d.front), getBoolean("camSound", d.cameraSound), one("camSharp", Sharp.entries, d.cameraSharp), getBoolean("taps", d.taps), getBoolean("pen", d.pen), getInt("back", d.back).takeIf { it in Rewind.CHOICES } ?: d.back)
    }
    fun keep(c: Context, l: CaptureLook) = prefs(c).edit {
        putString("hear", l.hear.name); putString("sharp", l.sharp.name); putBoolean("smooth", l.smooth); putBoolean("face", l.face); putBoolean("tidy", l.tidy)
        putBoolean("front", l.front); putBoolean("camSound", l.cameraSound); putString("camSharp", l.cameraSharp.name); putBoolean("taps", l.taps); putBoolean("pen", l.pen); putInt("back", l.back)
    }

    /** Asks what is needed, counts down and starts. Only ever from a tap or your own words. */
    fun begin(mode: Mode, c: Context): Intent = Intent(c, CaptureActivity::class.java).putExtra(CaptureActivity.MODE, mode.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Turns on Rewind: Android asks as before a recording, and from then on the last while can be saved after it happened. */
    fun rewind(c: Context): Intent = begin(Mode.Screen, c).putExtra(CaptureService.REWIND, true)
    /** Saves the last while. Rewind goes on. */
    fun keepBack(c: Context, tidy: Boolean = false) = tell(c, CaptureService.KEEP) { putExtra(CaptureService.TIDY, tidy) }
    /** What a Record button does while something runs: Rewind saves the last while, a recording ends. */
    fun press(c: Context, tidy: Boolean = false) = if (state.value.rewind) keepBack(c, tidy) else stop(c, tidy)

    /** Ends it. [tidy] when the stop itself would be in the picture, so the end is worth cutting. */
    fun stop(c: Context, tidy: Boolean = false) = tell(c, CaptureService.STOP) { putExtra(CaptureService.TIDY, tidy) }
    fun pause(c: Context) = tell(c, if (state.value.phase == Phase.Paused) CaptureService.RESUME else CaptureService.PAUSE)
    private fun tell(c: Context, action: String, more: Intent.() -> Unit = {}) { if (state.value.busy) runCatching { c.startService(Intent(c, CaptureService::class.java).setAction(action).apply(more)) } }

    /** Where the next video goes: the gallery, hidden from it until it is whole. */
    fun values(mode: Mode, now: Long = System.currentTimeMillis()) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, (if (mode == Mode.Screen) "Screen_" else "Camera_") + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date(now)) + ".mp4")
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, if (mode == Mode.Screen) SCREENS else CAMERA)
    }

    /** What was recorded here, newest first. The app may always see its own videos, so no permission is needed. */
    fun clips(c: Context, most: Int = 30): List<Clip> = runCatching {
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.RELATIVE_PATH, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE)
        c.contentResolver.query(base, cols, "${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ? AND (${MediaStore.Video.Media.RELATIVE_PATH} = ? OR ${MediaStore.Video.Media.RELATIVE_PATH} = ?)",
            arrayOf(c.packageName, "$SCREENS/", "$CAMERA/"), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { q ->
            buildList { while (q.moveToNext() && size < most) add(Clip(ContentUris.withAppendedId(base, q.getLong(0)), q.getString(1).orEmpty(), if (q.getString(2).orEmpty().startsWith(CAMERA)) Mode.Camera else Mode.Screen, q.getLong(3) * 1000, q.getLong(4), q.getLong(5))) }
        }
    }.getOrNull().orEmpty()

    fun delete(c: Context, clip: Clip): Boolean = runCatching { c.contentResolver.delete(clip.uri, null, null) > 0 }.getOrDefault(false).also { if (it) saved.value++ }
}

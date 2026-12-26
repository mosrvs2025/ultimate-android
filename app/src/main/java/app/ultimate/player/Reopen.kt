package app.ultimate.player

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Opens what a player says is its own page: the very song or video. Since Android 14 whoever taps has to allow that, or nothing happens. */
fun PendingIntent.openFrom(c: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 34) send(c, 0, null, null, null, null, ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()) else send()
    true
}.getOrDefault(false)

object Reopen {
    const val BACK = "app.ultimate.player.BACK"
    /** Back to what is playing, where it is now. */
    fun intent(c: Context, uri: Uri, type: String): Intent = Intent(Intent.ACTION_VIEW).setClass(c, PlayerActivity::class.java).setDataAndType(uri, type).putExtra(BACK, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private val stamped = Regex("^(Screen|Camera|VID|Record(?:ing)?|PXL|IMG)[_-]?(\\d{8})[_-](\\d{6}).*$", RegexOption.IGNORE_CASE)

    /** A name for people. "Camera_20261225_193425.mp4" says "Video from 7:34 PM"; a name somebody gave it stays, without its ending. */
    fun title(file: String, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
        val plain = file.substringBeforeLast('.').ifBlank { file }
        val m = stamped.matchEntire(plain) ?: return plain
        val at = runCatching { SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).apply { isLenient = false }.parse(m.groupValues[2] + m.groupValues[3]) }.getOrNull() ?: return plain
        val what = when (m.groupValues[1].lowercase()) { "screen" -> "Screen recording"; "camera", "vid", "pxl" -> "Video"; "img" -> return plain; else -> "Recording" }
        fun day(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }
        val same = day(at.time) == day(now)
        return "$what from " + if (same) DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(at) else SimpleDateFormat("MMMM d", locale).format(Date(at.time))
    }
}

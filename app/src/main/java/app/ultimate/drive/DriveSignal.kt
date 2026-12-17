package app.ultimate.drive

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the rest of the app (the home screen, the notification listener) knows about driving, kept in memory only:
 * a car's Bluetooth that is connected now, and the next turn from your navigation app.
 */
object DriveSignal {
    /** A car's Bluetooth connected now. [marked] is false when it only looks like a car (you haven't marked it in Drive mode). */
    data class CarSeen(val address: String, val name: String?, val marked: Boolean)
    val car = MutableStateFlow<CarSeen?>(null)

    /** The next turn, as your navigation app shows it in its notification: "200 m", "Turn right onto Main St", "12 min · 4 km". */
    data class NextTurn(val pkg: String, val big: String, val text: String, val sub: String?, val arrow: Bitmap?, val atMs: Long)
    val turn = MutableStateFlow<NextTurn?>(null)

    /** Navigation apps whose turn-by-turn notification is shown big in Drive mode. */
    val NAV_APPS = setOf(
        "com.google.android.apps.maps", "com.waze", "com.here.app.maps", "net.osmand", "net.osmand.plus", "app.organicmaps",
        "com.sygic.aura", "com.mapquest.android.ace", "com.tomtom.gplay.navapp",
    )

    /** From the notification listener (only when you gave Ultimate notification access). Nothing is stored. */
    fun onPosted(context: Context, pkg: String, n: Notification) {
        if (pkg !in NAV_APPS) return
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        if (n.category != Notification.CATEGORY_NAVIGATION && !ongoing) return
        val e = n.extras
        val t = NavText.of(e.getCharSequence(Notification.EXTRA_TITLE)?.toString(), e.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            e.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()) ?: return
        val arrow = runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap(160, 160) }.getOrNull()
        turn.value = NextTurn(pkg, t.first, t.second, t.third, arrow, System.currentTimeMillis())
    }

    fun onRemoved(pkg: String) { if (turn.value?.pkg == pkg) turn.value = null }

    /** Drive mode's choices, read from its own settings (the home screen lives in every edition; Drive only in the full ones). */
    fun whenDriving(context: Context): WhenDriving =
        runCatching { WhenDriving.valueOf(prefs(context).getString("when", null)!!) }.getOrDefault(WhenDriving.Ask)
    fun dashStart(context: Context): DashStart =
        runCatching { DashStart.valueOf(prefs(context).getString("dash", null)!!) }.getOrDefault(DashStart.Ask)
    fun mph(context: Context): Boolean = prefs(context).getBoolean("mph", DriveText.milesHere(java.util.Locale.getDefault().country))
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)
}

object NavText {
    /** The big line, the line under it and the small one, from a navigation notification; null when it says nothing useful. */
    fun of(title: String?, text: String?, sub: String?): Triple<String, String, String?>? {
        val a = title?.trim().orEmpty(); val b = text?.trim().orEmpty()
        if (a.isEmpty() && b.isEmpty()) return null
        return if (a.isEmpty()) Triple(b, "", sub?.trim()?.ifEmpty { null }) else Triple(a, b, sub?.trim()?.ifEmpty { null })
    }
}

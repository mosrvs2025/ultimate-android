package app.ultimate.core

import android.app.Activity
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.os.Build
import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A small floating window (Android's picture-in-picture) for a screen that should stay visible over other apps,
 * such as the dash cam while it records. A screen asks for it with [offer] and takes it back with [withdraw]; Ultimate
 * pops out only while an offer stands, and never on its own otherwise.
 */
object PopOut {
    /** What the floating window looks like: its shape (width:height) and its buttons. */
    data class Offer(val owner: String, val width: Int, val height: Int, val actions: List<RemoteAction> = emptyList())

    val offer = MutableStateFlow<Offer?>(null)
    /** True while Ultimate shows as the floating window. */
    val active = MutableStateFlow(false)
    /** Set by MainActivity: pops out right now (for a "Pop out" button). */
    @Volatile var enterNow: (() -> Boolean)? = null

    fun offer(o: Offer) { offer.value = o }
    fun withdraw(owner: String) { if (offer.value?.owner == owner) offer.value = null }

    /** Android accepts shapes from 1:2.39 to 2.39:1 only. */
    fun ratio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val r = width.toDouble() / height
        return when {
            r > 2.39 -> 239 to 100
            r < 1 / 2.39 -> 100 to 239
            else -> width to height
        }
    }

    fun params(o: Offer?): PictureInPictureParams {
        val b = PictureInPictureParams.Builder()
        if (o != null) b.setAspectRatio(ratio(o.width, o.height).let { Rational(it.first, it.second) }).setActions(o.actions)
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(o != null).setSeamlessResizeEnabled(true)
        return b.build()
    }

    /** Keeps the activity's floating-window settings in step with the current offer. */
    fun apply(activity: Activity, o: Offer?) {
        runCatching { activity.setPictureInPictureParams(params(o)) }
    }

    fun enter(activity: Activity): Boolean {
        val o = offer.value ?: return false
        return runCatching { activity.enterPictureInPictureMode(params(o)) }.getOrDefault(false)
    }
}

package app.ultimate.drive

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether you've parked, as the dash cam sees it. [ending] is when it will finish by itself (0 when it only asks); [done] once it has. */
data class Parked(val why: String, val atMs: Long, val endsAtMs: Long = 0, val done: Boolean = false, val minutes: Int = 0, val metres: Float = 0f, val spot: Boolean = false) {
    val sure get() = endsAtMs > 0 || done

    fun line(mph: Boolean): String = buildString {
        append(if (minutes < 1) "Under a minute" else "$minutes min")
        if (metres >= 160f) append(if (mph) " · %.1f mi".format(java.util.Locale.US, metres / 1609.344f) else " · %.1f km".format(java.util.Locale.US, metres / 1000f))
        if (spot) append(" · spot saved")
    }
}

object ParkTalk {
    /** What to show, on the Drive page and by Alfie. */
    val now = MutableStateFlow<Parked?>(null)
    /** Your answer, for the dash cam while it runs: true for "I'm parked". */
    @Volatile var answer: ((Boolean) -> Unit)? = null
    /** The dash cam is on a drive it will finish by itself once the car is parked. */
    @Volatile var watching = false
    fun say(p: Parked): String = when { p.done -> "Parked! I put the dash cam away."; p.sure -> "Parked? I'll put the dash cam away."; else -> "Are we parked?" }
    const val SOON_MS = 8_000L
}

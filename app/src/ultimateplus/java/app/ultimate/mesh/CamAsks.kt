package app.ultimate.mesh

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * "Galaxy Z Fold6 wants to use this phone as a camera": the newest ask from another of your devices, so the Mesh screen can ask in place
 * when it is open. Only ever a question: the camera starts only when you tap Start camera on this phone.
 */
object CamAsks {
    /** Who asked, and when. */
    val pending = MutableStateFlow<Pair<String, Long>?>(null)
    /** An ask older than this is not shown in the app any more (the notification is still there). */
    const val FRESH_MS = 120_000L

    fun ask(who: String, now: Long = System.currentTimeMillis()) { pending.value = who to now }
    fun current(now: Long = System.currentTimeMillis()): String? = pending.value?.takeIf { now - it.second < FRESH_MS }?.first
}

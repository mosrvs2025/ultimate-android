package app.ultimate.lanefall

import kotlinx.coroutines.flow.MutableSharedFlow

/** What reaches a game from outside it: the watch sending creatures. */
object LanefallLinks {
    /** "cheap" or "big". */
    val send = MutableSharedFlow<String>(extraBufferCapacity = 8)

    fun receive(message: String): Boolean = when (message) {
        "lanefall:cheap" -> { send.tryEmit("cheap"); true }
        "lanefall:big" -> { send.tryEmit("big"); true }
        else -> false
    }
}

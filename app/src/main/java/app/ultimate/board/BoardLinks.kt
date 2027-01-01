package app.ultimate.board

import kotlinx.coroutines.flow.MutableSharedFlow

/** What reaches the board from outside it. */
object BoardLinks {
    /** The watch turning through the frames: 1 next, -1 back. */
    val step = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    /** Types text on a computer this phone is a keyboard for. Set by the edition that can be one; false when none is connected. */
    @Volatile var type: ((String) -> Boolean)? = null

    fun receive(message: String): Boolean = when (message) {
        "board:next" -> { step.tryEmit(1); true }
        "board:prev" -> { step.tryEmit(-1); true }
        else -> false
    }
}

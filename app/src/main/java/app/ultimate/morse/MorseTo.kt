package app.ultimate.morse

import kotlinx.coroutines.flow.MutableStateFlow

/** Other phones a message in Morse can go to. Filled in by the edition that can reach them; empty in the one without internet. */
object MorseTo { class Phone(val id: String, val name: String)
    @Volatile var phones: () -> List<Phone> = { emptyList() }
    /** Null when it arrived, else why it didn't. */
    @Volatile var send: suspend (String, String) -> String? = { _, _ -> "This edition can't reach other phones." }
}

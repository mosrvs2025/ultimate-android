package app.ultimate.alfie

import android.content.Context

/** This edition never goes online: you bring the file yourself. */
internal object BrainGet {
    const val CAN = false
    sealed interface At { data object None : At; data class Going(val part: Float, val waits: Boolean) : At; data object Here : At; data class Broke(val why: String) : At }
    @Suppress("UNUSED_PARAMETER") fun start(c: Context, anyNetwork: Boolean, f: ModelFile = BrainFile) = Unit
    @Suppress("UNUSED_PARAMETER") fun at(c: Context, f: ModelFile = BrainFile): At = At.None
    @Suppress("UNUSED_PARAMETER") fun done(c: Context, f: ModelFile = BrainFile) = Unit
    @Suppress("UNUSED_PARAMETER") fun stop(c: Context, f: ModelFile = BrainFile) = Unit
}

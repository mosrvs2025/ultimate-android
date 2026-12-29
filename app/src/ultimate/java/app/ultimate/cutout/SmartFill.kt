package app.ultimate.cutout

import android.content.Context

/** This edition never goes online and doesn't carry the engine for it: the eraser that is built in does the work. */
internal object SmartFill { const val CAN = false; @Suppress("UNUSED_PARAMETER") fun of(c: Context): Filler? = null }

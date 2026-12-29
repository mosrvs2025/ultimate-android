package app.ultimate.qr

import android.content.Context
import app.ultimate.air.WristCode

/** The watch belongs to Ultimate+. */
internal object OnWrist {
    const val CAN = false
    @Suppress("UNUSED_PARAMETER") fun send(c: Context, code: WristCode, done: (Boolean) -> Unit) = done(false)
}

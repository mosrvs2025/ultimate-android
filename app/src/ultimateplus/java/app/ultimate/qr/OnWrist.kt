package app.ultimate.qr

import android.content.Context
import app.ultimate.air.CodeWire
import app.ultimate.air.WristCode
import app.ultimate.watch.WatchLink
import com.google.android.gms.wearable.Wearable

/** Puts a code on your watch, where it stays until the next one. */
internal object OnWrist {
    const val CAN = true
    /** [done] hears whether a watch was there. */
    fun send(c: Context, code: WristCode, done: (Boolean) -> Unit) {
        Wearable.getNodeClient(c).connectedNodes.addOnSuccessListener { n -> if (n.isNotEmpty()) WatchLink.sendToWatch(c, CodeWire.write(code)); done(n.isNotEmpty()) }.addOnFailureListener { done(false) }
    }
}

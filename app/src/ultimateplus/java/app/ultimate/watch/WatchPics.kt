package app.ultimate.watch

import android.content.Context
import app.ultimate.frame.FramePlan
import app.ultimate.frame.FrameStore
import app.ultimate.frame.WristPic
import com.google.android.gms.wearable.Wearable
import java.time.ZoneId
import java.util.concurrent.Executors

/** The frame's pictures on the wrist. The watch asks for one at a time while its page is open; nothing is sent by itself. Only pictures you put on the frame. */
object WatchPics {
    private val one = Executors.newSingleThreadExecutor()
    fun receive(c: Context, text: String): Boolean {
        val i = text.takeIf { it.startsWith(WristPic.ASK) }?.removePrefix(WristPic.ASK)?.toIntOrNull() ?: return false; val a = c.applicationContext
        one.execute { runCatching { val l = FrameStore.get(a).load(); val at = if (l.isEmpty()) 0 else Math.floorMod(i, l.size); val s = FrameStore.get(a)
            val body = if (l.isEmpty()) WristPic.encode(0, 0, null, null) else WristPic.encode(at, l.size, FramePlan.words(l[at], System.currentTimeMillis(), ZoneId.systemDefault()), WristPic.small(s.file(l[at].name)))
            Wearable.getNodeClient(a).connectedNodes.addOnSuccessListener { n -> n.forEach { Wearable.getMessageClient(a).sendMessage(it.id, WristPic.PATH, body) } } } }
        return true
    }
}

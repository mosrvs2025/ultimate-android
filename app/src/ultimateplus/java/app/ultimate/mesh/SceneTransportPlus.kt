package app.ultimate.mesh

import android.content.Context
import app.ultimate.drive.ScenePeer
import app.ultimate.drive.SceneTransport
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class SceneTransportPlus(private val ctx: Context, private val manager: MeshManager) : SceneTransport {
    override fun buzz(peer: ScenePeer) {
        if (peer.watch) Wearable.getMessageClient(ctx).sendMessage(peer.id,"/ultimate/scene/buzz",byteArrayOf())
    }
    override fun lending() = manager.state.value.lends
    override suspend fun peers() = withContext(Dispatchers.IO) {
        val s = manager.state.value
        val phones = s.peers.filter { it.id in s.alive }.map { ScenePeer(it.id,manager.label(it),false) }
        val watches = runCatching {
            Tasks.await(Wearable.getNodeClient(ctx).connectedNodes,1200,TimeUnit.MILLISECONDS)
                .filter { it.isNearby }.map { ScenePeer(it.id,it.displayName,true) }
        }.getOrDefault(emptyList())
        (phones+watches).distinctBy { it.id }
    }

    override suspend fun pull(peer: ScenePeer): Map<String,String> {
        if (!peer.watch) return withContext(Dispatchers.IO) { manager.sampleScene(peer.id) }
        val client = Wearable.getMessageClient(ctx)
        val token = UUID.randomUUID().toString()
        val result = kotlinx.coroutines.CompletableDeferred<Map<String,String>>()
        val listener = MessageClient.OnMessageReceivedListener { e ->
            if (e.sourceNodeId == peer.id && e.path == "/ultimate/scene/reply/$token" && e.data.size < 9216) {
                runCatching {
                    val obj = JSONObject(String(e.data,Charsets.UTF_8))
                    result.complete(obj.keys().asSequence().associateWith { obj.getString(it) })
                }
            }
        }
        return try {
            withTimeout(1400L) {
                client.addListener(listener).addOnSuccessListener {
                    if (result.isActive) client.sendMessage(peer.id,"/ultimate/scene/read/$token",byteArrayOf(1))
                }
                result.await()
            }
        } finally {
            result.cancel()
            client.removeListener(listener)
        }
    }
}

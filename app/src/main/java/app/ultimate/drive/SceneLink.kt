package app.ultimate.drive

internal data class ScenePeer(val id: String, val name: String, val watch: Boolean)
internal data class SceneValue(val key: String, val value: Float, val ageMs: Long)
internal data class SceneFrame(val atMs: Long, val values: List<SceneValue>) {
    fun wire(now: Long): Map<String,String> = values.associate {
        it.key to "${it.value},${it.ageMs + now - atMs}"
    }
    companion object {
        val units = mapOf("Motion" to "m/s²", "Light" to "lx", "Pressure" to "hPa", "Field" to "µT", "WiFi" to "dBm", "Rotation" to "rad/s")
        fun read(data: Map<String,String>, sent: Long, received: Long): SceneFrame? {
            val trip = received - sent
            if (trip !in 0L..1500L) return null
            val readings = units.keys.mapNotNull { key ->
                val pair = data[key]?.split(',') ?: return@mapNotNull null
                if (pair.size != 2) return@mapNotNull null
                val value = pair[0].toFloatOrNull() ?: return@mapNotNull null
                val age = pair[1].toLongOrNull() ?: return@mapNotNull null
                if (!value.isFinite() || value !in (if (key=="WiFi") -126f..-1f else 0f..1000000f) || age !in 0L..2000L) return@mapNotNull null
                SceneValue(key,value,age)
            }
            return if (readings.isEmpty()) null else SceneFrame(sent+trip/2,readings)
        }
    }
}

/** Only the network edition installs a transport. No remote command can start a sensor. */
internal interface SceneTransport {
    suspend fun peers(): List<ScenePeer>
    suspend fun pull(peer: ScenePeer): Map<String,String>
    fun buzz(peer: ScenePeer) {}
    fun lending(): Boolean
}
internal object SceneLink {
    const val POLL = "blueprint.sample.v1"
    var transport: SceneTransport? = null
    @Volatile var offer: Pair<String,SceneFrame>? = null
    fun reply(from: String, now: Long): Map<String,String> {
        val active = offer ?: return emptyMap()
        if (active.first != from || now-active.second.atMs !in 0L..2000L) return emptyMap()
        return active.second.wire(now)
    }
}

package app.ultimate.room

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToInt

/** A room as one .glb file: the 3D format headsets, computers and 3D programs open. Metres, up is y, with the colours in the corners. */
object Glb {
    /** Colours in this format are linear light, not what a screen shows. */
    private val linear = ByteArray(256) { i -> val c = i / 255.0; ((if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)) * 255).roundToInt().toByte() }

    fun write(m: Mesh, name: String, out: OutputStream) {
        val n = m.corners; val lo = FloatArray(3) { Float.MAX_VALUE }; val hi = FloatArray(3) { -Float.MAX_VALUE }
        for (i in m.xyz.indices) { val a = i % 3; if (m.xyz[i] < lo[a]) lo[a] = m.xyz[i]; if (m.xyz[i] > hi[a]) hi[a] = m.xyz[i] }
        if (n == 0) { lo.fill(0f); hi.fill(0f) }
        val bin = ByteBuffer.allocate(n * 28 + m.tris.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        m.xyz.forEach(bin::putFloat); m.normal.forEach(bin::putFloat)
        for (c in m.rgb) { bin.put(linear[c shr 16 and 255]); bin.put(linear[c shr 8 and 255]); bin.put(linear[c and 255]); bin.put(-1) }
        m.tris.forEach(bin::putInt)
        val clean = name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.ifBlank { "Room" }
        fun view(at: Int, size: Int, target: Int) = """{"buffer":0,"byteOffset":$at,"byteLength":$size,"target":$target}"""
        val json = """{"asset":{"version":"2.0","generator":"Ultimate"},"extensionsUsed":["KHR_materials_unlit"],"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"name":"$clean"}],""" +
            """"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2},"indices":3,"material":0}]}],""" +
            """"materials":[{"doubleSided":true,"pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":1},"extensions":{"KHR_materials_unlit":{}}}],""" +
            """"accessors":[{"bufferView":0,"componentType":5126,"count":$n,"type":"VEC3","min":[${lo.joinToString(",")}],"max":[${hi.joinToString(",")}]},{"bufferView":1,"componentType":5126,"count":$n,"type":"VEC3"},""" +
            """{"bufferView":2,"componentType":5121,"normalized":true,"count":$n,"type":"VEC4"},{"bufferView":3,"componentType":5125,"count":${m.tris.size},"type":"SCALAR"}],""" +
            """"bufferViews":[${view(0, n * 12, 34962)},${view(n * 12, n * 12, 34962)},${view(n * 24, n * 4, 34962)},${view(n * 28, m.tris.size * 4, 34963)}],"buffers":[{"byteLength":${bin.capacity()}}]}"""
        val raw = json.toByteArray(); val text = raw.copyOf((raw.size + 3) / 4 * 4).also { it.fill(' '.code.toByte(), raw.size) }
        val head = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN); head.putInt(0x46546C67).putInt(2).putInt(12 + 8 + text.size + 8 + bin.capacity()).putInt(text.size).putInt(0x4E4F534A)
        out.write(head.array()); out.write(text); out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(bin.capacity()).putInt(0x004E4942).array()); out.write(bin.array()); out.flush()
    }
}

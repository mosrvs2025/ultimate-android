// Runs the app's own Skate and Cymatics engines, so the films show what they really do. films.sh compiles this next to
// Ride.kt, Grip.kt, BigScreen.kt and Plate.kt. A robot holds the phone for Skate; made-up tones shake the plate.
package film

import app.ultimate.plate.*
import app.ultimate.skate.*
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2

/** One run at 30 pictures a second: the very lines the phone sends to a big screen, and what was heard. */
fun skate(seed: Long, secs: Int, lines: MutableList<String>): String {
    val r = Ride(seed, 90f); r.start(); val heard = StringBuilder(); var tricks = 0; var bails = 0; var grinds = 0; var flips = 0; var wasAir = false
    for (f in 0 until secs * 30) {
        if (f % 24 == 0) r.push()
        // Steer for the next ramp or rail near the middle of the way ahead.
        val next = r.things.filter { (it.kind == Kind.Ramp || it.kind == Kind.Rail || (it.kind == Kind.Box && abs(it.x - r.x) < 3f)) && it.z + it.len > r.z && abs(it.x - r.x) < 5.5f }.minByOrNull { it.z }
        var lean = 0f
        if (next != null) { val far = maxOf(2.5f, next.z - r.z); lean = (atan2(next.x - r.x, far) * 2.2f - r.head * 1.0f).coerceIn(-0.75f, 0.75f) }
        if (r.air && r.y > 0.5f) lean *= 0.4f
        // Up onto a rail or a box.
        if (next != null && !r.air && next.kind != Kind.Ramp && !r.grinding) { val d = next.z - r.z; if (d > 0 && d < r.speed * (if (next.kind == Kind.Rail) 0.36f else 0.3f)) r.jump() }
        if (r.grinding && f % 45 == 0) r.jump()
        if (r.air && !wasAir) flips = 0
        if (r.air && flips == 0 && r.y > 0.45f) { r.trick(Flick(if (tricks % 2 == 0) Trick.Kickflip else Trick.Shuvit, 1, if (tricks % 4 < 2) 1 else -1)); tricks++; flips++ }
        wasAir = r.air
        r.step(1f / 30, lean, 0f)
        while (r.beats.isNotEmpty()) { val b = r.beats.removeFirst(); BigScreen.beat(b); if (b == Beat.Bail) bails++; if (b == Beat.Grind) grinds++; heard.append("$f $b\n") }
        lines += BigScreen.line(r, 0).removeSurrounding("data: ", "\n\n")
    }
    return "seed $seed bails $bails grinds $grinds tricks $tricks score ${r.score}\n$heard"
}

/** Cymatics: sand on the plate, a new tone every [hold] seconds. Each picture is the grains, resting, low and high. */
fun sand(out: File, tones: List<Float>, first: Float, hold: Float, secs: Float) {
    val plate = Plate(); val sand = Sand(9_000); val clear = plate.clear()
    val hz = tones.map { want -> clear.minByOrNull { abs(it - want) }!! }
    fun step(k: Int) { plate.shake(listOf(Tone(hz[k], 1f)), 0.35f); sand.step(plate, 0.9f, 1f / 30) }
    repeat(150) { step(0) }
    out.outputStream().buffered().use { o ->
        for (f in 0 until (secs * 30).toInt()) {
            val t = f / 30f; val k = if (t < first) 0 else minOf(hz.size - 1, 1 + ((t - first) / hold).toInt()); step(k)
            val bytes = java.nio.ByteBuffer.allocate(sand.count * 5).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sand.count) { bytes.putShort((sand.x[i] * 30000).toInt().toShort()); bytes.putShort((sand.y[i] * 30000).toInt().toShort()); bytes.put((if (sand.hop[i] < 0.08f) 0 else if (sand.hop[i] < 0.35f) 1 else 2).toByte()) }
            o.write(bytes.array())
        }
    }
    File(out.path + ".hz").writeText(hz.joinToString(" "))
}

fun main(args: Array<String>) {
    val dir = File(args[0])
    if (args.size > 1 && args[1] == "seeds") { for (s in 1L..200L) { val l = ArrayList<String>(); val out = skate(s, 12, l); val head = out.lineSequence().first(); if ("bails 0" in head && "grinds 0" !in head) println(head) }; return }
    val lines = ArrayList<String>(); println(skate(args.getOrElse(1) { "37" }.toLong(), 14, lines))
    File(dir, "skate.jsonl").writeText(lines.joinToString("\n"))
    // Beat 2 of a 124-a-minute bar is where the trailer's tone changes.
    sand(File(dir, "sand.bin"), listOf(350f, 700f, 1180f, 520f), 60f / 124 * 2, 60f / 124 * 3, 6f)
}

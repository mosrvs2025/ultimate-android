package app.ultimate

import app.ultimate.stir.Stir
import app.ultimate.stir.StirLog
import java.util.Random
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** Made-up rooms, not measured ones: three channels that differ, noise, whole decibels, and a body as a slow swing. */
class StirTest {
    private class Room(seed: Long, val every: Long = 25, val noise: Double = 1.6, val lost: Double = 0.35, hops: Double = 3.0, /** How long it stays on one channel, or a tenth of a second and then any other. */ val stay: Long = 100) { val r = Random(seed); val hop = List(3) { r.nextGaussian() * hops }; val speeds = List(3) { 0.3 + r.nextDouble() * 3 }; val turn = List(3) { r.nextDouble() * 6 }; var t = 0L; var ch = 0; var slot = -1L
        fun run(s: Stir, seconds: Int, body: Double, see: (Stir.Phase) -> Unit = {}) { val end = t + seconds * 1000L; while (t < end) { t += every; if (r.nextDouble() < lost) continue
            val x = t / 1000.0; val swing = body * speeds.indices.sumOf { sin(2 * PI * speeds[it] * x + turn[it]) } / 1.7; if (t / stay != slot) { slot = t / stay; ch = if (stay < 1000) r.nextInt(3) else (ch + 1) % 3 }; s.add("a", (-62 + hop[ch] + swing + r.nextGaussian() * noise).roundToInt(), t); see(s.phase) } } }

    private fun found(n: Int, body: Double, seconds: Int, stay: Long): Int { var found = 0; repeat(n) { k -> val s = Stir(); val q = Room(k.toLong(), stay = stay); q.run(s, 100, 0.0); assertNotEquals(Stir.Phase.Learning, s.phase); var hit = false; q.run(s, seconds, body) { if (it == Stir.Phase.Moving) hit = true }; if (hit) found++ }; return found }
    @Test fun itNoticesSomeoneWalking() { for (stay in listOf(100L, 4_096L)) { val f = listOf(2.0, 3.0, 4.0).map { found(100, it, 15, stay) }; println("staying $stay ms; a body that swings it 2, 3, 4 dB for 15 s: $f of 100"); assertTrue("$f", f[2] >= 80 && f[1] >= 60) } }
    @Test fun aStillRoomStaysQuiet() { for (stay in listOf(100L, 4_096L)) { var alarms = 0; repeat(20) { k -> val s = Stir(); val q = Room(500L + k, stay = stay); q.run(s, 100, 0.0); var was = s.phase; q.run(s, 1800, 0.0) { if (it == Stir.Phase.Moving && was != it) alarms++; was = it } }; println("staying $stay ms; false alarms in 10 hours: $alarms"); assertTrue("$alarms", alarms <= 10) } }
    @Test fun itCalmsDownAgain() { val s = Stir(); val q = Room(4); q.run(s, 100, 0.0); var hit = false; q.run(s, 20, 6.0) { if (it == Stir.Phase.Moving) hit = true }; assertTrue(hit); q.run(s, 20, 0.0); assertEquals(Stir.Phase.Quiet, s.phase) }
    @Test fun wifiAloneIsSlowButWorks() { var found = 0; var alarms = 0; repeat(60) { k -> val s = Stir(true); val q = Room(900L + k, 3_000, 1.0, 0.0, 0.0); q.run(s, 220, 0.0); var was = s.phase; q.run(s, 600, 0.0) { if (it == Stir.Phase.Moving && was != it) alarms++; was = it }; var hit = false; q.run(s, 45, 4.0) { if (it == Stir.Phase.Moving) hit = true }; if (hit) found++ }; println("Wi-Fi alone, 45 s of walking: $found of 60; false alarms in 10 hours: $alarms"); assertTrue(found >= 45 && alarms <= 15) }
    @Test fun aHoleOrANewPlaceStartsClean() { val s = Stir(); val q = Room(8); q.run(s, 100, 0.0); q.t += 60_000; q.run(s, 20, 0.0); assertEquals(Stir.Phase.Quiet, s.phase); s.reset(); assertEquals(Stir.Phase.Learning, s.phase); s.add("a", 5, 1); assertEquals(0f, s.learned) }
    @Test fun movesAreJoined() { val l = StirLog(); assertTrue(l.moving(0)); assertFalse(l.moving(5_000)); assertTrue(l.moving(60_000)); assertEquals(listOf(60_000L to 60_000L, 0L to 5_000L), l.times.map { it.from to it.to }) }
}

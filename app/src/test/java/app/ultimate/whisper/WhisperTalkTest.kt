package app.ultimate.whisper

import org.junit.Assert.*
import org.junit.Test

class WhisperTalkTest {
    private val ids = listOf("fold", "flip", "s23", "s10"); private fun talk(me: String, code: String = "river-stone-42") = WhisperTalk(code, me)
    /** All the way through sound and back. */
    private fun air(c: Call): Call { val x = WhisperTalk.write(c); val rec = FloatArray(x.size + 9_000); for (i in x.indices) { rec[i + 4_000] += x[i] * 0.2f; if (i + 4_700 < rec.size) rec[i + 4_700] += x[i] * 0.08f }; return WhisperTalk.read((WhisperCode.read(rec) as WhisperCode.Look.Got).heard)!! }

    @Test fun myPhoneIsRecognised() { val fold = talk("fold"); val q = air(fold.ask(1_000)) as Call.Who; assertEquals("flip", fold.who(air(talk("flip").answer(q)) as Call.Me, ids, 3_000)); assertEquals("s10", fold.who(air(talk("s10").hello(70_000)) as Call.Me, ids, 71_000)) }
    @Test fun aRecordingFoolsNobody() { val fold = talk("fold"); val old = talk("flip").answer(fold.ask(1_000)); fold.ask(60_000); assertNull(fold.who(old, ids, 61_000)); val hi = talk("flip").hello(1_000); assertNull(fold.who(hi, ids, 200_000)) }
    @Test fun strangersStayStrangers() { val fold = talk("fold"); val q = fold.ask(0); assertNull(fold.who(talk("flip", "other-code").answer(q), ids, 500)); val a = talk("flip").hello(0).proof; assertFalse(a.contentEquals(talk("flip").hello(60_000).proof)) }
    @Test fun aPrivateMessageIsOnlyForMine() { val c = air(talk("flip").seal("Dinner's ready 🍜", 5_000)) as Call.Private; assertEquals("flip" to "Dinner's ready 🍜", talk("fold").open(c, ids, 7_000)); assertNull(talk("fold", "other").open(c, ids, 7_000)); assertNull(talk("fold").open(c, ids, 200_000)); c.box[12] = (c.box[12] + 1).toByte(); assertNull(talk("fold").open(c, ids, 7_000)) }
    @Test fun longTextIsCutAtAWholeLetter() { val t = "🍜".repeat(60); val o = talk("fold").open(talk("flip").seal(t, 0), ids, 0)!!.second; assertTrue(o.toByteArray().size <= WhisperTalk.TEXT); assertTrue(t.startsWith(o)); assertFalse('\uFFFD' in o); assertEquals(Call.Sos("Help at the north lot"), air(Call.Sos("Help at the north lot"))) }

    @Test fun everyDeviceHasItsOwnSong() { val all = listOf("a" to "SM-F956U Fold6", "b" to "SM-F741U Flip6", "c" to "S23 Ultra", "d" to "Galaxy S10", "e" to "Watch Ultra", "f" to "Galaxy S10").map { Birdcall.of(it.first, it.second) }; assertEquals(all.size, all.toSet().size); assertEquals(all[0], Birdcall.of("a", "SM-F956U Fold6")); assertTrue(all.all { it.seconds in 0.4..2.5 })
        val up = all[1].notes.map { it.step }; assertEquals(up.sorted(), up); assertEquals(4, all[4].notes.size); assertNotEquals(Birdcall.alfie(1), Birdcall.alfie(2)); assertEquals(Birdcall.alfie(1).notes.take(3), Birdcall.alfie(2).notes.take(3)) }
    @Test fun theMusicIsLoudEnoughAndNeverHarsh() { val p = listOf("SM-F956U Fold6", "Flip6", "S23 Ultra", "Galaxy S10", "Watch Ultra").mapIndexed { i, m -> Choir.Part(Birdcall.of("x$i", m), i * 0.7, i / 2.0 - 1) }; val x = Choir.mix(p, 6.0, true); assertTrue("${x.max()}", x.max() in 0.12f..0.99f); assertTrue(x.none { it.isNaN() })
        System.getProperty("whisper.dir")?.let { d -> demo(java.io.File(d)) } }

    private fun demo(d: java.io.File) { fun save(n: String, x: FloatArray) { val b = java.nio.ByteBuffer.allocate(x.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); val top = x.maxOf { kotlin.math.abs(it) }; x.forEach { b.putShort((it / top * 29_000).toInt().toShort()) }; java.io.File(d, "$n.raw").writeBytes(b.array()) }
        val who = listOf("Fold6" to -0.1, "Flip6" to 0.6, "S23 Ultra" to -0.7, "Galaxy S10" to 0.9, "Watch Ultra" to -0.35).map { (m, s) -> Birdcall.of("demo $m", m) to s }
        save("solo", Choir.mix(who.mapIndexed { i, (c, s) -> Choir.Part(c, i * 2.3, s) } + Choir.Part(Birdcall.alfie(1), 11.5) , 15.0, false))
        val r = kotlin.random.Random(4); val parts = ArrayList<Choir.Part>(); who.forEachIndexed { i, (c, s) -> var t = 0.5 + i * 4.0; while (t < 33) { parts += Choir.Part(c, t, s, r.nextDouble() * 0.6); t += listOf(2.4, 3.2, 4.0, 4.8).random(r) } }; var k = 1; var t = 22.0; while (t < 33) { parts += Choir.Part(Birdcall.alfie(k++), t, 0.0); t += 4.0 }
        save("network", Choir.mix(parts, 38.0, true)) }
}

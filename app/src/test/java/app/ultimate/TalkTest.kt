package app.ultimate

import app.ultimate.talk.*
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class TalkTest {
    /** Something like a voice: several tones, louder and quieter. */
    private val voice = ShortArray(16_000 * 3) { val t = it / 16_000.0; (6000 * (0.55 + 0.45 * sin(2 * PI * 3 * t)) * (sin(2 * PI * 140 * t) + 0.6 * sin(2 * PI * 710 * t) + 0.3 * sin(2 * PI * 2300 * t))).toInt().toShort() }
    private fun pieces(pcm: ShortArray, id: String = "t1"): List<Piece> { val p = Adpcm.Packer(); val c = pcm.toList().chunked(TalkWire.PIECE).map { it.toShortArray() }; return c.mapIndexed { i, s -> Piece(id, i, i == c.lastIndex, p.pack(s)) } }
    private fun clear(a: ShortArray, b: ShortArray): Double { var s = 0.0; var e = 0.0; for (i in a.indices) { s += a[i].toDouble() * a[i]; val d = a[i].toDouble() - b[i]; e += d * d }; return 10 * log10(s / e) }

    @Test fun speechComesBackClear() { val back = pieces(voice).map { Adpcm.open(it.sound) }; assertEquals(voice.size, back.sumOf { it.size }); val db = clear(voice, back.flatMap { it.toList() }.toShortArray()); println("voice against the difference: %.1f dB".format(db)); assertTrue("$db", db > 24)
        assertTrue(pieces(voice)[0].sound.size in 1600..1604) }
    @Test fun oddLengthsAndExtremes() { for (n in 0..9) assertEquals(n, Adpcm.open(Adpcm.Packer().pack(ShortArray(n) { (it * 1000).toShort() })).size); val hard = ShortArray(500) { if (it / 20 % 2 == 0) 32767 else -32768 }; assertEquals(500, Adpcm.open(Adpcm.Packer().pack(hard)).size); assertEquals(0, Adpcm.open(byteArrayOf(1)).size) }

    @Test fun itTravels() { val p = pieces(voice)[3]; for (q in listOf(TalkWire.piece(TalkWire.args(p))!!, TalkWire.read(TalkWire.text(p))!!)) { assertEquals(p.talk, q.talk); assertEquals(3, q.n); assertFalse(q.last); assertArrayEquals(p.sound, q.sound) }
        for (bad in listOf("talk:", "talk:a:b:c:d", "talk:../x:1:0:", "talk:a:-1:0:", "talk:a:1:0:!!", "say:x")) assertNull(bad, TalkWire.read(bad)); assertTrue(TalkWire.text(p).length < 4_000) }

    @Test fun mixedUpPiecesPlayInOrder() { val q = TalkQueue(); val p = pieces(voice); assertNull(q.take(0)); q.add(p[1], 10); assertNull(q.take(10)); q.add(p[0], 20); assertEquals(3200, q.take(20)!!.size); assertEquals(3200, q.take(21)!!.size); assertNull(q.take(22)); assertFalse(q.done(22))
        for (i in listOf(3, 2) + (4 until p.size).shuffled(java.util.Random(1))) q.add(p[i], 100); q.add(p[2], 101); while (q.take(200) != null) Unit; assertTrue(q.done(200)); assertEquals(voice.size, q.whole().size); assertTrue(clear(voice, q.whole()) > 24) }
    @Test fun aLostPieceIsSkippedAndSilenceEnds() { val q = TalkQueue(); val p = pieces(voice); q.add(p[0], 0); q.add(p[1], 0); q.add(p[3], 0); q.take(0); q.take(0); assertNull(q.take(500)); assertNotNull(q.take(1_600)); assertFalse(q.done(1_700)); assertTrue(q.done(7_000)) }
    @Test fun aSingleShortPieceIsHeard() { val q = TalkQueue(); q.add(pieces(voice.copyOf(900))[0], 0); assertEquals(900, q.take(0)!!.size); assertTrue(q.done(1)) }
}

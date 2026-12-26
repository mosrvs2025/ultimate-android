package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class RoadSignsTest {
    private fun w(t: String, x: Float, y: Float, wide: Float = 0.08f, tall: Float = 0.02f, road: Boolean = false, score: Float = 0.9f) = RoadWord(t, score, x - wide / 2, y - tall / 2, x + wide / 2, y + tall / 2, road)
    private fun limit(n: String, vararg more: RoadWord) = listOf(w("SPEED", .8f, .40f), w("LIMIT", .8f, .43f), w(n, .8f, .47f, tall = .04f)) + more

    @Test fun aLimitNeedsItsLabelAboveIt() {
        assertEquals(listOf(RoadSign(SignKind.Limit, 35)), SignText.read(limit("35")))
        // A number on its own (a house, a bus, a price) is no limit, nor is one to the side of the words.
        assertTrue(SignText.read(listOf(w("35", .8f, .47f))).isEmpty())
        assertTrue(SignText.read(listOf(w("SPEED", .3f, .40f), w("LIMIT", .3f, .43f), w("35", .8f, .47f))).isEmpty())
        // Read as one piece.
        assertEquals(listOf(RoadSign(SignKind.Limit, 45)), SignText.read(listOf(w("LIMIT45", .8f, .43f))))
    }

    @Test fun otherNumbersAreNotYourLimit() {
        assertTrue(SignText.read(limit("37")).isEmpty()); assertTrue(SignText.read(limit("95")).isEmpty()); assertTrue(SignText.read(limit("350")).isEmpty())
        // The board that shows your own speed, and the lower limit for trucks.
        assertTrue(SignText.read(listOf(w("YOUR", .8f, .37f), w("SPEED", .8f, .40f), w("45", .8f, .45f))).none { it.kind == SignKind.Limit })
        assertTrue(SignText.read(limit("55", w("TRUCKS", .8f, .35f))).none { it.kind == SignKind.Limit })
    }

    @Test fun misreadWordsStillCountAndPlatesNever() {
        assertEquals("SIGNAL", SignText.word("SIGNN")); assertEquals("SIGNAL", SignText.word("SIGNAL.SII")); assertEquals("AHEAD", SignText.word("AHEAD")); assertEquals("STOP", SignText.word("ST0P"))
        for (plate in listOf("7ABC123", "XKJ 4821", "BURGERS", "OPEN", "SHOP", "TOP", "WAX")) assertNull(plate, SignText.word(plate))
        assertTrue(SignText.read(listOf(w("7ABC123", .5f, .5f), w("STAR COFFEE", .2f, .4f))).isEmpty())
    }

    @Test fun oneReadSaysNothingTwoDo() {
        val s = SignWatch()
        assertNull(s.feed(0, limit("35"))); assertNull(s.now.limit)
        assertEquals(RoadSign(SignKind.Limit, 35), s.feed(600, limit("35"))); assertEquals(35, s.now.limit)
        // Seen again: nothing new to say. A single misread doesn't change it.
        assertNull(s.feed(1_200, limit("35"))); assertNull(s.feed(9_000, limit("85"))); assertEquals(35, s.now.limit)
        assertFalse(s.now.over(38f)); assertTrue(s.now.over(40f)); assertFalse(s.now.over(null))
    }

    @Test fun signalThenAheadPaintedOnTheRoad() {
        val s = SignWatch()
        assertNull(s.feed(0, listOf(w("SIGNAL", .5f, .62f, road = true))))
        assertEquals(RoadSign(SignKind.Signal), s.feed(1_300, listOf(w("AHEAD", .5f, .62f, road = true))))
        // Said once, not on every look.
        assertNull(s.feed(1_600, listOf(w("AHEAD", .5f, .62f, road = true))))
        val stop = SignWatch()
        assertNull(stop.feed(0, listOf(w("STOP", .5f, .62f, road = true)))); assertNull(stop.feed(1_000, listOf(w("AHEAD", .5f, .62f, road = true))))
        assertEquals(RoadSign(SignKind.StopAhead), stop.feed(1_400, listOf(w("AHEAD", .5f, .6f, road = true))))
    }

    @Test fun aLimitEndsWhenYouTurnOffOrDriveFar() {
        fun known() = SignWatch().apply { feed(0, limit("45")); feed(500, limit("45")) }
        val turned = known(); for (i in 1..5) turned.move(i * 1_000L, 12f, 90f); for (i in 6..9) turned.move(i * 1_000L, 6f, 90f + (i - 5) * 25f)
        assertNull(turned.now.limit)
        // A long gentle bend is the same road.
        val bend = known(); for (i in 1..60) bend.move(i * 1_000L, 20f, 90f + i); assertEquals(45, bend.now.limit)
        val far = known(); for (i in 1..400) far.move(i * 1_000L, 20f, 90f); assertNull(far.now.limit)
    }

    @Test fun lettersComeOutOfTheReadersSteps() {
        val letters = listOf("A", "B"); fun step(k: Int) = FloatArray(3) { if (it == k) 0.9f else 0.05f }
        val p = listOf(1, 1, 0, 1, 2, 0).flatMap { step(it).toList() }.toFloatArray()
        assertEquals("AAB", SignMath.text(p, 6, 3, letters).first); assertEquals(0.9f, SignMath.text(p, 6, 3, letters).second, 0.001f)
    }

    @Test fun patchesBecomeBoxes() {
        val m = FloatArray(64 * 32); for (y in 10..13) for (x in 8..27) m[y * 64 + x] = 0.9f; for (x in 50..52) m[5 * 64 + x] = 0.9f
        val s = SignMath.spots(m, 64, 32); assertEquals(1, s.size); assertTrue(s[0].left in 4..7 && s[0].right in 29..32 && s[0].top in 6..9 && s[0].bottom in 15..18)
        assertEquals(1088 to 640, SignMath.size(1080, 633, 1088))
    }
}

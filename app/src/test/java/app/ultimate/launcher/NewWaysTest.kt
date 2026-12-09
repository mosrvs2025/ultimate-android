package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class NewWaysTest {
    // ---- Sketch: reading a drawn letter

    /** A template letter as a finger would draw it: scaled, moved, many points along each line, a little wobble. */
    private fun drawn(letter: Char, variant: Int, rnd: Random, scale: Float = 3.2f, wobble: Float = 6f, squash: Float = 1f): List<SketchLetters.P> {
        val base = SketchLetters.sample(letter, variant, scale, SketchLetters.P(140f, 520f))
        val out = ArrayList<SketchLetters.P>()
        for (i in 0 until base.size - 1) {
            val a = base[i]; val b = base[i + 1]
            val n = (hypot(b.x - a.x, b.y - a.y) / 9f).toInt().coerceAtLeast(1)
            for (k in 0 until n) {
                val t = k / n.toFloat()
                out.add(SketchLetters.P(a.x + (b.x - a.x) * t * squash + (rnd.nextFloat() - 0.5f) * wobble, a.y + (b.y - a.y) * t + (rnd.nextFloat() - 0.5f) * wobble))
            }
        }
        out.add(base.last())
        return out
    }

    @Test fun everyLetterIsReadBackWhenDrawnWithAShakyFinger() {
        val rnd = Random(7)
        var top1 = 0; var top3 = 0; var total = 0
        for (c in SketchLetters.letters) repeat(4) {
            val g = SketchLetters.guess(drawn(c, 0, rnd), 3)
            total++
            if (g.first().letter == c) top1++
            if (g.any { it.letter == c }) top3++
        }
        // Every letter is among the three offered, and nearly always first.
        assertEquals(total, top3)
        assertTrue("top-1 $top1 of $total", top1 >= total * 0.9)
    }

    @Test fun lettersThatDifferOnlyByDirectionStayApart() {
        val rnd = Random(3)
        assertEquals('N', SketchLetters.guess(drawn('N', 0, rnd)).first().letter)
        assertEquals('Z', SketchLetters.guess(drawn('Z', 0, rnd)).first().letter)
        assertEquals('L', SketchLetters.guess(drawn('L', 0, rnd)).first().letter)
        assertEquals('V', SketchLetters.guess(drawn('V', 0, rnd)).first().letter)
        assertEquals('I', SketchLetters.guess(drawn('I', 0, rnd)).first().letter)
    }

    @Test fun narrowerOrWiderHandwritingIsStillRead() {
        val rnd = Random(11)
        for (c in listOf('S', 'M', 'W', 'C', 'O', 'P', 'B')) {
            assertTrue(c.toString(), SketchLetters.guess(drawn(c, 0, rnd, squash = 0.7f), 3).any { it.letter == c })
        }
    }

    @Test fun onlyLettersThatLeadSomewhereAreConsidered() {
        val rnd = Random(5)
        // A sloppy O that could pass for a C or a Q: if only O and D lead to an app, only those are offered.
        val g = SketchLetters.guess(drawn('O', 0, rnd), 3, allowed = setOf('O', 'D'))
        assertTrue(g.all { it.letter in setOf('O', 'D') })
        assertEquals('O', g.first().letter)
    }

    @Test fun aTapOrADotIsNotALetter() {
        assertTrue(SketchLetters.guess(listOf(SketchLetters.P(5f, 5f))).isEmpty())
        assertTrue(SketchLetters.guess(listOf(SketchLetters.P(5f, 5f), SketchLetters.P(5f, 5f))).isEmpty())
    }

    @Test fun confidenceNeedsAClearWinner() {
        assertFalse(SketchLetters.confident(emptyList()))
        assertFalse(SketchLetters.confident(listOf(SketchLetters.Guess('O', 0.9f), SketchLetters.Guess('Q', 0.89f))))
        assertTrue(SketchLetters.confident(listOf(SketchLetters.Guess('O', 0.9f), SketchLetters.Guess('C', 0.7f))))
        assertFalse(SketchLetters.confident(listOf(SketchLetters.Guess('O', 0.5f))))
    }

    private val apps = listOf(
        HomeApp("com.spotify.music", "Spotify"), HomeApp("com.android.settings", "Settings"), HomeApp("com.sec.android.app.sbrowser", "Samsung Internet"),
        HomeApp("com.google.android.apps.maps", "Maps"), HomeApp("com.google.android.gm", "Gmail"), HomeApp("com.microsoft.bing", "Bing"),
        HomeApp("com.facebook.katana", "Facebook"), HomeApp("com.meta.business", "Business Suite"),
    )

    @Test fun drawnLettersMatchTheStartOfANameBeforeALaterWord() {
        assertEquals(listOf("Samsung Internet", "Settings", "Spotify", "Business Suite"), SketchLetters.matches(apps, "S").map { it.label })
        assertEquals(listOf("Spotify"), SketchLetters.matches(apps, "sp").map { it.label })
        assertEquals(listOf("Samsung Internet"), SketchLetters.matches(apps, "I").map { it.label })
        assertTrue(SketchLetters.matches(apps, "").isEmpty())
        assertTrue(SketchLetters.matches(apps, "xq").isEmpty())
    }

    @Test fun theNextLetterIsOnlyOneThatStillMatches() {
        assertEquals(setOf('A', 'E', 'P', 'U'), SketchLetters.nextLetters(apps, "S"))
        assertEquals(setOf('O'), SketchLetters.nextLetters(apps, "sp"))
    }

    // ---- Bubbles

    @Test fun theSpiralFillsRingByRingWithNoCellTwice() {
        val cells = BubbleMath.spiral(1 + 6 + 12 + 18)
        assertEquals(cells.size, cells.toSet().size)
        assertEquals(BubbleMath.Cell(0, 0), cells[0])
        assertEquals(List(6) { 1 }, cells.subList(1, 7).map(BubbleMath::ring))
        assertEquals(List(12) { 2 }, cells.subList(7, 19).map(BubbleMath::ring))
        assertEquals(List(18) { 3 }, cells.subList(19, 37).map(BubbleMath::ring))
        assertTrue(BubbleMath.spiral(0).isEmpty())
        // Neighbours on the same ring are one pitch apart: the honeycomb has no holes.
        cells.subList(1, 7).zipWithNext().forEach { (a, b) ->
            val (ax, ay) = BubbleMath.position(a, 10f); val (bx, by) = BubbleMath.position(b, 10f)
            assertEquals(10f, hypot(ax - bx, ay - by), 0.01f)
        }
    }

    @Test fun bubblesShrinkTowardsTheEdgeAndVanishPastIt() {
        assertEquals(1f, BubbleMath.scale(0f, 100f), 0f)
        assertEquals(1f, BubbleMath.scale(55f, 100f), 0f)
        assertEquals(0.3f, BubbleMath.scale(100f, 100f), 0.001f)
        assertEquals(0f, BubbleMath.scale(116f, 100f), 0f)
        var last = 1f
        for (d in 0..115) { val s = BubbleMath.scale(d.toFloat(), 100f); assertTrue("d=$d", s <= last + 1e-6f); last = s }
        assertTrue(BubbleMath.pull(90f, 100f) < 90f)
        assertEquals(40f, BubbleMath.pull(40f, 100f), 0f)
    }

    @Test fun panningStopsWhenTheOuterRingReachesTheMiddle() {
        val limit = BubbleMath.panLimit(19, 50f)
        assertEquals(100f, limit, 0f)
        val (x, y) = BubbleMath.clampPan(300f, 400f, limit)
        assertEquals(100f, hypot(x, y), 0.01f)
        assertEquals(30f to 40f, BubbleMath.clampPan(30f, 40f, limit))
        assertEquals(0f, BubbleMath.panLimit(1, 50f), 0f)
    }

    @Test fun favouritesSitInTheMiddleAndTheNearestBubbleIsNamed() {
        val order = BubbleMath.order(listOf(apps[4]), apps)
        assertEquals("Gmail", order[0].label)
        assertEquals(apps.size, order.size)
        assertEquals(0, BubbleMath.nearest(order.size, 50f, 0f, 0f))
        // Pan so that cell 1 sits in the middle.
        val (x, y) = BubbleMath.position(BubbleMath.spiral(2)[1], 50f)
        assertEquals(1, BubbleMath.nearest(order.size, 50f, -x, -y))
        assertEquals(-1, BubbleMath.nearest(0, 50f, 0f, 0f))
    }

    // ---- Shelves

    @Test fun appsLandOnSensibleShelves() {
        assertEquals(ShelfMath.Shelf.Media, ShelfMath.shelfOf("Spotify", "com.spotify.music", -1))
        assertEquals(ShelfMath.Shelf.Talk, ShelfMath.shelfOf("Bumble", "com.bumble.app", -1))
        assertEquals(ShelfMath.Shelf.Tools, ShelfMath.shelfOf("Bixby", "com.samsung.android.bixby.agent", -1))
        assertEquals(ShelfMath.Shelf.Work, ShelfMath.shelfOf("Business Suite", "com.facebook.pages.app", -1))
        assertEquals(ShelfMath.Shelf.Travel, ShelfMath.shelfOf("Maps", "com.google.android.apps.maps", -1))
        assertEquals(ShelfMath.Shelf.Money, ShelfMath.shelfOf("Chase", "com.chase.sig.android", -1))
        // Android's own category wins over the name.
        assertEquals(ShelfMath.Shelf.Games, ShelfMath.shelfOf("Settings", "x.y", 0))
        assertEquals(ShelfMath.Shelf.Other, ShelfMath.shelfOf("Zxq", "com.zxq.thing", -1))
        // A short key word only counts as a whole word: "pay" is not in "Spaybox"... but "Pay" is.
        assertEquals(ShelfMath.Shelf.Money, ShelfMath.shelfOf("Samsung Pay", "com.samsung.android.spay", -1))
    }

    @Test fun shelvesComeInAUsefulOrderWithEverythingElseLast() {
        val now = 100L * 86_400_000L
        val list = apps + HomeApp("com.new.thing", "Zxq", installedAt = now - 86_400_000L)
        val rows = ShelfMath.rows(list, listOf(apps[0]), now, { -1 })
        assertEquals("Favourites", rows[0].title)
        assertEquals("New", rows[1].title)
        assertEquals(listOf("Zxq"), rows[1].apps.map { it.label })
        assertEquals("Everything else", rows.last().title)
        // Every app is on exactly one category shelf.
        val shelved = rows.filter { it.shelf != null }.flatMap { it.apps }
        assertEquals(list.size, shelved.size)
        assertEquals(list.map { it.pkg }.toSet(), shelved.map { it.pkg }.toSet())
        val sizes = rows.filter { it.shelf != null && it.shelf != ShelfMath.Shelf.Other }.map { it.apps.size }
        assertEquals(sizes.sortedDescending(), sizes)
    }

    @Test fun aLongShelfEndsInAMoreBubble() {
        assertEquals(apps to 0, ShelfMath.cut(apps, 8))
        val (shown, more) = ShelfMath.cut(apps, 5)
        assertEquals(4, shown.size); assertEquals(4, more)
    }

    // ---- Pinch for styles

    @Test fun onlyAClearPinchInOpensTheStyles() {
        assertTrue(PinchMath.opens(0.6f))
        assertFalse(PinchMath.opens(0.9f))
        assertFalse(PinchMath.opens(1.4f))
        assertFalse(PinchMath.opens(0f))
    }
}

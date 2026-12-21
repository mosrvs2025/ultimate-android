package app.ultimate.launcher

import app.ultimate.context.Prediction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moving and resizing the home screen: what a drag comes to, and that it survives being saved. */
class HomeArrangeTest {
    private val boxes = mapOf(HomePart.Clock to PartBox(0f, 120f), HomePart.Cards to PartBox(144f, 100f), HomePart.Apps to PartBox(244f, 300f))
    private val plain = HomeArrange()

    @Test fun comesBackAsItWasSaved() {
        val a = HomeArrange(listOf(HomePart.Cards, HomePart.Clock, HomePart.Apps)).with(HomePart.Clock, HomeSpot(1f, 40, 1.5f)).with(HomePart.Apps, HomeSpot(null, 12, 0.8f))
        assertEquals(a, HomeArrange.decode(a.encode()))
        assertEquals(plain, HomeArrange.decode(plain.encode()))
    }

    @Test fun oddTextNeverLosesAPart() {
        for (t in listOf("", "Clock", "Nope:1:2:3;Apps:x:y:z", "Clock:9999:-5:900;Clock:0:0:100", ";;;")) {
            val a = HomeArrange.decode(t)
            assertEquals(t, HomePart.entries.toSet(), a.order.toSet()); assertEquals(t, 3, a.order.size)
            HomePart.entries.forEach { p -> a.spot(p).let { assertTrue(it.scale in HomeArrange.MIN_SCALE..p.maxScale && it.gap >= 0 && (it.x ?: 0f) in 0f..1f) } }
        }
    }

    @Test fun aSmallDropStaysWhereItWasPutAndPushesTheRestDown() {
        val a = ArrangeMath.drop(plain, boxes, HomePart.Cards, 40f, free = 100f)
        assertEquals(plain.order, a.order); assertEquals(40, a.spot(HomePart.Cards).gap)
        // Back up again: what is below keeps its place, by getting the room that was given up.
        val b = ArrangeMath.drop(a, boxes, HomePart.Cards, -30f, free = 60f)
        assertEquals(10, b.spot(HomePart.Cards).gap); assertEquals(30, b.spot(HomePart.Apps).gap)
    }

    @Test fun neverPushesTheAppsOffTheScreen() {
        assertEquals(25, ArrangeMath.drop(plain, boxes, HomePart.Cards, 60f, free = 25f).spot(HomePart.Cards).gap)
        assertEquals(0, ArrangeMath.drop(plain, boxes, HomePart.Clock, -80f, free = 25f).spot(HomePart.Clock).gap)
    }

    @Test fun pastTheMiddleOfANeighbourTheySwap() {
        assertEquals(listOf(HomePart.Cards, HomePart.Clock, HomePart.Apps), ArrangeMath.drop(plain, boxes, HomePart.Clock, 150f, 100f).order)
        assertEquals(listOf(HomePart.Cards, HomePart.Apps, HomePart.Clock), ArrangeMath.drop(plain, boxes, HomePart.Clock, 500f, 100f).order)
        assertEquals("not where parts can't change places", plain.order, ArrangeMath.drop(plain, boxes, HomePart.Clock, 500f, 100f, swaps = false).order)
        // No cards on screen: they keep their turn for when there are some.
        val two = boxes - HomePart.Cards
        assertEquals(listOf(HomePart.Apps, HomePart.Cards, HomePart.Clock), ArrangeMath.drop(plain, two, HomePart.Clock, 500f, 100f).order)
    }

    @Test fun sidewaysClicksIntoTheMiddleAndTheEdges() {
        assertEquals(0.5f, ArrangeMath.slide(0f, 96f, 200f), 0f)
        assertEquals(1f, ArrangeMath.slide(0.5f, 500f, 200f), 0f)
        assertEquals(0.25f, ArrangeMath.slide(0f, 50f, 200f), 0.001f)
        assertEquals("nowhere to go", 0f, ArrangeMath.slide(0f, 50f, 3f), 0f)
    }

    @Test fun pullingTheCornerResizesWithinReason() {
        assertEquals(1.25f, ArrangeMath.size(HomePart.Clock, 1f, 200f, 100f, 50f, 25f, 500f), 0.001f)
        assertEquals(HomePart.Clock.maxScale, ArrangeMath.size(HomePart.Clock, 1f, 200f, 100f, 900f, 900f, 5_000f), 0f)
        assertEquals(HomeArrange.MIN_SCALE, ArrangeMath.size(HomePart.Clock, 1f, 200f, 100f, -190f, -90f, 500f), 0f)
        assertEquals("no more than there is room for", 1.1f, ArrangeMath.size(HomePart.Clock, 1f, 200f, 100f, 200f, 100f, 10f), 0.001f)
        assertEquals("back to its own size", 1f, ArrangeMath.size(HomePart.Clock, 1.2f, 240f, 120f, -36f, -18f, 500f), 0f)
    }

    @Test fun anAppAlreadyOnHomeIsNotOfferedAgain() {
        val c = NowContext(null, false, false, null, listOf(Prediction("yt", 0.6, listOf("now")), Prediction("maps", 0.4, listOf("now"))), setOf("yt", "maps"), false)
        assertEquals(listOf("Maps"), NowSuggest.suggest(c, { if (it == "yt") "YouTube" else "Maps" }, setOf("yt")).map { it.label })
    }

    @Test fun aSwipeUpDoesNothingUntilYouChooseSomething() = assertEquals(GestureAction.None, LauncherSettings().swipeUp)
}

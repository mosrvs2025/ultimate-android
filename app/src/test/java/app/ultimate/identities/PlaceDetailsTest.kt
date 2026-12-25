package app.ultimate.identities

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlaceDetailsTest {
    private fun nets(who: String, n: Int = 8) = (1..n).associate { "w:$who$it" to -40 - it * 4 }
    private fun frame(who: String, at: Long = 1) = SignalFrame(at, motion = MotionFeatures(regime = MotionRegime.Still), radio = RadioSnapshot(wifiScanHashes = nets(who)))
    private fun place(id: String, who: String, label: String, named: Boolean = true, n: Int = 4) = LearnedPlace(id, IdentityKind.Custom, label, named, n, wifiCentroid = nets(who).mapValues { it.value.toDouble() }, wifiExemplars = listOf(nets(who)), hourHistogram = List(24) { if (it == 9) n else 0 }, weekdayCount = n, createdAtMs = 5, lastSeenMs = 50)
    private fun data(vararg p: LearnedPlace) = IdentityStorageData(places = p.toList())
    private fun heard(name: String, dbm: Int = -50, kind: RadioKind = RadioKind.Wifi) = Heard(kind, "k$name", name, dbm)

    @Test fun `confirming a place from somewhere else teaches it nothing wrong`() {
        val d = data(place("a", "home", "Home"), place("c", "shop", "Unlabelled place 1", named = false))
        val away = PlaceLearner.confirm(d, "c", frame("home"), 100)
        assertTrue(away.places[1].confirmed); assertEquals(d.places[1].wifiCentroid, away.places[1].wifiCentroid); assertEquals(d.places[1].sampleCount, away.places[1].sampleCount); assertTrue(away.examples.isEmpty())
        val there = PlaceLearner.confirm(d, "c", frame("shop"), 100); assertEquals(5, there.places[1].sampleCount); assertEquals(1, there.examples.size)
    }
    @Test fun `two that are one place become one, and nothing is lost`() {
        val d = data(place("a", "home", "Home", n = 6), place("c", "yard", "Unlabelled place 1", named = false, n = 2)); val j = PlaceLearner.join(d, "c", "a", 100)
        val one = j.places.single(); assertEquals("Home", one.label); assertEquals("a", one.id); assertEquals(8, one.sampleCount); assertEquals(8, one.hourHistogram[9]); assertEquals(16, one.wifiCentroid.size)
        assertTrue(PlaceLearner.bestWifiSimilarity(nets("yard"), one) > 0.55); assertTrue(PlaceLearner.bestWifiSimilarity(nets("home"), one) > 0.55)
        assertSame(d, PlaceLearner.join(d, "a", "a", 1)); assertSame(d, PlaceLearner.join(d, "gone", "a", 1))
    }
    @Test fun `no two places get the same number`() {
        val d = data(place("x", "x", "Unlabelled place 40", named = false)); val unknown = IdentityDecision(IdentityId.UNKNOWN, 0.0, "", emptyList(), emptyList(), true)
        assertEquals("Unlabelled place 41", PlaceLearner.observe(d, unknown, frame("new"), 100).places.last().label)
    }
    @Test fun `naming a place does not say you were just there`() { assertEquals(50, PlaceLearner.rename(data(place("a", "x", "X")), "a", "Gym", 900).places.single().lastSeenMs) }
    @Test fun `where it is and what was heard survive being saved, and old files still open`() {
        val b = Blueprints.merge(null, "a", "Home", listOf(heard("Net")), 10, Spot(1.5, -2.25, 12, 9)); assertEquals(listOf(b), Blueprints.decode(Blueprints.encode(listOf(b))))
        assertNull(Blueprints.decode(Blueprints.encode(listOf(b.copy(spot = null)))).single().spot)
        assertTrue(IdentityStoreCodec.decode(IdentityStoreCodec.encode(IdentityStorageData(config = IdentityConfig(keepDetails = true)))).data.config.keepDetails); assertFalse(IdentityConfig.DEFAULT.keepDetails)
    }
    @Test fun `the sharper spot is kept`() { val near = Spot(1.0, 1.0, 10, 1); val far = Spot(2.0, 2.0, 90, 2); assertEquals(near, Blueprints.better(near, far)); assertEquals(near, Blueprints.better(far, near)); assertEquals(far, Blueprints.better(null, far)); assertNull(Blueprints.better(null, null)) }
    @Test fun `it looks closer soon at first and rarely later`() {
        val m = 60_000L; var b = Blueprints.merge(null, "a", "A", listOf(heard("N")), 0, Spot(1.0, 1.0, 5, 0)); assertTrue(Blueprints.wanted(null, 0)); assertFalse(Blueprints.wanted(b, 10 * m)); assertTrue(Blueprints.wanted(b, 25 * m))
        repeat(3) { b = Blueprints.merge(b, "a", "A", listOf(heard("N")), 0) }; assertFalse(Blueprints.wanted(b, 25 * m)); assertTrue(Blueprints.wanted(b, 361 * m))
    }
    @Test fun `blueprints of one place add up`() {
        val a = Blueprints.merge(null, "c", "x", listOf(heard("One"), heard("Two")), 10); val b = Blueprints.merge(null, "a", "Home", listOf(heard("Two")), 20); val j = Blueprints.join(a, b, "a", "Home")!!
        assertEquals(2, j.scans); assertEquals(setOf("One", "Two"), j.marks.map { it.name }.toSet()); assertEquals(2, j.marks.first { it.name == "Two" }.seen); assertEquals("Home", Blueprints.join(a, null, "a", "Home")!!.label); assertNull(Blueprints.join(null, null, "a", "b"))
    }
    @Test fun `places are described only by what was noticed`() {
        val p = place("c", "x", "Unlabelled place 7", named = false); assertEquals("Unnamed place 7", PlaceWords.title(p, null))
        val b = Blueprints.merge(null, "c", "x", listOf(heard("Corner Cafe", -44), heard("Hidden network", -30), heard("Tower", -20, RadioKind.Tower)), 1); assertEquals("Near \u201cCorner Cafe\u201d", PlaceWords.title(p, b)); assertEquals("Home", PlaceWords.title(p.copy(label = "Home"), b))
        assertNull(PlaceWords.usual(List(24) { 1 })); assertNull(PlaceWords.usual(List(24) { if (it == 3) 2 else 0 })); assertEquals("mostly 22:00\u201301:00", PlaceWords.usual(List(24) { if (it in listOf(22, 23, 0)) 5 else 0 }))
        assertNull(PlaceWords.light(null)); assertNull(PlaceWords.days(2, 0)); assertEquals("only on weekdays so far", PlaceWords.days(9, 0))
        assertTrue(PlaceWords.heard(p, null).all { !it.named }); assertEquals(8, PlaceWords.heard(p, null).size)
    }
    @Test fun `the usual day only speaks of places you named`() { assertEquals(listOf("Home"), listOf(place("a", "h", "Home"), place("b", "x", "Unlabelled place 3", named = false)).usual().map { it.name })
        assertEquals("Often Home", UsualDayWords.title(listOf("Home" to 0.5f, "Gym" to 0.4f, "Shop" to 0.05f))); assertEquals("Sometimes Gym", UsualDayWords.more(listOf("Home" to 0.5f, "Gym" to 0.4f, "Shop" to 0.05f))) }
}

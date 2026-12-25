package app.ultimate.identities

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RadioScanTest {
    private fun wifi(k: String, dbm: Int = -50) = Heard(RadioKind.Wifi, "w:$k", "Net $k", dbm)
    private fun blue(k: String, named: Boolean = true) = Heard(RadioKind.Bluetooth, "b:$k", if (named) "Dev $k" else "Unnamed device", -60, named = named)

    @Test fun strongerIsNearerForEveryKindAndStaysOnTheDial() {
        RadioKind.entries.forEach { k -> assertTrue(Nearness.of(k, -60) > Nearness.of(k, -90)); assertEquals(0f, Nearness.of(k, -150), 0f); assertEquals(1f, Nearness.of(k, -10), 0f) }
        listOf("", "a", "w:0123456789abcdef", "zzzzzz").forEach { val s = Nearness.spot(it); assertTrue("$it at $s", s >= 0f && s < 360f); assertEquals(s, Nearness.spot(it), 0f) }
    }

    @Test fun aBlueprintKeepsWhatBelongsAndLetsPassersByGo() {
        var b = Blueprints.merge(null, "work", "Work", listOf(wifi("a"), wifi("b"), blue("visitor"), blue("x", named = false)), 1_000)
        assertEquals("nameless devices are never kept", setOf("w:a", "w:b", "b:visitor"), b.marks.map { it.key }.toSet())
        repeat(7) { b = Blueprints.merge(b, "work", "Work", listOf(wifi("a"), wifi("b")), 2_000L + it) }
        assertEquals(setOf("w:a", "w:b"), b.marks.map { it.key }.toSet()); assertEquals(8, b.scans); assertEquals(1_000L, b.firstMs); assertEquals(2_006L, b.lastMs)
    }

    @Test fun aScanSaysWhatIsNewWhatIsMissingAndHowMuchItLooksLikeThePlace() {
        val b = Blueprints.merge(null, "h", "Home", listOf(wifi("a"), wifi("b"), blue("tv")), 1)
        val same = Blueprints.compare(b, listOf(wifi("a"), wifi("b"), blue("tv"))); assertEquals(1f, same.match!!, 0.001f); assertTrue(same.new.isEmpty() && same.missing.isEmpty())
        val c = Blueprints.compare(b, listOf(wifi("a"), wifi("c"), blue("y", named = false)))
        assertEquals(0.5f, c.match!!, 0.01f); assertEquals("a nameless device isn't news", setOf("w:c"), c.new); assertEquals(listOf("Net b", "Dev tv"), c.missing.map { it.name })
        assertNull("only passing devices say nothing about a place", Blueprints.compare(Blueprints.merge(null, "h", "Home", listOf(blue("tv")), 1), listOf(wifi("a"))).match)
    }

    @Test fun itListensAgainOnlyWhenAskedToSureAndNotTooOften() {
        val b = Blueprints.merge(null, "h", "Home", listOf(wifi("a")), 0)
        assertTrue(Blueprints.due(b, 0.9, Blueprints.REFRESH_MS)); assertFalse(Blueprints.due(b, 0.4, Blueprints.REFRESH_MS)); assertFalse(Blueprints.due(b, 0.9, Blueprints.REFRESH_MS - 1))
        assertFalse(Blueprints.due(b.copy(fresh = false), 0.9, Long.MAX_VALUE)); assertFalse("nothing saved, nothing listened for", Blueprints.due(null, 1.0, Long.MAX_VALUE))
    }

    @Test fun aScanFromSomewhereElseNeverChangesABlueprint() {
        val b = Blueprints.merge(null, "h", "Home", listOf(wifi("a"), wifi("b")), 0)
        assertTrue(Blueprints.sameSpot(b, listOf(wifi("a"), wifi("z")))); assertFalse(Blueprints.sameSpot(b, listOf(wifi("y"), wifi("z")))); assertFalse(Blueprints.sameSpot(b, emptyList()))
    }

    @Test fun blueprintsSurviveSavingAndHoldNoAddresses() {
        val h = RadioHasher("0123456789abcdef0123"); val key = h.hashWifiBssid("a4:11:22:33:44:55")!!
        val b = Blueprints.merge(null, "h", "Home", listOf(Heard(RadioKind.Wifi, key, "My net", -50), Heard(RadioKind.Tower, h.hashTower("4G:1300/22")!!, "4G", -95)), 5).copy(fresh = false)
        val text = Blueprints.encode(listOf(b)); assertEquals(listOf(b), Blueprints.decode(text)); assertFalse(text.contains("a4:11")); assertFalse(text.contains("1300/22"))
        assertTrue(b.marks.all { RadioHasher.looksHashed(it.key) })
    }
}

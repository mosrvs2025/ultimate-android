package app.ultimate.launcher

import app.ultimate.mesh.MeshDevices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBoardTest {
    private val devices = BoardItem.Card(HomeCard.Devices)
    private val battery = BoardItem.Card(HomeCard.Battery)
    private val clock = BoardItem.Widget(12, 180)

    @Test fun storesAndReadsBackWidgetsAndCardsInOrder() {
        val items = listOf(devices, clock, battery)
        assertEquals("c:Devices,w:12:180,c:Battery", HomeBoard.encode(items))
        assertEquals(items, HomeBoard.decode(HomeBoard.encode(items)))
    }

    @Test fun dropsUnreadablePartsRepeatsAndUnknownCards() {
        assertEquals(listOf(devices, BoardItem.Widget(3, HomeBoard.MAX_H)), HomeBoard.decode("c:Devices,x:1,w:abc,c:Gone,c:Devices,w:3:9999"))
        assertEquals(emptyList<BoardItem>(), HomeBoard.decode(null))
        assertEquals(emptyList<BoardItem>(), HomeBoard.decode(""))
        assertEquals(listOf(BoardItem.Widget(5, 160)), HomeBoard.decode("w:5"))
    }

    @Test fun firstTodayPageKeepsWhatWasAlreadySetUp() {
        val placed = listOf(PlacedWidget(12, 180), PlacedWidget(14, 96))
        // Devices first where the mesh exists, then the cards that were on, then the widgets that sat above the apps.
        assertEquals(listOf(devices, BoardItem.Card(HomeCard.Activity), battery, clock, BoardItem.Widget(14, 96)),
            HomeBoard.initial(placed, setOf(HomeCard.Battery, HomeCard.Activity), mesh = true))
        // Without the mesh (plain Ultimate) there is no Devices card, even if it was somehow switched on.
        assertEquals(listOf(battery), HomeBoard.initial(emptyList(), setOf(HomeCard.Devices), mesh = false))
        // Nothing set up at all: one useful card rather than an empty page.
        assertEquals(listOf(battery), HomeBoard.initial(emptyList(), emptySet(), mesh = false))
    }

    @Test fun addingMovingResizingAndRemoving() {
        var b = listOf(devices, clock)
        b = HomeBoard.add(b, battery)
        assertEquals(listOf(devices, clock, battery), b)
        assertEquals(b, HomeBoard.add(b.dropLast(1), battery))
        b = HomeBoard.move(b, battery.key, -1)
        assertEquals(listOf(devices, battery, clock), b)
        assertEquals(b, HomeBoard.move(b, devices.key, -1))   // already first
        assertEquals(b, HomeBoard.move(b, "nothing", 1))
        b = HomeBoard.resize(b, 12, 400)
        assertEquals(HomeBoard.MAX_H, (b.last() as BoardItem.Widget).heightDp)
        b = HomeBoard.resize(b, 12, -1000)
        assertEquals(HomeBoard.MIN_H, (b.last() as BoardItem.Widget).heightDp)
        b = HomeBoard.remove(b, devices.key)
        assertEquals(setOf(HomeCard.Battery), HomeBoard.cards(b))
    }

    @Test fun addableCardsSkipThoseAlreadyThereAndDevicesWithoutMesh() {
        val b = listOf(devices, battery)
        assertEquals(listOf(HomeCard.Activity, HomeCard.Heart, HomeCard.Cameras, HomeCard.You, HomeCard.Schedule), HomeBoard.addableCards(b, mesh = true))
        assertFalse(HomeCard.Devices in HomeBoard.addableCards(emptyList(), mesh = false))
        assertTrue(HomeCard.Devices in HomeBoard.addableCards(emptyList(), mesh = true))
        assertFalse(HomeCard.Devices in HomeCards.offered(mesh = false))
        assertEquals("mesh" to null, HomeCards.target(HomeCard.Devices))
    }

    @Test fun deviceLineSaysWhatTheCameraBatteryAndDistanceAre() {
        assertEquals("Out of reach", MeshDevices.line(false, true, true, 0.5, 2.0, null))
        assertEquals("Live · 75% · 2.1 m", MeshDevices.line(true, true, true, 0.75, 2.14, "Near"))
        assertEquals("Camera on · 40%", MeshDevices.line(true, true, false, 40.0, null, null))
        assertEquals("Connected · Near", MeshDevices.line(true, false, false, null, null, "Near"))
        assertEquals("Connected · 100%", MeshDevices.line(true, false, false, 1.0, null, null))
    }

    @Test fun hubSourceRoundTripsAndCardListsOnlineFirst() {
        assertEquals("abc", MeshDevices.hubOf(MeshDevices.hubSource("abc")))
        assertNull(MeshDevices.hubOf("camera")); assertNull(MeshDevices.hubOf("hub:")); assertNull(MeshDevices.hubOf(null))
        fun d(id: String, name: String, on: Boolean) = MeshDevices.Device(id, name, on, "", false, false, false, false)
        val l = listOf(d("1", "watch", false), d("2", "Tablet", true), d("3", "fold", true), d("4", "Quest", false), d("5", "Z", true))
        assertEquals(listOf("3", "2", "5", "4"), MeshDevices.forCard(l).map { it.id })
    }
}

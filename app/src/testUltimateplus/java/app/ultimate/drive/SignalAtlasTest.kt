package app.ultimate.drive

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SignalAtlasTest {
    private fun sample(id: String, t: Long, strength: Int, x: Int? = null): JSONObject {
        val row = JSONObject().put("id",id).put("at",t).put("kind","Bluetooth LE").put("dbm",strength)
        if (x != null) row.put("latE3",x).put("lonE3",-119000)
        return row
    }

    @Test fun replayGroupsWithoutInventingPositions() {
        val a = Atlas()
        a.read(JSONArray().put(sample("BLE 1",1,-78)).put(sample("BLE 2",2,-50)))
        assertTrue(a.entries.getValue("BLE 2").cells.isEmpty())
        a.read(JSONArray().put(sample("BLE 1",3,-62,34001)).put(sample("BLE 1",4,-80,34001))
            .put(sample("BLE 1",5,-90,34002)))
        val s = a.entries.getValue("BLE 1")
        assertEquals(2,a.entries.size)
        assertEquals(1L,s.first)
        assertEquals(5L,s.last)
        assertEquals(-62,s.peak)
        assertEquals(4,s.samples)
        assertEquals(listOf(Cell(34001,-119000),Cell(34002,-119000)),s.cells)
    }

    @Test fun saysWhatWasHeardInWords() {
        val here = Cell(1,1); val there = Cell(2,1); val far = Cell(3,1)
        val all = listOf(Signal("BLE 1","Bluetooth LE",1,1,-50,1,listOf(here,there,far)),Signal("BLE 2","Bluetooth LE",1,1,-93,1,listOf(here)),Signal("Wi-Fi 3","5 GHz",1,1,-70,2,emptyList()))
        assertEquals("2 Bluetooth devices and 1 Wi-Fi network around you",SignalWords.headline(all))
        assertEquals("One was right beside you. One came along with you to 3 or more places. It may be yours, or in the car.",SignalWords.meaning(all))
        assertEquals("Nothing heard yet",SignalWords.headline(emptyList()))
        assertEquals("Bluetooth device 2",SignalWords.name(all[1])); assertEquals("faint, far away",SignalWords.near(-93))
        assertFalse(SignalWords.status("BLE scanning · No recent Wi-Fi").contains("BLE"))
        assertTrue(SceneSteps.of(true,false).startsWith("Now on the watch"))
    }

    @Test fun displayMemoryIsBounded() {
        val a = Atlas()
        repeat(80) { a.read(JSONArray().put(sample("BLE 1",it.toLong(),-55,it))) }
        assertEquals(64,a.entries.getValue("BLE 1").cells.size)
    }
}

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

    @Test fun displayMemoryIsBounded() {
        val a = Atlas()
        repeat(80) { a.read(JSONArray().put(sample("BLE 1",it.toLong(),-55,it))) }
        assertEquals(64,a.entries.getValue("BLE 1").cells.size)
    }
}

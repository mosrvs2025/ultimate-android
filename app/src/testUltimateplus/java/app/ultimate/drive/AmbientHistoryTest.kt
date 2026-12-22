package app.ultimate.drive

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AmbientHistoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun keepPreservesCiphertextAndNeverOverwritesHistory() {
        val dir = folder.root
        val active = File(dir,"ambient-v1.enc")
        assertNull(SessionFiles.keep(active))
        active.writeText("encrypted-1")
        val first = checkNotNull(SessionFiles.keep(active))
        assertFalse(active.exists())
        assertNull(SessionFiles.keep(first))
        active.writeText("encrypted-2")
        val second = checkNotNull(SessionFiles.keep(active))
        assertEquals("encrypted-1",first.readText())
        assertEquals("encrypted-2",second.readText())
        File(dir,"unrelated.enc").writeText("other")
        assertEquals(setOf(first,second),SessionFiles.list(dir).toSet())
        assertTrue(first.delete())
        assertEquals(listOf(second),SessionFiles.list(dir))
    }

    private fun window(event: String) = JSONObject().put("windowMs",5000L).put("utcMs",15000L)
        .put("events",JSONArray().put(event)).put("activity","Possible walk")
        .put("accelStdMps2",0.9).put("stops",3).put("repeatStops",1)

    @Test fun replayKeepsFullHistoryAndSkipsUnknownMotionTime() {
        val reader = SessionReader()
        repeat(101) { reader.accept(window("event $it")) }
        val tail = window("last")
        tail.remove("accelStdMps2")
        reader.accept(tail)
        val result = reader.finish(true)
        assertEquals(10000L,result.firstMs)
        assertEquals(510L,result.state.seconds)
        assertEquals(3,result.state.stops)
        assertEquals(1,result.state.repeats)
        assertEquals(102,result.state.history.size)
        assertTrue(result.state.history.first().endsWith("last"))
        assertTrue(result.state.history.last().endsWith("event 0"))
        assertEquals("Possible walk %d:%02d".format(8,25),result.activities)
        assertTrue(result.incomplete)
    }
}

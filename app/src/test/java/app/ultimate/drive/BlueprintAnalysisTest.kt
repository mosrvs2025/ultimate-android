package app.ultimate.drive

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class BlueprintAnalysisTest {
    private fun reading(time: Long,name: String,x: Double) = JSONObject()
        .put("eventNs",time).put("source","android.sensor.$name").put("values",JSONArray().put(x).put(0).put(0))

    @Test fun delayedEventsAndGravityDoNotChangeMotionFinding() {
        val a=BlueprintAnalysis(100,100,500)
        a.read(reading(99,"linear_acceleration",42.0))
        a.read(reading(500,"accelerometer",14.0))
        a.read(reading(350,"linear_acceleration",1.5))
        a.read(reading(100,"linear_acceleration",0.1))
        assertEquals(1,a.excluded)
        assertEquals(350L,a.tracks.getValue("Movement").peak)
        assertEquals(1.5f,a.tracks.getValue("Movement").max,0f)
        assertEquals(14f,a.tracks.getValue("Acceleration with gravity").max,0f)
        assertTrue(a.highlights().first().contains("a quick jolt"))
    }

    @Test fun unknownPeerChannelsAreCountedWithoutInventingUnits() {
        val a=BlueprintAnalysis(0,0,100)
        a.read(JSONObject().put("eventNs",1).put("source","mesh.phone.1.unknown"))
        a.read(JSONObject().put("eventNs",2).put("source","mesh.watch.2.Motion").put("values",JSONArray().put(10)))
        assertEquals(2,a.linked)
        assertEquals(listOf("watch 2 Motion"),a.tracks.keys.toList())
    }

    @Test fun snapshotRetainsNegativeOffsetsAndHandlesGaps() {
        val a=BlueprintAnalysis(4_000_000_000L,0,5_000_000_000L)
        a.read(reading(1_000_000_000L,"light",55.0))
        assertEquals(-3.0,a.seconds(a.tracks.getValue("Light").peak),0.0)
        assertTrue(a.tracks.getValue("Light").bins.last().isNaN())
        assertEquals(2_500_000_000L,a.time(.5f))
    }

    @Test fun sustainedEnergyBeatsIsolatedSpikeAndIgnoresPartialTail() {
        val track=BlueprintTrack(0,1_000_000_000L,"dBFS")
        val meter=BlueprintLevel(44100,1,0L,track)
        repeat(2205) { meter.sample(if(it==0) 32767 else 0) }
        repeat(2205) { meter.sample(16384) }
        repeat(20) { meter.sample(32767) }
        assertEquals(50_000_000L,track.peak)
        assertEquals(-6.02f,track.max,.01f)
    }

    /** A phone held still in a car was told it had gone up two floors: a passing wobble isn't a climb. */
    @Test fun onlyALastingPressureChangeIsAClimb() {
        fun said(at: (Int) -> Double): String {
            val a=BlueprintAnalysis(0,0,30_000_000_000L)
            for (i in 0 until 300) a.read(reading(i*100_000_000L,"pressure",at(i)))
            return a.highlights().single { it.startsWith("Air pressure") }
        }
        assertTrue(said { if (it in 100..110) 1004.73 else 1004.0 }.contains("same height"))
        assertTrue(said { 1004.0+0.35*kotlin.math.sin(it/6.0) }.contains("same height"))
        assertTrue(said { 1004.0-0.72*(it/300.0) }.let { it.contains("fell") && it.contains(" up ") })
    }

    @Test fun findingsSayWhatTheReadingsMean() {
        val a=BlueprintAnalysis(5_000_000_000L,0,10_000_000_000L)
        a.read(reading(1_000_000_000L,"light",560.0))
        a.read(reading(9_000_000_000L,"light",59.0))
        a.read(reading(2_000_000_000L,"pressure",1002.10))
        a.read(reading(8_000_000_000L,"pressure",1002.14))
        val h=a.highlights()
        assertTrue(h.toString(), h.any { it.startsWith("Light went from bright indoors to dim") })
        assertTrue(h.toString(), h.any { it.startsWith("Air pressure held steady") })
        assertEquals("Orientation (with compass)", a.friendly("android.sensor.rotation_vector"))
        assertEquals("Bluetooth signals", a.friendly("ble"))
    }
}

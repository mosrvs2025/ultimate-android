package app.ultimate.drive

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class BlindRunTest {
    private val run=BlindRun(1000000L,listOf("Circle","Vertical line","Zigzag"))
    @Test fun balancedAndScored() {
        run.choices.forEach { label -> assertEquals(2,run.prompts.count { it==label }) }
        val key=run.prompts.joinToString("") { (run.choices.indexOf(it)+1).toString() }
        assertEquals(6,run.score(key))
        assertEquals(2,run.score("111111"))
        assertNull(run.score("1234"))
        assertEquals(0,run.trial(1999))
        assertEquals(1,run.trial(2000))
        assertEquals(0,run.trial(8000))
        assertEquals(6,run.trial(47999))
        assertEquals(0,run.trial(48000))
    }
    @Test fun exportsOnlySelectedNumericChannels() {
        val row=JSONObject().put("values",JSONArray().put(9.8)).put("name","private").put("roundTripMs",42)
        listOf("location","audio_peak","marker","wifi_cache","mesh.watch.2.Motion","android.sensor.accelerometer").forEach {
            run.accept(it,run.start+3000000000L,row)
        }
        assertEquals(2,run.samples)
        val bytes=ByteArrayOutputStream()
        run.write(bytes)
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            assertEquals("samples.csv",zip.nextEntry.name)
            val data=String(zip.readBytes())
            assertTrue(data.contains("mesh.watch.2.Motion"))
            assertFalse(data.contains("private"))
            assertFalse(data.contains("Circle"))
            assertEquals("experiment.txt",zip.nextEntry.name)
            val instructions=String(zip.readBytes())
            assertFalse(instructions.contains(run.prompts.joinToString("")))
            assertNull(zip.nextEntry)
        }
    }
}

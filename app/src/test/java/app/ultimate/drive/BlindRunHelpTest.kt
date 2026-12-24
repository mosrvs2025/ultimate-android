package app.ultimate.drive

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** After an air drawing test, it says when the phone never moved or the watch went quiet. */
class BlindRunHelpTest {
    private fun run(turn: Double, watchUntilMs: Long): BlindRun {
        val r = BlindRun(0, listOf("Circle", "Vertical line", "Zigzag"))
        for (ms in 0L until 48_000L step 50) {
            r.accept("android.sensor.gyroscope", ms * 1_000_000, JSONObject().put("values", JSONArray(listOf(turn, 0.0, 0.0))))
            if (ms < watchUntilMs && ms % 500 == 0L) r.accept("mesh.watch.1.Motion", ms * 1_000_000, JSONObject().put("values", JSONArray(listOf(9.8))))
        }
        return r
    }
    @Test fun aPhoneOnTheTableIsNoticed() { assertTrue(run(0.03, 0).lay); assertFalse(run(1.2, 0).lay) }
    @Test fun aWatchThatStopsIsNoticed() {
        assertTrue(run(1.0, 18_400).dropped()!!.contains("trial 3")); assertNull(run(1.0, 48_000).dropped()); assertNull(run(1.0, 0).dropped())
    }
}

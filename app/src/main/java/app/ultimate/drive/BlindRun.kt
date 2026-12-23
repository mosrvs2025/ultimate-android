package app.ultimate.drive

import org.json.JSONObject
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class BlindRun(val start: Long, val choices: List<String>) {
    val prompts = (choices + choices).shuffled()
    private val rows = StringBuilder("trial,ms,source,x,y,z,arrival_ms,rtt_ms,age_ms\n")
    val counts = linkedMapOf<String,Int>()
    val motion = MotionTrials()
    fun labels() = prompts.map { choices.indexOf(it)+1 }
    private val coverage = IntArray(6)
    var samples = 0
        private set
    val complete get() = coverage.all { it>=10 }
    private val seen = mutableMapOf<String,IntArray>()
    private var turning = 0.0
    private var turns = 0
    /** The phone lay still the whole time, on a table or a stand. */
    val lay get() = turns>=60 && turning/turns<0.15
    /** Says so when a linked device went quiet part of the way through. */
    fun dropped(): String? {
        val gone=seen.filterKeys { it.startsWith("mesh.watch.") }.mapNotNull { (_,n) -> (n.indexOfLast { it>0 }+1).takeIf { it in 1..5 } }.maxOrNull() ?: return null
        return "Your watch stopped answering in trial $gone of 6. Keep its Blueprint screen open and lit."
    }
    fun trial(ms: Long): Int {
        if (ms !in 0L until 48000L || ms%8000<2000) return 0
        return (ms/8000).toInt()+1
    }
    fun accept(source: String, ns: Long, data: JSONObject) {
        if (ns<start || samples>=30000 || !allowed.matches(source)) return
        val ms=(ns-start)/1000000
        val n=trial(ms)
        if (n==0) return
        val values=data.optJSONArray("values") ?: return
        val value=values.optDouble(0)
        if (!value.isFinite()) return
        for (axis in 0 until minOf(3,values.length())) motion.add(source,n,ms,axis,values.optDouble(axis))
        val arrival=(data.optLong("arrivalNs",ns)-start)/1000000
        rows.append(n).append(',').append(ms).append(',').append(source).append(',').append(value)
        for (i in 1..2) {
            rows.append(',')
            if (i<values.length()) values.optDouble(i).takeIf { it.isFinite() }?.let { rows.append(it) }
        }
        rows.append(',').append(arrival)
        for (key in listOf("roundTripMs","ageAtSourceMs")) {
            rows.append(',')
            if (data.has(key)) rows.append(data.optLong(key))
        }
        rows.append('\n')
        counts[source]=(counts[source] ?: 0)+1
        coverage[n-1]++
        seen.getOrPut(source) { IntArray(6) }[n-1]++
        if (source=="android.sensor.gyroscope" && values.length()>=3) {
            val rate=kotlin.math.sqrt((0..2).sumOf { values.optDouble(it)*values.optDouble(it) })
            if (rate.isFinite()) { turning+=rate; turns++ }
        }
        samples++
    }
    fun score(guess: String): Int? {
        if (!guess.matches(Regex("[123]{6}"))) return null
        return prompts.indices.count { prompts[it]==choices[guess[it]-'1'] }
    }
    fun write(out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            fun entry(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
            entry("samples.csv",rows.toString())
            entry("experiment.txt",listOf(
                "Blueprint blind experiment v1. Predict six trial labels in order as six digits.",
                choices.mapIndexed { i,s -> "${i+1} = $s" }.joinToString(", "),
                "Each label occurs twice. Report evidence and uncertainty per trial before seeing the key.",
                "Compare recorder alone against all sources. Do not assume a missing reading means zero.",
                "Each 8 s trial excludes the first 2 s. Times are relative to the run, in ms. Sort by ms.",
                "Recorder uses Android sensor values. Acceleration m/s², gyro rad/s, magnetic field µT, pressure hPa, light lux.",
                "Mesh phone 0 is local Wi-Fi. Other slots are remote magnitudes. Motion m/s², Rotation rad/s, Field µT, WiFi dBm.",
                "Remote time uses poll midpoint minus sample age. RTT and age are estimates. No precise phase sync.",
                "Samples per trial: ${coverage.joinToString()}. Sample limit 30000."
            ).joinToString("\n"))
        }
    }
    companion object {
        private val allowed=Regex("""android[.]sensor[.](accelerometer|linear_acceleration|gyroscope|gravity|magnetic_field|light|pressure)|mesh[.](phone|watch)[.][0-9]+[.](Motion|Rotation|Field|Pressure|Light|WiFi)""")
    }
}

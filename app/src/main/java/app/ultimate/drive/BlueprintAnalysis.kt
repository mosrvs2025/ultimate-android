package app.ultimate.drive

import kotlin.math.log10
import org.json.JSONObject

/** The chart baseline is elapsed realtime, never the row's position in the file. */
internal class BlueprintAnalysis(val origin: Long, val start: Long, val end: Long) {
    val tracks = linkedMapOf<String, BlueprintTrack>()
    val counts = linkedMapOf<String,Int>()
    var excluded = 0
    var linked = 0
    var newestVideoStart: Long? = null
    val span get() = (end-start).coerceAtLeast(1L)
    fun seconds(stamp: Long) = (stamp-origin)/1e9
    fun fraction(stamp: Long) = ((stamp-start).toDouble()/span).coerceIn(0.0,1.0).toFloat()
    fun time(frac: Float) = start+(span*frac.toDouble()).toLong()

    fun read(row: JSONObject) {
        val stamp = row.getLong("eventNs")
        if (stamp !in start..end) { excluded++; return }
        val name = row.getString("source")
        counts[name] = (counts[name] ?: 0)+1
        if (name == "marker" && row.optString("label") == "video_start_callback" && stamp>=origin)
            newestVideoStart=stamp
        val label = (if (name.startsWith("mesh.")) {
            linked++
            SceneFrame.units[name.substringAfterLast('.')]?.let { name.removePrefix("mesh.").replace('.', ' ') to it }
        } else when(name) {
            "ble" -> "Bluetooth" to "dBm"
            "android.sensor.relative_humidity" -> "Humidity" to "%"
            "android.sensor.ambient_temperature" -> "Air temperature" to "°C"
            "android.sensor.proximity" -> "Proximity" to "cm"
            "android.sensor.hinge_angle" -> "Hinge" to "°"
            "audio_peak" -> "Mic peak" to "relative"
            "android.sensor.accelerometer" -> "Acceleration with gravity" to "m/s²"
            "android.sensor.linear_acceleration" -> "Movement" to "m/s²"
            "android.sensor.magnetic_field" -> "Magnetic field" to "µT"
            "android.sensor.light" -> "Light" to "lx"
            "android.sensor.pressure" -> "Pressure" to "hPa"
            "android.sensor.gyroscope" -> "Rotation" to "rad/s"
            else -> null
        }) ?: return
        val values = row.optJSONArray("values")
        val value = when {
            name == "ble" -> row.getDouble("rssiDbm")
            name == "audio_peak" -> row.getDouble("peak")
            values == null -> return
            values.length() >= 3 -> kotlin.math.sqrt((0..2).sumOf { val x = values.getDouble(it); x*x })
            else -> values.getDouble(0)
        }.toFloat()
        if (value.isFinite()) tracks.getOrPut(label.first) { BlueprintTrack(start,end,label.second) }.add(stamp,value)
    }

    fun highlights(): List<String> = buildList {
        val motion = tracks["Movement"]
        if (motion != null) add("Acceleration without gravity peaked at %.2f m/s², %.2f s from the tap.".format(motion.max,seconds(motion.peak)))
        else tracks["Acceleration with gravity"]?.let {
            add("Acceleration reached %.2f m/s² including gravity. A resting phone typically reads about 9.81.".format(it.max))
        }
        tracks["Recorded sound"]?.let {
            add("The loudest 50 ms window began at %.2f s from the tap. This measures the recording level.".format(seconds(it.peak)))
        } ?: tracks["Mic peak"]?.let {
            add("The highest microphone reading arrived at %.2f s. The phone measures relative sound level.".format(seconds(it.peak)))
        }
        tracks["Light"]?.let { add("Light at the phone ranged from %.0f to %.0f lux. A shadow or tilt can change the reading.".format(it.min,it.max)) }
        tracks["Pressure"]?.let { add("Air pressure varied by %.3f hPa.".format(it.max-it.min)) }
        counts["ble"]?.let { add("$it Bluetooth signal samples. One device can produce many samples.") }
        if (linked>0) add("$linked measurements came from linked devices. Their timing is approximate.")
    }
}

/** Non-overlapping windows of decoded signed PCM. Ignore the partial tail. */
internal class BlueprintLevel(rate: Int, channels: Int, private val zero: Long, private val track: BlueprintTrack) {
    private val length = (rate/20)*channels
    private var count = 0
    private var power = 0.0
    private var window = 0L
    fun sample(value: Short) {
        val normalized = value.toDouble()/32768
        power += normalized*normalized
        if (++count == length) {
            val db = 10*log10((power/length).coerceAtLeast(1e-12))
            track.add(zero+window*50_000_000L,db.toFloat())
            window++
            count=0
            power=0.0
        }
    }
}

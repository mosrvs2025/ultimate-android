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

    /** What happened, in plain words: each line says what the reading means, not just its number. */
    fun highlights(): List<String> = buildList {
        val motion = tracks["Movement"]
        if (motion != null) {
            val what = when {
                motion.max < 0.5f -> "a small nudge"
                motion.max < 3f -> "a quick jolt, like picking up or putting down the phone"
                motion.max < 10f -> "a hard knock, or a drop onto something soft"
                else -> "a strong impact"
            }
            add("Biggest movement at %+.1f s: %s (%.2f m/s² without gravity).".format(seconds(motion.peak), what, motion.max))
        } else tracks["Acceleration with gravity"]?.let {
            add("The phone moved by up to %.1f m/s² beyond gravity (a resting phone reads about 9.81).".format((it.max - 9.81f).coerceAtLeast(0f)))
        }
        tracks["Recorded sound"]?.let {
            add("The loudest moment was at %+.1f s. This is the recording's level, not a sound meter.".format(seconds(it.peak)))
        } ?: tracks["Mic peak"]?.let {
            add("The loudest moment was at %+.1f s.".format(seconds(it.peak)))
        }
        tracks["Light"]?.let {
            val from = BlueprintSense.light(it.first.takeIf { v -> v.isFinite() } ?: it.min)
            val to = BlueprintSense.light(it.last.takeIf { v -> v.isFinite() } ?: it.max)
            val low = BlueprintSense.light(it.min); val high = BlueprintSense.light(it.max)
            add(when {
                low.label == high.label -> "Light stayed ${low.label.lowercase()} (%.0f to %.0f lux).".format(it.min, it.max)
                from.label != to.label -> "Light went from ${from.label.lowercase()} to ${to.label.lowercase()} (${from.value} → ${to.value}): the phone was moved, turned or covered."
                else -> "Light dipped or flared between ${low.label.lowercase()} and ${high.label.lowercase()} (%.0f to %.0f lux), then came back: a shadow, a hand, or a turn.".format(it.min, it.max)
            })
        }
        tracks["Pressure"]?.let {
            // Lower pressure is higher up. A small or passing change is a door, a fan or the car's heater, not a climb.
            val change = it.drift(); val m = kotlin.math.abs(change) / 0.12f
            add(when {
                kotlin.math.abs(change) >= 0.30f -> "Air pressure ${if (change < 0) "fell" else "rose"} by %.2f hPa: about %.0f m ${if (change < 0) "up" else "down"} (a floor is about 3 m).".format(kotlin.math.abs(change), m)
                it.max - it.min < 0.15f -> "Air pressure held steady, so the phone stayed at the same height."
                else -> "Air pressure wobbled a little but came back, so the phone stayed at about the same height. Doors, fans and car heaters do that."
            })
        }
        tracks["Magnetic field"]?.let {
            if (it.max > 80f) add("The magnetic field rose to %.0f µT: metal or a magnet came close to the phone.".format(it.max))
        }
        tracks["Bluetooth"]?.let {
            add("Bluetooth signals heard %d times. The strongest was ${BlueprintSense.signalPlace(it.max.toInt())}.".format(counts["ble"] ?: 0))
        }
        if (linked>0) add("$linked readings came from your linked devices. Their timing is approximate.")
    }

    /** A sensor's name as a person would say it, for the list of readings. */
    fun friendly(source: String): String = when {
        source.startsWith("mesh.") -> "Linked " + source.removePrefix("mesh.").replace('.', ' ')
        else -> when (source.removePrefix("android.sensor.")) {
            "accelerometer" -> "Acceleration"
            "linear_acceleration" -> "Movement (without gravity)"
            "gravity" -> "Gravity (which way is down)"
            "gyroscope" -> "Rotation speed"
            "magnetic_field" -> "Magnetic field"
            "rotation_vector" -> "Orientation (with compass)"
            "game_rotation_vector" -> "Orientation (without compass)"
            "light" -> "Light"
            "pressure" -> "Air pressure"
            "proximity" -> "Proximity"
            "relative_humidity" -> "Humidity"
            "ambient_temperature" -> "Air temperature"
            "hinge_angle" -> "Hinge angle"
            "location" -> "Location (GPS)"
            "ble" -> "Bluetooth signals"
            "wifi_cache" -> "Wi-Fi signals"
            "audio_peak" -> "Microphone level"
            "preview" -> "Camera brightness"
            "marker" -> "Markers (taps and starts)"
            else -> source.removePrefix("android.sensor.").replace('_', ' ')
        }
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

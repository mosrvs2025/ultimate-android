package app.ultimate.drive

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Turns raw sensor numbers into something a person can read: "Dim room", "Facing north-east", "Still", "12 devices nearby".
 * Pure, so every threshold is tested. Each reading gets a short label (the headline), the number with its unit, and one sentence
 * on what it means. The thresholds are rough everyday bands, not measurements of anything beyond the phone.
 */
object BlueprintSense {
    data class Reading(val title: String, val label: String, val value: String, val meaning: String, val level: Float = 0f)

    fun light(lux: Float): Reading {
        val (label, meaning) = when {
            lux < 1f -> "Dark" to "Almost no light reaches the sensor: a dark room, a pocket, or something covering the top of the phone."
            lux < 100f -> "Dim" to "Like a room lit by a lamp at night, or the phone facing away from the light."
            lux < 400f -> "Indoor light" to "Normal room lighting."
            lux < 1_000f -> "Bright indoors" to "A well-lit office or a room near a window."
            lux < 10_000f -> "Daylight" to "Outdoors in shade or on a cloudy day, or right by a sunny window."
            else -> "Direct sun" to "Bright sunlight on the sensor."
        }
        // 0..1 on a log scale from 1 to 100 000 lux, for the glow.
        val level = (kotlin.math.log10(lux.coerceAtLeast(1f).toDouble()) / 5.0).toFloat().coerceIn(0f, 1f)
        return Reading("Light", label, "${lux.roundToInt()} lx", meaning, level)
    }

    /** Height above sea level from air pressure, using the standard atmosphere. Weather moves it by tens of metres. */
    fun altitudeM(hPa: Float): Float = (44_330.0 * (1.0 - (hPa / 1013.25).pow(1 / 5.255))).toFloat()

    /** [changeHpa] is how much the pressure moved over the last minute or so (positive = rising). */
    fun pressure(hPa: Float, changeHpa: Float? = null): Reading {
        val alt = altitudeM(hPa)
        val weather = when {
            hPa < 1_000f -> "Low pressure, which often comes with unsettled weather"
            hPa > 1_022f -> "High pressure, which often comes with settled weather"
            else -> "Normal air pressure"
        }
        // About 0.12 hPa per metre near the ground: a floor is roughly 3 m, so 0.35 hPa.
        val trend = when {
            changeHpa == null -> null
            changeHpa <= -0.30f -> "You've gone up about ${(-changeHpa / 0.12f).roundToInt()} m (a floor or a hill)."
            changeHpa >= 0.30f -> "You've gone down about ${(changeHpa / 0.12f).roundToInt()} m (a floor or a hill)."
            else -> "Holding steady."
        }
        return Reading("Air pressure", "≈ ${alt.roundToInt()} m up", "${"%.1f".format(hPa)} hPa",
            listOfNotNull("$weather. The height is estimated from pressure, so weather shifts it.", trend).joinToString(" "))
    }

    /** [spread] is how much the total acceleration wobbles around its average over the last second (m/s², standard deviation). */
    fun motion(spread: Float): Reading {
        val (label, meaning) = when {
            spread < 0.06f -> "Still" to "The phone is resting on something."
            spread < 0.35f -> "Held" to "Small movements, like holding the phone in your hand."
            spread < 2.0f -> "Moving" to "Walking, or moving the phone around."
            else -> "Shaking" to "Strong movement: running, bumps, or shaking the phone."
        }
        return Reading("Motion", label, "%.2f m/s²".format(spread), meaning, (spread / 3f).coerceIn(0f, 1f))
    }

    private val points = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
    fun compassPoint(deg: Float): String = points[(((deg % 360 + 360) % 360 + 22.5f) / 45f).toInt() % 8]

    fun heading(azimuthDeg: Float): Reading {
        val d = ((azimuthDeg % 360) + 360) % 360
        return Reading("Heading", "Facing ${compassPoint(d)}", "${d.roundToInt()}°",
            "Where the top of the phone points, from the compass. Metal and magnets nearby can throw it off.", d / 360f)
    }

    fun magnetic(uT: Float): Reading {
        val (label, meaning) = when {
            uT < 20f -> "Weak" to "Weaker than the Earth's field: the phone may be inside metal, or the compass needs calibrating (move it in a figure 8)."
            uT <= 70f -> "Normal" to "Mostly the Earth's own magnetic field (25 to 65 µT)."
            uT <= 200f -> "Metal nearby" to "Stronger than the Earth's field: steel, a laptop, speakers or a car body close by."
            else -> "Strong magnet" to "A magnet very close: a phone case clasp, a charger, or a speaker."
        }
        return Reading("Magnetic field", label, "${uT.roundToInt()} µT", meaning, (uT / 120f).coerceIn(0f, 1f))
    }

    /** From the gravity vector in the phone's frame (x right, y up the screen, z out of the screen). */
    fun tilt(x: Float, y: Float, z: Float): Reading {
        val g = kotlin.math.sqrt(x * x + y * y + z * z).coerceAtLeast(0.1f)
        val fromFlat = Math.toDegrees(kotlin.math.acos((abs(z) / g).toDouble().coerceIn(-1.0, 1.0))).toFloat()
        val label = when {
            fromFlat < 12f -> if (z > 0) "Flat, screen up" else "Flat, screen down"
            fromFlat > 75f -> if (abs(y) >= abs(x)) (if (y > 0) "Upright" else "Upside down") else "On its side"
            else -> "Tilted"
        }
        return Reading("Tilt", label, "${fromFlat.roundToInt()}° from flat", "How the phone is lying, from gravity.", fromFlat / 90f)
    }

    fun gps(accuracyM: Float?, speedMps: Float?, ageSec: Long): Reading {
        val acc = accuracyM?.let { "within ${it.roundToInt()} m" } ?: "located"
        val kmh = (speedMps ?: 0f) * 3.6f
        val moving = when {
            speedMps == null || kmh < 1.5f -> "Standing still"
            kmh < 7f -> "Walking"
            kmh < 25f -> "Cycling or running"
            else -> "Driving"
        }
        val stale = if (ageSec > 10) " The last fix is $ageSec s old." else ""
        return Reading("Location", "$moving", "$acc · ${kmh.roundToInt()} km/h",
            "Your position from satellites, $acc. Smaller is better: under 10 m is a good fix.$stale", ((50f - (accuracyM ?: 50f)) / 50f).coerceIn(0f, 1f))
    }

    fun signalPlace(dbm: Int): String = when {
        dbm >= -55 -> "very close, within about a metre"
        dbm >= -70 -> "in the same room"
        dbm >= -85 -> "nearby, maybe through a wall"
        else -> "far away"
    }

    /** [devices] is how many different Bluetooth devices were heard in the last few seconds; [strongest] their best signal. */
    fun bluetooth(devices: Int, strongest: Int?): Reading {
        if (devices == 0 || strongest == null) return Reading("Bluetooth", "Listening", "0 devices",
            "Nothing heard yet. Earbuds, watches, speakers and phones advertise themselves every second or so.")
        return Reading("Bluetooth", "$devices ${if (devices == 1) "device" else "devices"} around", "strongest $strongest dBm",
            "Headphones, watches, phones, TVs and trackers announcing themselves. The closest one is ${signalPlace(strongest)}. " +
                "Only how strong each signal is gets saved, never names or addresses.", (devices / 20f).coerceIn(0f, 1f))
    }

    /** [networks] is each recent Wi-Fi network's (frequency MHz, signal dBm). */
    fun wifi(networks: List<Pair<Int, Int>>): Reading {
        if (networks.isEmpty()) return Reading("Wi-Fi", "None recent", "0 networks", "The phone hasn't scanned Wi-Fi in the last 30 seconds.")
        val bands = networks.map { (mhz, _) -> if (mhz < 3_000) "2.4" else if (mhz < 5_925) "5" else "6" }.distinct().sortedBy { it.toFloat() }
        val best = networks.maxOf { it.second }
        return Reading("Wi-Fi", "${networks.size} ${if (networks.size == 1) "network" else "networks"} around", "best $best dBm",
            "Wi-Fi routers the phone heard recently, on ${bands.joinToString(" and ")} GHz. The strongest is ${signalPlace(best)}. " +
                "Names and addresses aren't kept.", (networks.size / 30f).coerceIn(0f, 1f))
    }

    fun proximity(near: Boolean): Reading = Reading("Proximity", if (near) "Something close" else "Clear",
        if (near) "near" else "far", "The sensor by the earpiece: it says when your ear, a hand or a pocket covers the top of the screen.")

    fun humidity(pct: Float) = Reading("Humidity", when { pct < 30 -> "Dry"; pct <= 60 -> "Comfortable"; else -> "Humid" }, "${pct.roundToInt()}%",
        "Relative humidity at the phone. 30 to 60% is comfortable indoors.")

    fun temperature(c: Float) = Reading("Air temperature", when { c < 10 -> "Cold"; c < 18 -> "Cool"; c <= 26 -> "Mild"; else -> "Warm" }, "${c.roundToInt()} °C",
        "From the ambient sensor. A warm phone can read high.")

    /** Standard deviation of the last [n] values: how much they wobble. */
    fun spread(values: List<Float>, n: Int = 25): Float {
        val w = values.takeLast(n); if (w.size < 2) return 0f
        val m = w.average()
        return kotlin.math.sqrt(w.sumOf { (it - m) * (it - m) } / (w.size - 1)).toFloat()
    }
}

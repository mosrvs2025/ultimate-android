package app.ultimate.identities

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Salted per-install one-way hashing for radio and coarse-location identifiers.
 *
 * Raw Wi-Fi SSIDs, BSSIDs, Bluetooth MAC addresses and GPS coordinates are NEVER persisted
 * into learned places, labeled examples, exports or senses-bus events. Each install generates
 * its own random 256-bit salt so hashes cannot be correlated across devices or reversed into
 * router/device identifiers.
 */
class RadioHasher(private val installSalt: String) {
    init {
        require(installSalt.length >= 16) { "Install salt must be at least 16 characters" }
    }

    fun hashWifiBssid(rawBssid: String?): String? {
        val clean = rawBssid?.trim()?.lowercase(Locale.US)?.takeIf {
            it.isNotEmpty() && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00"
        } ?: return null
        return "w:" + digest("bssid", clean)
    }

    fun hashWifiSsid(rawSsid: String?): String? {
        val clean = rawSsid?.trim()?.trim('"')?.takeIf {
            it.isNotEmpty() && !it.equals("<unknown ssid>", ignoreCase = true)
        } ?: return null
        return "s:" + digest("ssid", clean)
    }

    fun hashBluetoothAddress(rawAddress: String?): String? {
        val clean = rawAddress?.trim()?.lowercase(Locale.US)?.takeIf {
            it.isNotEmpty() && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00"
        } ?: return null
        return "b:" + digest("bt", clean)
    }

    /** A cell tower, told apart by its technology, channel and code. */
    fun hashTower(raw: String): String? = raw.takeIf { it.isNotBlank() }?.let { "t:" + digest("tower", it) }

    /**
     * Quantizes latitude/longitude to a ~550 m grid (0.005 degrees) and hashes it with the
     * per-install salt so exact coordinates never enter storage.
     */
    fun hashCoarseCell(lat: Double, lon: Double): String? {
        if (!lat.isFinite() || !lon.isFinite()) return null
        val qLat = kotlin.math.floor(lat / COARSE_GRID_DEG).toInt()
        val qLon = kotlin.math.floor(lon / COARSE_GRID_DEG).toInt()
        return "g:" + digest("cell", "$qLat,$qLon")
    }

    /** Hashes a whole Wi-Fi scan map (raw BSSID -> dBm) into (salted hash -> dBm). */
    fun hashWifiScan(rawScan: Map<String, Int>): Map<String, Int> {
        if (rawScan.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Int>(rawScan.size)
        for ((bssid, rssi) in rawScan) {
            val hashed = hashWifiBssid(bssid) ?: continue
            // If two entries ever map to the same hash, keep the stronger RSSI.
            val prev = out[hashed]
            if (prev == null || rssi > prev) out[hashed] = rssi
        }
        return out
    }

    private fun digest(namespace: String, value: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(installSalt.toByteArray(Charsets.UTF_8))
        md.update('|'.code.toByte())
        md.update(namespace.toByteArray(Charsets.UTF_8))
        md.update('|'.code.toByte())
        md.update(value.toByteArray(Charsets.UTF_8))
        val bytes = md.digest()
        // 8 bytes = 16 hex chars (64 bits): negligible collision risk for local places, irreversible.
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val v = bytes[i].toInt() and 0xFF
            sb.append(HEX[v ushr 4])
            sb.append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    companion object {
        private const val COARSE_GRID_DEG = 0.005
        private const val HEX = "0123456789abcdef"

        fun generateSalt(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            val sb = StringBuilder(64)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX[v ushr 4])
                sb.append(HEX[v and 0x0F])
            }
            return sb.toString()
        }

        /** True when [value] already uses one of [RadioHasher]'s salted hash prefixes. */
        fun looksHashed(value: String): Boolean =
            Regex("^[wsbgt]:[0-9a-f]{16}$").matches(value)
    }
}

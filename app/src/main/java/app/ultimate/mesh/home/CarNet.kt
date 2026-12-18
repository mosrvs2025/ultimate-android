package app.ultimate.mesh.home

/**
 * A car network: one phone makes a small Wi-Fi network of its own (no internet needed) and your other phones join it, so they can
 * find each other and stream cameras with no shared Wi-Fi. This is the standard Wi-Fi QR ("WIFI:T:WPA;S:…;P:…;;"), so a phone's
 * own camera app can join it too.
 */
object CarNet {
    data class Join(val ssid: String, val pass: String)

    fun qr(j: Join): String = "WIFI:T:WPA;S:${esc(j.ssid)};P:${esc(j.pass)};;"

    /** The network in a Wi-Fi QR, or null if [text] is not one with a name and a WPA password. */
    fun decode(text: String): Join? {
        if (!text.startsWith("WIFI:")) return null
        val fields = mutableMapOf<String, String>()
        var i = 5
        while (i < text.length) {
            val colon = text.indexOf(':', i).takeIf { it > i } ?: break
            val key = text.substring(i, colon)
            val sb = StringBuilder(); var j = colon + 1
            while (j < text.length && text[j] != ';') { if (text[j] == '\\' && j + 1 < text.length) j++; sb.append(text[j]); j++ }
            fields[key.uppercase()] = sb.toString()
            i = j + 1
            if (i < text.length && text[i] == ';') break
        }
        val ssid = fields["S"]?.takeIf { it.isNotEmpty() && it.length <= 32 } ?: return null
        val pass = fields["P"]?.takeIf { it.length in 8..63 } ?: return null
        val type = fields["T"]?.uppercase()
        if (type != null && type != "WPA" && type != "WPA2" && type != "SAE") return null
        return Join(ssid, pass)
    }

    private fun esc(s: String) = buildString { s.forEach { c -> if (c in "\\;,:\"") append('\\'); append(c) } }

    /** The address of the phone that made the network, from the joining phone's view: its gateway, else the DHCP server. */
    fun hostOf(gateway: String?, dhcpServer: String?): String? = listOf(gateway, dhcpServer).firstOrNull { it != null && it != "0.0.0.0" && NetworkPolicy.Addr.parse(it)?.isLan == true }

    /** Whether [host] is on the same /24 as [ourAddress] (a car network is one small subnet). */
    fun sameSubnet(host: String, ourAddress: String?): Boolean {
        val a = host.split('.'); val b = ourAddress?.split('.') ?: return false
        return a.size == 4 && b.size == 4 && a.take(3) == b.take(3)
    }
}

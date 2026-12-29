package app.ultimate.qr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.IDN
import java.net.URI

/** What a code says, before anything is done with it. */
internal sealed interface Said { val text: String
    data class Link(override val text: String, /** Where it really goes. */ val host: String, val notes: List<String>) : Said
    data class Wifi(override val text: String, val name: String, val pass: String, val kind: String, val hidden: Boolean) : Said
    data class Person(override val text: String, val name: String, val phone: String, val mail: String, val firm: String) : Said
    data class Call(override val text: String, val number: String) : Said
    data class Message(override val text: String, val number: String, val body: String) : Said
    data class Mail(override val text: String, val to: String, val subject: String, val body: String) : Said
    data class Place(override val text: String, val lat: Double, val lon: Double) : Said
    data class Words(override val text: String) : Said }

internal object Codes {
    /** They hide where you end up. */
    private val short = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "rebrand.ly", "cutt.ly", "shorturl.at", "rb.gy", "t.ly", "qrco.de", "qr.codes", "q-r.to", "l.ead.me", "lnk.to", "s.id", "tiny.cc", "v.gd", "bit.do", "me-qr.com", "qrfy.io", "scnv.io", "flowcode.com", "flow.page")

    fun read(raw: String): Said { val t = raw.trim(); fun has(p: String) = t.startsWith(p, true)
        return when { has("WIFI:") -> { val f = fields(t.substring(5)); Said.Wifi(raw, f["S"].orEmpty(), f["P"].orEmpty(), f["T"].orEmpty().ifBlank { if (f["P"].isNullOrEmpty()) "nopass" else "WPA" }, f["H"].equals("true", true)).takeIf { it.name.isNotEmpty() } ?: Said.Words(raw) }
            has("BEGIN:VCARD") -> card(raw, t); has("MECARD:") -> { val f = fields(t.substring(7)); Said.Person(raw, f["N"].orEmpty().split(',').reversed().joinToString(" ") { it.trim() }.trim(), f["TEL"].orEmpty(), f["EMAIL"].orEmpty(), f["ORG"].orEmpty()) }
            has("tel:") -> Said.Call(raw, plain(t.substring(4))); has("smsto:") || has("sms:") -> { val r = t.substringAfter(':'); val n = r.substringBefore(':').substringBefore('?'); Said.Message(raw, plain(n), if (':' in r) r.substringAfter(':') else plain(r.substringAfter("body=", ""))) }
            has("mailto:") -> { val r = t.substring(7); val q = r.substringAfter('?', "").split('&').associate { it.substringBefore('=').lowercase() to plain(it.substringAfter('=', "")) }; Said.Mail(raw, plain(r.substringBefore('?')), q["subject"].orEmpty(), q["body"].orEmpty()) }
            has("geo:") -> t.substring(4).substringBefore('?').split(',').let { p -> val a = p.getOrNull(0)?.toDoubleOrNull(); val b = p.getOrNull(1)?.toDoubleOrNull(); if (a != null && b != null && a in -90.0..90.0 && b in -180.0..180.0) Said.Place(raw, a, b) else Said.Words(raw) }
            has("http://") || has("https://") -> link(raw, t) ?: Said.Words(raw)
            has("www.") && ' ' !in t -> link(raw, "https://$t") ?: Said.Words(raw)
            else -> Said.Words(raw) } }

    /** Only what can be told from the address itself. It never says that a link is safe, because that can't be known from here. */
    fun link(raw: String, t: String): Said.Link? { val rest = t.substringAfter("://"); val whole = rest.takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }; val at = '@' in whole; var host = whole.substringAfterLast('@'); val port = if (host.startsWith("[")) "" else host.substringAfter(':', "")
        if (!host.startsWith("[")) host = host.substringBefore(':'); host = host.trimEnd('.').lowercase(); if (host.isEmpty() || t.any { it.isWhitespace() || it.isISOControl() }) return null
        val puny = if (host.startsWith("[")) host else runCatching { IDN.toASCII(host) }.getOrNull() ?: return null; val seen = puny.removePrefix("www.")
        val n = ArrayList<String>(); if (at) n += "The part before the @ is there to mislead. It really goes to $seen."
        if (seen in short) n += "This is a shortened link. It hides where you end up."
        if (puny.split('.').any { it.startsWith("xn--") }) n += "The name uses special letters that can look like another website's."
        if (host.startsWith("[") || Regex("[0-9.]+").matches(host)) n += "It goes to a bare number instead of a named website."
        if (t.startsWith("http://", true)) n += "It isn't encrypted, so others on the network could read along."
        if (port.isNotEmpty() && port != "443" && port != "80") n += "It uses an unusual door, port $port."
        if (rest.substringBefore('?').endsWith(".apk", true)) n += "It downloads an app."
        return Said.Link(raw, seen, n) }

    private fun plain(s: String) = runCatching { java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    /** NAME:value; pairs, where a backslash keeps the next letter as it is. */
    private fun fields(s: String): Map<String, String> { val o = LinkedHashMap<String, String>(); var key = ""; val b = StringBuilder(); var i = 0; var inKey = true
        while (i < s.length) { val c = s[i]; when { c == '\\' && i + 1 < s.length -> { b.append(s[i + 1]); i++ }; inKey && c == ':' -> { key = b.toString().uppercase(); b.clear(); inKey = false }; c == ';' -> { if (!inKey) o.putIfAbsent(key, b.toString()); b.clear(); inKey = true }; else -> b.append(c) }; i++ }
        if (!inKey) o.putIfAbsent(key, b.toString()); return o }
    private fun card(raw: String, t: String): Said { val f = HashMap<String, String>(); t.replace("\r\n ", "").replace("\n ", "").lines().forEach { l -> val k = l.substringBefore(':').substringBefore(';').substringAfterLast('.').uppercase(); if (':' in l) f.putIfAbsent(k, l.substringAfter(':').trim().replace("\\,", ",").replace("\\;", ";").replace("\\n", " ")) }
        val name = f["FN"] ?: f["N"].orEmpty().split(';').let { listOf(it.getOrNull(1), it.getOrNull(0)).filterNot { s -> s.isNullOrBlank() }.joinToString(" ") }; return Said.Person(raw, name, f["TEL"].orEmpty().removePrefix("tel:"), f["EMAIL"].orEmpty(), f["ORG"].orEmpty().replace(";", " ").trim()) }

    private fun safe(s: String) = buildString { s.forEach { if (it in "\\;,:\"") append('\\'); append(it) } }
    fun wifi(name: String, pass: String, hidden: Boolean) = "WIFI:T:${if (pass.isEmpty()) "nopass" else "WPA"};S:${safe(name)};${if (pass.isEmpty()) "" else "P:${safe(pass)};"}${if (hidden) "H:true;" else ""};"
    fun person(name: String, phone: String, mail: String): String { fun e(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", " ")
        return listOfNotNull("BEGIN:VCARD", "VERSION:3.0", "N:${e(name)};;;;", "FN:${e(name)}", phone.trim().takeIf { it.isNotEmpty() }?.let { "TEL:${e(it)}" }, mail.trim().takeIf { it.isNotEmpty() }?.let { "EMAIL:${e(it)}" }, "END:VCARD").joinToString("\r\n") }

    /** Any common code in a picture. */
    fun find(px: IntArray, w: Int, h: Int): String? { val s = RGBLuminanceSource(w, h, px); val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true); return runCatching { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(s)), hints).text }.getOrNull() ?: runCatching { MultiFormatReader().decode(BinaryBitmap(com.google.zxing.common.GlobalHistogramBinarizer(s)), hints).text }.getOrNull() }
    fun find(b: Bitmap): String? { val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); return find(px, b.width, b.height) }

    /** The squares of a code for the watch, as few as possible so they stay large. Null when it would be too fine to scan from a wrist. */
    fun wrist(text: String, name: String): app.ultimate.air.WristCode? = if (text.isEmpty()) null else runCatching {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.CHARACTER_SET to "UTF-8"))
        app.ultimate.air.WristCode(name, m.width, BooleanArray(m.width * m.width) { m[it % m.width, it / m.width] }) }.getOrNull()

    /** Draws a code with round dots. Null when it wouldn't be read back as exactly [text], so a code that doesn't work is never handed out. */
    fun draw(text: String, ink: Int = Color.BLACK, side: Int = 1024): Bitmap? = if (text.isEmpty()) null else runCatching {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to if (text.length < 120) ErrorCorrectionLevel.Q else ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET to "UTF-8")); val n = m.width; val u = side.toFloat() / (n + 8); val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }; fun eye(x: Int, y: Int) = x < 7 && y < 7 || x >= n - 7 && y < 7 || x < 7 && y >= n - 7
        for (y in 0 until n) for (x in 0 until n) if (m[x, y] && !eye(x, y)) c.drawCircle((x + 4.5f) * u, (y + 4.5f) * u, u * 0.47f, p)
        for ((x, y) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) { fun box(i: Int, r: Float, col: Int) { p.color = col; val l = (x + 4 + i) * u; val t = (y + 4 + i) * u; c.drawRoundRect(RectF(l, t, l + (7 - 2 * i) * u, t + (7 - 2 * i) * u), r * u, r * u, p) }; box(0, 2.1f, ink); box(1, 1.4f, Color.WHITE); box(2, 1f, ink) }
        b.takeIf { find(it) == text } }.getOrNull()
}

/** Follows a link step by step without opening any page, only when asked, so you see where a shortened one ends. Only in the edition that goes online. */
internal object Follow { data class End(val steps: List<String>, val why: String?)
    fun next(from: String, to: String?): String? = to?.let { runCatching { URI(from).resolve(it.trim()).toString() }.getOrNull() }?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    /** Never let a link poke at things inside your home. */
    fun inside(a: java.net.InetAddress) = a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress || a.address.let { it.size == 16 && it[0].toInt() and 0xFE == 0xFC || it.size == 4 && it[0].toInt() and 255 == 100 && it[1].toInt() and 0xC0 == 64 }
    fun go(first: String): End { val s = arrayListOf(first); repeat(10) { val at = s.last(); val u = runCatching { java.net.URL(at) }.getOrNull() ?: return End(s, "That address can't be read.")
            if (runCatching { java.net.InetAddress.getAllByName(u.host) }.getOrElse { return End(s, "${u.host} can't be found.") }.any(::inside)) return End(s, "It leads to something inside your own network, so I stopped.")
            // Android doesn't let an app talk unencrypted, so the encrypted way is tried instead.
            val bare = u.protocol == "http"; val c = (if (bare) java.net.URL("https", u.host, u.file) else u).openConnection() as java.net.HttpURLConnection
            try { c.instanceFollowRedirects = false; c.connectTimeout = 8_000; c.readTimeout = 8_000; c.requestMethod = "HEAD"; c.setRequestProperty("User-Agent", "Mozilla/5.0"); if (c.responseCode !in 300..399) return End(s, null); val n = next(at, c.getHeaderField("Location")) ?: return End(s, null); if (n in s) return End(s, "It goes round in circles."); s += n } catch (e: java.io.IOException) { return End(s, if (bare) "${u.host} only works unencrypted, so I stopped." else "${u.host} didn't answer.") } finally { c.disconnect() } }
        return End(s, "It keeps sending you on, so I stopped.") } }

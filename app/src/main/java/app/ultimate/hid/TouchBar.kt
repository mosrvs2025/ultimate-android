package app.ultimate.hid

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The Touch Bar's buttons, as what each one sends to a Windows computer. Pure, so it is tested without a phone. */
object TouchBar {
    /** [code] is a USB key code, 0 for the held keys on their own. */
    data class Press(val label: String, val mods: Int = 0, val code: Int = 0, val media: HidReports.Media? = null)
    data class Layout(val name: String, val keys: List<Press>)

    private const val C = HidReports.CTRL; private const val S = HidReports.SHIFT; private const val A = HidReports.ALT; private const val W = HidReports.META

    /** The code of a key by what is written on it: a letter or sign, F1 to F12, or a name like Enter. Null if there is none. */
    fun code(name: String): Int? { val n = name.trim(); if (n.isEmpty()) return null
        if (n.length == 1) return HidReports.stroke(n.lowercase()[0])?.code
        Regex("[Ff]([1-9]|1[0-2])").matchEntire(n)?.let { return 0x39 + it.groupValues[1].toInt() }
        if (n.equals("Esc", true)) return HidReports.Key.Escape.code
        return HidReports.Key.entries.firstOrNull { it.name.equals(n, true) }?.code }
    private fun k(label: String, mods: Int, key: String) = Press(label, mods, code(key)!!)
    private fun m(label: String, m: HidReports.Media) = Press(label, media = m)

    val layouts = listOf(
        Layout("Edit", listOf(k("Copy", C, "c"), k("Paste", C, "v"), k("Cut", C, "x"), k("Undo", C, "z"), k("Redo", C, "y"), k("Save", C, "s"), k("Select all", C, "a"), k("Find", C, "f"))),
        Layout("Windows", listOf(Press("Start", W), k("Search", W, "s"), k("All windows", W, "Tab"), k("Desktop", W, "d"), k("Snip", W or S, "s"), k("Snap left", W, "Left"), k("Snap right", W, "Right"), k("Lock", W, "l"), k("Last app", A, "Tab"), k("Clipboard", W, "v"), k("Emoji", W, "."), k("Task manager", C or S, "Esc"))),
        Layout("Web", listOf(k("Back", A, "Left"), k("Forward", A, "Right"), k("Reload", 0, "F5"), k("Address", C, "l"), k("New tab", C, "t"), k("Close tab", C, "w"), k("Reopen tab", C or S, "t"), k("Next tab", C, "Tab"), k("Zoom in", C, "="), k("Zoom out", C, "-"), k("Full screen", 0, "F11"), k("Find", C, "f"))),
        Layout("Video", listOf(k("Play", 0, "Space"), k("Back (J)", 0, "j"), k("Pause (K)", 0, "k"), k("Fwd (L)", 0, "l"), k("In (I)", 0, "i"), k("Out (O)", 0, "o"), k("\u25C0 frame", 0, "Left"), k("Frame \u25B6", 0, "Right"), k("Split (Ctrl+B)", C, "b"), k("Split (Ctrl+K)", C, "k"), k("Delete", 0, "Delete"), k("Undo", C, "z"))),
        Layout("Calls", listOf(k("Teams: mute", C or S, "m"), k("Teams: camera", C or S, "o"), k("Zoom: mute", A, "a"), k("Zoom: video", A, "v"), m("Mute sound", HidReports.Media.Mute), k("Snip", W or S, "s"))),
        Layout("F keys", (1..12).map { k("F$it", 0, "F$it") }),
    )
    val media = listOf(m("\u23EE", HidReports.Media.Previous), m("\u23EF", HidReports.Media.PlayPause), m("\u23ED", HidReports.Media.Next), m("\uD83D\uDD07", HidReports.Media.Mute))

    /** A button of your own. Null when it has no name or nothing to press. */
    fun own(label: String, ctrl: Boolean, shift: Boolean, alt: Boolean, win: Boolean, key: String): Press? {
        val mods = (if (ctrl) C else 0) or (if (shift) S else 0) or (if (alt) A else 0) or (if (win) W else 0)
        val code = if (key.isBlank()) 0 else code(key) ?: return null
        if (label.isBlank() || (mods == 0 && code == 0)) return null
        return Press(label.trim().take(20), mods, code) }

    fun save(own: List<Press>) = JSONArray().apply { own.forEach { put(JSONObject().put("l", it.label).put("m", it.mods).put("c", it.code)) } }.toString()
    fun read(s: String?): List<Press> = try { val a = JSONArray(s ?: "[]"); (0 until a.length()).map { a.getJSONObject(it).let { o -> Press(o.getString("l"), o.getInt("m") and 0xF, o.getInt("c").coerceIn(0, 0x65)) } } } catch (_: JSONException) { emptyList() }

    /** How many steps a slider dragged [total] of the way has made, one for each twentieth. Up is more. */
    fun steps(total: Float) = (total * 20).toInt()
}

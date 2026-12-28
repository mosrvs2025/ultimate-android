package app.ultimate.edge

import android.content.Context
import android.content.SharedPreferences

/** One gesture slot: which edge, zone, direction and variant. With "All zones same" on, [zone] is ignored. */
data class Slot(val edge: Edge, val zone: Zone, val direction: Direction, val variant: Variant) {
    val key get() = "${edge.name}.${zone.name}.${direction.name}.${variant.name}"
}

/** What a slot runs: an action, and for [EdgeAction.LaunchApp] the app's package. */
data class SlotAction(val action: EdgeAction, val pkg: String? = null) {
    fun label(appLabel: (String) -> String? = { null }): String =
        if (action == EdgeAction.LaunchApp && pkg != null) "Open " + (appLabel(pkg) ?: pkg.substringAfterLast('.')) else action.label
}

/** The handle colours to choose from. [ACCENT] follows the home screen's accent. */
enum class GooColour(val label: String, val argb: Long) {
    ICE("Ice", 0xFF7FD4FF), MINT("Mint", 0xFF6CE5C2), VIOLET("Violet", 0xFFA996FF), EMBER("Ember", 0xFFFF9A6B), ROSE("Rose", 0xFFFF7FB0), LIME("Lime", 0xFFC8F25A),
}

/** Where a pull from the very top brings Ultimate's shade down instead of Android's. Android's own stays on the rest of the edge. */
enum class TopPull(val label: String) { OFF("Off"), LEFT("Left half"), WHOLE("Whole edge") }

/**
 * Edge gestures' settings. Kept in their own small preferences file so the service reads them without loading the launcher.
 * Everything is on the phone; nothing here is ever sent anywhere.
 */
data class EdgeSettings(
    /** The switch at the top of the page. Off takes every strip away at once, and Accessibility stays as it is, so on is one tap as well. */
    val on: Boolean = true,
    val leftOn: Boolean = true,
    val rightOn: Boolean = true,
    val zonesOn: Set<Zone> = Zone.entries.toSet(),
    val split: ZoneSplit = ZoneSplit(),
    val handleWidthDp: Int = 14,
    val sensitivity: Float = 1f,
    val holdMs: Int = 320,
    val haptics: Boolean = true,
    val showHandle: Boolean = false,
    val colour: GooColour = GooColour.ICE,
    val allZonesSame: Boolean = true,
    val map: Map<String, SlotAction> = emptyMap(),
    val drawerApps: List<String> = emptyList(),
    /** Going Home takes one picture of the screen, so home can burn or pour away the real thing. Off until you turn it on. */
    val realScreen: Boolean = false,
    val top: TopPull = TopPull.OFF,
) {
    /** Whether any swipe that is on goes Home. */
    val goesHome get() = Edge.entries.filter { live(it) }.any { e -> zonesOn.any { z -> Direction.entries.any { d -> Variant.entries.any { v -> actionFor(Slot(e, z, d, v)).action == EdgeAction.Home } } } }

    /** What [slot] runs: the zone's own choice when zones differ, else the edge's shared one, else the default. */
    fun actionFor(slot: Slot): SlotAction {
        val shared = slot.copy(zone = Zone.MIDDLE)
        return if (allZonesSame) map[shared.key] ?: default(shared) else map[slot.key] ?: map[shared.key] ?: default(slot)
    }

    fun with(slot: Slot, a: SlotAction): EdgeSettings = copy(map = map + ((if (allZonesSame) slot.copy(zone = Zone.MIDDLE) else slot).key to a))

    /** Puts One Hand Operation +'s kind of handle on [e]: nothing on a plain swipe in, the light and the recorder on the slants, and its panels on a long swipe. */
    fun likeSamsung(e: Edge): EdgeSettings = copy(leftOn = leftOn || e == Edge.LEFT, rightOn = rightOn || e == Edge.RIGHT, map = map.filterKeys { !it.startsWith(e.name + ".") } + samsung(e))
    fun isLikeSamsung(e: Edge) = edgeOn(e) && zonesOn.all { z -> samsung(e).all { (k, v) -> val (_, _, d, h) = k.split('.'); actionFor(Slot(e, z, Direction.valueOf(d), Variant.valueOf(h))) == v } }

    /** Whether [e] listens now: its own switch and the big one. */
    fun live(e: Edge) = on && edgeOn(e)
    val liveTop get() = if (on) top else TopPull.OFF
    fun edgeOn(e: Edge) = if (e == Edge.LEFT) leftOn else rightOn

    companion object {
        /** That layout, slot by slot. Its Quick launcher is the floating drawer here, and its Task switcher the last apps by your thumb. */
        fun samsung(e: Edge): Map<String, SlotAction> = listOf(
            Triple(Direction.STRAIGHT, Variant.SHORT, EdgeAction.None), Triple(Direction.DIAGONAL_UP, Variant.SHORT, EdgeAction.Flashlight), Triple(Direction.DIAGONAL_DOWN, Variant.SHORT, EdgeAction.RecordScreen),
            Triple(Direction.STRAIGHT, Variant.HOLD, EdgeAction.QuickTools), Triple(Direction.DIAGONAL_UP, Variant.HOLD, EdgeAction.AppDrawer), Triple(Direction.DIAGONAL_DOWN, Variant.HOLD, EdgeAction.RecentList),
        ).associate { (d, v, a) -> Slot(e, Zone.MIDDLE, d, v).key to SlotAction(a) }

        const val WIDTH_MIN = 6; const val WIDTH_MAX = 32
        const val HOLD_MIN = 180; const val HOLD_MAX = 800

        /**
         * The starting map, after Moe's One Hand Operation+ setup: right edge straight = screenshot (hold: Quick tools), right edge
         * from the middle towards the top-left = flashlight (hold: floating app drawer), downwards = record the screen (hold: the last
         * apps by your thumb), left edge straight = back.
         */
        fun default(slot: Slot): SlotAction = SlotAction(when (slot.edge) {
            Edge.RIGHT -> when (slot.direction) {
                Direction.STRAIGHT -> if (slot.variant == Variant.SHORT) EdgeAction.Screenshot else EdgeAction.QuickTools
                Direction.DIAGONAL_UP -> if (slot.variant == Variant.SHORT) EdgeAction.Flashlight else EdgeAction.AppDrawer
                Direction.DIAGONAL_DOWN -> if (slot.variant == Variant.SHORT) EdgeAction.RecordScreen else EdgeAction.RecentList
            }
            Edge.LEFT -> when (slot.direction) {
                Direction.STRAIGHT -> if (slot.variant == Variant.SHORT) EdgeAction.Back else EdgeAction.PreviousApp
                Direction.DIAGONAL_UP -> if (slot.variant == Variant.SHORT) EdgeAction.Paste else EdgeAction.QuickNote
                Direction.DIAGONAL_DOWN -> if (slot.variant == Variant.SHORT) EdgeAction.ReachDown else EdgeAction.MediaPlayPause
            }
        })

        /** Settings as plain strings (what is stored), and back. Unknown or broken values fall back to the defaults. */
        fun encode(s: EdgeSettings): Map<String, String> = buildMap {
            put("on", s.on.toString()); put("leftOn", s.leftOn.toString()); put("rightOn", s.rightOn.toString())
            put("zones", s.zonesOn.joinToString(",") { it.name })
            put("split", listOf(s.split.start, s.split.topEnd, s.split.bottomStart, s.split.end).joinToString(","))
            put("width", s.handleWidthDp.toString()); put("sens", s.sensitivity.toString()); put("hold", s.holdMs.toString())
            put("haptics", s.haptics.toString()); put("showHandle", s.showHandle.toString()); put("colour", s.colour.name)
            put("allZones", s.allZonesSame.toString()); put("realScreen", s.realScreen.toString()); put("top", s.top.name)
            put("drawer", s.drawerApps.joinToString(","))
            s.map.forEach { (k, v) -> put("slot.$k", v.action.name + (v.pkg?.let { "|$it" } ?: "")) }
        }

        fun decode(m: Map<String, String>): EdgeSettings {
            val d = EdgeSettings()
            fun b(k: String, def: Boolean) = m[k]?.toBooleanStrictOrNull() ?: def
            val split = m["split"]?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let { ZoneSplit(it[0], it[1], it[2], it[3]).sane() } ?: d.split
            val slots = m.filterKeys { it.startsWith("slot.") }.mapNotNull { (k, v) ->
                val name = v.substringBefore('|'); val pkg = v.substringAfter('|', "").ifBlank { null }
                val a = EdgeAction.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                k.removePrefix("slot.") to SlotAction(a, pkg)
            }.toMap()
            return EdgeSettings(
                on = b("on", d.on), leftOn = b("leftOn", d.leftOn), rightOn = b("rightOn", d.rightOn),
                zonesOn = m["zones"]?.split(',')?.mapNotNull { n -> Zone.entries.firstOrNull { it.name == n } }?.toSet() ?: d.zonesOn,
                split = split,
                handleWidthDp = (m["width"]?.toIntOrNull() ?: d.handleWidthDp).coerceIn(WIDTH_MIN, WIDTH_MAX),
                sensitivity = (m["sens"]?.toFloatOrNull() ?: d.sensitivity).coerceIn(0.6f, 1.6f),
                holdMs = (m["hold"]?.toIntOrNull() ?: d.holdMs).coerceIn(HOLD_MIN, HOLD_MAX),
                haptics = b("haptics", d.haptics), showHandle = b("showHandle", d.showHandle),
                colour = GooColour.entries.firstOrNull { it.name == m["colour"] } ?: d.colour,
                allZonesSame = b("allZones", d.allZonesSame),
                map = slots,
                drawerApps = m["drawer"]?.split(',')?.filter { it.isNotBlank() }?.take(16) ?: d.drawerApps,
                realScreen = b("realScreen", false), top = TopPull.entries.firstOrNull { it.name == m["top"] } ?: d.top,
            )
        }
    }
}

/** Where Edge gestures' settings live: a small private preferences file the service listens to (no polling). */
object EdgeStore {
    private const val FILE = "edge_gestures"
    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun load(c: Context): EdgeSettings = EdgeSettings.decode(prefs(c).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap())
    fun save(c: Context, s: EdgeSettings) {
        val e = prefs(c).edit().clear()
        EdgeSettings.encode(s).forEach { (k, v) -> e.putString(k, v) }
        e.apply()
    }

    private const val TOOLS = "edge_tools"
    /** Which twelve buttons Quick tools has. */
    fun tools(c: Context): List<QuickTool> = QuickTool.read(c.getSharedPreferences(TOOLS, Context.MODE_PRIVATE).getString("order", null))
    fun saveTools(c: Context, l: List<QuickTool>) = c.getSharedPreferences(TOOLS, Context.MODE_PRIVATE).edit().putString("order", QuickTool.write(l)).apply()

    private const val NOTES = "edge_notes"
    /** Quick notes, newest first, at most 20, kept only on this phone. */
    fun notes(c: Context): List<String> = c.getSharedPreferences(NOTES, Context.MODE_PRIVATE).getString("notes", null)
        ?.split('\u001E')?.filter { it.isNotBlank() }.orEmpty()
    fun addNote(c: Context, text: String) {
        val t = text.trim(); if (t.isEmpty()) return
        val all = (listOf(t.replace('\u001E', ' ')) + notes(c)).take(20)
        c.getSharedPreferences(NOTES, Context.MODE_PRIVATE).edit().putString("notes", all.joinToString("\u001E")).apply()
    }
}

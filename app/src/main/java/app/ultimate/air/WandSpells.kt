package app.ultimate.air

import app.ultimate.BuildConfig

/**
 * The spells the watch's magic wand can cast, what each does to begin with, and what the watch says about it. The keys must match
 * the watch's Wand.Spell. Messages: "wand:on" / "wand:off", "wand:awake", "wand:faded", "wand:<spell>"; the phone answers
 * "wand:done" or "wand:locked". Pure, so it is tested.
 */
object WandSpells {
    data class Spell(val key: String, val label: String, val how: String, val first: String)

    val ALL = listOf(
        Spell("cast", "Cast forward", "Push your hand at the phone", if (BuildConfig.HAS_ORB) "alfie" else "home"),
        Spell("circle_right", "Circle", "Draw a circle, clockwise", "playpause"),
        Spell("circle_left", "Circle back", "Draw it the other way", if (BuildConfig.HAS_ORB) "keep" else "none"),
        Spell("left", "Flick left", "Swing your hand left and back", "previous"),
        Spell("right", "Flick right", "Swing your hand right and back", "next"),
        Spell("up", "Flick up", "Tip your hand up and back", "volume_up"),
        Spell("down", "Flick down", "Tip your hand down and back", "volume_down"),
        Spell("turn_right", "Twist right", "Turn your wrist right and back", "torch"),
        Spell("turn_left", "Twist left", "Turn your wrist left and back", "home"),
    )

    fun of(key: String) = ALL.firstOrNull { it.key == key }
    /** The part after "wand:", or null when it isn't about the wand or is something this version doesn't know. */
    fun parse(text: String): String? = text.takeIf { it.startsWith("wand:") }?.removePrefix("wand:")?.takeIf { k -> k in WORDS || of(k) != null }
    private val WORDS = setOf("on", "off", "awake", "faded")
}

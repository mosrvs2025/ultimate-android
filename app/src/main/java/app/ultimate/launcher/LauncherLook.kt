package app.ultimate.launcher

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import app.ultimate.core.Liquid

/**
 * A launcher "look" is not one setting but a handful of parts that can be mixed: the colours ([Accent] and [Backdrop]), the typeface,
 * how the clock is laid out, how the favourites are laid out, what the rail looks like and the shape icons are cut to. A [LookPreset]
 * sets all of them at once (Terminal, Paper, Zen...); any part can still be changed on its own afterwards, which makes a look of your own.
 */
enum class Face(val label: String, val family: FontFamily) {
    Default("Default", FontFamily.Default), Clean("Clean", FontFamily.SansSerif), Serif("Serif", FontFamily.Serif), Mono("Mono", FontFamily.Monospace),
}

enum class ClockLayout(val label: String) { Day("Big day"), Digital("Digital"), Terminal("Terminal"), Editorial("Editorial"), Pulse("Pulse"), Hidden("None") }

enum class FavLayout(val label: String) { List("List"), Numbered("Numbered"), Grid("Grid"), Pills("Pills"), Centered("Centered") }

/** The letter rail down the right edge: the liquid one that swells round the thumb, a quiet slim lit edge, plain letters, or nothing until it is touched. */
enum class RailStyle(val label: String) { Liquid("Liquid"), Slim("Slim lit"), Plain("Plain letters"), Hidden("Hidden") }

enum class IconShape(val label: String, val shape: Shape, val desaturated: Boolean = false, val ringed: Boolean = false) {
    AsIs("As they are", RectangleShape),
    Circle("Circle", CircleShape),
    Squircle("Squircle", RoundedCornerShape(30)),
    Ringed("Ringed", RoundedCornerShape(24), desaturated = true, ringed = true),
}

/**
 * HUD-specific tokens carried by every look so live surfaces (Sensors, Blueprint maps, Pulse launcher HUD)
 * read tokens rather than hardcoded one-off colours.
 */
@Immutable
data class HudTokens(
    val glow: Color,
    val grid: Color,
    val pulse: Color,
    val hazard: Color,
    val ok: Color,
) {
    companion object {
        fun forLook(accent: Palette, backdrop: Backdrop): HudTokens =
            forLight(accent, backdrop.light, backdrop.fg, isPulseBackdrop = backdrop == Backdrop.Pulse)

        fun forLight(accent: Palette, light: Boolean, fg: Color, isPulseBackdrop: Boolean = false): HudTokens = if (light) {
            HudTokens(
                glow = accent.a.copy(alpha = 0.16f),
                grid = fg.copy(alpha = 0.18f),
                pulse = accent.a,
                hazard = Color(0xFFB3261E),
                ok = Color(0xFF1B6E43),
            )
        } else {
            HudTokens(
                glow = accent.a.copy(alpha = 0.28f),
                grid = if (isPulseBackdrop) Color(0xFF1A2D3A) else fg.copy(alpha = 0.14f),
                pulse = accent.a,
                hazard = Color(0xFFFF6E6E),
                ok = Color(0xFF56F0A8),
            )
        }
    }
}

/**
 * What everything the launcher and HUD screens draw reads, so that a light look can have dark text and a mono look mono type:
 * the main and quiet text colours, whether the background is [light], the search panel's colour, the typeface, the rail style,
 * the icon shape, and HUD tokens ([glow], [grid], [pulse], [hazard], [ok]).
 */
@Immutable
data class LookTokens(
    val fg: Color,
    val dim: Color,
    val light: Boolean,
    val sheet: Color,
    val face: FontFamily,
    val rail: RailStyle,
    val iconShape: Shape,
    val hud: HudTokens = HudTokens.forLook(Accent.Aurora, Backdrop.Aurora),
    val desaturatedIcons: Boolean = false,
    val iconRing: Boolean = false,
) {
    val glow: Color get() = hud.glow
    val grid: Color get() = hud.grid
    val pulse: Color get() = hud.pulse
    val hazard: Color get() = hud.hazard
    val ok: Color get() = hud.ok

    companion object {
        val Default = LookTokens(
            fg = Color.White,
            dim = Liquid.dim,
            light = false,
            sheet = Color(0xF00A0E14),
            face = FontFamily.Default,
            rail = RailStyle.Liquid,
            iconShape = RectangleShape,
            hud = HudTokens.forLook(Accent.Aurora, Backdrop.Aurora),
            desaturatedIcons = false,
            iconRing = false,
        )
        val Pulse = LookTokens(
            fg = Backdrop.Pulse.fg,
            dim = Backdrop.Pulse.dim,
            light = false,
            sheet = Backdrop.Pulse.sheet,
            face = Face.Clean.family,
            rail = RailStyle.Slim,
            iconShape = IconShape.Ringed.shape,
            hud = HudTokens.forLook(Accent.Ice, Backdrop.Pulse),
            desaturatedIcons = true,
            iconRing = true,
        )
    }
}

/**
 * The same look as drawn on the dark panel search slides up in: a light look has dark text, which would vanish on that panel, so its text
 * becomes the paper colour (a dark look is already right).
 */
fun LookTokens.onSheet(): LookTokens = if (light) copy(
    fg = Color(0xFFF7F2E8),
    dim = Color(0xFFB9B1A0),
    light = false,
    hud = HudTokens.forLight(Accent.Amber, light = false, fg = Color(0xFFF7F2E8)),
) else this

fun LauncherSettings.tokens() = LookTokens(
    backdrop.fg, backdrop.dim, backdrop.light, backdrop.sheet, face.family, rail, iconShape.shape,
    HudTokens.forLook(accent, backdrop), iconShape.desaturated, iconShape.ringed,
)

val LocalLook = staticCompositionLocalOf { LookTokens.Default }

/** A ready-made look: a name, a line about it, and what it sets. Only the look's own parts are compared to tell which one is in use. */
class LookPreset(val id: String, val name: String, val blurb: String, val apply: (LauncherSettings) -> LauncherSettings)

object Looks {
    private fun LauncherSettings.parts(accent: Accent, backdrop: Backdrop, face: Face, clock: ClockLayout, fav: FavLayout, rail: RailStyle, icons: IconShape, style: HomeStyle = HomeStyle.Lists) =
        copy(accent = accent, backdrop = backdrop, face = face, clockLayout = clock, favLayout = fav, rail = rail, iconShape = icons, homeStyle = style)

    val galaxy = LookPreset("galaxy", "Galaxy", "A living sky: gas swirling round a bright core, stars that shift as you tilt, ripples where you touch") {
        it.parts(Accent.Aurora, Backdrop.Galaxy, Face.Default, ClockLayout.Day, FavLayout.List, RailStyle.Liquid, IconShape.AsIs).copy(drawerShowIcons = true)
    }
    val aurora = LookPreset("aurora", "Aurora", "The original: a soft glow and a liquid rail that swells round your thumb") {
        it.parts(Accent.Aurora, Backdrop.Aurora, Face.Default, ClockLayout.Day, FavLayout.List, RailStyle.Liquid, IconShape.AsIs).copy(drawerShowIcons = true, favouritesShown = 5)
    }
    val terminal = LookPreset("terminal", "Terminal", "Green on black, monospace, numbered favourites and a prompt for a clock") {
        it.parts(Accent.Phosphor, Backdrop.Terminal, Face.Mono, ClockLayout.Terminal, FavLayout.Numbered, RailStyle.Plain, IconShape.AsIs).copy(drawerShowIcons = false, favouritesShown = 6)
    }
    val paper = LookPreset("paper", "Paper", "Warm paper, ink and a serif: a quiet page with the date in large type") {
        it.parts(Accent.Ink, Backdrop.Paper, Face.Serif, ClockLayout.Editorial, FavLayout.List, RailStyle.Plain, IconShape.AsIs).copy(drawerShowIcons = true, favouritesShown = 5)
    }
    val zen = LookPreset("zen", "Zen", "Black, a big thin clock, three favourites in the middle and a rail that hides until touched") {
        it.parts(Accent.Mono, Backdrop.Black, Face.Clean, ClockLayout.Digital, FavLayout.Centered, RailStyle.Hidden, IconShape.Circle).copy(drawerShowIcons = true, favouritesShown = 3)
    }
    val tiles = LookPreset("tiles", "Tiles", "A grid of favourites as rounded tiles on deep blue, the way most launchers look") {
        it.parts(Accent.Ocean, Backdrop.Midnight, Face.Clean, ClockLayout.Digital, FavLayout.Grid, RailStyle.Liquid, IconShape.Squircle).copy(drawerShowIcons = true, favouritesShown = 8)
    }
    val dusk = LookPreset("dusk", "Dusk", "Plum and sunset, favourites as soft pills and round icons") {
        it.parts(Accent.Sunset, Backdrop.Dusk, Face.Clean, ClockLayout.Day, FavLayout.Pills, RailStyle.Liquid, IconShape.Circle).copy(drawerShowIcons = true, favouritesShown = 5)
    }

    val mirror = LookPreset("mirror", "Mirror", "Your own wallpaper behind everything, with its colours picked out for the glow and the rail") {
        it.parts(Accent.Wallpaper, Backdrop.Wallpaper, Face.Clean, ClockLayout.Digital, FavLayout.List, RailStyle.Liquid, IconShape.Squircle).copy(drawerShowIcons = true, favouritesShown = 5)
    }

    val pulse = LookPreset("pulse", "Pulse", "Dark HUD: near-black ambient glow, ice phosphor hairlines, thin seconds-arc clock and a quiet lit rail") {
        it.parts(Accent.Ice, Backdrop.Pulse, Face.Clean, ClockLayout.Pulse, FavLayout.List, RailStyle.Slim, IconShape.Ringed).copy(drawerShowIcons = true, favouritesShown = 5)
    }

    // Whole other arrangements of the home screen (see [HomeStyle]): the same parts, but the apps held in a different way.
    val pages = LookPreset("pages", "Pages", "Every app on swipeable pages in a grid, with a dock of favourites: the classic phone") {
        it.parts(Accent.Ocean, Backdrop.Midnight, Face.Clean, ClockLayout.Digital, FavLayout.Grid, RailStyle.Hidden, IconShape.Squircle, HomeStyle.Pages).copy(drawerShowIcons = true, favouritesShown = 4)
    }
    val hive = LookPreset("hive", "Hive", "Hexagon icons packed like a honeycomb on black, in amber") {
        it.parts(Accent.Amber, Backdrop.Black, Face.Clean, ClockLayout.Day, FavLayout.Grid, RailStyle.Hidden, IconShape.Circle, HomeStyle.Hive).copy(drawerShowIcons = true, favouritesShown = 5)
    }
    val dial = LookPreset("dial", "Dial", "A ring of apps round the corner your thumb rests in; spin it to find one") {
        it.parts(Accent.Aurora, Backdrop.Dusk, Face.Clean, ClockLayout.Digital, FavLayout.List, RailStyle.Hidden, IconShape.Circle, HomeStyle.Dial).copy(drawerShowIcons = true, favouritesShown = 5)
    }
    val metro = LookPreset("metro", "Metro", "A wall of big coloured tiles, wide and small, for the apps you use most") {
        it.parts(Accent.Sunset, Backdrop.Graphite, Face.Clean, ClockLayout.Editorial, FavLayout.Grid, RailStyle.Hidden, IconShape.AsIs, HomeStyle.Tiles).copy(drawerShowIcons = true, favouritesShown = 8)
    }
    val prompt = LookPreset("prompt", "Prompt", "A command line for a home screen: type a few letters of an app, press Enter") {
        it.parts(Accent.Phosphor, Backdrop.Terminal, Face.Mono, ClockLayout.Terminal, FavLayout.Numbered, RailStyle.Hidden, IconShape.AsIs, HomeStyle.Prompt).copy(drawerShowIcons = false, favouritesShown = 6)
    }

    val sketch = LookPreset("sketch", "Sketchbook", "Ink on paper: draw a letter anywhere and the apps that start with it bloom out") {
        it.parts(Accent.Ink, Backdrop.Paper, Face.Serif, ClockLayout.Editorial, FavLayout.List, RailStyle.Hidden, IconShape.Circle, HomeStyle.Sketch).copy(drawerShowIcons = true, favouritesShown = 5)
    }
    val bubbles = LookPreset("bubbles", "Bubbles", "Every app as a bubble on black; drag them around and the ones in the middle grow") {
        it.parts(Accent.Ice, Backdrop.Black, Face.Clean, ClockLayout.Digital, FavLayout.Grid, RailStyle.Hidden, IconShape.Circle, HomeStyle.Bubbles).copy(drawerShowIcons = true, favouritesShown = 7)
    }
    val shelves = LookPreset("shelves", "Shelves", "Apps sorted onto shelves for you, nothing to organise: talk, watch, photos, money, work") {
        it.parts(Accent.Meadow, Backdrop.Graphite, Face.Clean, ClockLayout.Day, FavLayout.List, RailStyle.Hidden, IconShape.Squircle, HomeStyle.Shelves).copy(drawerShowIcons = true, favouritesShown = 8)
    }

    val desktop = LookPreset("desktop", "Desktop", "Your wallpaper, widgets on top, a dense grid of icons and a dock; every app A–Z a pull away") {
        it.parts(Accent.Wallpaper, Backdrop.Wallpaper, Face.Clean, ClockLayout.Hidden, FavLayout.Grid, RailStyle.Hidden, IconShape.AsIs, HomeStyle.Desktop).copy(drawerShowIcons = true, favouritesShown = 5, suggestions = false)
    }

    val all = listOf(galaxy, aurora, terminal, paper, zen, tiles, dusk, mirror, pulse, pages, hive, dial, metro, prompt, sketch, bubbles, shelves, desktop)

    private fun LauncherSettings.sameLook(o: LauncherSettings) =
        accent == o.accent && backdrop == o.backdrop && face == o.face && clockLayout == o.clockLayout && favLayout == o.favLayout && rail == o.rail && iconShape == o.iconShape && homeStyle == o.homeStyle

    /** The preset [s] is exactly set to (in its look parts), or null when it is a mix of your own. */
    fun matching(s: LauncherSettings): LookPreset? = all.firstOrNull { it.apply(s).sameLook(s) }
}

/**
 * A look as a short line of text, to paste to another phone or a friend: `ULOOK1:Phosphor|Terminal|Mono|Terminal|Numbered|Plain|AsIs|6|false|Lists`.
 * It carries only the look's parts (plus how many favourites show and whether the lists show icons), never apps or anything personal.
 * Reading is forgiving: a name a newer version added that this one doesn't know falls back to the default for that part.
 */
object LookCode {
    private const val PREFIX = "ULOOK1:"
    /** Nine parts before home styles existed; the tenth is the home style. A code with nine still reads (it gets the original Lists style). */
    private const val PARTS = 10
    private const val OLD_PARTS = 9

    fun encode(s: LauncherSettings): String =
        PREFIX + listOf(s.accent.name, s.backdrop.name, s.face.name, s.clockLayout.name, s.favLayout.name, s.rail.name, s.iconShape.name, s.favouritesShown.toString(), s.drawerShowIcons.toString(), s.homeStyle.name).joinToString("|")

    private inline fun <reified E : Enum<E>> pick(name: String, default: E): E = enumValues<E>().firstOrNull { it.name == name } ?: default

    /** [base] with the look in [code] applied, or null if [code] isn't a look code at all. */
    fun apply(code: String, base: LauncherSettings): LauncherSettings? {
        val text = code.trim()
        if (!text.startsWith(PREFIX)) return null
        val p = text.removePrefix(PREFIX).split('|')
        if (p.size != PARTS && p.size != OLD_PARTS) return null
        val favs = p[7].toIntOrNull() ?: return null
        return base.copy(
            accent = pick(p[0], base.accent), backdrop = pick(p[1], base.backdrop), face = pick(p[2], base.face), clockLayout = pick(p[3], base.clockLayout),
            favLayout = pick(p[4], base.favLayout), rail = pick(p[5], base.rail), iconShape = pick(p[6], base.iconShape),
            favouritesShown = favs, drawerShowIcons = p[8].toBooleanStrictOrNull() ?: base.drawerShowIcons,
            homeStyle = if (p.size == PARTS) pick(p[9], base.homeStyle) else HomeStyle.Lists,
        ).clamped()
    }
}

package app.ultimate.holo

import kotlin.math.atan2

/**
 * Where everything sits for one frame: the two screen halves as real-size panels, the matrices to draw each half,
 * and where the little creature stands. Worked out from the view's size in pixels and the screen's pixel density,
 * so a panel is as many millimetres wide on the screen as it is in the world.
 */
data class HoloLayout(
    val widthMm: Float,
    /** Height of the top half (the wall), from the fold up. */
    val wallMm: Float,
    /** Depth of the bottom half (the floor), from the fold toward the viewer. */
    val floorMm: Float,
    val hingeDeg: Float,
    val eye: V3,
) {
    val flat get() = HoloMath.isFlat(hingeDeg)
    val wall get() = HoloMath.wall(widthMm, wallMm, hingeDeg)
    val floor get() = HoloMath.floor(widthMm, floorMm)
    /** Open flat there is no wall to stand against, so the scene sinks into a well this deep under the glass. */
    val floorY get() = if (flat) -WELL_MM else 0f
    /** The creature stands just in front of the fold; in the well it stands in the middle of the phone. */
    val anchor get() = V3(0f, floorY, if (flat) 0f else minOf(26f, floorMm * 0.4f))
    val wallMatrix get() = HoloMath.offAxis(wall, eye)
    val floorMatrix get() = HoloMath.offAxis(floor, eye)
    /** How far the creature turns (radians about the vertical) to face the viewer. */
    val faceTurn get() = atan2(eye.x - anchor.x, eye.z - anchor.z)

    companion object {
        const val WELL_MM = 30f
        private const val MM_PER_INCH = 25.4f

        /**
         * A layout for a [widthPx]×[heightPx] view whose fold is [creaseFromTopPx] pixels down from its top edge,
         * on a screen with [xdpi]/[ydpi] pixels per inch.
         */
        fun of(widthPx: Int, heightPx: Int, creaseFromTopPx: Int, xdpi: Float, ydpi: Float, hingeDeg: Float, eye: V3): HoloLayout {
            val crease = creaseFromTopPx.coerceIn(1, heightPx - 1)
            return HoloLayout(
                widthMm = widthPx / xdpi * MM_PER_INCH,
                wallMm = crease / ydpi * MM_PER_INCH,
                floorMm = (heightPx - crease) / ydpi * MM_PER_INCH,
                hingeDeg = hingeDeg,
                eye = eye,
            )
        }
    }
}

package app.ultimate.holo

/** What the hologram screen says, worked out without Android so it is tested. */
object HoloWords {
    /** How the phone is held, from the hinge sensor (null when the phone has no fold sensor). */
    enum class Pose { FLEX, FLAT, OTHER, NO_SENSOR }

    fun pose(hingeDeg: Float?): Pose = when {
        hingeDeg == null -> Pose.NO_SENSOR
        HoloMath.isFlat(hingeDeg) -> Pose.FLAT
        HoloMath.isFlex(hingeDeg) -> Pose.FLEX
        else -> Pose.OTHER
    }

    fun tip(pose: Pose, tracking: Boolean, faceSeen: Boolean, dark: Boolean): String {
        val hold = when (pose) {
            Pose.FLEX -> "The octopus stands on the bottom half, in front of the top half."
            Pose.FLAT -> "Open flat, the octopus sits in a well under the glass."
            Pose.OTHER -> "Fold the phone to about 90° and stand it on a table like a tiny laptop, or open it flat."
            Pose.NO_SENSOR -> "This phone has no fold sensor, so it is shown open flat: the octopus sits in a well under the glass."
        }
        val look = when {
            !tracking -> "Drag to look around, or tap the eye to follow your head with the front camera."
            dark -> "Too dark to see your eyes. Turn on a light, or face the screen toward one."
            !faceSeen -> "Looking for your eyes… keep your face in view of the front camera."
            else -> "Following your eyes. Move your head slowly; it works for one person at a time."
        }
        return "$hold $look"
    }

    const val CAMERA_NOTE = "Front camera on: used only to find your eyes. Nothing is recorded or saved."
}

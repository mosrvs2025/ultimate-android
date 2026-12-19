package app.ultimate.drive

/**
 * The small "Seat belt on?" reminder in Drive mode: once at the start of each drive, gone with a tap or a swipe, and never back
 * for the same drive. A repeated chime the cabin check heard brings it back once. It never says the belt is or isn't fastened:
 * the phone can't tell.
 */
object SeatbeltNudge {
    /** It fades on its own after this long, so it never sits on screen for a whole drive. */
    const val SHOW_FOR_MS = 3 * 60_000L

    /**
     * Whether to show it now. [drive] is the drive this screen is on (the dash cam's start time, or when Drive noticed you moving),
     * 0 with no drive. [dismissedDrive] is the drive it was last swiped away on; [shownSinceMs] when it first appeared on this drive.
     * [chimeAtMs] is when the cabin check last heard a repeating chime (0 for never); it brings the reminder back once if it was
     * dismissed before that.
     */
    fun show(enabled: Boolean, drive: Long, dismissedDrive: Long, dismissedAtMs: Long, shownSinceMs: Long, nowMs: Long, chimeAtMs: Long = 0): Boolean {
        if (!enabled || drive <= 0) return false
        val chimeAfterDismiss = chimeAtMs > 0 && chimeAtMs > dismissedAtMs && chimeAtMs >= drive
        if (dismissedDrive == drive && !chimeAfterDismiss) return false
        if (chimeAfterDismiss) return nowMs - chimeAtMs < SHOW_FOR_MS
        return shownSinceMs <= 0 || nowMs - shownSinceMs < SHOW_FOR_MS
    }
}

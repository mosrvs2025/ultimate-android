package app.ultimate.edge

/**
 * The battery self-check on the settings page: plain facts about what Edge gestures costs right now, worked out from the
 * settings and what the service reports (so they are true, not marketing). Unit-tested.
 */
object EdgeBatteryCheck {
    const val ONE_HAND = "com.samsung.android.sidegesturepad"
    fun oneHand(c: android.content.Context) = runCatching { c.packageManager.getApplicationInfo(ONE_HAND, 0).enabled }.getOrDefault(false)

    data class Fact(val text: String, val ok: Boolean = true)

    /** [windowsNow] is how many handle windows the service has open (-1 when it isn't running). */
    fun facts(s: EdgeSettings, serviceOn: Boolean, windowsNow: Int, oneHand: Boolean = false): List<Fact> {
        // Top and bottom on with middle off is two strips per edge, so count what the service actually lays out.
        val strips = if (windowsNow >= 0) windowsNow else EdgeLayout.windowCount(s)
        val span = ((s.split.sane().end - s.split.sane().start) * 100).toInt()
        return buildList {
            if (!serviceOn) add(Fact("Off: no windows, nothing running, zero battery.", true))
            else add(Fact("At rest: $strips thin strip${if (strips == 1) "" else "s"}, ${s.handleWidthDp} dp wide, covering $span% of the edge. Touches beside them go straight to your app."))
            if (s.top != TopPull.OFF) add(Fact("One more strip lies over the status bar for the pull from the top. It draws nothing."))
            add(Fact("Draws only while your finger is down: the goo window is added on the first move and removed ~0.2 s after you let go."))
            add(Fact("No polling, no timers left running, no wakelocks, no location, no sensors, no network."))
            add(Fact("Listens to no screen events (other accessibility apps often process every scroll and tap)."))
            add(Fact("Hides its strips while the screen is off and comes back when you unlock."))
            if (oneHand) add(Fact("One Hand Operation + is installed too. While both are on they fight over the same swipes and you pay for both: turn that one off.", false))
            if (s.handleWidthDp > 24) add(Fact("Wide handles (${s.handleWidthDp} dp) catch more accidental touches; 10–16 dp is plenty for most thumbs.", false))
        }
    }
}

package app.ultimate.edge

/** What an action needs beyond the Edge gestures switch itself. */
enum class Need(val label: String) {
    NONE("Works as soon as Edge gestures is on"),
    WRITE_SETTINGS("Needs \"Modify system settings\" (asked once, the first time)"),
}

/** How the action picker groups actions. */
enum class ActionGroup(val label: String) { NAVIGATION("Navigation"), SYSTEM("System"), MEDIA("Media"), PANELS("Panels"), APPS("Apps"), EXTRAS("Extras") }

/**
 * Everything a gesture slot can do. [limit] is an honest note where Android or One UI limits it (shown in the picker and docs);
 * blank means it simply works.
 */
enum class EdgeAction(val label: String, val group: ActionGroup, val needs: Need = Need.NONE, val limit: String = "") {
    None("Nothing", ActionGroup.NAVIGATION),
    Back("Back", ActionGroup.NAVIGATION),
    Home("Home", ActionGroup.NAVIGATION),
    Recents("Recent apps", ActionGroup.NAVIGATION),
    PreviousApp("Previous app", ActionGroup.NAVIGATION, limit = "Opens Recents twice quickly, which most phones (One UI too) treat as \"switch to the last app\"."),
    ScrollToTop("Scroll to top", ActionGroup.NAVIGATION, limit = "Scrolls the first list on screen back up; some apps draw their own lists and ignore it."),
    ScrollToBottom("Scroll to bottom", ActionGroup.NAVIGATION, limit = "Scrolls the first list on screen down; an endless one only goes further."),
    Screenshot("Screenshot", ActionGroup.SYSTEM, limit = "Android 9 and newer."),
    RecordScreen("Record the screen", ActionGroup.SYSTEM, limit = "A small card to start it; the same swipe stops it. Android asks before every recording."),
    Notifications("Notifications", ActionGroup.SYSTEM),
    QuickSettings("Quick settings", ActionGroup.SYSTEM),
    Flashlight("Flashlight", ActionGroup.SYSTEM, limit = "No camera permission needed. Off while the camera app is using the flash."),
    LockScreen("Lock / screen off", ActionGroup.SYSTEM, limit = "Android 9 and newer. After locking this way, fingerprint unlock still works; Smart Lock may ask for your PIN."),
    PowerMenu("Power menu", ActionGroup.SYSTEM),
    SplitScreen("Split screen", ActionGroup.SYSTEM, limit = "Only for apps that allow split screen."),
    VolumePanel("Volume panel", ActionGroup.SYSTEM),
    Brightness("Brightness", ActionGroup.SYSTEM, Need.WRITE_SETTINGS, "Opens Quick tools, with the brightness slider on top. Moving it turns adaptive brightness off."),
    MediaPlayPause("Play / pause", ActionGroup.MEDIA),
    MediaNext("Next track", ActionGroup.MEDIA),
    MediaPrevious("Previous track", ActionGroup.MEDIA),
    RecentList("Last apps by your thumb", ActionGroup.PANELS, limit = "Keep your finger down, slide to an app and let go. Needs Usage access, asked for the first time. Android lets only its own Recent apps screen close apps."),
    AppDrawer("Floating app drawer", ActionGroup.PANELS),
    QuickTools("Quick tools panel", ActionGroup.PANELS),
    Terminal("Drop-down terminal", ActionGroup.PANELS, limit = "Your shells over any app, with your own commands one tap away."),
    Shade("Ultimate's shade", ActionGroup.PANELS, limit = "Your controls, music and notifications in home's colours, over any app."),
    Chakra("Open Chakra", ActionGroup.APPS),
    LaunchApp("Open an app", ActionGroup.APPS),
    Paste("Paste", ActionGroup.EXTRAS, limit = "Pastes into the text box you're typing in; nothing happens where no box has focus."),
    QuickNote("Quick note", ActionGroup.EXTRAS, limit = "A small note card over any app. Notes stay on this phone."),
    ReachDown("Reach down", ActionGroup.EXTRAS, limit = "Pulls the notifications down to your thumb; do it again within 2 seconds for quick settings."),
    ;

    companion object {
        /** The actions in picker order, grouped. */
        fun grouped(): List<Pair<ActionGroup, List<EdgeAction>>> = ActionGroup.entries.map { g -> g to entries.filter { it.group == g } }
    }
}

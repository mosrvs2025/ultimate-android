# Edge gestures (2.49.0)

A battery-light replacement for Samsung Good Lock's **One Hand Operation+** (OHO+). On Moe's Galaxy Z Fold6, OHO+ was using
46.4% of the battery. Edge gestures does the same job with thin edge handles, a gooey thumb-following animation and a
swipe/hold action for every slot, and is built so that at rest it costs essentially nothing.

Editions: **Ultimate** and **Ultimate+** (so also Ultimate Companion). Turn it on in Android Settings › Accessibility ›
Installed apps › **Ultimate Edge gestures**, then set it up in Ultimate › Settings › **Edge gestures**.

## Gestures

Each edge (left, right) has three zones (top, middle, bottom; default 15–85% of the height, split at 38% and 62%). In each
zone there are three directions (straight in, diagonal up, diagonal down) and two variants (a short swipe, or swipe and hold:
stop for `holdMs`, default 320 ms, until the goo collapses into a solid circle). That is 36 slots; with **All zones same**
(default on) the three zones share the six slots of their edge.

Classification (`edge/EdgeClassifier.kt`, unit-tested): the finger must travel inward at least 36 dp ÷ sensitivity
(0.6–1.6). Under 30° from horizontal is straight, 30–75° is diagonal, steeper is a vertical drag and is ignored.

### Default map (after Moe's OHO+ setup)

| Edge | Direction | Swipe | Swipe & hold |
| --- | --- | --- | --- |
| Right | Straight | Screenshot | **Quick tools** (Recent apps before 3.92.0) |
| Right | Diagonal up (middle → top-left) | **Flashlight** | Floating app drawer (4×4) |
| Right | Diagonal down | Record the screen | Last apps by your thumb |
| Left | Straight | Back | Previous app |
| Left | Diagonal up | Paste (with a "Paste" pill) | Quick note |
| Left | Diagonal down | Reach down | Play / pause |

![Quick tools by the thumb](screenshots/edge-quick-tools.png) ![Choosing another button](screenshots/edge-quick-tools-swap.png) ![The last apps by your thumb](screenshots/edge-recent-list.png) ![The record card](screenshots/edge-record.png)

## Actions and their limits

| Action | Works / limits |
| --- | --- |
| Last apps by your thumb | Opens while you hold: slide the same finger to an app and let go, or let go and tap. Pin the ones you always want. Which apps you used is read once, when it opens (Usage access). Closing apps is left to Android's own Recent apps screen (*All open apps*): no other app may do that. |
| Record the screen | A card with what it hears and your face; the same swipe stops it. Android asks before every recording. |
| Back, Home, Recent apps, Notifications, Quick settings, Power menu | Global accessibility actions. Work on One UI. |
| Screenshot | Android 9+. The goo is removed before the capture so it isn't in the picture. |
| Lock / screen off | Android 9+. Fingerprint unlock is expected to keep working; Smart Lock may ask for the PIN once (not yet checked on One UI). |
| Split screen | Only for apps that support multi-window; otherwise a "This app can't split" pill. |
| Previous app | Recents twice, 180 ms apart. Approximate: One UI usually switches to the last app, but timing can vary. |
| Flashlight | `CameraManager.setTorchMode`. **No camera permission.** Unavailable while the camera app owns the flash. |
| Paste | Asks the focused text box to paste (`ACTION_PASTE`): the app pastes itself, Ultimate never reads the clipboard. Nothing happens without a focused box. |
| Scroll to top | Scrolls the first scrollable view back up to 12 pages. Apps that draw their own lists (games, some web views) ignore it. |
| Play / pause, Next, Previous | Media key events through `AudioManager`. Go to whichever app holds the media session. |
| Volume panel | Shows the system volume panel. |
| Brightness | Opens Quick tools, with the brightness slider on top. Needs **Modify system settings** (already declared by the app; asked once). Moving the slider switches adaptive brightness off (Android only accepts a manual level). |
| Floating app drawer | 16 apps you pick (default: first 16 A–Z). Icons load only when it opens. |
| Quick tools | Comes out of the edge by your finger: brightness (the sun switches adaptive brightness), volume, music, to the top or bottom of the page, and 12 buttons. Hold a button to put another in its place. **Quiet** is Do Not Disturb (allowed once), **Screen off** steps through 30 s to 10 min. **Wi-Fi** opens the Wi-Fi panel and **Bluetooth** opens Bluetooth settings: Android 10+/13+ don't let apps switch them. **Mute** switches ring ↔ vibrate (opens sound settings when Do Not Disturb rules forbid it). **Rotation** needs Modify system settings. **Record** opens Quick settings so the recorder tile is one tap away: there is no public API to start One UI's screen recorder. |
| Open an app | Any launchable app. |
| Quick note (original) | A small floating card with a text box; the last 20 notes stay in the app's private storage. |
| Reach down (original) | One-handed pull-down: opens notifications; the same gesture again within 2 s opens quick settings. |

## Pull down from the top (3.54.0)

Android lets no app restyle or replace its own shade. What an accessibility service may do is lie over the status bar, so with
**Pull down from the top** set to *Left half* or *Whole edge* one more transparent strip, as tall as the status bar, takes the pull and
brings down `launcher/UltimateShade.kt` in its own window. It is **off** until you choose it. *Left half* leaves the right half to
Android; with *Whole edge*, "Android's own" at the bottom of the shade opens Android's quick settings. There is no strip on the lock
screen or on a phone lying on its side. A tap on the strip does nothing, so an app that scrolls to its top on a status bar tap won't.
The same shade is a swipe down on home (Settings, Gestures), which needs no accessibility service.

- It follows the finger both ways (`ShadePull`; what a let-go does is `ShadeMath.opens`) and blurs what is behind it where the phone can.
- Real controls: torch, ring or vibrate, Do Not Disturb (asked once), rotation and brightness (Modify system settings, asked once),
  volume, player. Internet and Bluetooth open Android's own pages, because apps can't switch them. No state is shown for those two.
- Notifications are what `NotificationCatcher` already counts for the helper: not silent or standing ones. Push aside to clear, or
  use the dots for the app's own buttons, reply included. A reply goes straight to the app and is kept nowhere.

Checked with `ShadeMathTest`, `ShadeShotsTest` and `LauncherSettingsBehaviourTest`. **Not tried on a phone:** whether One UI hands the
strip the pull in every app, blur speed, and replying with the keyboard over other apps.

![The shade](screenshots/shade.png) ![Unfolded](screenshots/shade-unfolded.png)

## One switch, and taking over from One Hand Operation +

- **Edge gestures** at the top of the page turns the handles on and off (`EdgeSettings.on`). Off, there are no strips at all.
- With Samsung's One Hand Operation + installed, a card offers *Uninstall it* (Android asks) or *Just switch it off* (opens the app; an
  app can't switch another one off, so it asks whether you did). *Like One Hand Operation +* on an edge sets that edge's gestures to a known
  One Hand set-up, with Undo; each zone's actions can still be changed. Handle length and position are sliders.
- **Before and since.** Once it is gone, `EdgeSwap` compares battery use per hour before and after, split into screen on and off
  (`SwapMath.pace`, least squares over the app's own battery samples). It says nothing until there are 3 hours of screen on or 12 hours in
  all. This is the whole phone's use, so other things you did count too; Android doesn't tell one app what another used.

## Battery design

- **One accessibility service, listening to nothing.** `accessibilityEventTypes` is `typeAnnouncement` (practically never sent).
  The one exception is a screen recording with *Show my taps* on: then it hears presses, for the ring around them, until the recording ends. Services that process every window-content/scroll event are a common cause of
  accessibility battery drain.
- **At rest: two transparent strip windows** (`TYPE_ACCESSIBILITY_OVERLAY`, so no "Display over other apps"), default 14 dp
  wide; neighbouring zones merge into one strip. They draw nothing unless "Show handles" is on. Touches next to them go
  straight to the app.
- **The goo draws only while a finger is down.** It lives in a separate, untouchable full-screen window that is added on the
  first move and removed after a ≤200 ms snap-back. The renderer is a plain Canvas `View` (no Compose, no RenderEffect) that
  invalidates only on touch moves and during that snap-back.
- **No polling, timers or wakelocks.** Hold detection is one `Handler.postDelayed`, replaced on each real movement.
  Settings changes arrive via `OnSharedPreferenceChangeListener`, torch state via `TorchCallback`.
- **Screen off:** a dynamically registered receiver cancels any gesture, closes panels and removes the strips; they come back
  on unlock (`USER_PRESENT`, or `SCREEN_ON` with no keyguard). Fold/unfold and rotation re-lay the strips.
- **Settings changes are coalesced.** One save fires a change per key; the service folds them into one reload and only
  re-adds the strips when their layout (edges, zones, split, width) changed.
- **Screen size is read when the strips are laid out**, not on every touch move.
- **Panels exist only while open.**
- The settings page shows a live **battery self-check** (`EdgeBatteryCheck`) built from the actual settings and the number of
  windows the service reports.

## Permissions

No new `<uses-permission>`. Edge gestures uses the **Accessibility** switch (for global actions and the overlay windows) and,
only for Brightness/Rotation, the already-declared **Modify system settings**. `canRetrieveWindowContent` is on solely so Paste
and Scroll to top can act on the focused/scrollable node when you trigger them.

`canTakeScreenshot` is for one thing: **The real screen** (home settings › Effects), off until you turn it on. Then a swipe set to
Home takes one picture just before pressing Home, and home plays it away. It is only taken when Ultimate is the home app, an app
is in front and the effect is on; it goes straight to home in memory, is dropped after two seconds at most, and is never written
anywhere. Apps that block pictures come out black, and then home plays the plain card. Home never waits longer than 220 ms for it.

## Notes

- The launcher's letter rail (Home screen › letter rail) also sits on the right edge. If you use both, turn off the right
  edge's middle zone or the rail.
- Not yet verified on a real Fold6: tested with JVM unit tests (classifier, geometry, settings, layout, battery facts) and
  Roborazzi screenshots. Hardware check: turn it on, try every default slot, then compare Settings › Battery after a day.
- With One UI gesture navigation, the system Back swipe also lives on both edges. The handles ask Android to exclude their area
  from system gestures (`systemGestureExclusionRects`, honoured up to 200 dp per edge), so the default middle strip should win;
  check on the Fold6 and narrow the zones if the system still takes some swipes.
- Panels take focus while open, so Back closes them. Holding a button in Quick tools also shows the way to all swipe settings.

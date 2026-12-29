# Launcher looks (2.30.0; living looks and wallpaper colours 2.31.0; home cards 2.32.0)

Code: `launcher/LauncherLook.kt` (parts, tokens, presets, share code), `launcher/LauncherClock.kt` (the clock layouts),
`launcher/LauncherScreen.kt` (favourites layouts, app-row variants, rail styles), `launcher/LauncherSettings.kt` (the settings and
their storage), `launcher/LauncherSettingsSheet.kt` (the Themes page).

## A look is parts, not a colour

Before, a "theme" was two accent colours and a background; every theme was the same arrangement in different paint. Now a look is
a set of parts, each its own setting, and a preset sets them all at once:

| Part | Choices |
| --- | --- |
| Colours | `Accent` (the pair of colours): Aurora, Sunset, Ocean, Meadow, Rose, Ember, Phosphor, Amber, Mono, Ink |
| Background | `Backdrop`: Aurora, Black, Graphite, Midnight, Dusk, Terminal, Paper, the phone's wallpaper. Each carries its text colours too. |
| Typeface | Default, Clean (sans), Serif, Mono |
| Clock | Big day (the original), Digital, Terminal, Editorial, None |
| Favourites | List (the original), Numbered, Grid, Pills, Centered |
| Letter rail | Liquid (the original), Plain letters, Hidden until touched |
| Icon shape | As they are, Circle, Squircle |

Presets (`Looks.all`): **Aurora** (the original; the default settings *are* Aurora, so nobody's launcher changes), **Terminal**,
**Paper**, **Zen**, **Tiles**, **Dusk**. Any single part changed afterwards makes a look of your own (`Looks.matching` returns null
when the parts match no preset; how many favourites show is deliberately not part of what makes a look).

## How it is drawn

Everything the launcher draws reads `LookTokens` (`LocalLook`) instead of hard-coded white: the main and quiet text colours, whether
the background is light, the search panel's colour, the typeface, the rail style, the icon shape. Two consequences worth knowing:

- **A light look** (Paper) has dark text, and the status bar and navigation bar icons are switched to dark with it
  (`WindowCompat`). The search panel is dark whatever the look, so there a light look's text becomes paper-coloured and its dark
  accent becomes amber (`LookTokens.onSheet`).
- **The edge rail** (the rail that slides over other apps) sits on a dark scrim, so it always keeps light text; it takes only the
  look's typeface, icon shape and rail style (a hidden rail would be invisible over another app, so it is drawn as plain letters).

New settings are stored as plain strings under the existing `x.<name>` keys, so an older install's settings and a value a later
version adds both fall back to the default instead of failing (`SettingsCodec.extras` / `withExtras`).

## Sharing a look

A look as one line of text: `ULOOK1:Phosphor|Terminal|Mono|Terminal|Numbered|Plain|AsIs|6|false` (accent, background, typeface,
clock, favourites, rail, icon shape, favourites shown, icons in the lists). Copy it on the Themes page, paste it on another phone.
Only the look travels: never apps, hidden apps or gestures. Reading is forgiving (an unknown name keeps what was there; a
non-look text is refused).

## How it was checked

Unit tests: every preset is different and recognised once applied; the default settings are the Aurora look; each look's
settings store and read back; text contrast on every background (main text 7:1, quiet 3:1) and on the search panel for every look;
share codes round-trip and junk is refused. And, new in this release, **the renderings were looked at**: `screenshots.yml` (a
by-hand workflow) renders the Compose screenshot tests on GitHub's runners and attaches the images. Looking at them found four
real problems that no unit test would have: Zen's clock was left-aligned over centred favourites, Terminal's date wrapped awkwardly,
the look-card previews drew hard squares, and (the important one) in Paper the search results were dark ink on a dark panel.

## Not yet verified

On a phone: how a look feels under the thumb (the rail styles above all), the dark status-bar icons in Paper, and every look with
real icons (the renderings use sample apps with placeholder discs).

## Ideas this leaves room for

Looks that change by themselves (by time of day, Focus, activity, a rule); home cards that show Ultimate's own data (activity
rings, heart rate, a mesh camera); "match my wallpaper" colours; any colour, not just the presets; a look editor with saved slots.


## Living looks (2.31.0)

Code: `launcher/LivingLook.kt` (rules, all plain arithmetic), `health/ActivityGlance.kt` (today's step count, for the goal rule),
`LauncherRepo.living` / `tick()` / `refreshSignals()`.

A **rule** is "when" plus "which look": a time window (`Between(from, to)` in minutes after midnight, wrapping midnight when `from > to`,
so 22:00 to 06:00 works; `from == to` never applies), **while a focus session runs** (running and not paused), or **once today's step
goal is reached** (until midnight). The look is a preset id (`zen`) or a whole `ULOOK1:` code, so a look of your own can be used.

- The look you pick yourself stays your **everyday look** (`repo.settings`). `repo.living` is that with the first applying rule's look on top;
  the home screen and the edge rail draw `living`, the Themes page edits `settings`. A rule changes only the look's parts: hidden apps,
  gestures, favourites and the rules themselves are never touched.
- Rules are checked top to bottom, the first that applies wins; a rule whose look can't be read is skipped. Up to six rules; the Themes
  page has one-tap starting points (Zen at night, Paper by day, Terminal while focusing, Dusk when the goal is reached), move up/down and
  remove, and a small builder with 30-minute steppers.
- The signals are read every 30 seconds while the home screen is up (and each time you come home): the clock, `UltimateApp.focus.current`,
  and `ActivityGlance.goalReached`. The step count is read from Health Connect at most every five minutes, only when a goal rule exists,
  and only if the steps permission was already given (the launcher never asks); with no permission the goal simply never "is reached".
- Stored as one `x.rules` string (`t1320-360@zen` per line; `focus@terminal`; `goal@dusk`). Damaged or future-version lines are dropped,
  the rest kept.

## Colours from the wallpaper (2.31.0)

Code: `launcher/WallpaperPalette.kt`, `LauncherRepo.watchWallpaper()`.

`Accent.Wallpaper` ("From wallpaper") takes the colours the phone itself found in the wallpaper (`WallpaperManager.getWallpaperColors`:
primary, secondary, tertiary) and picks two: the most colourful leads, the second is a clearly different hue (or the first turned 38 degrees
when the picture has only one colour). Wallpaper colours are often dark or washed out, so each is moved in lightness, keeping its hue,
until it is at least **4.5:1** against the lightest dark background (and against Paper's page on a light look). The result lives in
`WallpaperInk` as Compose state, so the glow, rail and highlights change the moment the wallpaper (or a look's background) changes. With no
wallpaper colours it is the original teal and violet. It is shareable in a look code (the other phone uses its own wallpaper).
The **Mirror** look pairs it with the phone's wallpaper as the background.


## Home cards (2.32.0)

Code: `launcher/HomeCards.kt` (the cards and their wording), `health/HeartGlance.kt` (the heart read and its words),
`LauncherRepo.cards` / `refreshCards()`, `LauncherSettings.cards`.

Three cards under the clock, each **off until switched on** (Settings, Home screen, Cards; stored as `x.cards`, so an old install has none):

| Card | Shows | Tap opens |
| --- | --- | --- |
| Activity | the three rings, today's steps, active time, and "+1,200 vs usual" against your usual day (`ActivityMath`) | Timeline, Activity tab (`EXTRA_SOURCE` = `activity`) |
| Heart | the newest heart rate if it is under 6 h old, else the resting rate, with how old it is | Health |
| Cameras | "Kitchen camera" or "2 cameras", who is sharing, and how many are being watched from this phone | Mesh |

- Drawn in the look being worn (text colours, typeface, accent), as small rounded blocks with ellipses instead of clipping. A card with
  nothing to say (no camera sharing) is not drawn.
- The launcher **never asks for permission**. Activity reads through `ActivityRepo`; Heart through `HeartGlance` (newest sample in 3 days,
  newest resting rate in 4 days, kept for two minutes). Without Health Connect or the permission the card says "Tap to allow ..." and a tap
  opens the matching page. Cameras reads `CamNodes.list()` (the owner's own mesh devices that chose to share), never frames, and is empty
  in editions without the mesh.
- The cards refresh about every minute while the home screen is up, only for the cards that are on.

Checked: `HomeCardsTest` (wording, short pace line, camera lines, storage), and renders of all three cards in Aurora, Terminal and Paper,
which led to shorter copy. Not checked on a phone with real data.

### Back in the launcher settings (2.32.0 fix)

`HomeActivity` used to override the old `onBackPressed()` with an empty body. Phones that deliver Back the old way (Android 13 and 14 for an
app that hasn't opted in to predictive back) call that method, so Back never reached the Compose `BackHandler`s of the settings pages, the
edit panel, search or the letter list; only the on-screen arrow worked. It now adds one always-enabled no-op `OnBackPressedCallback` before the
screen is composed (so the screen's own handlers, added later, are asked first and bare home still never closes).

Which page is open is now owned by `LauncherHome`, with a single `BackHandler` using `SettingsBack.next` (page to list, list to home).
`SettingsBackTest` covers those rules and reads `HomeActivity.kt` to check the old override is gone. A CI run of a Compose test that pressed
Back through a dispatcher showed the handler does run and clears the page, but that test made `HostsScreenTest` (Robolectric, run after it)
stall on "not idle" even when it passed (confirmed by a run without it: 1149 tests, 0 failures), so it was removed. Not tried on a phone.

## Saved looks and QR (2.33.0)

Code: `launcher/LookSlots.kt` (`LookSlot`, `LookSlots`, `LookQr`), the Your looks card and QR dialog in `LauncherSettingsSheet.kt`.

- **Saved looks**: up to `LookSlots.MAX` (8), each a name (at most 24 characters, tabs/newlines cleaned so the stored lines can't break) and the
  whole look as a `ULOOK1:` code. A saved look is a copy of the look's parts, never a pointer to a preset, so changing the presets in a later version
  can't change it. Saving under a name already used (any case) replaces it; a full list refuses a new name but can still replace one. Stored as one
  string, `x.slots`, one `name<TAB>code` per line; reading drops any line that isn't a name and a readable look.
- **Wear / QR / delete** per saved look; the card also shows a small preview of the look being worn and suggests a name (the preset's name, or
  "My look", numbered until free).
- **Rules can wear a saved look**: the rule builder lists them next to the presets (the rule stores the look's code, so deleting or renaming the saved
  look later doesn't break the rule); `LivingLook.lookName(code, slots)` shows the saved name.
- **QR**: `LookQr.cells(code)` draws the code with zxing (already a dependency for Send), shown on white at 260 dp with a quiet border;
  `LookQr.decode(pixels, w, h)` reads a QR out of a picture's pixels and accepts it only if it is a look code. Reading is from a picture the owner
  picks (`GetContent`, decoded on the phone like the SSH key scan); there is no live camera scan yet. Only the look is in the code.

Checked: `LookSlotsTest` (storage, damage, replace/full/delete, names, rule wearing a saved look, a look surviving being drawn and read back as a QR,
a non-look QR and a blank picture refused, QR size small enough to scan from a screen) and a render of the QR. The Themes page with saved looks was
also rendered on a CI runner. Not tried on a phone: scanning a real screenshot or photo.

### Back, second attempt (2.33.1)

The first fix (2.32.0) did not cure it on the owner's phone and the cause could not be reproduced. 2.33.1 adds a second route and a probe:
`HomeActivity` registers an `OnBackInvokedCallback` at `PRIORITY_OVERLAY` (API 33+) that counts the press (`LauncherBack.presses`) and calls
`onBackPressedDispatcher.onBackPressed()` itself, so the screen's handlers run even if the platform's registration of the activity's own callbacks
was the thing failing; below API 33, and for a hardware Back key, `onBackPressed()` is overridden to count and call `super`. The foot of every
launcher settings page showed "Back pressed N times since the launcher started" while the cause was unknown. The owner confirmed Back works with this
route (2.33.1 and later), so 2.35.0 removes that line; the press counting itself stays in `HomeActivity` (it is how Back is routed).

## Home styles (2.34.0)

Code: `launcher/HomeStyleMath.kt` (the `HomeStyle` enum and `StyleMath`, plain arithmetic), `launcher/HomeStyles.kt` (the drawing), the wiring in
`LauncherScreen.kt` (`styled`), the Home style row and `MiniStyle` previews in `LauncherSettingsSheet.kt`.

The look part `homeStyle` is separate from `favLayout`: the original (**Lists**) is a list of favourites and the liquid letter rail; the others
hold every app themselves, so the rail is not drawn and the room it took is used.

| Style | What it is | Notes |
| --- | --- | --- |
| Pages | grid of every app, `HorizontalPager`, page dots, a dock of favourites | cells fit the area (`StyleMath.gridFit`: 3 to 6 columns, at least 2 rows) |
| Hive | hexagons packed like a honeycomb, scrolling | rows of `hiveCols`; odd rows pushed half a cell; each row's box is 3/4 of a hexagon so the next tucks in |
| Dial | an arc from 180 to 270 degrees round the bottom-right corner, drag to spin | centre half an icon in from the corner so the ends are whole; `dialSelected` is the middle app, a tick when it changes |
| Metro (`HomeStyle.Tiles`) | favourites as coloured tiles: one large, then small, small, wide, ...; All apps at the end | `StyleMath.tilePlan`; text colour chosen for contrast on the tile |
| Prompt | a command line: favourites numbered, typing filters (`LauncherMath.search`), Enter opens the top match, a bare number opens that line | output sits at the bottom with the input, nearest the thumb; `imePadding` |

Press and hold on any cell gives the menu (favourite, app info); carrying an app to another device is only in the Lists style. Five new
looks (Pages, Hive, Dial, Metro, Prompt) use the styles; the older presets set `homeStyle` to Lists, so choosing one puts the list back.
The style is the tenth part of a look code (`...|true|Hive`); a nine-part code still reads and means Lists, an unknown style keeps what was there.

Checked: `HomeStyleMathTest` (pages hold every app once, grid fit limits, hive rows, dial angles/clamp/selection/turning across the 0/360 seam,
tile rhythm, prompt list/pick/Enter, style stored and shared), and renders of all five styles and of every look card, which found the dial's end
icons cut by the screen edge. Not tried on a phone.

### Web search from the launcher's search

`LauncherRepo.webSearch(query, engine)`: for Google, the phone's own `ACTION_WEB_SEARCH` first, then the results page in the browser
(`SearchEngine.url`, the query URL-escaped); other engines (DuckDuckGo, Bing, Brave) open their results page; with no browser a toast says so.
Enter in the search box opens the best app match, or searches the web when there is none and web search is on (the button then reads Search).
The engine is the setting `searchEngine` (Settings, Search). Before, the row's failure was silent and Enter on a miss did nothing.

## Look studio (2.35.0)

Code: `launcher/LookStudio.kt` (pending / commit / name / readable accents / shuffle, plain logic), and in `LauncherSettingsSheet.kt` the draft state,
`StudioHeader`, `LookHero`, `PartTiles` and `LookThumb` (the look drawn small, now with a `scale`).

Themes and Wallpaper share one **draft** held in the sheet: every choice edits it, the header shows it (cross-fading between looks) and the real
launcher is untouched until **Apply** (`LookStudio.commit` = the look's code applied on top of the real settings, so apps, gestures, rules and saved
looks are never overwritten). **Undo** drops the draft; leaving the two pages drops it too. **Shuffle** (`LookStudio.shuffle`) picks every part at
random, only accents readable on the chosen background (3:1 for both colours; the wallpaper's own pair is always allowed), no hidden clock, no rail
with a styled home, and never the look it started from. Saved looks, pasted codes and QR pictures go into the draft rather than being worn.

`LookThumb` lays its subtree out at a scaled `Density`, so text and shapes stay sharp and the layout size follows. `PartTiles` draws each option as
your look with only that part changed (typefaces and icon shapes draw themselves, since a whole tiny screen says little there). Favourites and the
letter rail rows appear only for the Lists style. The first page of settings shows the look you are wearing.

Checked: `LookStudioTest`, and renders of the hub, Themes (applied, pending, very tall) and Wallpaper (`StudioShotsTest`). Not tried on a phone.

## Studio on every page, and Peek (2.36.0)

Code: `LookStudio.kt` (`commit`, `pending`), `Gestures.kt` (`swipe`), the draft, `PeekBar` and the close confirmation in `LauncherScreen.kt`, and the headers,
`ThumbFrame`/`LookThumb`/`AppListThumb`/`SearchThumb`/`GesturePad`/`PendingBar` in `LauncherSettingsSheet.kt`.

The draft is a whole `LauncherSettings`, held by `LauncherHome` (not the sheet) so it survives moving between pages and peeking. `LookStudio.commit(draft, base)`
is the draft with the real settings' rules and saved looks put back, because those two act at once (adding a rule, saving a look) and must not be overwritten by an
older draft. Every page edits the draft through `edit { it.copy(...) }`; only actions (change wallpaper, start favourites over, open system settings, rules,
saved looks) go straight to the repo.

Each page's header is a picture of the thing it changes. The home thumbnail also draws the clock format and date, suggestions, cards, how many favourites show and
their icon size and names; the app list thumbnail the order and icons; the search thumbnail the box, the list before typing and the web row with its engine; the
gesture pad detects a double tap, hold and vertical swipe (`Gestures.swipe`, 48 px) and says what the current choice would do without doing it.

**Peek** (`peeking`): `LauncherHome` draws with `commit(draft, own settings)` instead of the living settings, the sheet is not composed, and `PeekBar` covers
the screen (a tap anywhere returns; Back too) with Apply and Keep editing. Leaving settings (Back from the list, or the close arrow) with a pending draft shows
a dialog to Apply or Discard rather than dropping it; pressing Home drops the draft. `SettingsBack` itself is unchanged.

Checked: `LookStudioTest`, `GesturesTest`, and renders of every page, the pending bar and the peek (`StudioShotsTest`). Not tried on a phone.

## Live preview of the real home screen (2.36.1)

`launcher/HomePreview.kt`: `HomePreview(repo, apps, favs, settings, cards, now, scale)` composes the same building blocks the launcher draws (`ClockBlock`,
`HomeCardsBlock`, `NowRow`, `FavouritesBlock` or `HomeStyleBlock`, `RailVisual`) with the owner's own apps, favourites, card data and suggestions, on a
360 by 760 dp canvas laid out as on a phone and scaled down with `placeWithLayer` (the size it takes is the scaled one). It is one picture: a transparent
layer on top takes the touches, and a tap is a Peek. `StudioHeader` uses it for Themes, Wallpaper, Home screen and Favourites (App list, Search and Gestures keep
their own small pictures); it is about a third of the screen high (`screenHeightDp * 0.34`, between 210 and 340 dp). The settings list's "Your look" row uses it
at a fifth of the size. The small tiles in Make it yours and the looks carousel still use the quick `LookThumb` sketch, because dozens of real home screens at
once would be heavy. The wallpaper backdrop is stood in for by the colours picked out of it (the real wallpaper is behind the launcher's window, not in the picture).
The header's buttons are in a `FlowRow` so they wrap instead of squeezing Undo into a column on narrow screens.

Checked: renders of Themes, Home screen and the list with a dozen sample apps. Not tried on a phone.

## Pulse look and HUD visualisers (2.37.0)

Code: `core/HudMotion.kt` (`HudFrameCap`, `CriticallyDamped`, `PulseTempo`, `HudMotion`, `rememberHudFrameClock`, `rememberLightTick`),
`HudTokens` / `Looks.pulse` in `launcher/LauncherLook.kt`, `Accent.Ice` / `Backdrop.Pulse` in `launcher/LauncherSettings.kt`,
`ClockLayout.Pulse` in `launcher/LauncherClock.kt`, `RailStyle.Slim` and `IconShape.Ringed` in `launcher/LauncherScreen.kt`,
`sensors/SensorsScreen.kt` (`SensorsHudContent`, `HudTraceCanvas`), and `fusion/BlueprintMapMath.kt` / `fusion/BlueprintMap.kt` (`BlueprintMapView`).

- **Pulse preset**: dark HUD preset (not the default; Aurora remains the default for existing and new installs). Pairs `Accent.Ice`
  (phosphor/ice), `Backdrop.Pulse` (near-black with a very slow ambient glow), `Face.Clean`, `ClockLayout.Pulse` (thin large tabular
  clock with a faint seconds arc), `RailStyle.Slim` (a quiet slim lit hairline rail), and `IconShape.Ringed` (slightly rounded,
  desaturated icons with a 1 px accent ring). Round-trips through `ULOOK1:` share codes, QR pictures, saved looks and living looks.
- **HUD tokens**: `LookTokens` now carries `HudTokens` (`glow`, `grid`, `pulse`, `hazard`, `ok`) derived from each look's accent and
  backdrop (dark and light), so Pulse, Sensors and Blueprint map surfaces read tokens instead of hard-coded colours.
- **Sensors HUD and Blueprint map**: live traces use `Canvas` / `drawWithCache` polylines driven by one shared `withFrameNanos` clock
  capped at ~30 fps (`HudFrameCap`) and frozen when paused or backgrounded, with critically damped follow (`CriticallyDamped`) so
  gauges never shimmer, honest silent states, and TalkBack labels (`"Light, 42 lux, dim room"`). `BlueprintMapView` projects named
  walk places from `Blueprints` onto a dark plane where the current place breathes at ~54 cycles/min (clamped to 50–60 cpm) and
  neighbours stay dim.
- **Accessibility**: when Android's `ANIMATOR_DURATION_SCALE` is 0 (`motionOn() == false`), Pulse becomes a still HUD with a static
  glow and no running frame clock; state is never encoded in colour alone; contrast stays at least 7:1 for main text and 3:1 for quiet text.

Checked: `LauncherLooksTest`, `SettingsInkTest`, `PulseHudTest`, and renders of Pulse home, Sensors HUD, Blueprint map and
reduced-motion variants (`PulseShotsTest`). Not yet tried on a phone.

## Scan a look with the camera (2.40.0)

`core/QrScanner.kt`: a CameraX preview and `ImageAnalysis` (keep only the latest frame) whose brightness plane goes to `QrLuma.decode` (zxing on
the Y plane, padded rows repacked). Share a look, Scan with the camera accepts only text that `LookCode.apply` reads, and puts it in the draft so it
shows in the preview before Apply. The camera permission is asked only when you open the scanner; frames are never stored. Tested by `QrLumaTest`
on generated frames.

## New ways in: Sketch, Bubbles, Shelves and pinch for styles (2.50.0)

Code: `launcher/SketchLetters.kt` (letter reading), `launcher/NewStylesMath.kt` (`BubbleMath`, `ShelfMath`, `PinchMath`),
`launcher/NewHomeStyles.kt` (the three styles, `StylePicker`, `StyleToast`), wiring in `HomeStyles.kt` and `LauncherScreen.kt`.

- **Sketch.** A drawn stroke is resampled to 48 evenly spaced points, scaled by its longer side (so an I stays a line and an O stays
  round), centred, and compared with hand-made single-stroke shapes for A to Z by mean point distance (the "$1" method without its
  rotation step, so N and Z, or V and A, stay apart). Only letters that would still match one of your apps are considered
  (`nextLetters`). A second letter narrows the prefix if it leads somewhere, otherwise it starts again. The next two guesses are shown as
  buttons to swap in. A long straight stroke upwards searches if you chose Search for a swipe up. Apps match when the name, or a later word in it,
  starts with the letters ("I" finds Samsung Internet), names starting with them first.
- **Bubbles.** Apps sit on a hexagonal spiral (centre, then rings of 6, 12, 18...), favourites first. Panning moves the whole comb, kept
  within the outer ring and with fling. A bubble's size depends on its distance from the middle: full inside 55% of the half-width,
  easing to 30% at the edge, gone just past it, and pulled in a little so the edge closes up. The app nearest the middle is named.
- **Shelves.** Each app goes on one shelf: Android's `ApplicationInfo.category` first (game, audio/video/news, image, social, maps,
  productivity), else key words in its name, then in its package. Shelves are shown biggest first after Favourites and New (installed in
  the last 14 days), with "Everything else" last. A shelf over 12 apps ends in a "+N" bubble that opens it in full.
- **Pinch.** Two fingers drawn together to 72% of their spread anywhere on home open `StylePicker`: every style rendered live with
  `HomePreview` and your own look. Tapping one changes only the home style, with a 5 s Undo. Also available as the gesture action
  "Change home style". A one-time hint tells you about it after the update.

Checked: `NewWaysTest` (every letter read back from shaky synthetic strokes, top-3 always and top-1 at least 90%; N/Z, L, V, I kept apart;
squashed handwriting; prefix and next-letter matching; spiral rings, scale curve, pan limit, nearest bubble; shelves and their order),
and `NewWaysShotsTest` renderings with made-up apps, including drawing an S and pinching the home screen. Not yet tried on a phone:
how well real handwriting is read, and how Bubbles' pan and fling feel.

## 2.52.0: Desktop, and an animated pinch

**Desktop** (`HomeStyle.Desktop`, look `desktop`) is the classic phone home screen:
- **Widgets:** real Android widgets on top, hosted by `HomeWidgets` (an `AppWidgetHost`, id `0x0517`). A widget is placed only after you pick one in `WidgetPicker`. `bindAppWidgetIdIfAllowed` is tried first, then Android's `ACTION_APPWIDGET_BIND` prompt; the app's own setup screen runs when it has one. Ids and heights live in the `launcher_widgets` prefs.
- **Icons:** a dense, label-free grid (`DesktopMath.cols`: 7 columns on a phone, up to 10 unfolded) on pages with a small 3D turn, and icons that pop in.
- **Dock and drawer:** a dock, then a handle. A swipe up anywhere pulls the A–Z `AppDrawer` (`DrawerControl`), which follows the finger. The drawer has search, a recently-opened row (`LauncherRepo.recent`, Ultimate's own launches only; Usage access is never asked for), letter sections and a sliding index.
- **Previews:** the style picker and settings draw widgets as placeholders (`LocalHomePreview`).

**Pinch:**
- `PinchMath.progress` drives the home column's scale and fade as the fingers close.
- Past the threshold the picker enters with `scaleIn(1.18)`, and the cards land outwards from the current style with a staggered spring.
- Picking a style zooms out of the picker (`scaleOut(1.12)`) while home springs back to full size.

Checked: `DesktopTest`, plus `NewWaysShotsTest` renderings of Desktop, the drawer and a half pinch. Not yet tried on a phone: real widgets (binding prompts, resizing, Samsung widgets), and how the drawer pull and pinch feel.

## 2.59.0: Today page and the Devices card

Desktop's first page is now **Today**: Android widgets and Ultimate's cards in one list (`HomeBoard`, stored as `board` in the
`launcher_widgets` prefs, e.g. `c:Devices,w:12:180`). The first time Desktop shows, `HomeBoard.initial` fills it from what was set up
before: the Devices card (Ultimate+ only), the cards switched on in Settings, then the widgets that used to sit above the app grid. App
pages follow it and now get the full height. **Add** offers the cards not already there and any app's widget (the existing
`WidgetPicker`/bind flow); **Edit** shows a bar on each item to move it, resize a widget or remove it. The pager opens on Today when it
has anything on it; Today's dot is a ring.

The **Devices** card reads `MeshDevices`, a small bridge in `main` that Octopus Mesh (`MeshManager`, Ultimate+) fills from its state:
one row per device with its status line (`MeshDevices.line`: Live / Camera on / Connected, battery, distance by sound or Bluetooth band),
flashlight and ring buttons (only for a reachable device that lends itself; they call the same `torch`/`ring` as the device hub), and a
camera button. Tapping a row opens Octopus Mesh straight on that device's hub (`ToolLaunch` source `hub:<id>`). There is no remote
camera start: as before, a camera starts only from a tap on that phone. Plain Ultimate has no mesh, so the card is not offered there.

Checked: `HomeBoardTest` (storage, migration, edits, addable cards, device lines, hub source). Not yet tried on a phone: the Today page
with real widgets, and the Devices card's buttons against real devices.

## 2.61.0: widgets on any page, a search bar, and the overview

Asked for after a recording of a phone launcher: widgets and icons on the same page, a search bar on home, and a press-and-hold overview
with Add widgets, Wallpaper and Launcher settings.

- **Pages** (`DeskPages`, pure; stored as `desk` in the `launcher_widgets` prefs, e.g. `h:1|s,c:Battery||w:21:180`): each page after
  Today can carry a board (widgets, cards, a search bar) at the top. `DeskPages.flow` lays the apps out page after page in the rows each
  board leaves (`rowsFor`: a board's measured height, a guess from its items until it is drawn), with at least the pages you made.
  Apps are never removed: removing a page takes only what sits on it (widgets are let go of) and its apps move on. Home opens on the
  page you chose (`h:`), else Today when it has something, else the first page of apps; pressing Home while home goes back to it.
- **Search bar** (`BoardItem.Search`, one per page): opens the A–Z drawer with the keyboard up (`DrawerControl.search`); the mic opens
  the phone's own voice typing (`RecognizerIntent`) only on a tap, and is hidden when the phone has none. Nothing listens otherwise.
- **Overview** (`DeskOverview`): press and hold on bare page space (whatever press-and-hold is set to; by default it is this on
  Desktop instead of the edit panel) or pinch. Pages shrink into cards with neighbours peeking; each has a house (make it the home
  page) and, when removing would do something, a bin (asks first if the page has widgets or cards). A last plus page adds an empty
  page. Items show their edit bar laid over them, so editing never changes where the apps fall. Add widgets (to the page you are on:
  a widget, a card or a search bar), Wallpaper (the system picker), Home styles (the pinch picker) and Settings replace the dock.
  Tapping a page's icons picks that page and closes the overview; Done and Back close it too.

Checked: `DeskPagesTest` (storage, flow, add/remove pages, home page, widgets across pages) and `DesktopPagesShotsTest` renderings
(a page with a search bar and a card above its apps; the overview after press-and-hold). Not yet tried on a phone: real widgets on
app pages, the mic on a real phone, and how the overview feels under the finger.

## Moving and resizing (3.14.0)

Tap or hold the clock, or hold an empty spot and choose "Move & resize". The clock, the cards and the favourites get an outline: drag one to move it,
drag it past another to swap them, pull the corner to resize it.

- `HomeArrange` keeps it as the order of the parts and, for each, how far across it sits, extra room above it, and its size. It is stored under
  `x.arrange`. Everything is relative, so it works folded and unfolded. A clock too wide for the screen is shrunk to fit.
- `ArrangeMath` (pure, `HomeArrangeTest`) turns a drag into that. Apps are never pushed off the bottom.
- `ArrangeView` draws it. While it is on, nothing on the home screen can be opened. Screen readers get Move up, Move down, Bigger and Smaller.
- Only the original home can be reordered. The other styles fill the screen themselves, so there you can move and resize only the clock and cards.

The letter rail reacts only to a finger that comes down on the letters (48 dp). A swipe up pulls up every app (below) unless you choose something else for it in Gestures; where
the dock and its search bar aren't showing, a search button sits beside the settings gear.

## Movement (3.14.0)

`Playful.kt` holds how home moves under a finger. Each piece answers a touch or a change, so nothing runs while home is at rest, and all of it is off
when animations are off in the phone's settings.

- An app opens out of the spot you tapped (`TouchedAt`, Android's clip reveal). One started any other way opens as usual.
- Rows and icons give under the finger (`squish`). It only watches the touch; taps and holds are handled as before.
- The Digital and Pulse clocks roll their digits (`RollingTime`), read out as one time.
- Pulling home stretches it, the clock most (`Stretch`).
- What you carry while arranging leans, and everything glides to its new place (`Glide`). Only what is drawn leans: turning the layer that takes the
  touch would turn the finger's movement too.

## Every app, in one list (3.15.0)

`launcher/AppsSheet.kt`. On every home style but Desktop (which has its own drawer), a swipe up pulls a sheet up under the finger: your favourites, then every app
from A to Z in one list. Letting go of a letter on the rail opens the same sheet at that letter, so scrolling runs on into the letters around it. The letter you
picked stays bright until you scroll, because near the end of the list it can't always reach the top. While the finger is still on the rail it works as before: the
letter's apps appear beside it, and sliding left onto one opens it.

At the top of the list a pull down moves the sheet itself (`DrawerControl`); a fifth of the way, or a flick, closes it. Search goes the same way
(`PullAway`), from its handle, its box or the end of its list. `WholeRows` leaves out a favourite that would be cut in half by the dock.

Checked: `AppLinesTest`, `AppsSheetShotsTest` (renderings). Not checked on a phone: how the pull feels, and the keyboard going away as search is pulled.

## How it was (3.97)

Hold an empty spot on home and tap **Go back to how it was**, or Settings → How it was. Each earlier home is drawn small, with until when you had it, for how long, and what is different now.

- Every half minute home is up, it looks whether anything about it changed: style, favourites, dock, dial, widgets and pages, cards, colours, clock, gestures, hidden apps, app list, search, rules and effects.
- One that lasted less than ten minutes was only a try, and isn't kept. The last 15 are, for up to 60 days.
- Going back puts all of it back at once, and what you had goes on top of the list, so Undo always works.
- Saved looks are never taken away by going back. The wallpaper itself belongs to Android and stays as it is.
- A widget you took off is gone, because Android let go of it. It is counted, and you add it again.
- Each person on the phone has their own list. It isn't in a backup.

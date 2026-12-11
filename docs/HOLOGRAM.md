# Hologram

A 3D illusion for folding phones such as the Galaxy Z Flip. It ships in Ultimate and Ultimate+ (the editions with on-device MediaPipe), runs entirely on the phone, and needs no internet.

## How it looks

Stand the phone half open (Flex mode, roughly 70°–130°). The bottom half becomes a **floor** and the top half a **wall**. A small octopus stands on the floor just in front of the fold and turns its head and eyes toward the viewer. Open flat (160° or more), it sits in a **well** 30 mm under the glass. A phone without a hinge sensor shows the flat view, plus a slider to try other angles.

## How it works

- **Geometry** (`app/src/main/java/app/ultimate/holo/HoloMath.kt`, `HoloLayout.kt`):
  - Units are millimetres, with the origin at the middle of the fold: x runs right, y up from the table, z toward the viewer.
  - The floor lies on y = 0. The wall rises from the fold in the direction (0, sin θ, cos θ), where θ is the live `Sensor.TYPE_HINGE_ANGLE`.
  - Each half's real size comes from the view's pixels and the screen's `xdpi`/`ydpi`.
  - The fold sits at the middle of the whole screen, measured from where the view starts.
- **Projection:**
  - Each half is drawn with an off-axis frustum through its four corners from the shared eye point (Kooima's generalised perspective projection).
  - Anything lying on a half stays fixed on the glass however the eye moves, so the two halves meet at the fold.
  - `HologramTest` checks the corners, fixed points and the direction of the parallax.
- **Eyes** (`app/src/vision/java/app/ultimate/vision/HologramTool.kt`):
  - MediaPipe Face Landmarker finds the pupil centres (iris landmarks 468/473) in the front camera's frames.
  - Distance comes from the pupil gap, taking a typical 63 mm IPD and the lens focal length from Camera2. If the camera doesn't report one, an 80° lens is assumed.
  - The eye point is placed from the selfie camera, which sits about 7 mm below the top edge of the top half, facing out of it.
  - A One Euro filter on each axis keeps the eye point steady when still and quick when moving.
  - Without a face, the eye eases back to a view point you can drag.
- **Rendering** (`HoloRenderer.kt`):
  - OpenGL ES 2 draws the scene once per half, using a viewport and scissor for each.
  - The floor and wall are dark, with a darker strip at the fold (ambient occlusion) and a 10 mm grid.
  - Under the octopus is a soft contact shadow. The octopus is lit spheres with a rim light.

## Privacy and limits

- **Camera:** it starts only when you tap the eye button. A live thumbnail and "Camera on · eyes only" show while it runs, and frames are analysed and dropped; nothing is recorded or saved. Camera permission is asked only on that tap.
- **One viewer:** the illusion is correct for one person's eyes at a time.
- **Light:** it needs some light to find the eyes. The screen says when it is too dark.
- **Not yet verified on a physical device:**
  - which way the selfie image runs on the Flip; the expected way is covered by tests
  - the exact camera offset
  - how the fold behaves on screens that hide part of the picture at the crease

## Credits

Several details come from [Tinyfolk](https://github.com/heyobi/tinyfolk) (MIT), an iPhone head-tracked diorama:
- its One Euro settings: 0.7 Hz with β 0.45 per m/s, and depth smoothed twice as hard
- keeping the eye at least 5 cm from the glass
- ignoring faces rolled more than 0.9 rad
- the drifting specks of light used as a depth cue

No Tinyfolk code is included. This version tracks the pupils (MediaPipe iris landmarks) rather than a face box, so its distance estimate comes from the pupil gap.

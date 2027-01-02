# Photo editor (4.15.0)

Tool id `retouch`. In Ultimate and Ultimate+. Nothing is uploaded, there is no watermark, and your original is never changed: you save a copy in Pictures, Ultimate.

## What it does

- **Enhance** in one tap, **looks** with a strength slider, and your own saved looks.
- **Adjust:** light, contrast, highlights, shadows, color, warmth, tint, fade, sharpen, vignette, grain, black and white.
- **Touch up:** smooth skin, blush, lip color, fix a spot. It never changes the shape of a face or body.
- **Magic:** erase something, or blur or replace the background.
- **Crop**, turn, mirror, and apply the same edit to many photos.

## Walk into a photo (Ultimate+)

A model on the phone works out how near each part of the picture is. The picture is then drawn in 3D: tilt the phone, drag, or pinch to step in. Lens blur and Lantern use the same depth. **Save as a video** records one six-second loop into Movies, Ultimate.

On the watch, **Look around** turns the open photo with your wrist and can save the video.

- Model: [Depth Anything V2 Small](https://huggingface.co/onnx-community/depth-anything-v2-small) (Apache 2.0), 27 MB, downloaded once after a tap, checked by its fingerprint.
- The view is `src/ultimateplus/assets/walk.html`, a page inside the app with the network shut off.
- The video is MP4 where the phone's web view can make one, else WebM.
- What was hidden behind something near is guessed by smearing in its surroundings, so big head movements are limited on purpose.
- Plain Ultimate has no walk-in: it can't run the model.

## Tried

The editor's rules are tested on made-up pictures. The walk-in page was run in a desktop browser with depth from the same model file, and it saved MP4 videos. **None of it was tried on a phone or a watch.**

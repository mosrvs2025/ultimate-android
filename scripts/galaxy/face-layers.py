"""python3 scripts/galaxy/face-layers.py FOLDER: turns the layers galaxy.js drew there into the watch face's pictures, darker where words stand."""
import pathlib, sys
import numpy as np
from PIL import Image
src = pathlib.Path(sys.argv[1]); out = pathlib.Path(__file__).resolve().parents[2] / "face/src/main/res/drawable-nodpi"
a = np.asarray(Image.open(src / "galaxy.png").convert("RGB")).astype(float); y, x = np.mgrid[0:480, 0:480] - 239.5; r = np.hypot(x, y) / 240
k = (0.80 - 0.34 * np.clip((r - 0.62) / 0.25, 0, 1)) * (1 - 0.25 * np.exp(-(r * 3.2) ** 2))
Image.fromarray(np.clip(a * k[..., None], 0, 255).astype(np.uint8)).save(out / "galaxy.webp", quality=88, method=6)
for n in ("stars_far", "stars_near"): Image.open(src / (n + ".png")).convert("RGBA").save(out / (n + ".webp"), quality=90, method=6)
# The shooting star: thin at the back, bright at the front.
w, h = 120, 10; im = np.full((h, w, 4), 255, np.uint8); yy, xx = np.mgrid[0:h, 0:w]; t = xx / (w - 1)
im[..., 3] = np.clip(255 * t ** 2 * np.exp(-(np.abs(yy - 4.5) / (0.5 + 1.3 * t)) ** 2) * np.clip((1 - t) * 30, 0, 1), 0, 255)
Image.fromarray(im).save(out / "meteor.png", optimize=True)

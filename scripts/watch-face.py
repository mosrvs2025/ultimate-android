#!/usr/bin/env python3
"""Writes face/src/main/res/raw/watchface.xml (Watch Face Format 2, Wear OS 5 and newer). Run it after changing a style.
Everything is drawn by the watch itself from real readings: time, battery, steps, heart rate and how the wrist is held."""
import math, pathlib, re, sys, xml.dom.minidom
from xml.sax.saxutils import escape, quoteattr
RES = pathlib.Path(__file__).resolve().parent.parent / "face/src/main/res"
S = "[SECOND_MILLISECOND]"          # smooth seconds, 0 to 60. Anything built on it must come round in exactly a minute.
A, B, C = ("[CONFIGURATION.color.%d]" % i for i in range(3))
PI2 = 6.283185

def el(tag, kids="", **a):
    at = "".join(" %s=%s" % (k.rstrip("_"), quoteattr(str(v))) for k, v in a.items())
    return "<%s%s>%s</%s>" % (tag, at, "".join(kids) if isinstance(kids, (list, tuple)) else kids, tag)
def tr(target, value): return el("Transform", target=target, value=value)
def ambient(target, value): return el("Variant", mode="AMBIENT", target=target, value=value)
def stroke(color, w, cap="ROUND", inner=""): return el("Stroke", inner, color=color, thickness=w, cap=cap)
def fill(color, inner=""): return el("Fill", inner, color=color)
def draw(*kids, x=0, y=0, w=450, h=450, **a): return el("PartDraw", kids, x=x, y=y, width=w, height=h, pivotX=0.5, pivotY=0.5, **a)
def group(name, *kids, x=0, y=0, w=450, h=450, **a): return el("Group", kids, name=name, x=x, y=y, width=w, height=h, **a)
def arc(r, a0, a1, color, w, *kids, cx=225, cy=225, ry=None, cap="ROUND", inner=""): return el("Arc", [stroke(color, w, cap, inner), *kids], centerX=cx, centerY=cy, width=2*r, height=2*(ry or r), startAngle=a0, endAngle=a1)
def dot(cx, cy, r, color, inner=""): return el("Ellipse", fill(color, inner), x=cx-r, y=cy-r, width=2*r, height=2*r)
def text(y, h, size, body, color="#FFFFFFFF", weight="NORMAL", x=0, w=450, extra="", **a):
    return el("PartText", [extra, el("Text", el("Font", body, family="SYNC_TO_DEVICE", size=size, color=color, weight=weight), align="CENTER")], x=x, y=y, width=w, height=h, **a)
def tmpl(fmt, *ex): return el("Template", [escape(fmt)] + [el("Parameter", expression=e) for e in ex])
def clock(y, h, size, fmt="hh:mm", color="#FFFFFFFF", weight="LIGHT", x=0, w=450): return el("DigitalClock", el("TimeText", el("Font", family="SYNC_TO_DEVICE", size=size, color=color, weight=weight), format=fmt, align="CENTER", x=0, y=0, width=w, height=h), x=x, y=y, width=w, height=h)
def cond(cases, default): return el("Condition", [el("Expressions", [el("Expression", escape(e), name=n) for n, e, _ in cases])] + [el("Compare", k, expression=n) for n, _, k in cases] + [el("Default", default)])
# Your colours don't work inside a gradient on the watch (it draws a flat disc), so soft light is a white picture, tinted.
def soft(name, x, y, w, h, color, *kids, **a): return el("PartImage", [*kids, el("Image", resource=name)], x=round(x), y=round(y), width=round(w), height=round(h), pivotX=0.5, pivotY=0.5, tintColor=color, **a)
def glow(cx, cy, r, color, alpha=255, *kids): return soft("glow", cx-r, cy-r, 2*r, 2*r, color, *kids, alpha=alpha)
TAILS = {"tail_s": (208, 6, 80), "tail_m": (186, 9, 110), "tail_h": (160, 13, 90), "tail_n": (218, 7, 80)}  # radius, width, how long in degrees

DATE = tmpl("%s %s", "[DAY_OF_WEEK_S]", "[DAY]")
NIGHT = "[HOUR_0_23] >= 23 || [HOUR_0_23] < 6"

def alfie():
    # A blink every five seconds, a slow look from side to side four times a minute, and the eyes follow the tilt of the wrist.
    blink = "clamp(abs(fract(%s / 5) - 0.96) * 45, 0.07, 1)" % S
    look = "clamp(sin(%s * %f) * 26, -13, 13)" % (S, PI2 * 4 / 60)
    tilt = lambda ax, n: "%d * clamp([ACCELEROMETER_ANGLE_%s], -45, 45) / 45" % (n, ax)
    def eye(cx, h=74, y=168): return draw(el("RoundRectangle", fill("#FFFFFFFF"), x=0, y=0, width=54, height=h, cornerRadiusX=27, cornerRadiusY=27), tr("scaleY", blink), tr("x", "%d + %s" % (cx-27, look)), el("Gyro", x=tilt("X", 10), y=tilt("Y", 8)), x=cx-27, y=y-h//2, w=54, h=h)
    def curve(cx, up, y=168): return draw(arc(30, -62 if up else 118, 62 if up else 242, "#FFFFFFFF", 13, cx=cx, cy=y+(14 if up else -14)))
    def mouth(w, y=212, frown=False): return draw(arc(w, 125 if not frown else -55, 235 if not frown else 55, "#FFFFFFFF", 7, cx=225, cy=y+(0 if not frown else 34)))
    zed = [text(96+i*-20, 50, 30+i*8, "z", C, x=318+i*24, w=40, extra=tr("alpha", "round(127 + 127 * sin(%s * %f - %d))" % (S, PI2 * 20 / 60, i))) for i in range(2)]
    faces = cond([("tired", "[BATTERY_PERCENT] <= 15", [eye(165, 26, 178), eye(285, 26, 178), mouth(20, frown=True)]),
                  ("asleep", NIGHT, [curve(165, False), curve(285, False), mouth(14), *zed]),
                  ("proud", "[STEP_COUNT] >= [STEP_GOAL] && [STEP_GOAL] > 0", [curve(165, True), curve(285, True), mouth(30, 206)])],
                 [eye(165), eye(285), mouth(22)])
    breath = "round(150 + 70 * sin(%s * %f))" % (S, PI2 * 15 / 60)
    ring = draw(arc(216, 0, 360, B, 14, tr("endAngle", "3.6 * [BATTERY_PERCENT]")), tr("alpha", breath + " / 3")) + draw(arc(216, 0, 360, A, 7, tr("endAngle", "3.6 * [BATTERY_PERCENT]")))
    return [glow(225, 170, 210, B, 110), draw(arc(216, 0, 360, "#22FFFFFF", 8)), ring, faces, clock(236, 88, 80)]

def orbit():
    def planet(tail, size, color, angle):
        r = TAILS[tail][0]
        return group("planet_" + tail, tr("angle", angle), soft(tail, 0, 0, 450, 450, color), glow(225, 225-r, size*2.4, color, 230), draw(dot(225, 225-r, size*0.8, color), dot(225, 225-r, size*0.42, "#FFFFFFFF")), pivotX=0.5, pivotY=0.5)
    rails = draw(*[arc(r, 0, 360, "#1CFFFFFF", 2) for r in (208, 186, 160)])
    ticks = [draw(dot(225, 225-208, 3, "#66FFFFFF"), angle=30*i) for i in range(12)]
    return [glow(225, 225, 180, B, 90), rails, *ticks, planet("tail_s", 8, C, "6 * " + S), planet("tail_m", 12, B, "6 * [MINUTE_SECOND]"), planet("tail_h", 17, A, "30 * [HOUR_0_11_MINUTE]"), clock(176, 90, 78), text(268, 36, 24, DATE, "#AAFFFFFF")]

def rings():
    def ring(r, color, value): return [draw(arc(r, 0, 360, color, 16), alpha=50), draw(arc(r, 0, 1, color, 16, tr("endAngle", "3.6 * clamp(%s, 0.3, 100)" % value)))]
    beat = "1 + 0.09 * clamp(sin(%s * %f), 0, 1)" % (S, PI2)
    return [draw(arc(219, 0, 360, "#FFFFFFFF", 3, tr("endAngle", "6 * " + S)), alpha=150), *ring(200, A, "[STEP_PERCENT]"), *ring(178, B, "[BATTERY_PERCENT]"),
            clock(162, 94, 84, weight="MEDIUM"), text(252, 32, 23, DATE, "#AAFFFFFF"),
            cond([("beating", "[HEART_RATE] > 0", [text(131, 32, 23, tmpl("♥ %s", "round([HEART_RATE])"), C, extra=tr("scaleX", beat))])], [text(131, 32, 23, "♥ –", "#88FFFFFF")]),
            text(286, 32, 22, tmpl("%s steps", "[STEP_COUNT]"), A)]

def liquid():
    # Two big rounded squares turning in opposite directions: their edges make the waves. How high they stand is the battery.
    def wave(color, alpha, turn, off): return group("wave%d" % off, draw(el("RoundRectangle", fill(color), x=0, y=0, width=800, height=800, cornerRadiusX=340, cornerRadiusY=340), tr("angle", "%d * %s" % (turn, S)), tr("y", "%d + 4.2 * (100 - [BATTERY_PERCENT])" % off), w=800, h=800, x=-175, y=off, alpha=alpha))
    bubbles = [draw(dot(20, 20, 4 + i % 3 * 3, "#FFFFFFFF"), tr("y", "430 - 430 * [BATTERY_PERCENT] / 100 * fract(%s / %d + %.2f)" % (S, (6, 10, 12, 15)[i % 4], i * 0.37 % 1)), tr("x", "%d + 9 * sin(%s * %f)" % (70 + i * 47, S, PI2 * (10 + i) / 60)), x=70+i*47, y=400, w=40, h=40, alpha=90) for i in range(6)]
    return [wave(C, 90, -12, -8), wave(B, 130, 18, 4), wave(A, 150, -18, 18), *bubbles, clock(160, 118, 108, weight="BOLD"), text(276, 40, 28, tmpl("%s%%", "[BATTERY_PERCENT]"), "#DDFFFFFF"), text(134, 34, 25, DATE, "#DDFFFFFF")]

def neon():
    def digits(fmt, x, color, phase):
        lit = "round(225 + 30 * sin(%s * %f + %s))" % (S, PI2 * 30 / 60, phase)
        return group(fmt, tr("alpha", lit), clock(0, 170, 158, fmt, color, "BLACK", 0, 210), x=x, y=140, w=210, h=170)
    return [glow(120, 225, 190, A, 130), glow(330, 225, 190, B, 130), draw(arc(218, 0, 360, "#1EFFFFFF", 3)), soft("tail_n", 0, 0, 450, 450, C, tr("angle", "6 * " + S)), digits("hh", 13, A, "0"), digits("mm", 227, B, "1.6"), text(288, 32, 23, DATE, "#CCFFFFFF")]

STYLES = [("alfie", alfie), ("orbit", orbit), ("rings", rings), ("liquid", liquid), ("neon", neon)]
COLORS = [("ocean", "#FF39D0C3 #FF4F8DFF #FF8E7CFF"), ("sunset", "#FFFFB347 #FFFF5E7E #FFB04CFF"), ("neon", "#FFFF2FD0 #FF7B5CFF #FF19E3FF"), ("gold", "#FFFFE7A3 #FFFFB800 #FFFF7A00"),
          ("mint", "#FF9CF5C4 #FF3ED598 #FF13A3A3"), ("ember", "#FFFF8A5C #FFFF4242 #FFC2185B"), ("ice", "#FFE8F6FF #FF9CCBFF #FF5B8DEF"), ("mono", "#FFFFFFFF #FFB8BEC9 #FF7C8592")]

# "--first 3" writes a face that starts with that style, for taking its picture.
FIRST = sys.argv[sys.argv.index("--first") + 1] if "--first" in sys.argv else "0"

def slot(i, cy, provider):
    """A small place you can fill yourself: long-press the face, then Customise."""
    w, h, x, y = 150, 42, 150, cy - 21
    pill = draw(el("RoundRectangle", fill("#66000000"), x=0, y=0, width=w, height=h, cornerRadiusX=21, cornerRadiusY=21), w=w, h=h)
    icon = soft("[COMPLICATION.MONOCHROMATIC_IMAGE]", 16, 10, 22, 22, A)
    t = text(0, h, 21, tmpl("%s", "[COMPLICATION.TEXT]"), "#FFFFFFFF", x=36, w=w-48)
    return el("ComplicationSlot", [el("DefaultProviderPolicy", defaultSystemProvider=provider, defaultSystemProviderType="SHORT_TEXT"), el("BoundingRoundBox", x=0, y=0, width=w, height=h, cornerRadius=21), el("Complication", [pill, icon, t], type="SHORT_TEXT"), ambient("alpha", 0)],
              x=x, y=y, width=w, height=h, slotId=i, supportedTypes="SHORT_TEXT EMPTY", displayName="slot_%d" % i, isCustomizable="TRUE")

def pictures():
    """The soft white pictures the face tints."""
    try:
        from PIL import Image
        import numpy as np
    except ImportError: return  # They are kept in the repository; only needed again when their shape changes.
    def save(name, a): im = np.full(a.shape + (4,), 255, np.uint8); im[..., 3] = np.clip(a * 255, 0, 255); Image.fromarray(im, "RGBA").save(RES / ("drawable-nodpi/%s.png" % name), optimize=True)
    y, x = np.mgrid[0:240, 0:240] - 119.5; d = np.clip(np.hypot(x, y) / 120, 0, 1); save("glow", (1 - d * d) ** 2 * (1 - d) ** 0.5)
    y, x = np.mgrid[0:450, 0:450] - 224.5; far = np.hypot(x, y); behind = (-np.degrees(np.arctan2(x, -y))) % 360
    for n, (r, w, long) in TAILS.items():
        k = np.where(behind <= long, 1 - behind / long, 0) ** 1.6; off = np.abs(far - r)
        save(n, k * np.clip(np.clip(w / 2 + 0.5 - off, 0, 1) + 0.35 * np.exp(-(off / w) ** 2), 0, 1))

def face():
    cfg = el("UserConfigurations", [el("ColorConfiguration", [el("ColorOption", id=i, displayName="color_" + n, colors=c) for i, (n, c) in enumerate(COLORS)], id="color", displayName="colors", defaultValue="0"),
                                    el("ListConfiguration", [el("ListOption", id=i, displayName="style_" + n) for i, (n, _) in enumerate(STYLES)], id="style", displayName="styles", defaultValue=FIRST)])
    styles = el("ListConfiguration", [el("ListOption", group("style_" + n, ambient("alpha", 0), *f()), id=i) for i, (n, f) in enumerate(STYLES)], id="style")
    # Always-on: a thin clock on black, the date, and Alfie asleep. Few lit dots, so it's easy on the battery and the screen.
    still = group("ambient", ambient("alpha", 255), draw(arc(20, 118, 242, "#FF8A93A6", 5, cx=185, cy=118)), draw(arc(20, 118, 242, "#FF8A93A6", 5, cx=265, cy=118)), clock(165, 120, 104, color="#FFC9D1E0", weight="THIN"), text(286, 40, 26, DATE, "#FF8A93A6"), alpha=0)
    scene = el("Scene", [styles, slot(1, 108, "SUNRISE_SUNSET"), slot(2, 342, "NEXT_EVENT"), still], backgroundColor="#FF000000")
    return el("WatchFace", [el("Metadata", key="CLOCK_TYPE", value="DIGITAL"), el("Metadata", key="PREVIEW_TIME", value="10:08:32"), cfg, scene], width=450, height=450)

if __name__ == "__main__":
    # One element to a line, except inside text: spaces there are drawn, and push it off centre.
    out = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by scripts/watch-face.py. Change that, not this. -->\n' + re.sub(r"(<(?:Group|PartDraw|PartText|PartImage|DigitalClock|ListOption|ColorOption|ComplicationSlot|Condition|Compare|Scene|UserConfigurations)\b)", r"\n\1", face()) + "\n"
    xml.dom.minidom.parseString(out)
    pictures()
    (RES / "raw/watchface.xml").write_text(out)
    names = {"app_name": "Alfie", "colors": "Colours", "styles": "Style", "slot_1": "Top", "slot_2": "Bottom"}
    names.update({"style_" + n: n.capitalize() for n, _ in STYLES}); names.update({"color_" + n: n.capitalize() for n, _ in COLORS})
    (RES / "values/strings.xml").write_text("<resources>\n" + "".join('    <string name="%s">%s</string>\n' % kv for kv in names.items()) + "</resources>\n")
    print(len(out), "bytes,", len(STYLES), "styles")

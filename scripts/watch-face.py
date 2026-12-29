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
def text(y, h, size, body, color="#FFFFFFFF", weight="NORMAL", x=0, w=450, extra="", align="CENTER", **a):
    return el("PartText", [extra, el("Text", el("Font", body, family="SYNC_TO_DEVICE", size=size, color=color, weight=weight), align=align)], x=x, y=y, width=w, height=h, **a)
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
    look = "clamp(sin(%s * %f) * 20, -10, 10)" % (S, PI2 * 4 / 60)
    tilt = lambda ax, n: "%d * clamp([ACCELEROMETER_ANGLE_%s], -45, 45) / 45" % (n, ax)
    def eye(cx, h=66, y=134): return draw(el("RoundRectangle", fill("#FFFFFFFF"), x=0, y=0, width=46, height=h, cornerRadiusX=23, cornerRadiusY=23), tr("scaleY", blink), tr("x", "%d + %s" % (cx-23, look)), el("Gyro", x=tilt("X", 10), y=tilt("Y", 8)), x=cx-23, y=y-h//2, w=46, h=h)
    def curve(cx, up, y=134): return draw(arc(24, -62 if up else 118, 62 if up else 242, "#FFFFFFFF", 13, cx=cx, cy=y+(14 if up else -14)))
    def mouth(w, y=168, frown=False): return draw(arc(w, 125 if not frown else -55, 235 if not frown else 55, "#FFFFFFFF", 7, cx=225, cy=y+(0 if not frown else 34)))
    zed = [text(52+i*-22, 50, 26+i*8, "z", C, x=222+i*20, w=40, extra=tr("alpha", "round(127 + 127 * sin(%s * %f - %d))" % (S, PI2 * 20 / 60, i))) for i in range(2)]
    faces = cond([("tired", "[BATTERY_PERCENT] <= 15", [eye(190, 24, 142), eye(260, 24, 142), mouth(20, frown=True)]),
                  ("asleep", NIGHT, [curve(190, False), curve(260, False), mouth(14), *zed]),
                  ("proud", "[STEP_COUNT] >= [STEP_GOAL] && [STEP_GOAL] > 0", [curve(190, True), curve(260, True), mouth(26, 164)])],
                 [eye(190), eye(260), mouth(22)])
    second = group("second", tr("angle", "6 * " + S), draw(dot(225, 7, 3.5, "#FFFFFFFF")), pivotX=0.5, pivotY=0.5)
    return [glow(225, 160, 200, B, 120), second, faces, clock(196, 108, 100, weight="MEDIUM")]

def galaxy():
    """Alfie in space. The gas turns once an hour with the minute hand, the stars the other way; near ones move more than far ones as the wrist turns."""
    pic = lambda name, *kids, **a: el("PartImage", [*kids, el("Image", resource=name)], x=-15, y=-15, width=480, height=480, pivotX=0.5, pivotY=0.5, **a)
    lean = lambda ax, n: "%d * clamp([ACCELEROMETER_ANGLE_%s], -45, 45) / 45" % (n, ax)
    sky = [pic("galaxy", tr("angle", "6 * [MINUTE_SECOND]")), pic("stars_far", tr("angle", "360 - 6 * [MINUTE_SECOND]"), el("Gyro", x=lean("X", 5), y=lean("Y", 5))),
           pic("stars_near", tr("alpha", "round(205 + 50 * sin(%s * %f))" % (S, PI2 * 12 / 60)), el("Gyro", x=lean("X", 14), y=lean("Y", 14)))]
    # A shooting star three times a minute, in under a second.
    f = "fract(%s / 20)" % S
    fall = el("PartImage", [tr("x", "-60 + 9000 * %s" % f), tr("y", "20 + 3600 * %s" % f), tr("alpha", "round(255 * clamp((0.05 - %s) * 60, 0, 1))" % f), el("Image", resource="meteor")], x=-120, y=20, width=120, height=10, angle=21.8, pivotX=0.5, pivotY=0.5)
    return [*sky, fall, *alfie()[1:]]

def weather(cx, cy):
    """The sky as Android's own weather on the watch has it: a small drawing for each kind."""
    p = lambda *k: draw(*k)
    line = lambda x1, y1, x2, y2, c, w=3: el("Line", stroke(c, w), startX=x1, startY=y1, endX=x2, endY=y2)
    W, G, Y, R = "#FFFFFFFF", "#FFC4CCD8", "#FFFFC94D", "#FF7FC4FF"
    sun = lambda x, y, r: [dot(x, y, r, Y)] + [line(*(round(v, 1) for v in (x + (r+4)*math.cos(a), y + (r+4)*math.sin(a), x + (r+7)*math.cos(a), y + (r+7)*math.sin(a))), Y, 2.5) for a in (i * math.pi / 4 for i in range(8))]
    cloud = lambda y, c=W: [dot(cx-8, y+2, 7, c), dot(cx+1, y-3, 9, c), dot(cx+10, y+2, 7, c), el("RoundRectangle", fill(c), x=cx-14, y=y, width=30, height=9, cornerRadiusX=4, cornerRadiusY=4)]
    drops = lambda n, c=R: [line(cx-8+i*8, cy+8, cx-11+i*8, cy+14, c) for i in range(n)]
    flakes = lambda n: [dot(cx-8+i*8, cy+11+i%2*3, 2.2, W) for i in range(n)]
    moon = [arc(9, 20, 250, Y, 5, cx=cx, cy=cy)]
    kinds = [("clear", (1, 8), None), ("partly", (14,), sun(cx+7, cy-6, 6) + cloud(cy+3)), ("cloudy", (2,), cloud(cy)), ("fog", (3, 13), [line(cx-13+i%2*4, cy-8+i*8, cx+9+i%2*4, cy-8+i*8, G) for i in range(3)]),
             ("rain", (4, 6), cloud(cy-4) + drops(3)), ("drizzle", (12,), cloud(cy-4) + drops(2)), ("snow", (5, 7, 10, 11), cloud(cy-4) + flakes(3)), ("storm", (9,), cloud(cy-5, G) + [line(cx+2, cy+3, cx-3, cy+9, Y), line(cx-3, cy+9, cx+3, cy+9, Y), line(cx+3, cy+9, cx-2, cy+15, Y)]),
             ("windy", (15,), [line(cx-13, cy-5, cx+8, cy-5, W), line(cx-9, cy+2, cx+13, cy+2, W), line(cx-13, cy+9, cx+3, cy+9, W)])]
    any_of = lambda codes: " || ".join("[WEATHER.CONDITION] == %d" % c for c in codes)
    night = [("night", "(%s) && ![WEATHER.IS_DAY]" % any_of((1, 8)), [p(*moon)])]
    return cond(night + [(n, any_of(codes), [p(*(k or sun(cx, cy, 7)))]) for n, codes, k in kinds], [draw(dot(cx, cy, 2, G))])

R = 207  # Where the corners' arcs run.
# A corner's own ground: from its outer edge inwards. A Galaxy Watch reads BoundingArc's width as the OUTER edge and cuts off whatever is drawn
# outside the band, so everything in a corner has to lie between OUT - DEEP and OUT. The emulator doesn't cut, so it can't show a mistake here.
OUT, DEEP, SPARE = 224, 66, 9
def within(what, lo, hi):
    assert OUT - DEEP <= lo and hi <= OUT, "%s runs from %d to %d, outside its corner (%d to %d): a real watch would cut it off" % (what, lo, hi, OUT - DEEP, OUT)
def spot(d, r=184): return 225 + r * math.sin(math.radians(d)), 225 - r * math.cos(math.radians(d))
def label(name, d, icon, words, target):
    """At the top, just inside its arc: a small drawing [d] degrees round, and the words after it along the edge."""
    x, y = spot(d); return group(name, el("Launch", target=target), group(name + "_icon", icon, x=round(x) - 48, y=round(y) - 16, w=96, h=34), words)
def gauge(a0, share, color, flip=False):
    """An arc of 60 degrees, filled as far as [share], with a dot where it stands. [flip] fills it from its far end, for the bottom corners."""
    k = "60 * clamp(%s, 0.02, 1)" % share
    lit = arc(R, a0, a0 + 1, color, 11, tr("endAngle", "%d + %s" % (a0, k))) if not flip else arc(R, a0 + 59, a0 + 60, color, 11, tr("startAngle", "%d - %s" % (a0 + 60, k)))
    a = math.radians(a0 + 60 if flip else a0)
    mark = group("mark", tr("angle", ("-1 * " if flip else "") + k), draw(dot(225 + R * math.sin(a), 225 - R * math.cos(a), 7, "#FFFFFFFF")), pivotX=0.5, pivotY=0.5)
    return draw(arc(R, a0, a0 + 60, color, 11), alpha=60) + draw(lit) + mark
def curved(a0, a1, r, size, body, color="#FFFFFFFF", align="CENTER", up=True):
    """Words along the edge, the right way up: clockwise at the top, the other way round at the bottom."""
    at = dict(startAngle=a0, endAngle=a1, direction="CLOCKWISE") if up else dict(startAngle=a1, endAngle=a0, direction="COUNTER_CLOCKWISE")
    return el("PartText", el("TextCircular", el("Font", body, family="SYNC_TO_DEVICE", size=size, color=color, weight="MEDIUM"), centerX=225, centerY=225, width=2*r, height=2*r, align=align, ellipsis="TRUE", **at), x=0, y=0, width=450, height=450)

def pulse():
    beat = "1 + 0.12 * clamp(sin(%s * %f), 0, 1)" % (S, PI2)
    red = "#FFFF5E7E"  # Two round shoulders and a square on its corner.
    heart = group("beat", tr("scaleX", beat), tr("scaleY", beat), draw(dot(43, 13, 7, red), dot(53, 13, 7, red), w=96, h=34), draw(el("RoundRectangle", fill(red), x=0, y=0, width=14, height=14, cornerRadiusX=2, cornerRadiusY=2), x=41, y=10, w=14, h=14, angle=45), w=96, h=34, pivotX=0.5, pivotY=0.5)
    said = lambda body, color="#FFFFFFFF": curved(316, 350, 176, 26, body, color, align="START")
    number = cond([("beating", "[HEART_RATE] > 0", [said(tmpl("%s", "round([HEART_RATE])"))])], [said("\u2013", "#88FFFFFF")])
    return [gauge(285, "([HEART_RATE] - 40) / 140", red), label("heart", 309, heart, number, "HEALTH_HEART_RATE")]
def power():
    cell = lambda color: draw(el("RoundRectangle", stroke("#FFFFFFFF", 2.5), x=33, y=9, width=27, height=14, cornerRadiusX=4, cornerRadiusY=4), dot(63.5, 16, 2, "#FFFFFFFF")) + draw(el("RoundRectangle", fill(color), x=36, y=12, width=21, height=8, cornerRadiusX=2, cornerRadiusY=2), w=96, h=34)
    charge = cond([("low", "[BATTERY_PERCENT] <= 20", cell("#FFFF5252")), ("charging", "[BATTERY_CHARGING_STATUS]", cell("#FF4CD98A"))], cell(B))
    return [gauge(15, "[BATTERY_PERCENT] / 100", B), label("battery", 33, charge, curved(41, 80, 176, 26, tmpl("%s%%", "[BATTERY_PERCENT]"), align="START"), "BATTERY_STATUS")]
def day():
    """The date, the sky now, and today's highest and lowest, along the edge. Without weather, the date alone."""
    at = lambda d, r=194: (225 + r * math.sin(math.radians(d)), 225 - r * math.cos(math.radians(d)))
    x, y = at(224)
    date = tmpl("%s, %s %s", "[DAY_OF_WEEK_S]", "[MONTH_S]", "[DAY]")
    return [group("day", el("Launch", target="CALENDAR"), cond([("known", "[WEATHER.IS_AVAILABLE]", [
        curved(231, 277, R - 6, 22, date, align="END", up=False), weather(round(x), round(y)),
        curved(183, 217, R - 6, 22, tmpl("%d\u00b0/%d\u00b0", "[WEATHER.DAY_TEMPERATURE_HIGH]", "[WEATHER.DAY_TEMPERATURE_LOW]"), align="START", up=False)])],
        [curved(190, 260, R - 6, 24, date, up=False)]))]
def steps():
    feet = draw(*[el("Ellipse", fill(A), x=x, y=y, width=w, height=h) for x, y, w, h in ((24, 13, 9, 13), (26, 28, 6, 5), (37, 7, 9, 13), (38, 22, 6, 5))], w=150, h=42)
    return [feet, text(0, 42, 28, tmpl("%s", "[STEP_COUNT]"), weight="MEDIUM", x=54, w=96, align="START")]

def smaller(kids): return [group("inside", *kids, scaleX=0.76, scaleY=0.76, pivotX=0.5, pivotY=0.5)]  # Inside the corners.

def orbit():
    def planet(tail, size, color, angle):
        r = TAILS[tail][0]
        return group("planet_" + tail, tr("angle", angle), soft(tail, 0, 0, 450, 450, color), glow(225, 225-r, size*2.4, color, 230), draw(dot(225, 225-r, size*0.8, color), dot(225, 225-r, size*0.42, "#FFFFFFFF")), pivotX=0.5, pivotY=0.5)
    rails = draw(*[arc(r, 0, 360, "#1CFFFFFF", 2) for r in (208, 186, 160)])
    ticks = [draw(dot(225, 225-208, 3, "#66FFFFFF"), angle=30*i) for i in range(12)]
    return smaller([glow(225, 225, 180, B, 90), rails, *ticks, planet("tail_s", 8, C, "6 * " + S), planet("tail_m", 12, B, "6 * [MINUTE_SECOND]"), planet("tail_h", 17, A, "30 * [HOUR_0_11_MINUTE]"), clock(168, 90, 84)])

def rings():
    def ring(r, color, value): return [draw(arc(r, 0, 360, color, 16), alpha=50), draw(arc(r, 0, 1, color, 16, tr("endAngle", "3.6 * clamp(%s, 0.3, 100)" % value)))]
    return smaller([draw(arc(219, 0, 360, "#FFFFFFFF", 3, tr("endAngle", "6 * " + S)), alpha=150), *ring(200, A, "[STEP_PERCENT]"), *ring(178, B, "[BATTERY_PERCENT]"),
            clock(164, 94, 88, weight="MEDIUM")])

def liquid():
    # Two big rounded squares turning in opposite directions: their edges make the waves. How high they stand is the battery.
    def wave(color, alpha, turn, off): return group("wave%d" % off, draw(el("RoundRectangle", fill(color), x=0, y=0, width=800, height=800, cornerRadiusX=340, cornerRadiusY=340), tr("angle", "%d * %s" % (turn, S)), tr("y", "%d + 4.2 * (100 - [BATTERY_PERCENT])" % off), w=800, h=800, x=-175, y=off, alpha=alpha))
    bubbles = [draw(dot(20, 20, 4 + i % 3 * 3, "#FFFFFFFF"), tr("y", "430 - 430 * [BATTERY_PERCENT] / 100 * fract(%s / %d + %.2f)" % (S, (6, 10, 12, 15)[i % 4], i * 0.37 % 1)), tr("x", "%d + 9 * sin(%s * %f)" % (70 + i * 47, S, PI2 * (10 + i) / 60)), x=70+i*47, y=400, w=40, h=40, alpha=90) for i in range(6)]
    return [wave(C, 90, -12, -8), wave(B, 130, 18, 4), wave(A, 150, -18, 18), *bubbles, clock(160, 118, 108, weight="BOLD")]

def neon():
    def digits(fmt, x, color, phase):
        lit = "round(225 + 30 * sin(%s * %f + %s))" % (S, PI2 * 30 / 60, phase)
        return group(fmt, tr("alpha", lit), clock(0, 170, 158, fmt, color, "BLACK", 0, 210), x=x, y=140, w=210, h=170)
    return smaller([glow(120, 225, 190, A, 130), glow(330, 225, 190, B, 130), draw(arc(218, 0, 360, "#1EFFFFFF", 3)), soft("tail_n", 0, 0, 450, 450, C, tr("angle", "6 * " + S)), digits("hh", 13, A, "0"), digits("mm", 227, B, "1.6")])

# 0 was Alfie without the corners; it isn't used again. A style keeps its number for good, since watches remember the number. The order is how they are offered.
STYLES = [("galaxy", galaxy, 6), ("alfie", alfie, 5), ("orbit", orbit, 1), ("rings", rings, 2), ("liquid", liquid, 3), ("neon", neon, 4)]
COLORS = [("ocean", "#FF39D0C3 #FF4F8DFF #FF8E7CFF"), ("sunset", "#FFFFB347 #FFFF5E7E #FFB04CFF"), ("neon", "#FFFF2FD0 #FF7B5CFF #FF19E3FF"), ("gold", "#FFFFE7A3 #FFFFB800 #FFFF7A00"),
          ("mint", "#FF9CF5C4 #FF3ED598 #FF13A3A3"), ("ember", "#FFFF8A5C #FFFF4242 #FFC2185B"), ("ice", "#FFE8F6FF #FF9CCBFF #FF5B8DEF"), ("mono", "#FFFFFFFF #FFB8BEC9 #FF7C8592")]

# "--first 3" writes a face that starts with that style, for taking its picture.
FIRST = sys.argv[sys.argv.index("--first") + 1] if "--first" in sys.argv else "6"

FULL = "--filled" in sys.argv  # Only for a picture: every place holds something you could pick yourself.
PICS = ("SMALL_IMAGE", "MONOCHROMATIC_IMAGE")
def picked(kind, *kids): return el("Complication", kids, type=kind)
def picture(kind, x, y, s): return el("PartImage", el("Image", resource="[COMPLICATION.%s]" % kind), x=round(x), y=round(y), width=s, height=s, **({"tintColor": A} if kind[0] == "M" else {}))
SHARE = "([COMPLICATION.RANGED_VALUE_VALUE] - [COMPLICATION.RANGED_VALUE_MIN]) / clamp([COMPLICATION.RANGED_VALUE_MAX] - [COMPLICATION.RANGED_VALUE_MIN], 0.001, 1000000)"

def edge(i, a0, own, color, sample, provider="EMPTY"):
    for what, lo, hi in (("the arc", R - 7, R + 7), ("words", 194 - 12, R - 6 + 12), ("words by an arc", 176 - 13, 191 + 13), ("a picture", 186 - 24, 186 + 24)): within(what, lo, hi)
    """A corner. Left empty it shows what this face knows by itself; hold the face, then Customise, puts anything else there. An arc for
    what has a scale, words along the edge for the rest."""
    top = a0 in (285, 15); at = lambda r: spot(a0 + 30, r); d = a0 + 20 if top else a0 + 40; x, y = spot(d)
    words = tmpl("%s", "[COMPLICATION.TEXT]")
    # The picture stands at the start of the words, so they read as one.
    first = math.radians(a0 + 1 if top else a0 + 59); px, py = 225 + 194 * math.sin(first), 225 - 194 * math.cos(first)
    along = lambda r, size: curved(a0 + 7, a0 + 66, r, size, words, align="START") if top else curved(a0 - 6, a0 + 53, r, size, words, align="START", up=False)
    icon = picture("MONOCHROMATIC_IMAGE", px - 12, py - 12, 24)
    said = [icon, along(R - (13 if top else 6), 23)]
    scale = [gauge(a0, SHARE, color, not top), picture("MONOCHROMATIC_IMAGE", x - 12, y - 12, 24),
             curved(d + 7, a0 + 68, 176, 24, words, align="START") if top else curved(a0 - 8, d - 7, 191, 24, words, align="START", up=False)]
    kids = [el("DefaultProviderPolicy", defaultSystemProvider=sample[0] if FULL else provider, defaultSystemProviderType=sample[1] if FULL else ("EMPTY" if provider == "EMPTY" else "SHORT_TEXT")),
            el("BoundingArc", centerX=225, centerY=225, width=2*OUT, height=2*OUT, thickness=DEEP, startAngle=a0 - SPARE, endAngle=a0 + 60 + SPARE, isRoundEdge="TRUE"),
            picked("RANGED_VALUE", *scale), picked("SHORT_TEXT", *said), picked("LONG_TEXT", *said), *[picked(k, picture(k, at(186)[0] - 24, at(186)[1] - 24, 48)) for k in PICS], picked("EMPTY", *own), ambient("alpha", 0)]
    return el("ComplicationSlot", kids, x=0, y=0, width=450, height=450, slotId=i, supportedTypes="RANGED_VALUE SHORT_TEXT LONG_TEXT SMALL_IMAGE MONOCHROMATIC_IMAGE EMPTY", displayName="slot_%d" % i, isCustomizable="TRUE")

def middle(i, y, own, sample):
    """The place under the time."""
    w, h = 150, 42
    kids = [el("DefaultProviderPolicy", defaultSystemProvider=sample[0] if FULL else "EMPTY", defaultSystemProviderType=sample[1] if FULL else "EMPTY"), el("BoundingRoundBox", x=0, y=0, width=w, height=h, cornerRadius=21),
            picked("SHORT_TEXT", soft("[COMPLICATION.MONOCHROMATIC_IMAGE]", 14, 10, 22, 22, A), text(0, h, 25, tmpl("%s", "[COMPLICATION.TEXT]"), weight="MEDIUM", x=34, w=w-42)), *[picked(k, picture(k, 55, 1, 40)) for k in PICS], picked("EMPTY", *own), ambient("alpha", 0)]
    return el("ComplicationSlot", kids, x=150, y=y, width=w, height=h, slotId=i, supportedTypes="SHORT_TEXT SMALL_IMAGE MONOCHROMATIC_IMAGE EMPTY", displayName="slot_%d" % i, isCustomizable="TRUE")

# New numbers, so a watch that remembers the two old places doesn't put their contents in these.
def slots():
    return [edge(11, 285, pulse(), "#FFFF5E7E", ("WATCH_BATTERY", "RANGED_VALUE")), edge(12, 15, power(), B, ("SUNRISE_SUNSET", "SHORT_TEXT")), edge(13, 195, day(), C, ("DAY_AND_DATE", "SHORT_TEXT")),
            edge(14, 105, [], A, ("WATCH_BATTERY", "RANGED_VALUE"), "NEXT_EVENT"), middle(15, 302, steps(), ("STEP_COUNT", "SHORT_TEXT"))]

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
                                    el("ListConfiguration", [el("ListOption", id=i, displayName="style_" + n) for n, _, i in STYLES], id="style", displayName="styles", defaultValue=FIRST)])
    styles = el("ListConfiguration", [el("ListOption", group("style_" + n, ambient("alpha", 0), *f()), id=i) for n, f, i in STYLES], id="style")
    # Always-on: a thin clock on black, the date, and Alfie asleep. Few lit dots, so it's easy on the battery and the screen.
    still = group("ambient", ambient("alpha", 255), draw(arc(20, 118, 242, "#FF8A93A6", 5, cx=185, cy=118)), draw(arc(20, 118, 242, "#FF8A93A6", 5, cx=265, cy=118)), clock(165, 120, 104, color="#FFC9D1E0", weight="THIN"), text(286, 40, 26, DATE, "#FF8A93A6"), alpha=0)
    scene = el("Scene", [styles, *slots(), still], backgroundColor="#FF000000")
    return el("WatchFace", [el("Metadata", key="CLOCK_TYPE", value="DIGITAL"), el("Metadata", key="PREVIEW_TIME", value="10:08:32"), cfg, scene], width=450, height=450)

if __name__ == "__main__":
    # One element to a line, except inside text: spaces there are drawn, and push it off centre.
    out = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by scripts/watch-face.py. Change that, not this. -->\n' + re.sub(r"(<(?:Group|PartDraw|PartText|PartImage|DigitalClock|ListOption|ColorOption|ComplicationSlot|Condition|Compare|Scene|UserConfigurations)\b)", r"\n\1", face()) + "\n"
    if "--pretend" in sys.argv:
        # Only for a picture: an emulator has no pulse, steps or weather, so this shows how they would look. Never ship it.
        out = out.replace(escape(NIGHT), "1 == 2")  # Awake, whatever the time is there.
        for k, v in {"WEATHER.IS_AVAILABLE": "1 == 1", "WEATHER.IS_DAY": "1 == 1", "WEATHER.CONDITION": "14", "WEATHER.TEMPERATURE": "61", "WEATHER.DAY_TEMPERATURE_LOW": "48", "WEATHER.DAY_TEMPERATURE_HIGH": "70", "HEART_RATE": "72", "STEP_COUNT": "12480", "STEP_PERCENT": "64"}.items():
            out = out.replace("![%s]" % k, "1 == 2").replace("[%s]" % k, v)
    xml.dom.minidom.parseString(out)
    pictures()
    (RES / "raw/watchface.xml").write_text(out)
    names = {"app_name": "Alfie", "colors": "Colours", "styles": "Style", "slot_11": "Top left", "slot_12": "Top right", "slot_13": "Bottom left", "slot_14": "Bottom right", "slot_15": "Under the time"}
    names.update({"style_" + n: n.capitalize() for n, _, _ in STYLES}); names.update({"color_" + n: n.capitalize() for n, _ in COLORS})
    (RES / "values/strings.xml").write_text("<resources>\n" + "".join('    <string name="%s">%s</string>\n' % kv for kv in names.items()) + "</resources>\n")
    print(len(out), "bytes,", len(STYLES), "styles")

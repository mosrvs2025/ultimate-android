# python3 film-sound.py glass|blades|trailer OUT_DIR : the film's sound, all made here from nothing (and, for Beat Blades,
# the app's own song), with a noise for everything the film reports as happening. Writes NAME.wav.
import sys, json, subprocess, wave, os
import numpy as np
name, out = sys.argv[1], sys.argv[2]; R = 44100; BPM = 124; B = 60 / BPM
rep = json.load(open(f'{out}/{name}.json')); D = rep['frames'] / 30; N = int(D * R)
rng = np.random.default_rng(7)
T = lambda d: np.arange(int(d * R)) / R
hz = lambda m: 440 * 2 ** ((m - 69) / 12)
noise = lambda d: rng.standard_normal(int(d * R))
def filt(x, low=None, high=None):
    f = np.fft.rfft(x, len(x) + 2048); q = np.fft.rfftfreq(len(x) + 2048, 1 / R) + 1e-3; g = 1
    if low: g = g / np.sqrt(1 + (q / low) ** 6)
    if high: g = g / np.sqrt(1 + (high / q) ** 6)
    return np.fft.irfft(f * g)[:len(x)]
music, fx, send = np.zeros((2, N)), np.zeros((2, N)), np.zeros((2, N))
def put(x, t, g=1.0, pan=0.0, bus=None, wet=0.0):
    i = int(t * R); a = max(0, -i); i = max(0, i); n = min(len(x) - a, N - i)
    if n <= 0: return
    for c, p in enumerate((1 - pan, 1 + pan)):
        y = x[a:a + n] * g * min(1, p)
        (music if bus is None else bus)[c, i:i + n] += y
        if wet: send[c, i:i + n] += y * wet

# ---- instruments ----
def kick(): t = T(.45); return np.tanh(1.6 * np.sin(2 * np.pi * (45 * t + 105 / 32 * (1 - np.exp(-t * 32)))) * np.exp(-t * 7.5)) + .2 * noise(.45) * np.exp(-t * 260)
def clap():
    t = T(.35); e = sum(np.where(t >= d, np.exp(-(t - d) * (60 if d < .02 else 18)), 0) for d in (0, .011, .023))
    return filt(noise(.35) * e, 6500, 900) * .6
def hat(d=38): t = T(.16); return filt(noise(.16), None, 7500) * np.exp(-t * d)
def saw(m, d, det=(-.11, 0, .12)):
    t = T(d); return sum(2 * ((t * hz(m + a) + k * .37) % 1) - 1 for k, a in enumerate(det)) / len(det)
def env(x, a=.005, r=.05): t = np.arange(len(x)) / R; d = len(x) / R; return x * np.minimum(1, t / a) * np.clip((d - t) / r, 0, 1)
def pluck(m, d=.5): t = T(d); f = hz(m); return env((np.sin(2 * np.pi * f * t + 2.2 * np.exp(-t * 14) * np.sin(2 * np.pi * 2 * f * t)) + .25 * np.sin(2 * np.pi * 2 * f * t)) * np.exp(-t * 7))
def bass(m, d): t = T(d); return env(np.tanh(2.4 * (filt(saw(m, d, (0, .07)), 420) + .8 * np.sin(2 * np.pi * hz(m) * t))) * np.exp(-t * 2.5), .004, .03)
def chord(notes, t, d, g, cut):
    for k, m in enumerate(notes): put(env(filt(saw(m, d), cut, 180), .03, .08), t, g, (k - 1.5) * .35, wet=.25)
def sweep(a, b, d): t = T(d); f = a * (b / a) ** (t / d); return np.sin(2 * np.pi * np.cumsum(f) / R)
def riser(d): t = T(d); return (filt(noise(d), 9000, 600) * .6 + .25 * sweep(200, 1400, d)) * (t / d) ** 2.6
def boom(): t = T(1.6); return np.sin(2 * np.pi * (36 * t + 70 / 10 * (1 - np.exp(-t * 10)))) * np.exp(-t * 2.4) + .4 * filt(noise(1.6), 2500) * np.exp(-t * 7)
def crash(): t = T(1.8); return filt(noise(1.8), 11000, 3500) * np.exp(-t * 2.6)
def whoosh(d=.5): t = T(d); return filt(noise(d), 3800, 500) * np.sin(np.pi * t / d) ** 2
def pouring(d):
    x = filt(noise(d), 1400, 250) * .5
    for _ in range(int(d * 45)):
        a = rng.random() * (d - .1); f = 300 + rng.random() * 900; b = sweep(f, f * 1.9, .07) * np.sin(np.pi * T(.07) / .07) ** 2; i = int(a * R); x[i:i + len(b)] += b * .35
    return env(x, .25, .5)

CH = [(45, [57, 60, 64, 71]), (41, [57, 60, 65, 69]), (48, [55, 60, 64, 67]), (43, [55, 59, 62, 67])]   # Am F C G
TUNE = [76, None, 72, 74, None, 76, None, 79, 77, None, 76, 72, None, 69, 72, None, 72, None, 76, 79, None, 76, None, 72, 74, None, 71, 74, None, 79, 76, 74]
def groove(beats, full=lambda b: True, quiet=lambda b: False, lead=lambda b: True):
    """The song: [full] drums and bass, [quiet] only chords, [lead] the tune."""
    for b in range(beats):
        t = b * B; bar = b // 4; low, notes = CH[bar % 4]
        if b % 4 == 0 or b == 0: chord(notes, t, 4 * B, .085, 1500 if quiet(b) else 3200)
        if full(b):
            put(kick(), t, .8); duck.append(t)
            if b % 2: put(clap(), t, .42, wet=.3)
            for k, g in ((0, .1), (.25, .06), (.5, .2), (.75, .07)): put(hat(20 if k == .5 else 55), t + k * B, g, .3 if k else -.2)
            for k, up, g in ((0, 0, .2), (.5, 0, .34), (.75, 12, .26)): put(bass(low - 12 + up, B * .24), t + k * B, g)
        if lead(b):
            for k in (0, .5):
                m = TUNE[int((b + k) * 2) % len(TUNE)]
                if m: put(pluck(m), t + k * B, .16, .25 if k else -.25, wet=.45)

duck = []; heard = rep['heard']
if name == 'glass':
    groove(28, full=lambda b: not (b in (11, 19)), lead=lambda b: b >= 4)
    for b in (0, 12, 20): put(boom(), b * B, .5, bus=fx); put(crash(), b * B, .16, wet=.3, bus=fx)
    for b in (12, 20): put(riser(2 * B), (b - 2) * B, .2, bus=fx)
    put(whoosh(.5), 2.6 * B, .3, bus=fx)
if name == 'blades':
    # The app's own song, from the very place the film's blocks come from.
    js = "const B=require(process.argv[1]);const d=B.demo();process.stdout.write(Buffer.from(d.buffer))"
    core = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets/blades-core.js')
    song = np.frombuffer(subprocess.run(['node', '-e', js, core], capture_output=True, check=True).stdout, np.float32).astype(float)
    T0 = rep['cuts'][0]['song']; part = song[int(T0 * R):int(T0 * R) + N].copy(); part[-int(.05 * R):] *= np.linspace(1, 0, int(.05 * R))
    put(part, 0, .75)
if name == 'trailer':
    groove(64, full=lambda b: not (38 <= b < 46 or b in (13, 25, 37, 47, 55)) and b < 61, quiet=lambda b: 38 <= b < 46, lead=lambda b: b >= 2 and not 26 <= b < 30)
    for b in (0, 8, 14, 26, 48, 57): put(boom(), b * B, .42, bus=fx); put(crash(), b * B, .15, wet=.3, bus=fx)
    for b in (8, 14, 26, 38, 48, 56): put(whoosh(.45), b * B - .3, .22, bus=fx)
    for b in (24, 46, 54): put(riser(2 * B), b * B, .2, bus=fx)
    for i, hz_ in enumerate((88, 91, 95)): put(pluck(hz_, .9), (38 + 2 + 3 * i) * B, .22, bus=fx, wet=.6)
    for i in range(3): put(pluck(81 + 3 * i, .7), (48 + i * .5) * B, .25, (i - 1) * .5, bus=fx, wet=.5)
    for k, m in enumerate((69, 72, 76, 81, 84)): put(pluck(m, 1.6), (57 + k * .25) * B, .26, (-1) ** k * .4, bus=fx, wet=.7)

last = {}
def every(key, t, gap):
    if t - last.get(key, -9) < gap: return False
    last[key] = t; return True
for e in heard:
    k, t, p = e['e'], e['t'], e.get('p', 1)
    if k == 'g-wall' and every(k, t, .12): put(pluck(int(rng.choice([69, 72, 76, 79, 81])), .35), t, .07 + .15 * p, rng.random() - .5, bus=fx, wet=.4)
    if k == 'cross' and every(k, t, .25): put(whoosh(.35), t - .14, .4, bus=fx); put(env(sweep(380, 900, .12)) * np.exp(-T(.12) * 12), t, .2, bus=fx, wet=.4)
    if k == 'flick': put(env(sweep(220, 760, .16)), t + .08, .22, bus=fx, wet=.3)
    if k == 'g-ripple': put(boom(), t, .5, bus=fx, wet=.3); put(env(sweep(900, 180, .7)) * np.exp(-T(.7) * 4), t, .14, bus=fx, wet=.6)
    if k == 'tip': put(pouring(1.7), t + .1, .5, -.3 if e['t'] < 12 else .3, bus=fx, wet=.15)
    if k in ('b-cut', 'b-bad') and every(k + str(p), t, .06):
        put(whoosh(.16), t - .09, .3, .6 if p else -.6, bus=fx)
        t_ = T(.22); put(env(np.sin(2 * np.pi * (1760 if p else 1320) * t_ + 3 * np.sin(2 * np.pi * 2911 * t_) * np.exp(-t_ * 30)) * np.exp(-t_ * 24), .001), t, .15, .5 if p else -.5, bus=fx, wet=.35)
        put(filt(noise(.09), None, 2500) * np.exp(-T(.09) * 45), t, .2, bus=fx)
    if k == 's-Pop': every(k, t, .1) and put(filt(noise(.14), 3000, 300) * np.exp(-T(.14) * 30), t, .7, bus=fx)
    if k == 's-Land': put(filt(noise(.3), 900) * np.exp(-T(.3) * 14), t, .9, bus=fx); put(kick(), t, .35, bus=fx)
    if k == 's-Grind': put(env(filt(noise(.9), 5200, 1800) * (1 + .6 * np.sin(2 * np.pi * 31 * T(.9))), .01, .3), t, .24, bus=fx, wet=.2)
    if k == 's-Star' and every(k, t, .07): put(pluck(93, .4), t, .14, .3, bus=fx, wet=.5)
    if k == 's-Bank': [put(pluck(m, .7), t + i * .06, .2, bus=fx, wet=.5) for i, m in enumerate((72, 76, 79, 84))]

# The music steps back a little for every kick; then a room around it all, and no harsh peaks.
gain = np.ones(N)
for t in duck:
    i = int(t * R); e = 1 - .45 * np.exp(-T(.3) * 11); n = min(len(e), N - i)
    if n > 0: gain[i:i + n] = np.minimum(gain[i:i + n], e[:n] if i else 1)
music *= gain
ir = [filt(noise(1.1) * np.exp(-T(1.1) * 5.5), 6000, 300) for _ in range(2)]
size = 1 << int(np.ceil(np.log2(N + len(ir[0]))))
room = np.stack([np.fft.irfft(np.fft.rfft(send[c], size) * np.fft.rfft(ir[c], size))[:N] for c in range(2)])
mix = music + fx + room * .035
mix = np.stack([filt(mix[c], None, 28) for c in range(2)])
mix = np.tanh(mix / np.percentile(np.abs(mix), 99.3) * .9); mix *= .76 / np.abs(mix).max()
f = int(.12 * R); mix[:, -f:] *= np.linspace(1, 0, f); mix[:, :80] *= np.linspace(0, 1, 80)
w = wave.open(f'{out}/{name}.wav', 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes((mix.T * 32767).astype('<i2').tobytes()); w.close()

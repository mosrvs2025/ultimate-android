'use strict';
/*
 * Beat Blades: the part without a picture. It hears the beat of any song, makes a course from it, and judges the cuts.
 * The stage is four lanes wide (x from 0 to 4) and three rows high (y from 0 at the floor to 3). Tested in scripts/blades-test.js.
 */
const Blades = (() => {
  const TURN = Math.PI * 2, clamp = (v, a, b) => Math.min(b, Math.max(a, v)), hypot = Math.hypot, RATE = 22050, SIZE = 1024, HOP = 220, FPS = RATE / HOP;

  // ---- hearing ----
  /** One channel at 22050 a second. */
  function mono(channels, rate) { const k = rate / RATE, n = Math.floor(channels[0].length / k), o = new Float32Array(n), m = channels.length; for (let i = 0; i < n; i++) { const a = Math.floor(i * k), b = Math.max(a + 1, Math.floor((i + 1) * k)); let s = 0; for (let j = a; j < b; j++) for (const c of channels) s += c[j] || 0; o[i] = s / (b - a) / m; } return o; }
  const REV = new Uint16Array(SIZE), CS = new Float32Array(SIZE / 2), SN = new Float32Array(SIZE / 2), WIN = new Float32Array(SIZE); { const bits = Math.log2(SIZE); for (let i = 0; i < SIZE; i++) { let r = 0; for (let b = 0; b < bits; b++) if (i & (1 << b)) r |= 1 << (bits - 1 - b); REV[i] = r; WIN[i] = .5 - .5 * Math.cos(TURN * i / SIZE); } for (let i = 0; i < SIZE / 2; i++) { CS[i] = Math.cos(TURN * i / SIZE); SN[i] = -Math.sin(TURN * i / SIZE); } }
  function fft(re, im) { for (let i = 0; i < SIZE; i++) { const j = REV[i]; if (j > i) { let t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } } for (let len = 2; len <= SIZE; len *= 2) { const h = len / 2, st = SIZE / len; for (let i = 0; i < SIZE; i += len) for (let j = 0; j < h; j++) { const c = CS[j * st], s = SN[j * st], a = i + j, b = a + h, x = re[b] * c - im[b] * s, y = re[b] * s + im[b] * c; re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y; } } }
  const EDGES = [30, 60, 100, 150, 220, 320, 450, 620, 850, 1150, 1500, 2000, 2700, 3600, 4800, 6400, 8500, 10800].map(f => Math.max(1, Math.round(f * SIZE / RATE)));
  /** How much is new in the sound, a hundred times a second: all of it, the low part, the high part; and how loud it is. */
  function novelty(x) { const n = Math.max(1, Math.floor((x.length - SIZE) / HOP)), B = EDGES.length - 1, all = new Float32Array(n), low = new Float32Array(n), high = new Float32Array(n), loud = new Float32Array(n), re = new Float32Array(SIZE), im = new Float32Array(SIZE); let hist = [];
    for (let f = 0; f < n; f++) { const at = f * HOP; let e = 0; for (let i = 0; i < SIZE; i++) { const v = x[at + i]; re[i] = v * WIN[i]; im[i] = 0; e += v * v; } loud[f] = Math.sqrt(e / SIZE); fft(re, im); const l = new Float32Array(B); for (let b = 0; b < B; b++) { let s = 0; const a = EDGES[b], z = Math.max(a + 1, EDGES[b + 1]); for (let k = a; k < z; k++) s += re[k] * re[k] + im[k] * im[k]; l[b] = Math.log1p(90 * Math.sqrt(s / (z - a)) / 16); }
      hist.push(l); if (hist.length > 4) hist.shift(); const was = hist[0]; if (f > 3) for (let b = 0; b < B; b++) { const d = Math.max(0, l[b] - was[b]); all[f] += d; if (b < 4) low[f] += d; if (b > 11) high[f] += d; } }
    // Loud and quiet parts count alike: each moment is measured against what is around it.
    const flat = a => { const w = Math.round(FPS * .8), o = new Float32Array(n); let s = 0, c = 0; const pre = new Float64Array(n + 1); for (let i = 0; i < n; i++) pre[i + 1] = pre[i] + a[i]; let mean = pre[n] / n; for (let i = 0; i < n; i++) { const p = Math.max(0, i - w), q = Math.min(n, i + w + 1), m = (pre[q] - pre[p]) / (q - p); o[i] = Math.max(0, a[i] - m) / (m + mean * .4 + 1e-6); } return o; };
    return {n, all: flat(all), low: flat(low), high: flat(high), loud}; }
  /** The time from beat to beat, in steps: where the sound looks most like itself a moment later. People like to feel about two a second. */
  function period(a) { const n = a.length, most = Math.round(FPS * 60 / 55), least = Math.round(FPS * 60 / 210), ac = new Float64Array(most * 4 + 4); for (let l = 1; l < ac.length; l++) { let s = 0; for (let i = l; i < n; i++) s += a[i] * a[i - l]; ac[l] = s / Math.max(1, n - l); }
    let best = 0, at = Math.round(FPS / 2); for (let l = least; l <= most; l++) { const peak = k => Math.max(ac[k - 1] || 0, ac[k], ac[k + 1] || 0), bpm = 60 * FPS / l, w = Math.exp(-.5 * (Math.log2(bpm / 122) / .75) ** 2), s = (1.7 * ac[l] + .5 * peak(2 * l) + .3 * peak(3 * l) + .35 * peak(4 * l)) * w; if (s > best) { best = s; at = l; } } // between two steps, from four beats together
    let four = at * 4, top = -1; for (let l = at * 4 - 5; l <= at * 4 + 5; l++) if (ac[l] > top) { top = ac[l]; four = l; } const y0 = ac[four - 1], y1 = ac[four], y2 = ac[four + 1], den = y0 - 2 * y1 + y2; return (four + (den < 0 ? clamp(.5 * (y0 - y2) / den, -.5, .5) : 0)) / 4; }
  /** Where the beats are: a chain that takes the strong moments and keeps its pace. It bends when the song does. */
  function follow(a, p) { const n = a.length, s = new Float32Array(n), score = new Float64Array(n), from = new Int32Array(n).fill(-1), T = 120; for (let i = 0; i < n; i++) s[i] = (a[i - 1] || 0) * .5 + a[i] + (a[i + 1] || 0) * .5; let sum = 0; for (const v of s) sum += v * v; const sd = Math.sqrt(sum / n) || 1;
    for (let i = 0; i < n; i++) { let b = 0, w = -1; for (let j = Math.max(0, Math.round(i - 2 * p)); j <= i - Math.round(p / 2); j++) { const v = score[j] - T * Math.log((i - j) / p) ** 2; if (v > b) { b = v; w = j; } } score[i] = s[i] / sd + b; from[i] = w; }
    let e = n - 1; for (let i = Math.max(0, n - Math.round(2 * p)); i < n; i++) if (score[i] > score[e]) e = i; const l = []; while (e >= 0) { l.push(e); e = from[e]; } l.reverse(); return l; }
  /** Everything that is known of a song. [wait] lets the page breathe in between. */
  function hear(x) { const v = novelty(x), p = period(v.all), raw = follow(v.all, p), LAG = (SIZE * .5 - HOP) / RATE;
    // Steps are a hundredth of a second; the beats in between are evened out, so blocks don't stagger.
    const beats = raw.map((f, i) => { const a = Math.max(0, i - 4), b = Math.min(raw.length - 1, i + 4); let sx = 0, sy = 0, xx = 0, xy = 0, n = b - a + 1; for (let k = a; k <= b; k++) { sx += k; sy += raw[k]; xx += k * k; xy += k * raw[k]; } const m = n > 1 ? (n * xy - sx * sy) / (n * xx - sx * sx) : 0; return (n > 1 ? (sy - m * sx) / n + m * i : f) / FPS + LAG; });
    // The first beat of a bar: where the low notes and the changes are.
    const bar = [0, 0, 0, 0], near = (a, t, w = 3) => { const f = Math.round((t - LAG) * FPS); let m = 0; for (let i = f - w; i <= f + w; i++) m = Math.max(m, a[i] || 0); return m; }; beats.forEach((t, i) => { bar[i % 4] += near(v.low, t) * 1.2 + near(v.all, t) * .4; }); const one = bar.indexOf(Math.max(...bar));
    const gaps = beats.slice(1).map((t, i) => t - beats[i]).sort((a, b) => a - b), beat = gaps[gaps.length >> 1] || .5; return {beats, one, bpm: 60 / beat, length: x.length / RATE, v, near, LAG}; }

  // ---- the course ----
  const LEVELS = {easy: {name: 'Easy', rate: 1.05, grid: 1, ahead: 1.6, dirs: 2}, normal: {name: 'Normal', rate: 1.9, grid: 2, ahead: 1.35, dirs: 6}, hard: {name: 'Hard', rate: 3.1, grid: 2, ahead: 1.1, dirs: 8}, wild: {name: 'Wild', rate: 4.6, grid: 4, ahead: .92, dirs: 8}};
  // The way of a cut, as an angle: 0 to the right, a quarter up. -1 is any way.
  const DOWN = -Math.PI / 2, UP = Math.PI / 2;
  /** The same song always gives the same course. Hands take turns, and each hand swings down, then up, then down: that is what makes it feel like dancing. */
  function course(song, level) { const L = LEVELS[level], slots = [], b = song.beats; let salt = 1 + Math.round(song.length * 97) % 9973; const rnd = () => (salt = salt * 16807 % 2147483647) / 2147483647;
    for (let i = 0; i < b.length - 1; i++) for (let k = 0; k < L.grid; k++) { const t = b[i] + (b[i + 1] - b[i]) * k / L.grid, m = ((i - song.one) % 4 + 4) % 4, w = k === 0 ? (m === 0 ? .9 : m === 2 ? .7 : .55) : k * 2 === L.grid ? .3 : .08; slots.push({t, m, k, i, s: song.near(song.v.all, t) + .7 * song.near(song.v.low, t) + w * .9, low: song.near(song.v.low, t), high: song.near(song.v.high, t)}); }
    // Two bars at a time: as many blocks as fit how loud it is there, on the strongest moments.
    const loud = t => { const f = Math.round((t - song.LAG) * FPS); let s = 0, n = 0; for (let i = f - 60; i < f + 260; i += 8) if (i >= 0 && i < song.v.n) { s += song.v.loud[i]; n++; } return n ? s / n : 0; }, sorted = []; for (let i = 0; i < song.v.n; i += 40) sorted.push(song.v.loud[i]); sorted.sort((a, c) => a - c); const usual = sorted[Math.floor(sorted.length * .7)] || 1e-6; const picked = [], per = 8 * L.grid;
    for (let i = 0; i < slots.length; i += per) { const part = slots.slice(i, i + per).filter(s => s.t > 2.2 && s.t < song.length - 1.2); if (!part.length) continue; const e = clamp(loud(part[0].t) / usual, 0, 1.25); if (e < .1) continue; const len = part.length * (60 / song.bpm) / L.grid, want = Math.round(L.rate * len * (.45 + .6 * e)); const top = [...part].sort((a, c) => c.s - a.s).slice(0, want); for (const s of top) picked.push({...s, e}); }
    picked.sort((a, c) => a.t - c.t); const notes = [], hand = [{t: -9, up: true, x: 1, y: 0}, {t: -9, up: true, x: 2, y: 0}]; let next = 1, last = -9; const quick = {easy: .5, normal: .3, hard: .2, wild: .14}[level], own = {easy: .8, normal: .5, hard: .34, wild: .26}[level];
    const put = (s, h, any) => { const q = hand[h], long = s.t - q.t > 1.9; if (long) q.up = true; const up = !q.up; q.up = up; let x = h ? 2 + (rnd() < .45 ? 1 : 0) : 1 - (rnd() < .45 ? 1 : 0); if (level !== 'easy' && s.t - last > .3 && rnd() < .1) x = h ? 1 : 2; const y = up ? (rnd() < .35 ? 2 : 1) : (rnd() < .3 ? 1 : 0); let a = up ? UP : DOWN; if (L.dirs > 2 && rnd() < .42) { const out = h ? 1 : -1; const way = rnd() < .68 ? out : -out; a += (up ? -1 : 1) * way * Math.PI / 4; } if (L.dirs > 6 && rnd() < .08) a = (h ? 1 : -1) * (up ? 1 : -1) > 0 ? 0 : Math.PI; // Where another block hangs at the same moment, this one goes elsewhere.
      if (notes.some(n => Math.abs(n.t - s.t) < .02 && n.x === x && n.y === y)) x = h ? 3 : 0; notes.push({t: s.t, x, y, h, a: any ? -1 : Math.atan2(Math.sin(a), Math.cos(a)), e: s.e}); q.t = s.t; q.x = x; q.y = y; };
    for (const s of picked) { if (s.t - last < quick) continue; const both = level !== 'easy' && s.k === 0 && s.m === 0 && s.e > .8 && s.low > .5 && s.t - Math.max(hand[0].t, hand[1].t) > .36 && rnd() < .6; if (both && hand[0].up === hand[1].up) { put(s, 0); put(s, 1); } else { let h = next; if (s.t - hand[h].t < own) h = 1 - h; if (s.t - hand[h].t < own) continue; put(s, h); next = 1 - h; } last = s.t; }
    return {level, notes, ahead: L.ahead, bpm: song.bpm, length: song.length, beats: song.beats, one: song.one}; }

  // ---- playing ----
  const R = .62, HALF = Math.PI * 0.42, WAYS = {finger: {early: .17, late: .17, slow: 2.6}, air: {early: .2, late: .2, slow: 3.2}, watch: {early: .2, late: .2, slow: 0}};
  class Play { constructor(course, way = 'finger') { this.c = course; this.n = course.notes.map((q, i) => ({...q, i, st: 0})); this.way = way; this.first = 0; this.score = 0; this.combo = 0; this.best = 0; this.cuts = 0; this.missed = 0; this.bad = 0; this.life = .6; this.said = []; this.top = 0; let m = 0; for (let i = 0; i < this.n.length; i++) { m++; this.top += 100 * Play.times(m); } }
    static times(c) { return c >= 14 ? 8 : c >= 6 ? 4 : c >= 2 ? 2 : 1; }
    tell(e, n, more) { this.said.push({e, n, ...more}); }
    /** The blade went from [a] to [b] on the stage in [secs], the end of it at [t]. [h]: which hand, or null when any block will do (a finger). */
    swing(a, b, secs, t, h = null) { const W = WAYS[this.way], dx = b[0] - a[0], dy = b[1] - a[1], l = hypot(dx, dy); if (l < .02 || !(secs > 0) || l / secs < W.slow) return 0; let hit = 0; const ang = Math.atan2(dy, dx);
      for (let i = this.first; i < this.n.length; i++) { const n = this.n[i]; if (n.t - t > W.early) break; if (n.st || t - n.t > W.late) continue; const cx = n.x + .5, cy = n.y + .5, k = clamp(((cx - a[0]) * dx + (cy - a[1]) * dy) / (l * l), 0, 1), d = hypot(a[0] + dx * k - cx, a[1] + dy * k - cy); if (d > R) continue;
        // Two at once, one for each hand: the wrong one is left for the other hand.
        if (h !== null && n.h !== h && this.n.some(o => o !== n && o.h === h && Math.abs(o.t - n.t) < .05)) continue;
        const off = n.a === -1 ? 0 : Math.abs(Math.atan2(Math.sin(ang - n.a), Math.cos(ang - n.a))), wrong = h !== null && n.h !== h ? 'hand' : off > HALF ? 'way' : null; if (wrong && n.t - t > .06) continue; // a wide swing brushes the next one too: that is nobody's mistake
        n.cut = {a: ang, d: clamp(((cx - a[0]) * -dy + (cy - a[1]) * dx) / l, -R, R), v: Math.min(30, l / secs), t}; hit++;
        if (wrong) { n.st = 2; this.bad++; this.combo = 0; this.life = Math.max(0, this.life - .08); this.tell('bad', n, {why: wrong}); }
        else { n.st = 1; this.cuts++; this.combo++; this.best = Math.max(this.best, this.combo); const pts = Math.round(50 * (1 - clamp((Math.abs(t - n.t) - .045) / .16, 0, 1)) + 30 * (1 - clamp((Math.abs(n.cut.d) - .1) / .5, 0, 1)) + 20 * (1 - clamp((off - .25) / 1, 0, 1))), x = Play.times(this.combo); n.pts = pts; this.score += pts * x; this.life = Math.min(1, this.life + .015); this.tell('cut', n, {pts, x}); } }
      return hit; }
    /** What flew past is gone. */
    pass(t) { const W = WAYS[this.way]; while (this.first < this.n.length && (this.n[this.first].st || t - this.n[this.first].t > W.late)) { const n = this.n[this.first++]; if (!n.st) { n.st = 3; this.missed++; this.combo = 0; this.life = Math.max(0, this.life - .06); this.tell('miss', n); } } }
    get done() { return this.first >= this.n.length; }
    get share() { return this.top ? this.score / this.top : 0; }
    get grade() { const s = this.share; return s >= .9 ? 'S' : s >= .75 ? 'A' : s >= .55 ? 'B' : s >= .35 ? 'C' : 'D'; } }

  /** A song of its own, so there is something to play at once: a minute and a bit, made here from nothing. */
  function demo(rate = 44100, bars = 40) { const bpm = 124, B = 60 / bpm, n = Math.round((bars * 4 * B + 2.5) * rate), o = new Float32Array(n), note = m => 440 * 2 ** ((m - 69) / 12); let salt = 77; const noise = () => (salt = salt * 16807 % 2147483647) / 1073741823.5 - 1, add = (at, len, f) => { const a = Math.round(at * rate), z = Math.min(n, a + Math.round(len * rate)); for (let i = a; i < z; i++) o[i] += f((i - a) / rate); };
    const root = [45, 41, 48, 43], chord = [[57, 60, 64], [57, 60, 65], [55, 60, 64], [55, 59, 62]], tune = [76, 0, 74, 72, 0, 69, 72, 0, 74, 72, 0, 69, 67, 0, 69, 0, 72, 0, 72, 74, 0, 76, 0, 79, 76, 0, 74, 0, 71, 0, 74, 0];
    for (let bar = 0; bar < bars; bar++) { const part = Math.floor(bar / 8), quiet = part === 2, t0 = .5 + bar * 4 * B, c = bar % 4; for (let s = 0; s < 16; s++) { const t = t0 + s * B / 4; if (s % 4 === 0 && !quiet) add(t, .22, u => .75 * Math.sin(TURN * (44 * u + 7 * (1 - Math.exp(-u * 32)))) * Math.exp(-u * 13)); if (s % 8 === 4 && part > 0) add(t, .18, u => (.3 * noise() + .2 * Math.sin(TURN * 190 * u)) * Math.exp(-u * 20)); if (s % 4 === 2 && part > 0) add(t, .06, u => .16 * noise() * Math.exp(-u * 60)); if (s % 2 === 0 && !quiet) { const f = note(root[c] - 12 + (s % 8 === 6 ? 12 : 0)); add(t, B / 2 * .9, u => .24 * Math.tanh(2.2 * Math.sin(TURN * f * u)) * Math.exp(-u * 5)); } if ((s === 0 || s === 6 || s === 12) && bar > 1) for (const m of chord[c]) { const f = note(m); add(t, .5, u => .055 * (Math.sin(TURN * f * u) + .5 * Math.sin(TURN * 2.005 * f * u)) * Math.exp(-u * 5) * Math.min(1, u * 200)); } const m = tune[(bar % 2) * 16 + s]; if (m && (part === 1 || part >= 3 || quiet)) { const f = note(m); add(t, .45, u => .15 * Math.sin(TURN * f * u + 1.4 * Math.sin(TURN * 2 * f * u) * Math.exp(-u * 9)) * Math.exp(-u * 6) * Math.min(1, u * 300)); } } }
    for (let i = 0; i < n; i++) o[i] = Math.tanh(o[i] * 1.1); return o; }
  return {RATE, FPS, TURN, mono, novelty, period, follow, hear, course, LEVELS, Play, WAYS, demo, clamp, DOWN, UP, R};
})();
if (typeof module !== 'undefined') module.exports = Blades;

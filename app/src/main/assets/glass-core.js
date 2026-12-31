'use strict';
/*
 * One Glass: the part without a picture. Several screens lie on one big table, measured in the first phone's own units (about 160 to an inch
 * on every phone). Each screen has a place on it: how many quarter turns it is turned (a) and where its top left corner is (x, y).
 * The first phone decides everything; the others show it. Tested in scripts/glass-test.js.
 */
const Core = (() => {
  const TURN = Math.PI * 2, COS = [1, 0, -1, 0], SIN = [0, 1, 0, -1], GAP = 34;
  const rot = (a, x, y) => [COS[a] * x - SIN[a] * y, SIN[a] * x + COS[a] * y];
  const out = (d, x, y) => { const r = rot(d.a, x, y); return [r[0] + d.x, r[1] + d.y]; };
  const into = (d, x, y) => rot((4 - d.a) % 4, x - d.x, y - d.y);
  const rect = d => { const a = out(d, 0, 0), b = out(d, d.w, d.h); return [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])]; };
  const clamp = (v, a, b) => Math.min(b, Math.max(a, v)), hypot = Math.hypot;

  /** Until somebody swipes: tops together, the usual way two people sit across from each other. A third and a fourth lie at the sides. */
  function guess(d, first, seat) {
    if (seat === 1) { d.a = 2; d.x = first.w / 2 + d.w / 2; d.y = -GAP; } else { d.a = 0; d.x = seat === 2 ? first.w + GAP : -d.w - GAP; d.y = first.h / 2 - d.h / 2; }
    d.lined = false;
  }
  /** Where a line leaves the screen if it goes on. */
  function edge(d, p, v) { let k = 1e9; if (v[0] > 1e-6) k = Math.min(k, (d.w - p[0]) / v[0]); if (v[0] < -1e-6) k = Math.min(k, -p[0] / v[0]); if (v[1] > 1e-6) k = Math.min(k, (d.h - p[1]) / v[1]); if (v[1] < -1e-6) k = Math.min(k, -p[1] / v[1]); k = Math.max(0, k); return [p[0] + v[0] * k, p[1] + v[1] * k, k]; }
  /**
   * One swipe that left [from] and came in on [to] says how the two lie. Each stroke is {p: point, v: direction (length 1), s: speed, t: time}: where it
   * ended on the first, where it began on the second. [moves] is the one of the two that gets its place. False when it makes no sense.
   */
  function line(from, o, to, i, moves) {
    if (i.t - o.t < -60 || i.t - o.t > 2500) return false;
    const other = moves === from ? to : from, eo = edge(from, o.p, o.v), ei = edge(to, i.p, [-i.v[0], -i.v[1]]), ao = Math.atan2(o.v[1], o.v[0]), ai = Math.atan2(i.v[1], i.v[0]);
    // The turn is a quarter, half or none: phones lie edge to edge, and hands draw crooked.
    const q = Math.round((ao - ai) / (TURN / 4)), a = (((moves === to ? other.a + q : other.a - q) % 4) + 4) % 4;
    let gap = GAP; if (i.t - o.t < 350 && o.s > 0) gap = clamp(o.s * (i.t - o.t) - eo[2] - ei[2], 14, 70);
    const v = moves === to ? rot(from.a, o.v[0], o.v[1]) : rot(to.a, i.v[0], i.v[1]), sign = moves === to ? 1 : -1, ke = moves === to ? eo : ei, me = moves === to ? ei : eo;
    const k = out(other, ke[0], ke[1]), r = rot(a, me[0], me[1]), was = [moves.a, moves.x, moves.y]; moves.a = a; moves.x = k[0] + v[0] * gap * sign - r[0]; moves.y = k[1] + v[1] * gap * sign - r[1];
    // Two phones can't lie in the same place, however crooked the line was.
    const A = rect(other), B = rect(moves); let best = null; for (const [ax, dir, room] of [[0, 1, B[0] - A[2]], [0, -1, A[0] - B[2]], [1, 1, B[1] - A[3]], [1, -1, A[1] - B[3]]]) if (!best || room > best[2]) best = [ax, dir, room];
    if (best[2] < -120) { [moves.a, moves.x, moves.y] = was; return false; }
    const push = clamp(best[2], 12, 60) - best[2]; if (best[0] === 0) moves.x += push * best[1]; else moves.y += push * best[1]; moves.lined = true; from.lined = to.lined = true; return true;
  }

  /** The seams: which screens lie next to each other, along which way, and between where and where one can cross. */
  function seams(ds) { const all = []; for (let i = 0; i < ds.length; i++) for (let j = i + 1; j < ds.length; j++) { const A = rect(ds[i]), B = rect(ds[j]);
    for (const ax of [0, 1]) { const o = 1 - ax, lo = Math.max(A[o], B[o]), hi = Math.min(A[o + 2], B[o + 2]), g1 = B[ax] - A[ax + 2], g2 = A[ax] - B[ax + 2], g = Math.max(g1, g2); if (hi - lo > 60 && g > -1 && g < 90) all.push({ax, lo, hi, from: g1 > g2 ? A[ax + 2] : B[ax + 2], to: g1 > g2 ? B[ax] : A[ax], i, j}); } } return all; }
  /** Every place the middle of something round of size r may be. */
  function room(ds, r) { const all = ds.map(d => { const q = rect(d); return [q[0] + r, q[1] + r, q[2] - r, q[3] - r]; }); for (const s of seams(ds)) if (s.hi - s.lo > 2 * r) all.push(s.ax === 0 ? [s.from - r - 1, s.lo + r, s.to + r + 1, s.hi - r] : [s.lo + r, s.from - r - 1, s.hi - r, s.to + r + 1]); return all; }
  /** Keeps [b] in the room, and turns it back where it hit. Gives how hard. */
  function hold(b, places, back) { let near = null, far = 1e18; for (const q of places) { const x = clamp(b.x, q[0], q[2]), y = clamp(b.y, q[1], q[3]), d = (x - b.x) ** 2 + (y - b.y) ** 2; if (d === 0) return 0; if (d < far) { far = d; near = [x, y]; } }
    if (!near) return 0; const d = Math.sqrt(far), nx = (near[0] - b.x) / d, ny = (near[1] - b.y) / d, v = b.vx * nx + b.vy * ny; b.x = near[0]; b.y = near[1]; if (v >= 0) return 0; b.vx -= (1 + back) * v * nx; b.vy -= (1 + back) * v * ny; return -v; }

  const MODES = ['space', 'pour', 'hockey', 'ripple', 'flies', 'band', 'heart', 'relay', 'stack', 'portal', 'grab'], ORBS = 11, DROPS = 110, WIN = 7, MALLET = 36, PUCK = 27;
  // Turning in space: [x, y, z, w]. And the way he flies through it, with a gate every so often.
  const qmul = (a, b) => [a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0], a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]];
  const qrot = (q, v) => { const r = qmul(qmul(q, [v[0], v[1], v[2], 0]), [-q[0], -q[1], -q[2], q[3]]); return [r[0], r[1], r[2]]; };
  const path = s => [26 * Math.sin(s * .21) + 9 * Math.sin(s * .53), 9 * Math.sin(s * .37) + 5 * Math.sin(s * .11), 26 * Math.cos(s * .21) + 9 * Math.cos(s * .47)], GATE = 1.7, gate = k => path(k * GATE);
  const PLANETS = [[0, 2, 0, 9], [52, -14, 26, 8], [-56, 16, 10, 11], [14, 30, -58, 7], [-20, -34, 48, 6]];
  const RAMP = 120, LIP = 90, floor = d => d.h * .66, lift = (d, x) => { const k = Math.max(0, (x - d.w + LIP) / LIP); return k * k * 46; };
  class World {
    constructor(w, h) { this.ds = [{id: 0, a: 0, x: 0, y: 0, w, h, seat: 0, lined: false}]; this.mode = 'space'; this.t = 0; this.touch = new Map(); this.said = []; this.g = 0; this.fall = [0, 1]; this.salt = 7; this.begin(); }
    rnd() { this.salt = (this.salt * 16807) % 2147483647; return this.salt / 2147483647; }
    dev(id) { return this.ds.find(d => d.id === id); }
    tell(e, x, y, p, more) { this.said.push({e, x: Math.round(x), y: Math.round(y), p: Math.round(p * 100) / 100, ...more}); }
    join(id, w, h) { let d = this.dev(id); if (!d) { const seat = [1, 2, 3].find(s => !this.ds.some(q => q.seat === s)); if (!seat) return; d = {id, a: 0, x: 0, y: 0, w, h, seat, lined: false}; guess(d, this.ds[0], seat); this.ds.push(d); this.over_(d); this.settle(); this.cross(d); if (this.mode === 'hockey' || this.mode === 'stack' || this.mode === 'relay') this.begin(); } }
    size(id, w, h) { const d = this.dev(id); if (!d || (Math.abs(d.w - w) < 1 && Math.abs(d.h - h) < 1)) return; const was = rect(d); d.w = w; d.h = h; if (id === 0) { for (const q of this.ds) if (q.id) { q.keep = null; guess(q, d, q.seat); this.over_(q); } } else { const n = rect(d); d.x += (was[0] + was[2] - n[0] - n[2]) / 2; const top = this.ds[0], near = Math.abs(was[3] - rect(top)[1]) < 90; d.y += near ? was[3] - n[3] : was[1] - n[1]; } this.settle(); }
    leave(id) { this.ds = this.ds.filter(d => d.id !== id); for (const k of [...this.touch.keys()]) if (k.startsWith(id + '/')) this.touch.delete(k); this.settle(); if (this.mode === 'hockey' || this.mode === 'stack' || this.mode === 'relay') this.begin(); }
    settle() { this.places = new Map(); this.g++; }
    room(r) { if (!this.places.has(r)) this.places.set(r, room(this.ds, r)); return this.places.get(r); }
    /** The light that runs from one screen to the other when they find each other. */
    cross(d) { const s = seams(this.ds).find(q => this.ds[q.i] === d || this.ds[q.j] === d); const q = rect(d); const x = s ? (s.ax ? (s.lo + s.hi) / 2 : (s.from + s.to) / 2) : (q[0] + q[2]) / 2, y = s ? (s.ax ? (s.from + s.to) / 2 : (s.lo + s.hi) / 2) : (q[1] + q[3]) / 2; this.tell('join', x, y, 1); }
    lines(from, o, to, i) { const a = this.dev(from), b = this.dev(to); if (!a || !b || a === b || this.mode === 'stack') return false; const moves = a.id === 0 ? b : b.id === 0 ? a : b.lined && !a.lined ? a : b; if (!line(a, o, b, i, moves)) return false; this.settle(); this.cross(moves); if (this.mode === 'hockey') this.begin(); return true; }

    pick(mode) { if (MODES.includes(mode)) { for (const d of this.ds) if (d.keep) { Object.assign(d, d.keep); d.keep = null; } this.mode = mode; for (const d of this.ds) this.over_(d); this.touch.clear(); this.begin(); } }
    begin() { const d = this.ds[0], q = rect(d); this.places = new Map(); this.b = []; this.g++; this.over = null; this.score = [0, 0]; this.wait = 0; const m = this.mode;
      this.waves = []; if (m === 'space' || m === 'ripple') { this.b.push({x: d.w / 2, y: d.h * .45, vx: 40, vy: -60, r: 40, c: 0}); for (let i = 0; i < ORBS; i++) this.b.push({x: q[0] + 40 + this.rnd() * (d.w - 80), y: q[1] + 40 + this.rnd() * (d.h - 80), vx: this.rnd() * 60 - 30, vy: this.rnd() * 60 - 30, r: 15 + this.rnd() * 17, c: 1 + i % 4}); }
      if (m === 'pour') for (let i = 0; i < DROPS; i++) this.b.push({x: 24 + (i % 10) * (d.w - 48) / 9, y: d.h - 24 - Math.floor(i / 10) * 24, vx: 0, vy: 0, r: 13, c: 1 + Math.floor(i / 10) % 4});
      if (m === 'hockey') { this.b.push({x: 0, y: 0, vx: 0, vy: 0, r: PUCK, c: 0}); for (const p of this.sides()) this.b.push({x: 0, y: 0, vx: 0, vy: 0, r: MALLET, c: p ? 2 : 1}); this.serve(1); }
      if (m === 'flies') for (const e of this.ds) this.flies(e);
      if (m === 'relay') this.start(); if (m === 'stack') this.hide(); if (m === 'portal') this.portal0(); if (m === 'grab') this.grab0();
      if (m === 'heart') this.hearts = this.hearts || [];
      if (m === 'band') this.from = this.t + 600; }
    flies(d) { const q = rect(d); for (let i = 0; i < 9; i++) this.b.push({x: q[0] + 26 + this.rnd() * (q[2] - q[0] - 52), y: q[1] + 60 + this.rnd() * (q[3] - q[1] - 120), vx: 0, vy: 0, r: 5, c: 4, f: this.rnd(), n: .52 + this.rnd() * .1, d: d.id}); this.calm = 0; }

    // ---- hockey: the two who came first play, each on their own phone. Their goals are at the ends away from each other. ----
    sides() { return this.ds.length > 1 ? [0, 1] : [0]; }
    goal(k) { const d = this.ds[k], q = rect(d), o = this.ds[1 - k]; if (!o) return {ax: 1, at: k ? q[1] : q[3], lo: q[0] + (q[2] - q[0]) * .17, hi: q[2] - (q[2] - q[0]) * .17, dir: k ? -1 : 1}; const p = rect(o), dx = (q[0] + q[2] - p[0] - p[2]) / 2, dy = (q[1] + q[3] - p[1] - p[3]) / 2, ax = Math.abs(dy) >= Math.abs(dx) ? 1 : 0, dir = (ax ? dy : dx) > 0 ? 1 : -1, lo = q[1 - ax], hi = q[3 - ax], w = hi - lo; return {ax, at: dir > 0 ? q[ax + 2] : q[ax], lo: lo + w * .17, hi: hi - w * .17, dir}; }
    serve(to) { const k = this.ds.length > 1 ? to : 0, q = rect(this.ds[k]), p = this.b[0]; p.x = (q[0] + q[2]) / 2; p.y = (q[1] + q[3]) / 2; p.vx = p.vy = 0; for (const s of this.sides()) { const g = this.goal(s), m = this.b[1 + s], mid = (g.lo + g.hi) / 2, at = g.at - g.dir * 90; if (!m) continue; m.x = m.tx = g.ax ? mid : at; m.y = m.ty = g.ax ? at : mid; m.vx = m.vy = 0; } this.wait = this.t + 700; this.g++; }
    hockey(dt) { const p = this.b[0]; for (const s of this.sides()) { const m = this.b[1 + s], d = this.ds[s]; if (!m) continue; let at = null; for (const [k, v] of this.touch) if (k.startsWith(d.id + '/')) at = v; const q = rect(d), x = at ? clamp(at.x, q[0] + MALLET, q[2] - MALLET) : m.x, y = at ? clamp(at.y, q[1] + MALLET, q[3] - MALLET) : m.y;
        let mx = (x - m.x) / dt, my = (y - m.y) / dt; const sp = hypot(mx, my), most = 3200; if (sp > most) { mx *= most / sp; my *= most / sp; } m.x += mx * dt; m.y += my * dt; m.vx = mx; m.vy = my;
        const dx = p.x - m.x, dy = p.y - m.y, l = hypot(dx, dy), r = MALLET + PUCK; if (l < r && !this.over) { const nx = l ? dx / l : 0, ny = l ? dy / l : -1; p.x = m.x + nx * r; p.y = m.y + ny * r; const v = (p.vx - m.vx) * nx + (p.vy - m.vy) * ny; if (v < 0) { p.vx -= 1.85 * v * nx; p.vy -= 1.85 * v * ny; if (-v > 60) this.tell('hit', p.x, p.y, Math.min(1, -v / 1800)); } } }
      if (this.over || this.t < this.wait) return; const sp = hypot(p.vx, p.vy), most = 1500; if (sp > most) { p.vx *= most / sp; p.vy *= most / sp; } const slow = Math.exp(-.28 * dt); p.vx *= slow; p.vy *= slow; p.x += p.vx * dt; p.y += p.vy * dt;
      for (const s of [0, 1]) { if (this.ds.length < 2 && s) continue; const g = this.goal(s), at = g.ax ? p.y : p.x, side = g.ax ? p.x : p.y; if (side > g.lo && side < g.hi && (at - g.at) * g.dir > -PUCK) { if ((at - g.at) * g.dir > PUCK) { this.score[1 - s]++; this.tell('goal', g.ax ? side : g.at, g.ax ? g.at : side, 1, {who: 1 - s}); if (this.score[1 - s] >= WIN) { this.over = {who: 1 - s, at: this.t}; this.tell('won', p.x, p.y, 1, {who: 1 - s}); p.vx = p.vy = 0; } else this.serve(s); } return; } }
      // Squeezed into a corner, he slips out; held there, he is put back in the middle.
      const k = this.ds.length > 1 && hypot(p.x - (rect(this.ds[1])[0] + rect(this.ds[1])[2]) / 2, p.y - (rect(this.ds[1])[1] + rect(this.ds[1])[3]) / 2) < hypot(p.x - this.ds[0].w / 2, p.y - this.ds[0].h / 2) ? 1 : 0, home = rect(this.ds[k]), cx = (home[0] + home[2]) / 2 - p.x, cy = (home[1] + home[3]) / 2 - p.y, far = hypot(cx, cy);
      this.stuck = far > 120 && hypot(p.x - (this.wasX || 0), p.y - (this.wasY || 0)) < 30 ? (this.stuck || 0) + dt : 0; if (!this.stuck) { this.wasX = p.x; this.wasY = p.y; } if (this.stuck > 4) { this.stuck = 0; return this.serve(k); } if (this.stuck > 1.5) { p.vx += cx / far * 900 * dt; p.vy += cy / far * 900 * dt; }
      const v = hold(p, this.room(PUCK), .92); if (v > 60) this.tell('wall', p.x, p.y, Math.min(1, v / 1500)); }

    // ---- things that float, and can be thrown ----
    space(dt) { const slow = Math.exp(-.25 * dt); for (const b of this.b) { b.held = null; } if (this.mode === 'space') for (const [, v] of this.touch) { let best = v.on; if (best == null) { let far = 1e9; this.b.forEach((b, i) => { const l = hypot(b.x - v.x, b.y - v.y) - b.r; if (l < far) { far = l; best = i; } }); v.on = far < 30 ? best : -1; best = v.on; } if (best >= 0) this.b[best].held = v; }
      for (let i = 0; i < this.b.length; i++) for (let j = i + 1; j < this.b.length; j++) { const a = this.b[i], b = this.b[j], dx = b.x - a.x, dy = b.y - a.y, l = hypot(dx, dy) || 1, r = (a.r + b.r) * .9; if (l < r) { const f = (r - l) * 26 * dt, m = a.r * a.r / (a.r * a.r + b.r * b.r); a.vx -= dx / l * f * (1 - m) * 2; a.vy -= dy / l * f * (1 - m) * 2; b.vx += dx / l * f * m * 2; b.vy += dy / l * f * m * 2; } else if (l < 260) { const f = 9 * dt * (1 - l / 260); a.vx += dx / l * f; a.vy += dy / l * f; b.vx -= dx / l * f; b.vy -= dy / l * f; } }
      for (const b of this.b) { if (b.held) { const k = Math.min(1, dt * 22), x = b.x, y = b.y; b.x += (b.held.x - b.x) * k; b.y += (b.held.y - b.y) * k; b.vx += ((b.x - x) / dt - b.vx) * .25; b.vy += ((b.y - y) / dt - b.vy) * .25; hold(b, this.room(b.r), 0); continue; }
        const sp = hypot(b.vx, b.vy); if (sp > 1600) { b.vx *= 1600 / sp; b.vy *= 1600 / sp; } if (sp > 45) { b.vx *= slow; b.vy *= slow; } b.x += b.vx * dt; b.y += b.vy * dt; const v = hold(b, this.room(b.r), .8); if (v > 160) this.tell('wall', b.x, b.y, Math.min(1, v / 1500)); } }
    pour(dt) { const H = 27, cell = new Map(), key = (x, y) => (x + 500) * 1009 + y; this.b.forEach((b, i) => { b.vx += this.fall[0] * 1500 * dt; b.vy += this.fall[1] * 1500 * dt; for (const [, v] of this.touch) { const dx = b.x - v.x, dy = b.y - v.y, l = hypot(dx, dy); if (l < 70 && l > 0) { b.vx += dx / l * (70 - l) * 90 * dt; b.vy += dy / l * (70 - l) * 90 * dt; } } b.cx = Math.floor(b.x / H); b.cy = Math.floor(b.y / H); const k = key(b.cx, b.cy); if (!cell.has(k)) cell.set(k, []); cell.get(k).push(i); });
      this.b.forEach((a, i) => { for (let u = -1; u < 2; u++) for (let w = -1; w < 2; w++) for (const j of cell.get(key(a.cx + u, a.cy + w)) || []) if (j > i) { const b = this.b[j], dx = b.x - a.x, dy = b.y - a.y, l = hypot(dx, dy); if (l < H && l > 0) { const s = (H - l) * .42 / l; a.x -= dx * s; a.y -= dy * s; b.x += dx * s; b.y += dy * s; const f = .09, vx = (b.vx - a.vx) * f, vy = (b.vy - a.vy) * f; a.vx += vx; a.vy += vy; b.vx -= vx; b.vy -= vy; const p = s * 4; a.vx -= dx * p; a.vy -= dy * p; b.vx += dx * p; b.vy += dy * p; } } });
      for (const b of this.b) { const sp = hypot(b.vx, b.vy); if (sp > 1100) { b.vx *= 1100 / sp; b.vy *= 1100 / sp; } b.vx *= 1 - .6 * dt; b.vy *= 1 - .6 * dt; b.x += b.vx * dt; b.y += b.vy * dt; hold(b, this.room(9), .18); } }
    /** They all blink a little faster or slower on their own. Whoever sees others blink hurries or waits a little, and slowly everyone agrees. */
    fly(dt) { for (const d of this.ds) if (!this.b.some(b => b.d === d.id)) this.flies(d); this.b = this.b.filter(b => this.dev(b.d)); this.calm = Math.min(1, this.calm + dt / 26); let c = 0, s = 0; for (const b of this.b) { c += Math.cos(b.f * TURN); s += Math.sin(b.f * TURN); } const n = this.b.length || 1, r = hypot(c, s) / n, at = Math.atan2(s, c); this.agree = r; let lit = null, many = 0;
      for (const b of this.b) { b.f += (b.n + this.calm * .34 * r * Math.sin(at - b.f * TURN) + this.calm * .05) * dt; if (b.f >= 1) { b.f -= 1; many++; lit = b; } const w = this.t / 1000 + b.n * 90; b.vx = Math.sin(w * .7) * 12; b.vy = Math.cos(w * .9) * 12; for (const [, v] of this.touch) { const dx = b.x - v.x, dy = b.y - v.y, l = hypot(dx, dy); if (l < 120 && l > 0) { b.vx += dx / l * (120 - l) * 5; b.vy += dy / l * (120 - l) * 5; b.f = (b.f + this.rnd() * dt * 3) % 1; this.calm = Math.min(this.calm, .25); } } b.x += b.vx * dt; b.y += b.vy * dt; hold(b, this.room(8), 0); }
      if (lit) this.tell('blink', lit.x, lit.y, many / n); }

    // ---- relay: he rides over every screen in turn. Whoever's screen he is on taps: over what lies there, and off the ramp to the next one. ----
    order() { return [...this.ds].sort((a, b) => a.seat - b.seat); }
    start() { this.ride = {i: 0, x: 26, y: 0, vy: 0, go: false, fly: null, hops: 0, lives: 3}; this.wait = this.t + 1200; this.course = {}; for (const d of this.ds) this.course[d.id] = []; this.b = [{x: 0, y: 0, vx: 0, vy: 0, r: 30, c: 0}, {x: 100, y: 0, vx: 0, vy: 0, r: 0, c: 0}]; this.place(); }
    place() { const r = this.ride, d = this.order()[r.i], p = out(d, r.x, floor(d) - 38 - r.y - lift(d, r.x)), k = Math.max(0, (r.x - d.w + LIP) / LIP), g = d.a * TURN / 4 - k * .8; Object.assign(this.b[0], {x: p[0], y: p[1]}); Object.assign(this.b[1], {x: 100 * Math.cos(g), y: 100 * Math.sin(g)}); }
    relay(dt) { const r = this.ride, o = this.order(), d = o[r.i]; if (this.over || !d) return; if (this.t < this.wait) return this.place(); const v = Math.min(390, 215 + r.hops * 7);
      if (r.fly) { const f = r.fly; f.k += dt / f.s; if (f.k >= 1) { const next = o[(r.i + 1) % o.length]; this.course[next.id] = r.hops > 0 && this.rnd() < .75 ? [Math.round(next.w * (.37 + this.rnd() * .13))] : []; r.i = (r.i + 1) % o.length; r.fly = null; r.x = 26; r.y = r.vy = 0; r.go = false; r.hops++; this.best = Math.max(this.best || 0, r.hops); this.g++; this.place(); this.tell('land', this.b[0].x, this.b[0].y, f.nice ? 1 : .5, {who: this.order()[r.i].id}); return; }
        const k = f.k, u = 1 - k, z = [0, 1].map(j => u * u * u * f.p[0][j] + 3 * u * u * k * f.p[1][j] + 3 * u * k * k * f.p[2][j] + k * k * k * f.p[3][j]), g = f.g0 + (f.g1 - f.g0) * k; Object.assign(this.b[0], {x: z[0], y: z[1]}); Object.assign(this.b[1], {x: 100 * Math.cos(g), y: 100 * Math.sin(g)}); return; }
      r.x += v * dt; r.vy -= 1900 * dt; r.y += r.vy * dt; if (r.y <= 0) { r.y = 0; r.vy = 0; } this.place();
      for (const at of this.course[d.id] || []) if (Math.abs(r.x - at) < 24 && r.y < 24) { this.course[d.id] = []; return this.fell(d); }
      if (r.x >= d.w - 12) { if (!r.go) return this.fell(d); const n = o[(r.i + 1) % o.length], a = rot(d.a, 170, -190), b = rot(n.a, -60, -210), p0 = [this.b[0].x, this.b[0].y], p3 = out(n, 26, floor(n) - 38), g0 = Math.atan2(this.b[1].y, this.b[1].x), turn = Math.atan2(Math.sin(n.a * TURN / 4 - g0), Math.cos(n.a * TURN / 4 - g0)); r.fly = {k: 0, s: clamp(hypot(p3[0] - p0[0], p3[1] - p0[1]) / 700, .75, 1.3), p: [p0, [p0[0] + a[0], p0[1] + a[1]], [p3[0] + b[0], p3[1] + b[1]], p3], g0, g1: g0 + turn + (r.nice ? TURN : 0), nice: r.nice}; this.tell('off', p0[0], p0[1], r.nice ? 1 : .5, {who: d.id}); } }
    fell(d) { const r = this.ride; this.tell('crash', this.b[0].x, this.b[0].y, 1, {who: d.id}); r.lives--; r.x = 26; r.y = r.vy = 0; r.go = false; this.wait = this.t + 1100; this.g++; if (r.lives <= 0) { this.over = {who: -1, at: this.t}; this.tell('end', d.x, d.y, 1); } }
    hop(id) { const r = this.ride, d = this.order()[r.i]; if (this.over) { if (this.t - this.over.at > 1200) this.begin(); return; } if (!d || d.id !== id || r.fly || this.t < this.wait) return; if (r.x > d.w - RAMP) { if (!r.go) { r.go = true; r.nice = r.x > d.w - 48; this.tell('go', this.b[0].x, this.b[0].y, r.nice ? 1 : .5); } } else if (r.y === 0) { r.vy = 600; this.tell('jump', this.b[0].x, this.b[0].y, .4); } }

    // ---- stack: a phone laid on the first one sees through it. A finger on the lower phone, beside the upper, slides along and says where it is. ----
    over_(d) { if (this.mode !== 'stack' || !d.id || d.keep) return; d.keep = {a: d.a, x: d.x, y: d.y}; const f = this.ds[0]; d.a = 0; d.x = (f.w - d.w) / 2; d.y = f.h * .42; }
    hide() { const f = this.ds[0]; this.found = []; this.b = [{x: f.w / 2, y: f.h * .25, vx: 30, vy: 24, r: 40, c: 0}]; for (let i = 0; i < 7; i++) this.b.push({x: 30 + this.rnd() * (f.w - 60), y: 70 + this.rnd() * (f.h - 140), vx: 0, vy: 0, r: 17, c: 1 + i % 5, n: this.rnd() * 60}); this.kin = this.b.length; for (const d of this.ds) if (d.id) this.b.push({x: d.x, y: d.y, vx: 0, vy: 0, r: 0, c: 0, lens: d.id}); this.since = this.t; }
    stack(dt) { const f = this.ds[0], q = [[40, 40, f.w - 40, f.h - 40]]; this.b.forEach((b, i) => { if (b.lens) { const d = this.dev(b.lens); if (d) { b.x = d.x; b.y = d.y; } return; } if (i) { const w = this.t / 1000 + b.n; b.vx = Math.sin(w * .9) * 26 + Math.sin(w * .37) * 22; b.vy = Math.cos(w * .7) * 26 + Math.cos(w * .31) * 22; } b.x += b.vx * dt; b.y += b.vy * dt; hold(b, q, 1); }); }
    slide(dx, dy) { const f = this.ds[0]; for (const d of this.ds) if (d.id) { d.x = clamp(d.x + dx, -d.w / 2, f.w - d.w / 2); d.y = clamp(d.y + dy, -d.h / 2, f.h - d.h / 2); } }
    seize(x, y) { if (this.over) { if (this.t - this.over.at > 1200) this.begin(); return; } let best = -1, far = 44; for (let i = 1; i < this.kin; i++) if (!this.found.includes(i)) { const l = hypot(this.b[i].x - x, this.b[i].y - y); if (l < far) { far = l; best = i; } } if (best < 0) return; this.found.push(best); this.g++; this.tell('found', this.b[best].x, this.b[best].y, this.found.length / (this.kin - 1)); if (this.found.length === this.kin - 1) { this.over = {who: -1, at: this.t, secs: Math.round((this.t - this.since) / 1000)}; this.tell('all', x, y, 1, {secs: this.over.secs}); } }

    // ---- portal: every screen is a window into the same space, and they fly through it together ----
    portal0() { this.at = [...path(-2.2)]; this.yaw = 0; this.pitch = 0; this.first = null; this.held = [0, 0, 0, 1]; this.gate = 0; this.ahead = .6; this.go = 3; const to = gate(0), d = to.map((v, i) => v - this.at[i]); this.yaw = Math.atan2(d[0], d[2]); this.pitch = -Math.atan2(d[1], hypot(d[0], d[2])); this.b = []; for (let i = 0; i < 5; i++) this.b.push({x: 0, y: 0, vx: 0, vy: 0, r: 0, c: 0}); this.see(); }
    /** How the first phone is held, against how it was held at the start. */
    turn(q) { if (this.mode !== 'portal') return; const n = hypot(...q); if (!(n > .5 && n < 1.5)) return; const c = qmul(q.map(v => v / n), [1, 0, 0, 0]); if (!this.first) this.first = [-c[0], -c[1], -c[2], c[3]]; this.held = qmul(this.first, c); }
    aim() { const y = [0, Math.sin(this.yaw / 2), 0, Math.cos(this.yaw / 2)], p = [Math.sin(this.pitch / 2), 0, 0, Math.cos(this.pitch / 2)]; return qmul(qmul(y, p), this.held); }
    see() { let q = this.aim(); if (this.was && q.reduce((s, v, i) => s + v * this.was[i], 0) < 0) q = q.map(v => -v); this.was = q; const a = this.at, v = [a[0] * 100, a[1] * 100, a[2] * 100, this.go * 10, q[0] * 1000, q[1] * 1000, q[2] * 1000, q[3] * 1000, this.ahead * 100, 0]; this.b.forEach((b, i) => { b.x = v[i * 2]; b.y = v[i * 2 + 1]; }); }
    portal(dt) { this.go += ((this.touch.size ? 12 : 4) - this.go) * (1 - Math.exp(-dt * 2.5)); const f = qrot(this.aim(), [0, 0, 1]), to = gate(this.gate).map((v, i) => v - this.at[i]), l = hypot(...to) || 1, v = f.map((x, i) => x * .8 + to[i] / l * .2 * Math.max(0, f[0] * to[0] / l + f[1] * to[1] / l + f[2] * to[2] / l)); this.at = this.at.map((x, i) => x + v[i] * this.go * dt);
      for (const p of PLANETS) { const d = this.at.map((x, i) => x - p[i]), r = hypot(...d), m = p[3] + 1.2; if (r < m) this.at = p.slice(0, 3).map((x, i) => x + d[i] / (r || 1) * m); } const r = hypot(...this.at); if (r > 90) this.at = this.at.map(x => x * 90 / r);
      this.ahead += ((this.gate + .55) * GATE - this.ahead) * (1 - Math.exp(-dt * 1.6)); if (l < 3.4) { this.gate++; this.g++; const q = this.middle(); this.tell('gate', q[0], q[1], 1); } this.see(); }
    middle() { const r = this.ds.map(rect); return [(Math.min(...r.map(q => q[0])) + Math.max(...r.map(q => q[2]))) / 2, (Math.min(...r.map(q => q[1])) + Math.max(...r.map(q => q[3]))) / 2]; }

    // ---- grab: a fist takes what is on the screen, an open hand lets go of it on the next one ----
    grab0() { this.thing = {i: 0, held: false, n: this.thing ? this.thing.n : 0, asp: this.thing ? this.thing.asp : 1}; this.fist = null; const d = this.ds[0]; this.b = [{x: d.w / 2, y: d.h * .45, vx: 0, vy: 0, r: 60, c: 0}, {x: this.fit(d), y: 0, vx: 0, vy: 0, r: 0, c: 0}]; }
    fit(d) { const side = d.a % 2 === 1; return this.thing.n ? Math.min(d.w * .88, d.h * .72 * this.thing.asp) : Math.min(d.w, d.h) * .42; }
    photo(n, asp) { if (this.mode !== 'grab') this.pick('grab'); this.thing.n = n; this.thing.asp = clamp(asp, .3, 3.5); this.g++; }
    /** What the camera sees of the hand: 'fist', 'open' or 'none', and where on the first screen (0 to 1). */
    hand(k, x, y) { if (this.mode !== 'grab') return; const d = this.ds[0], was = this.fist; if (k === 'none') { if (was) was.gone = was.gone || this.t; return; } this.fist = {k, x: clamp(x, 0, 1) * d.w, y: clamp(y, 0, 1) * d.h, at: this.t}; const last = was && this.t - was.at < 1500 ? was.k : this.thing.held ? 'fist' : null; if (k === last) return; if (k === 'fist' && last === 'open' && !this.thing.held) this.take(); if (k === 'open' && this.thing.held) this.drop(); }
    take() { this.thing.held = true; this.thing.since = this.t; this.g++; this.tell('take', this.b[0].x, this.b[0].y, 1); }
    drop(back) { const o = this.order(), t = this.thing; t.held = false; if (!back) t.i = (t.i + 1) % o.length; const p = this.rest(o[t.i % o.length]); this.g++; this.tell('drop', p[0], p[1], 1, {who: o[t.i % o.length].id}); }
    rest(d) { return out(d, d.w / 2, d.h * .46); }
    grab(dt) { const t = this.thing, o = this.order(), d = o[t.i % o.length], b = this.b[0], s = this.b[1]; if (t.held && this.t - t.since > 7000 && (!this.fist || this.t - this.fist.at > 2500)) this.drop(true); const to = t.held && this.fist ? [this.fist.x, this.fist.y] : this.rest(d), w = t.held ? 84 : this.fit(d), k = 1 - Math.exp(-dt * (t.held ? 14 : 7)); b.x += (to[0] - b.x) * k; b.y += (to[1] - b.y) * k; s.x += (w - s.x) * k; if (this.fist && this.t - this.fist.at > 900) this.fist = null; }

    /** A heart on screen [id] beats this often a minute: felt by a watch, or tapped by a finger. Only how fast is known, not the very moment. */
    pulse(id, bpm, how) { if (!(bpm >= 25 && bpm <= 240)) return; this.hearts = this.hearts || []; let h = this.hearts.find(q => q.d === id); if (!h) this.hearts.push(h = {d: id, p: 0}); if (how === 'tap' && h.how === 'watch' && this.t - h.at < 12000) return; h.bpm = bpm; h.how = how; h.at = this.t; this.g++; }
    beat(dt) { this.hearts = (this.hearts || []).filter(h => this.dev(h.d) && (h.how !== 'watch' || this.t - h.at < 20000)); for (const h of this.hearts) { h.p += h.bpm / 60 * dt; if (h.p >= 1) { h.p -= 1; const q = rect(this.dev(h.d)); this.tell('beat', (q[0] + q[2]) / 2, (q[1] + q[3]) / 2, .6, {who: h.d}); } } }
    tapped(id) { this.taps = this.taps || {}; const l = this.taps[id] = (this.taps[id] || []).filter(t => this.t - t < 2600); l.push(this.t); while (l.length > 5) l.shift(); if (l.length > 2) this.pulse(id, Math.round(60000 * (l.length - 1) / (l[l.length - 1] - l[0])), 'tap'); }
    /** A finger on screen [id]: k is down, move or up, at its own point p. */
    finger(id, i, k, px, py) { const d = this.dev(id); if (!d) return; const q = id + '/' + i; if (k === 'up') { const v = this.touch.get(q); this.touch.delete(q); if (v && this.mode === 'grab') { const l = hypot(v.x - v.x0, v.y - v.y0); if (l > 70 && !this.thing.held) { this.tell('take', this.b[0].x, this.b[0].y, 1); this.drop(); } } return; } const p = out(d, clamp(px, 0, d.w), clamp(py, 0, d.h)), was = this.touch.get(q); if (was) { if (this.mode === 'stack' && id === 0) this.slide(p[0] - was.x, p[1] - was.y); if (this.mode === 'portal') { this.yaw -= (p[0] - was.x) * .0032; this.pitch = clamp(this.pitch + (p[1] - was.y) * .0032, -1.3, 1.3); } was.x = p[0]; was.y = p[1]; } else if (k === 'down') { this.touch.set(q, {x: p[0], y: p[1], x0: p[0], y0: p[1], on: null}); if (this.mode === 'relay') this.hop(id); if (this.mode === 'stack' && (id || this.ds.length === 1 || this.over)) this.seize(p[0], p[1]); if (this.mode === 'ripple') this.thump(p[0], p[1], .7); if (this.mode === 'heart') this.tapped(id); if (this.mode === 'band') this.tell('swap', p[0], p[1], .5, {who: id}); if (this.mode === 'hockey' && this.over && this.t - this.over.at > 1200) this.begin(); } }
    thump(x, y, p) { this.waves.push({x, y, p, r: 0}); if (this.waves.length > 6) this.waves.shift(); this.tell('ripple', x, y, p); }
    /** The wave rolls over the table, and whatever it reaches is thrown on. */
    roll(dt) { for (const w of this.waves) { const was = w.r; w.r += 820 * dt; for (const b of this.b) { const dx = b.x - w.x, dy = b.y - w.y, l = hypot(dx, dy); if (l >= was && l < w.r) { const f = 900 * w.p * Math.exp(-w.r / 900) / Math.sqrt(b.r / 24); b.vx += dx / (l || 1) * f; b.vy += dy / (l || 1) * f; } } } this.waves = this.waves.filter(w => w.r < 2600); }
    /** On by [ms]; small steps, so nothing fast gets through a wall. */
    step(ms) { if (!(ms > 0)) return; ms = Math.min(ms, 100); const n = Math.max(1, Math.ceil(ms / 6)); for (let i = 0; i < n; i++) { this.t += ms / n; const dt = ms / n / 1000; if (this.mode === 'space') this.space(dt); else if (this.mode === 'ripple') { this.roll(dt); this.space(dt); } else if (this.mode === 'pour') this.pour(dt); else if (this.mode === 'hockey') this.hockey(dt); else if (this.mode === 'flies') this.fly(dt); else if (this.mode === 'heart') this.beat(dt); else if (this.mode === 'relay') this.relay(dt); else if (this.mode === 'stack') this.stack(dt); else if (this.mode === 'portal') this.portal(dt); else if (this.mode === 'grab') this.grab(dt); } }
    /** Everything another screen needs for this moment. */
    now() { const s = {k: 's', t: Math.round(this.t), g: this.g, b: []}; for (const b of this.b) s.b.push(Math.round(b.x * 10) / 10, Math.round(b.y * 10) / 10); if (this.mode === 'flies') s.f = this.b.map(b => Math.round(b.f * 100) / 100); if (this.mode === 'grab' && this.fist) s.h = [Math.round(this.fist.x), Math.round(this.fist.y), this.fist.k === 'fist' ? 1 : 0]; return s; }
    /** And what changes only now and then. */
    all() { return {k: 'w', mode: this.mode, ds: this.ds.map(({id, a, x, y, w, h, seat, lined}) => ({id, a, x, y, w, h, seat, lined})), g: this.g, r: this.b.map(b => Math.round(b.r)), c: this.b.map(b => b.c), score: this.score, over: this.over, from: this.from || 0, hearts: (this.hearts || []).map(({d, bpm, how}) => ({d, bpm, how})), ...(this.mode === 'relay' ? {course: this.course, lives: this.ride.lives, hops: this.ride.hops, best: this.best || 0} : this.mode === 'stack' ? {found: this.found, kin: this.kin, lens: this.b.map(b => b.lens || 0)} : this.mode === 'portal' ? {gate: this.gate} : this.mode === 'grab' ? {thing: {n: this.thing.n, asp: this.thing.asp, held: this.thing.held, at: this.order()[this.thing.i % this.ds.length].id}} : {})}; }
  }

  /** Where things were at time [t], from the pictures that came in; a little ahead when none has come yet. Both screens ask for the same moment, so nothing breaks at the seam. */
  class Past { constructor() { this.s = []; } add(s) { const l = this.s[this.s.length - 1]; if (l && s.t < l.t) return; this.s.push(s); if (this.s.length > 40) this.s.shift(); }
    at(t) { const a = this.s; if (!a.length) return null; let i = a.length - 1; while (i > 0 && a[i].t > t) i--; const p = a[i], q = a[i + 1]; if (t <= p.t) return p.b; if (q) { if (q.g !== p.g || q.b.length !== p.b.length) return p.b; const k = (t - p.t) / (q.t - p.t || 1); return p.b.map((v, j) => v + (q.b[j] - v) * k); } const o = a[i - 1]; if (!o || o.g !== p.g || o.b.length !== p.b.length || p.t === o.t) return p.b; const k = Math.min(60, t - p.t) / (p.t - o.t); return p.b.map((v, j) => v + (v - o.b[j]) * k); }
    last() { return this.s[this.s.length - 1]; } }
  /** Another phone's clock, from questions and answers: the quickest answer knows best. */
  class Clock { constructor() { this.l = []; this.off = 0; } heard(sent, theirs, now) { this.l.push([now - sent, theirs - (sent + now) / 2]); if (this.l.length > 24) this.l.shift(); this.off = this.l.slice().sort((a, b) => a[0] - b[0])[0][1]; this.trip = this.l.slice().sort((a, b) => a[0] - b[0])[0][0]; } get ready() { return this.l.length > 2; } }
  return {qmul, qrot, path, gate, GATE, PLANETS, RAMP, LIP, floor, lift, TURN, rot, out, into, rect, guess, edge, line, seams, room, hold, World, Past, Clock, MODES, WIN, clamp};
})();
if (typeof module !== 'undefined') module.exports = Core;

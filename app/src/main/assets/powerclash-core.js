// Power Clash's rules: two original fighters in the air above a wasteland. No screen in here, so node can play it.
(function (root) {
  'use strict';
  var W = 160, GROUND = 100, CEIL = 4, DT = 1 / 60;
  var FIGHTERS = [
    { name: 'Kaida', hair: '#ff6a2b', suit: '#2b3a8f', trim: '#ffd23f', ki: '#ff9a3d', form: '#ffe45c' },
    { name: 'Noor', hair: '#1d1f3a', suit: '#0f8f8a', trim: '#e8fbff', ki: '#4fe3ff', form: '#c9f7ff' },
    { name: 'Bram', hair: '#2f8f3c', suit: '#6b2d2d', trim: '#c8ff70', ki: '#8dff5a', form: '#eaffa0' },
    { name: 'Vee', hair: '#b65cff', suit: '#2a2140', trim: '#ff7ad9', ki: '#d58bff', form: '#ff9df0' }
  ];
  var COST = { blast: 9, beam: 40, dash: 8 };

  function fighter(who, x, dir) {
    return { who: who, x: x, y: 60, vx: 0, vy: 0, dir: dir, hp: 160, ki: 50, meter: 0, form: 0, combo: 0, comboT: 0,
      act: 'idle', t: 0, cool: 0, stun: 0, safe: 0, aim: 0, wins: 0 };
  }
  function match(a, b) {
    var m = { f: [fighter(a || 0, 45, 1), fighter(b == null ? 1 : b, 115, -1)], shots: [], clash: null, events: [], t: 0, round: 1, over: null, pause: 1.6 };
    m.events.push({ k: 'round', n: 1 });
    return m;
  }
  function clamp(v, a, b) { return v < a ? a : v > b ? b : v; }
  function power(f) { return f.form > 0 ? 1.4 : 1; }
  function emit(m, e) { m.events.push(e); }

  function hurt(m, from, to, dmg, kx, ky, stun) {
    if (to.safe > 0 || m.over != null) return false;
    var d = dmg * power(from);
    to.hp = Math.max(0, to.hp - d);
    to.meter = Math.min(100, to.meter + d * 1.1); from.meter = Math.min(100, from.meter + d * 0.8);
    to.vx += kx; to.vy += ky;
    if (stun) { to.stun = Math.max(to.stun, stun); if (to.act !== 'clash') { to.act = 'hurt'; to.t = 0; } }
    emit(m, { k: 'hit', x: to.x, y: to.y, d: d, big: d >= 10 });
    return true;
  }

  // The nearest point of a beam to somebody: how far they are from it.
  function offBeam(f, o) {
    var dx = Math.cos(f.aim), dy = Math.sin(f.aim), px = o.x - f.x, py = o.y - f.y, along = px * dx + py * dy;
    return along < 0 ? 999 : Math.abs(px * dy - py * dx);
  }

  function act(m, i, input) {
    var f = m.f[i], o = m.f[1 - i];
    if (f.stun > 0 || f.act === 'clash') return;
    if (f.act === 'windup' || f.act === 'beam' || f.act === 'morph') return;
    var mx = clamp(input.mx || 0, -1, 1), my = clamp(input.my || 0, -1, 1), len = Math.hypot(mx, my);
    if (len > 1) { mx /= len; my /= len; }
    if (f.act !== 'charge') f.dir = o.x >= f.x ? 1 : -1;
    if (input.form && f.meter >= 100 && f.form <= 0) { f.act = 'morph'; f.t = 0; f.safe = 1.1; f.vx = f.vy = 0; emit(m, { k: 'morph', i: i, x: f.x, y: f.y }); return; }
    if (input.dash && f.ki >= COST.dash && f.cool <= 0.1) {
      f.ki -= COST.dash; var ax = len > 0.2 ? mx : f.dir, ay = len > 0.2 ? my : 0;
      f.vx = ax * 150; f.vy = ay * 150; f.safe = 0.22; f.cool = 0.3; f.act = 'dash'; f.t = 0; emit(m, { k: 'dash', x: f.x, y: f.y }); return;
    }
    if (input.strike && f.cool <= 0) {
      f.combo = f.comboT > 0 ? f.combo % 3 + 1 : 1; f.comboT = 0.7; f.act = 'strike'; f.t = 0;
      f.cool = f.combo === 3 ? 0.45 : 0.18;
      var dx = o.x - f.x, dy = o.y - f.y, dist = Math.hypot(dx, dy) || 1;
      if (dist < 24) { f.vx = dx / dist * 70; f.vy = dy / dist * 70; }   // lunge into them
      if (dist < 11) {
        var last = f.combo === 3;
        hurt(m, f, o, last ? 9 : 3.5, last ? f.dir * 150 : f.dir * 18, last ? 55 : -6, last ? 0.55 : 0.2);
      } else emit(m, { k: 'swing' });
      return;
    }
    if (input.blast && f.cool <= 0 && f.ki >= COST.blast) {
      f.ki -= COST.blast; f.cool = 0.2; f.act = 'blast'; f.t = 0;
      var a = Math.atan2(o.y - f.y, o.x - f.x) + (Math.random() - 0.5) * 0.12;
      m.shots.push({ i: i, x: f.x + Math.cos(a) * 5, y: f.y + Math.sin(a) * 5, vx: Math.cos(a) * 105, vy: Math.sin(a) * 105, life: 2 });
      emit(m, { k: 'blast', i: i }); return;
    }
    if (input.beam && f.ki >= COST.beam) { f.ki -= COST.beam; f.act = 'windup'; f.t = 0; f.aim = Math.atan2(o.y - f.y, o.x - f.x); f.vx *= 0.2; f.vy *= 0.2; emit(m, { k: 'windup', i: i }); return; }
    if (input.charge) { if (f.act !== 'charge') { f.act = 'charge'; f.t = 0; emit(m, { k: 'charge', i: i }); } return; }
    if (f.act === 'charge') f.act = 'idle';
    var speed = f.form > 0 ? 78 : 60, k = Math.min(1, DT * 9);
    if (len > 0.15) { f.vx += (mx * speed - f.vx) * k; f.vy += (my * speed - f.vy) * k; }
  }

  function startClash(m) {
    m.clash = { p: 0, t: 0 };
    m.f.forEach(function (f) { f.act = 'clash'; f.t = 0; f.vx = f.vy = 0; f.safe = 0; });
    var a = m.f[0], b = m.f[1]; a.aim = Math.atan2(b.y - a.y, b.x - a.x); b.aim = a.aim + Math.PI;
    emit(m, { k: 'clash' });
  }
  /** One push in a beam struggle. p > 0 means the first fighter is winning. */
  function mash(m, i) { if (m.clash) m.clash.p += (i === 0 ? 1 : -1) * 0.05 * power(m.f[i]); }

  function endClash(m) {
    var win = m.clash.p > 0 ? 0 : m.clash.p < 0 ? 1 : (Math.random() < 0.5 ? 0 : 1), w = m.f[win], l = m.f[1 - win];
    m.clash = null;
    w.act = 'idle'; l.act = 'idle';
    hurt(m, w, l, 30, w.dir * 170, 40, 1.1);
    emit(m, { k: 'burst', x: l.x, y: l.y, i: win });
  }

  function endRound(m, winner) {
    m.f[winner].wins++; emit(m, { k: 'ko', i: winner });
    if (m.f[winner].wins >= 2) { m.over = winner; m.clash = null; m.shots = []; return; }
    m.round++; m.shots = []; m.clash = null; m.pause = 2.4;
    m.f.forEach(function (f, i) { var wins = f.wins, meter = f.meter; Object.assign(f, fighter(f.who, i ? 115 : 45, i ? -1 : 1)); f.wins = wins; f.meter = meter; });
    emit(m, { k: 'round', n: m.round });
  }

  function step(m, inputs) {
    if (m.over != null) return;
    m.t += DT;
    m.tick = (m.tick || 0) + 1; var first = m.tick % 2;   // take turns going first, so neither side wins every tie
    if (m.pause > 0) { m.pause -= DT; if (m.pause <= 0) emit(m, { k: 'go' }); return; }
    if (m.clash) {
      for (var j = 0; j < 2; j++) if (inputs[j] && (inputs[j].strike || inputs[j].beam || inputs[j].blast)) mash(m, j);
      m.clash.t += DT;
      if (Math.abs(m.clash.p) >= 1 || m.clash.t > 5) endClash(m);
    }
    act(m, first, inputs[first] || {}); act(m, 1 - first, inputs[1 - first] || {});
    for (var i = 0; i < 2; i++) {
      var f = m.f[i], o = m.f[1 - i];
      f.t += DT; if (f.cool > 0) f.cool -= DT; if (f.safe > 0) f.safe -= DT; if (f.comboT > 0) f.comboT -= DT;
      if (f.form > 0) { f.form -= DT; f.ki = Math.min(100, f.ki + 9 * DT); if (f.form <= 0) emit(m, { k: 'calm', i: i }); }
      if (f.stun > 0) { f.stun -= DT; if (f.stun <= 0 && f.act === 'hurt') f.act = 'idle'; }
      if (f.act === 'charge') { f.ki = Math.min(100, f.ki + 38 * DT); f.vx *= 0.85; f.vy *= 0.85; } else f.ki = Math.min(100, f.ki + 3 * DT);
      if ((f.act === 'strike' || f.act === 'blast' || f.act === 'dash') && f.t > 0.22) f.act = 'idle';
      if (f.act === 'morph' && f.t > 1) { f.act = 'idle'; f.form = 12; f.meter = 0; f.ki = 100; if (Math.hypot(o.x - f.x, o.y - f.y) < 30) hurt(m, f, o, 4, (o.x > f.x ? 1 : -1) * 120, -20, 0.35); }
      if (f.act === 'windup' && f.t > 0.65) { f.act = 'beam'; f.t = 0; emit(m, { k: 'beam', i: i }); if (o.act === 'beam' || o.act === 'windup') startClash(m); }
      else if (f.act === 'beam') {
        if (offBeam(f, o) < 7) hurt(m, f, o, 24 * DT, Math.cos(f.aim) * 3, Math.sin(f.aim) * 3, 0.12);
        if (f.t > 1) f.act = 'idle';
      }
      if (f.act === 'clash' || f.act === 'beam' || f.act === 'windup' || f.act === 'morph') continue;
      var launched = f.act === 'hurt';
      f.x += f.vx * DT; f.y += f.vy * DT;
      var drag = Math.exp(-(launched ? 1.6 : 4.5) * DT); f.vx *= drag; f.vy *= drag;
      if (f.x < 4 || f.x > W - 4) { f.x = clamp(f.x, 4, W - 4); if (Math.abs(f.vx) > 70) emit(m, { k: 'wall', x: f.x, y: f.y }); f.vx *= -0.35; }
      if (f.y > GROUND - 5) {
        var speed = Math.hypot(f.vx, f.vy); f.y = GROUND - 5;
        if (launched && speed > 55) { f.hp = Math.max(0, f.hp - 4); emit(m, { k: 'crater', x: f.x, r: 7 + speed / 25 }); f.vy = -30; f.vx *= 0.3; } else f.vy = Math.min(0, f.vy);
      }
      if (f.y < CEIL + 5) { f.y = CEIL + 5; f.vy = Math.max(0, f.vy); }
    }
    m.shots = m.shots.filter(function (s) {
      var o = m.f[1 - s.i];
      s.x += s.vx * DT; s.y += s.vy * DT; s.life -= DT;
      if (o.act !== 'clash' && o.safe <= 0 && Math.hypot(o.x - s.x, o.y - s.y) < 5.5) { hurt(m, m.f[s.i], o, 4.5, s.vx * 0.12, s.vy * 0.12, 0.14); emit(m, { k: 'pop', x: s.x, y: s.y, i: s.i }); return false; }
      if (s.y >= GROUND) { emit(m, { k: 'crater', x: s.x, r: 4 }); return false; }
      return s.life > 0 && s.x > 0 && s.x < W && s.y > 0;
    });
    var a = m.f[0], b = m.f[1];
    if (a.hp <= 0 || b.hp <= 0) endRound(m, a.hp > b.hp ? 0 : a.hp < b.hp ? 1 : first);
  }

  var LEVELS = { easy: { think: 0.38, mash: 4, guard: 0.15 }, normal: { think: 0.24, mash: 6.5, guard: 0.4 }, hard: { think: 0.13, mash: 9, guard: 0.75 } };
  /** What the computer presses this instant. It remembers only what it is doing, in `mem`. */
  function think(m, i, level, mem) {
    var L = LEVELS[level] || LEVELS.normal, f = m.f[i], o = m.f[1 - i], out = { mx: mem.mx || 0, my: mem.my || 0, charge: mem.charge || false };
    if (m.clash) { mem.push = (mem.push || 0) + L.mash * DT; if (mem.push >= 1) { mem.push -= 1; out.strike = true; } return out; }
    mem.wait = (mem.wait || 0) - DT;
    if (mem.wait > 0) return out;
    mem.wait = L.think * (0.6 + Math.random() * 0.8);
    var dx = o.x - f.x, dy = o.y - f.y, d = Math.hypot(dx, dy) || 1, r = Math.random();
    mem.mx = 0; mem.my = 0; mem.charge = false;
    if (f.meter >= 100 && f.form <= 0) { out.form = true; return out; }
    if ((o.act === 'windup' || o.act === 'beam') && r < L.guard) {
      if (f.ki >= COST.beam && o.act === 'windup') { out.beam = true; return out; }
      if (f.ki >= COST.dash) { mem.my = f.y > 50 ? -1 : 1; out.my = mem.my; out.mx = 0; out.dash = true; return out; }
    }
    if (d < 13) { if (r < 0.75) { out.strike = true; mem.wait = 0.19; } else if (r < 0.9) { mem.mx = -dx / d; mem.my = -0.6; out.dash = true; } }
    else if (f.ki >= COST.beam + 10 && r < 0.18 && d > 35) out.beam = true;
    else if (f.ki < 35 && d > 45 && r < 0.7) { mem.charge = true; mem.wait = 0.9; }
    else if (f.ki >= COST.blast && r < 0.45) out.blast = true;
    else { mem.mx = dx / d; mem.my = dy / d; if (r > 0.9 && d > 40) out.dash = true; }
    out.mx = mem.mx; out.my = mem.my; out.charge = mem.charge;
    return out;
  }

  var api = { W: W, GROUND: GROUND, DT: DT, FIGHTERS: FIGHTERS, COST: COST, LEVELS: LEVELS, match: match, step: step, mash: mash, think: think };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.PowerClash = api;
})(this);

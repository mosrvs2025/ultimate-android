/* Lanefall: the rules. No screen, no clock, no network: the phone's page runs it, guests are only told what happened. */
(function (root) {
  'use strict';
  var W = 9, H = 15, DT = 0.05, PAY = 12, START_GOLD = 90, START_INCOME = 12, LIVES = 30;

  var TOWERS = {
    bolt:  { name: 'Bolt',  hint: 'Quick, one at a time',      cost: [10, 18, 40],  dmg: [6, 16, 42],  rate: [0.55, 0.5, 0.45], range: [2.2, 2.4, 2.7] },
    boom:  { name: 'Boom',  hint: 'Hits a bunch. Not flyers',  cost: [28, 45, 90],  dmg: [13, 32, 80], rate: [1.5, 1.4, 1.3],   range: [2.1, 2.3, 2.5], splash: 1.05, ground: true },
    frost: { name: 'Frost', hint: 'Slows them down',           cost: [22, 32, 60],  dmg: [2, 5, 11],   rate: [0.9, 0.8, 0.7],   range: [1.9, 2.1, 2.4], slow: [0.6, 0.5, 0.4] },
    zap:   { name: 'Zap',   hint: 'Long reach, best on flyers', cost: [55, 80, 160], dmg: [34, 80, 200], rate: [1.6, 1.5, 1.3],  range: [3.3, 3.7, 4.2], air: 2 }
  };
  // cost to send, income it adds from then on, health, cells a second, lives it takes, gold for killing it, seconds in
  var CREEPS = {
    mite:  { name: 'Mite',   cost: 10,  income: 2,  hp: 22,  speed: 1.25, take: 1, bounty: 1,  at: 0 },
    dash:  { name: 'Skitter', cost: 22, income: 3,  hp: 30,  speed: 2.4,  take: 1, bounty: 2,  at: 30 },
    swarm: { name: 'Gnats',  cost: 30,  income: 5,  hp: 16,  speed: 1.5,  take: 1, bounty: 1,  at: 60, count: 5 },
    shell: { name: 'Shell',  cost: 50,  income: 8,  hp: 130, speed: 0.95, take: 1, bounty: 5,  at: 90, armour: 4 },
    moth:  { name: 'Moth',   cost: 75,  income: 10, hp: 110, speed: 1.2,  take: 1, bounty: 8,  at: 150, flies: true },
    mend:  { name: 'Mender', cost: 110, income: 14, hp: 240, speed: 1.0,  take: 1, bounty: 12, at: 210, heals: 14 },
    ox:    { name: 'Ox',     cost: 190, income: 22, hp: 900, speed: 0.75, take: 3, bounty: 25, at: 270, armour: 6 },
    titan: { name: 'Titan',  cost: 520, income: 50, hp: 3400, speed: 0.6, take: 8, bounty: 80, at: 360, armour: 10 }
  };

  // Your two powers, paid for with charge that killing creatures earns.
  var POWERS = { meteor: { name: 'Meteor', need: 100, radius: 1.7, dmg: 170, fall: 0.75 }, freeze: { name: 'Freeze', need: 60, time: 3.5, slowBy: 0.18 } };

  /** Steps to the bottom row from every open cell, or -1. The way creeps walk. */
  function field(blocked) {
    var d = [], q = [], i, x, y;
    for (i = 0; i < W * H; i++) d[i] = -1;
    for (x = 0; x < W; x++) { i = (H - 1) * W + x; if (!blocked[i]) { d[i] = 0; q.push(i); } }
    for (var h = 0; h < q.length; h++) {
      i = q[h]; x = i % W; y = (i / W) | 0;
      var n = [x > 0 ? i - 1 : -1, x < W - 1 ? i + 1 : -1, y > 0 ? i - W : -1, y < H - 1 ? i + W : -1];
      for (var k = 0; k < 4; k++) if (n[k] >= 0 && !blocked[n[k]] && d[n[k]] < 0) { d[n[k]] = d[i] + 1; q.push(n[k]); }
    }
    return d;
  }

  function newGame(names, seed) {
    return {
      t: 0, pay: PAY, winner: -1, seed: seed || 1, ids: 0, events: [],
      players: names.map(function (n) {
        var p = { name: n, gold: START_GOLD, income: START_INCOME, lives: LIVES, towers: {}, creeps: [], dead: false, cool: {}, sent: 0, killed: 0, charge: 0, falls: [] };
        p.way = field({}); return p;
      })
    };
  }

  function rnd(g) { g.seed = (g.seed * 48271) % 2147483647; return g.seed / 2147483647; }

  function cellOf(c) { return Math.max(0, Math.min(H - 1, Math.floor(c.y))) * W + Math.max(0, Math.min(W - 1, Math.floor(c.x))); }

  /** Why a tower cannot go there, or '' if it can. A lane may bend but never close. */
  function cannotBuild(g, who, kind, x, y) {
    var p = g.players[who], T = TOWERS[kind];
    if (!p || p.dead || g.winner >= 0 || !T) return 'Not now';
    if (!(x >= 0 && x < W && y >= 0 && y < H) || x !== (x | 0) || y !== (y | 0)) return 'Not there';
    if (y === 0 || y === H - 1) return 'Keep the doorways clear';
    var i = y * W + x;
    if (p.towers[i]) return 'Taken';
    if (p.gold < T.cost[0]) return 'Not enough gold';
    for (var k = 0; k < p.creeps.length; k++) if (!p.creeps[k].flies && (cellOf(p.creeps[k]) === i || p.creeps[k].to === i)) return 'Something is standing there';
    var blocked = {}; for (var j in p.towers) blocked[j] = 1; blocked[i] = 1;
    var d = field(blocked);
    var open = false; for (var e = 0; e < W; e++) if (d[e] >= 0) open = true;
    if (!open) return 'That would close the lane';
    for (k = 0; k < p.creeps.length; k++) if (!p.creeps[k].flies && d[cellOf(p.creeps[k])] < 0) return 'That would trap something';
    return '';
  }

  function build(g, who, kind, x, y) {
    if (cannotBuild(g, who, kind, x, y)) return false;
    var p = g.players[who];
    p.gold -= TOWERS[kind].cost[0];
    p.towers[y * W + x] = { k: kind, lv: 0, wait: 0, spent: TOWERS[kind].cost[0] };
    p.way = field(p.towers);
    return true;
  }
  function upgrade(g, who, i) {
    var p = g.players[who], t = p && p.towers[i];
    if (!t || p.dead || g.winner >= 0 || t.lv >= 2) return false;
    var c = TOWERS[t.k].cost[t.lv + 1]; if (p.gold < c) return false;
    p.gold -= c; t.lv++; t.spent += c; return true;
  }
  function sell(g, who, i) {
    var p = g.players[who], t = p && p.towers[i];
    if (!t || p.dead || g.winner >= 0) return false;
    p.gold += Math.floor(t.spent * 0.7); delete p.towers[i]; p.way = field(p.towers); return true;
  }

  /** The next player still standing: where your creatures go. */
  function targetOf(g, who) {
    for (var k = 1; k < g.players.length; k++) { var j = (who + k) % g.players.length; if (!g.players[j].dead) return j; }
    return -1;
  }
  function toughness(t) { return 1 + t / 170 + Math.pow(Math.max(0, t - 420) / 130, 2); }

  function send(g, who, kind) {
    var p = g.players[who], C = CREEPS[kind], to = p ? targetOf(g, who) : -1;
    if (!p || p.dead || g.winner >= 0 || !C || to < 0 || g.t < C.at || p.gold < C.cost || (p.cool[kind] || 0) > g.t) return false;
    p.gold -= C.cost; p.income += C.income; p.sent++; p.cool[kind] = g.t + 0.35;
    var hp = Math.round(C.hp * toughness(g.t));
    if (kind === 'ox' || kind === 'titan') g.events.push({ e: 'boss', p: to, from: who, k: kind });
    for (var n = 0; n < (C.count || 1); n++)
      g.players[to].creeps.push({ id: ++g.ids, k: kind, from: who, x: 0.5 + Math.floor(rnd(g) * W), y: 0.15 - n * 0.22, hp: hp, max: hp, slow: 0, slowBy: 1, flies: !!C.flies, to: -1 });
    return true;
  }

  function power(g, who, kind, x, y) {
    var p = g.players[who], P = POWERS[kind];
    if (!p || p.dead || g.winner >= 0 || !P || p.charge < P.need) return false;
    if (kind === 'meteor') { if (!(x >= 0 && x <= W && y >= 0 && y <= H)) return false; p.falls.push({ x: x, y: y, t: P.fall }); g.events.push({ e: 'meteor', p: who, x: x, y: y }); }
    else { p.creeps.forEach(function (c) { c.slow = P.time; c.slowBy = P.slowBy; }); g.events.push({ e: 'nova', p: who }); }
    p.charge -= P.need; return true;
  }
  function land(g, who) {
    var p = g.players[who], P = POWERS.meteor;
    p.falls = p.falls.filter(function (f) {
      if ((f.t -= DT) > 0) return true;
      var dmg = P.dmg * toughness(g.t);
      p.creeps.forEach(function (c) { if (Math.hypot(c.x - f.x, c.y - f.y) <= P.radius) hurt(g, who, c, dmg); });
      g.events.push({ e: 'impact', p: who, x: f.x, y: f.y }); return false;
    });
  }

  function walk(p, c, step) {
    if (c.flies) { c.y += step; return; }
    if (c.y < 0.5) { c.y += step; return; }                     // still coming through the doorway
    while (step > 0) {
      var i = cellOf(c);
      if (c.to < 0) {
        var x = i % W, y = (i / W) | 0, best = -1, bd = p.way[i] < 0 ? 1e9 : p.way[i];
        var n = [y < H - 1 ? i + W : -1, x > 0 ? i - 1 : -1, x < W - 1 ? i + 1 : -1, y > 0 ? i - W : -1];
        for (var k = 0; k < 4; k++) if (n[k] >= 0 && p.way[n[k]] >= 0 && p.way[n[k]] < bd) { bd = p.way[n[k]]; best = n[k]; }
        if (best < 0) { c.y += step; return; }                  // bottom row: out of the door
        c.to = best;
      }
      var tx = (c.to % W) + 0.5, ty = ((c.to / W) | 0) + 0.5, dx = tx - c.x, dy = ty - c.y, far = Math.hypot(dx, dy);
      if (far <= step) { c.x = tx; c.y = ty; step -= far; c.to = -1; }
      else { c.x += dx / far * step; c.y += dy / far * step; step = 0; }
    }
  }

  function hurt(g, who, c, dmg) {
    if (c.hp <= 0) return;
    c.hp -= Math.max(1, dmg - (CREEPS[c.k].armour || 0));
    if (c.hp <= 0) { var p = g.players[who]; p.gold += CREEPS[c.k].bounty; p.killed++; p.charge = Math.min(100, p.charge + 3 + Math.sqrt(CREEPS[c.k].bounty) * 2); g.events.push({ e: 'pop', p: who, x: c.x, y: c.y, k: c.k, n: CREEPS[c.k].bounty }); }
  }

  /** How far it still has to go: towers shoot the one nearest the door. */
  function left(p, c) { if (c.flies || c.y < 0.5) return H - c.y; var d = p.way[c.to >= 0 ? c.to : cellOf(c)]; return d < 0 ? H - c.y : d; }

  function fire(g, who) {
    var p = g.players[who];
    for (var key in p.towers) {
      var t = p.towers[key], T = TOWERS[t.k], lv = t.lv;
      if ((t.wait -= DT) > 0) continue;
      var x = (key % W) + 0.5, y = ((key / W) | 0) + 0.5, best = null, score = 1e9;
      for (var k = 0; k < p.creeps.length; k++) {
        var c = p.creeps[k];
        if (c.hp <= 0 || c.y < 0 || (T.ground && c.flies) || Math.hypot(c.x - x, c.y - y) > T.range[lv]) continue;
        var s = left(p, c) - (T.air && c.flies ? 100 : 0);
        if (s < score) { score = s; best = c; }
      }
      if (!best) continue;
      t.wait = T.rate[lv];
      var dmg = T.dmg[lv] * (best.flies && T.air ? T.air : 1);
      g.events.push({ e: 'shot', p: who, k: t.k, x: x, y: y, tx: best.x, ty: best.y });
      if (T.splash) { var at = { x: best.x, y: best.y }; p.creeps.forEach(function (o) { if (!o.flies && Math.hypot(o.x - at.x, o.y - at.y) <= T.splash) hurt(g, who, o, dmg); }); }
      else { hurt(g, who, best, dmg); if (T.slow) { best.slowBy = best.slow > 0 ? Math.min(best.slowBy, T.slow[lv]) : T.slow[lv]; best.slow = Math.max(best.slow, 1.6); } }
    }
  }

  function step(g) {
    if (g.winner >= 0) return;
    g.t += DT;
    if ((g.pay -= DT) <= 0) { g.pay += PAY; g.players.forEach(function (p, i) { if (!p.dead) { p.gold += p.income; g.events.push({ e: 'pay', p: i, n: p.income }); } }); }
    g.players.forEach(function (p, who) {
      if (p.dead) return;
      p.creeps.forEach(function (c) {
        var C = CREEPS[c.k];
        if (C.heals && (c.mend = (c.mend || 0) + DT) >= 1) { c.mend = 0; p.creeps.forEach(function (o) { if (o.hp > 0 && Math.hypot(o.x - c.x, o.y - c.y) < 1.6) o.hp = Math.min(o.max, o.hp + C.heals); }); }
        var slow = 1; if (c.slow > 0) { c.slow -= DT; slow = c.slowBy; }
        walk(p, c, C.speed * slow * DT);
      });
      land(g, who);
      fire(g, who);
      p.creeps = p.creeps.filter(function (c) {
        if (c.hp <= 0) return false;
        if (c.y < H - 0.1) return true;
        var take = Math.min(CREEPS[c.k].take, p.lives), s = g.players[c.from];
        p.lives -= take; if (s && !s.dead) s.lives += take;
        g.events.push({ e: 'leak', p: who, from: c.from, x: c.x, n: take });
        return false;
      });
      if (p.lives <= 0) { p.dead = true; p.creeps = []; g.events.push({ e: 'out', p: who }); }
    });
    var alive = g.players.filter(function (p) { return !p.dead; });
    if (g.players.length > 1 && alive.length <= 1) g.winner = alive.length ? g.players.indexOf(alive[0]) : 0;
  }

  /* The computer. It builds a winding wall, upgrades it, and spends what is spare on creatures. */
  var SKILL = { easy: { every: 2.2, send: 0.25, save: 60 }, normal: { every: 1.0, send: 0.45, save: 30 }, hard: { every: 0.45, send: 0.55, save: 15 } };
  var PLAN = (function () {
    var out = [];
    [3, 5, 7, 9, 11, 1].forEach(function (y, row) {
      for (var n = 0; n < W - 2; n++) { var x = row % 2 ? W - 1 - n : n; out.push([x, y]); }
    });
    return out;
  })();
  var MIX = ['bolt', 'bolt', 'frost', 'bolt', 'boom', 'bolt', 'zap', 'boom'];

  function think(g, who, level) {
    var p = g.players[who], S = SKILL[level] || SKILL.normal;
    if (p.dead || g.winner >= 0 || (p.next || 0) > g.t) return;
    p.next = g.t + S.every;
    var P = POWERS.meteor, crowd = null, most = 0;
    if (p.charge >= P.need) p.creeps.forEach(function (c) { var n = p.creeps.filter(function (o) { return Math.hypot(o.x - c.x, o.y - c.y) <= P.radius * 0.8; }).length + (CREEPS[c.k].take > 1 ? 4 : 0); if (n > most) { most = n; crowd = c; } });
    if (crowd && most >= 5) power(g, who, 'meteor', crowd.x, crowd.y);
    else if (level !== 'easy' && p.charge >= POWERS.freeze.need && p.creeps.filter(function (c) { return c.y > H * 0.6; }).length >= 3) power(g, who, 'freeze');
    var flyers = p.creeps.filter(function (c) { return c.flies; }).length;
    var spot = null, n = 0;
    for (var k = 0; k < PLAN.length; k++) { if (p.towers[PLAN[k][1] * W + PLAN[k][0]]) n++; else if (!spot) spot = PLAN[k]; }
    var zaps = 0; for (var i in p.towers) if (p.towers[i].k === 'zap') zaps++;
    var want = flyers && zaps < flyers + 1 ? 'zap' : MIX[n % MIX.length];
    if (want === 'zap' && p.gold < TOWERS.zap.cost[0] && !flyers) want = 'bolt';
    var unsafe = n < 6 + g.t / 20 || p.creeps.length > 4;
    if (unsafe || rnd(g) > S.send) {
      if (spot && n < 12 + g.t / 25) { if (build(g, who, want, spot[0], spot[1])) return; }
      var weakest = null; for (var j in p.towers) { var t = p.towers[j]; if (t.lv < 2 && (!weakest || t.lv < p.towers[weakest].lv)) weakest = j; }
      if (weakest !== null && upgrade(g, who, weakest)) return;
      if (spot && build(g, who, want, spot[0], spot[1])) return;
      if (unsafe && p.gold < S.save) return;
    }
    var best = null;
    for (var c in CREEPS) if (CREEPS[c].at <= g.t && CREEPS[c].cost <= p.gold && (!best || CREEPS[c].cost > CREEPS[best].cost || (rnd(g) < 0.25))) best = c;
    if (best) send(g, who, best);
  }

  var api = { W: W, H: H, DT: DT, PAY: PAY, LIVES: LIVES, TOWERS: TOWERS, CREEPS: CREEPS, field: field, newGame: newGame, step: step, build: build, cannotBuild: cannotBuild, upgrade: upgrade, sell: sell, send: send, power: power, POWERS: POWERS, think: think, targetOf: targetOf };
  if (typeof module !== 'undefined') module.exports = api; else root.Lanefall = api;
})(this);

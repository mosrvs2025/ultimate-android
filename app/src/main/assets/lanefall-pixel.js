/* Lanefall in pixel art: sprites written out here letter by letter, drawn small and scaled up sharp. Same calls as
   lanefall-3d.js, so the page can use either. */
(function () {
  'use strict';
  var L = window.Lanefall, W = L.W, H = L.H, S = 16, BW = W * S, BH = H * S + 24, TOP = 16;

  var PAL = { '.': null, k: '#141126', w: '#ffffff', W: '#cfd6f2', g: '#7ee06a', G: '#3d9a45', d: '#23602f', y: '#ffd35a', Y: '#d99a24', o: '#ff8a45', O: '#c3521f', r: '#ff4d6d', R: '#a81f45',
    b: '#5fa8ff', B: '#2c63c8', n: '#1e3a80', p: '#d98bff', P: '#8d46c9', q: '#54207f', t: '#5ff0d8', T: '#1fa694', s: '#8e96bd', S: '#545c86', m: '#353c63', i: '#bdeeff', I: '#63c8f0', e: '#f4e6c8', z: '#6b3b52', Z: '#43243a', f: '#ffef9a' };

  // Two frames each: the second is what changes while it walks or flaps.
  var CREEPS = {
    mite: [['............', '...k....k...', '....k..k....', '...gggggg...', '..gwkggwkg..', '..gkkggkkg..', '..gggggggg..', '.GGGdGGdGGG.', '.GGGGddGGGG.', '..GGGGGGGG..', '.d.d....d.d.', 'd...d..d...d'],
           ['............', '..k......k..', '....k..k....', '...gggggg...', '..gwkggwkg..', '..gkkggkkg..', '..gggggggg..', '.GGGdGGdGGG.', '.GGGGddGGGG.', '..GGGGGGGG..', '..d.d..d.d..', '..d..dd..d..']],
    dash: [['......yy....', '.....yyyy...', '.O..ywkywk..', '.O.yyyyyyy..', '..OyYyYyyyr.', '..yYyyyyyy..', '.yyyyyyYY...', 'yyYYyyYY....', 'y..Y...Y....', '...Y....Y...', '..Y......Y..', '............'],
           ['......yy....', '.....yyyy...', 'O...ywkywk..', '.O.yyyyyyy..', '..OyYyYyyy..', '..yYyyyyyyr.', '.yyyyyyYY...', 'yyYYyyYY....', 'y...Y.Y.....', '....Y.Y.....', '...YY.YY....', '............']],
    swarm: [['........', '.WW..WW.', '.WWWWWW.', '..WiiW..', '..ikik..', '..iiii..', '...II...', '........'], ['........', '........', '..WiiW..', '.WWikWW.', '.WWiiWW.', '..iiii..', '...II...', '........']],
    shell: [['............', '....bbbb....', '..bbiibbbb..', '.bBibbbbBbb.', '.bbbbBbbbbbb', 'BBbBbbbBbBBb', 'nBBBBBBBBBnii', '.nnnnnnnnnikik', '..BB....BB.ii', '.nn....nn...'],
            ['............', '....bbbb....', '..bbiibbbb..', '.bBibbbbBbb.', '.bbbbBbbbbbb', 'BBbBbbbBbBBb', 'nBBBBBBBBBnii', '.nnnnnnnnnikik', '....BB..BB..ii', '...nn..nn...']],
    moth: [['..............', 'pp..........pp', 'ppPp..kk..pPpp', 'pPfPp.PP.pPfPp', 'pPPPPpPPpPPPPp', '.PPPPwkwkPPPP.', '..PPPPPPPPPP..', '.PqqPPqqPPqqP.', '.qq..PqqP..qq.', '......qq......'],
           ['..............', '..............', '......kk......', '...pp.PP.pp...', '..pPPpPPpPPp..', '.pPfPwkwkPfPp.', '.PPPPPPPPPPPP.', '..PqqPqqPqqP..', '..qq.PqqP.qq..', '......qq......']],
    mend: [['....tttt....', '..ttwwtttt..', '.ttwttttttt.', '.tttttttttt.', 'ttkwttttkwtt', 'ttkkttttkktt', 'TTTTTTTTTTTT', '.T.T.TT.T.T.', '.T.T.TT.T.T.', 'T..T..T..T..'],
           ['....tttt....', '..ttwwtttt..', '.ttwttttttt.', '.tttttttttt.', 'ttkwttttkwtt', 'ttkkttttkktt', 'TTTTTTTTTTTT', '.T.T.TT.T.T.', 'T..T.TT.T..T', '..T..T..T..T']],
    ox: [['e..............e', 'ee............ee', '.ee..oooooo..ee.', '..eeooooooooee..', '...ooooooooooo..', '..oOwkooooowkOo.', '..oOkkoooookkOo.', '..OooooZZZooooO.', '..OOooZkZkZooOO.', '.OOOOoZZZZZoOOOO', '.OOOOOOOOOOOOOOO', '..OOOOOOOOOOOOO.', '..ZZ.OO...OO.ZZ.', '..ZZ.ZZ...ZZ.ZZ.'],
         ['e..............e', 'ee............ee', '.ee..oooooo..ee.', '..eeooooooooee..', '...ooooooooooo..', '..oOwkooooowkOo.', '..oOkkoooookkOo.', '..OooooZZZooooO.', '..OOooZkZkZooOO.', '.OOOOoZZZZZoOOOO', '.OOOOOOOOOOOOOOO', '..OOOOOOOOOOOOO.', '...ZZ.ZZ..ZZ.ZZ.', '...ZZ....ZZ.....']],
    titan: [['..Z..............Z..', '..ZZ............ZZ..', '...ZZ..zzzzzz..ZZ...', '....ZZzzzzzzzzZZ....', '......zfzzzzfz......', '......zffzzffz......', '..zzzz.zzzzzz.zzzz..', '.zzzzzzzzrrzzzzzzzz.', '.zzZzzzzrffrzzzzZzz.', 'zzZ.zzzrffffrzzz.Zzz', 'zzz.zzzzrffrzzzz.zzz', 'zz..zzzzzrrzzzzz..zz', 'rr..ZZzzzzzzzzZZ..rr', 'rr..ZZZ....ZZZ....rr', '....ZZZ....ZZZ......', '...ZZZZ....ZZZZ.....'],
            ['..Z..............Z..', '..ZZ............ZZ..', '...ZZ..zzzzzz..ZZ...', '....ZZzzzzzzzzZZ....', '......zfzzzzfz......', '......zffzzffz......', '..zzzz.zzzzzz.zzzz..', '.zzzzzzzzrrzzzzzzzz.', '.zzZzzzzrwwrzzzzZzz.', 'zzZ.zzzrwwwwrzzz.Zzz', 'zzz.zzzzrwwrzzzz.zzz', 'zz..zzzzzrrzzzzz..zz', 'rr..ZZzzzzzzzzZZ..rr', 'rr...ZZZ....ZZZ...rr', '.....ZZZ....ZZZ.....', '....ZZZZ....ZZZZ....']]
  };
  var BASE = ['................', '................', '................', '................', '................', '................', '................', '................', '................', '....ssssssss....', '...sSSSSSSSSs...', '..sSmmmmmmmmSs..', '..sSSSSSSSSSSs..', '..SmSSmSSmSSmS..', '..mmmmmmmmmmmm..', '................'];
  var TOPS = {
    bolt: ['................', '................', '.......ff.......', '......fyyf......', '......yyyy......', '...y..yYYy..y...', '...yy.yYYy.yy...', '....yyyYYyyy....', '.....yYkkYy.....', '......yyyy......', '......SYYS......'],
    boom: ['................', '..........f.....', '.........f......', '......kkk.......', '....kkOOOkk.....', '...kOOooOOOk....', '...kOowooOOk....', '...kOOooOOOk....', '....kOOOOOk.....', '.....SkkkS......', '....SSSSSSS.....'],
    frost: ['.......i........', '......iwi.......', '.....iwwIi......', '..i..iwiIi..i...', '.iwi.iiIIi.iwi..', '.iIi.iiIIi.iIi..', '..I..iIIIi..I...', '......IIIi......', '.......II.......', '......BIIB......', '.....BBBBBB.....'],
    zap: ['......pwwp......', '.....pwwwwp.....', '.....pwwwPp.....', '......pPPp......', '.......SS.......', '.....pPPPPp.....', '.......SS.......', '....pPPPPPPp....', '.......SS.......', '...pPPPPPPPPp...', '......SSSS......']
  };

  function paint(ctx, rows, x, y) { for (var j = 0; j < rows.length; j++) for (var i = 0; i < rows[j].length; i++) { var c = PAL[rows[j][i]]; if (c) { ctx.fillStyle = c; ctx.fillRect(x + i, y + j, 1, 1); } } }
  function canvas(w, h) { var c = document.createElement('canvas'); c.width = w; c.height = h; return c; }
  /** A sprite on its own canvas with a dark edge round it, which is most of what makes it read. */
  function outlined(rows) {
    var w = Math.max.apply(null, rows.map(function (r) { return r.length; })) + 2, h = rows.length + 2, art = canvas(w, h), a = art.getContext('2d');
    paint(a, rows, 1, 1);
    var edge = canvas(w, h), e = edge.getContext('2d'); [[1, 0], [-1, 0], [0, 1], [0, -1]].forEach(function (d) { e.drawImage(art, d[0], d[1]); });
    e.globalCompositeOperation = 'source-in'; e.fillStyle = '#0b0918'; e.fillRect(0, 0, w, h); e.globalCompositeOperation = 'source-over'; e.drawImage(art, 0, 0); return edge;
  }
  var sprites = {};
  function creep(k, f) { var key = k + f; return sprites[key] || (sprites[key] = outlined(CREEPS[k][f])); }
  function tower(k, lv) {
    var key = 't' + k + lv; if (sprites[key]) return sprites[key];
    var c = canvas(18, 18), x = c.getContext('2d'); x.drawImage(outlined(BASE), 0, 0); x.drawImage(outlined(TOPS[k]), 0, 0);
    for (var i = 0; i <= lv && lv > 0; i++) { x.fillStyle = '#0b0918'; x.fillRect(4 + i * 4, 14, 3, 3); x.fillStyle = '#ffef9a'; x.fillRect(5 + i * 4, 15, 1, 1); }
    return sprites[key] = c;
  }

  /** The ground: grass tiles, a cave they come out of and your gate, drawn once. */
  function ground() {
    var c = canvas(BW, BH), x = c.getContext('2d'), seed = 7, rnd = function () { seed = (seed * 48271) % 2147483647; return seed / 2147483647; };
    x.fillStyle = '#16121f'; x.fillRect(0, 0, BW, BH);
    for (var j = 0; j < H; j++) for (var i = 0; i < W; i++) {
      var px = i * S, py = TOP + j * S, dirt = j === 0 || j === H - 1;
      x.fillStyle = dirt ? '#6b4a3a' : (i + j) % 2 ? '#3f7a45' : '#448249'; x.fillRect(px, py, S, S);
      for (var n = 0; n < 9; n++) { x.fillStyle = dirt ? (rnd() < 0.5 ? '#7c5845' : '#573a2f') : (rnd() < 0.5 ? '#58995a' : '#356b3c'); x.fillRect(px + (rnd() * 15 | 0), py + (rnd() * 15 | 0), 1 + (rnd() < 0.3), 1); }
      if (!dirt && rnd() < 0.09) { var fx = px + 3 + (rnd() * 9 | 0), fy = py + 3 + (rnd() * 9 | 0); x.fillStyle = rnd() < 0.5 ? '#ffd35a' : '#ff9fc4'; x.fillRect(fx - 1, fy, 3, 1); x.fillRect(fx, fy - 1, 1, 3); x.fillStyle = '#fff'; x.fillRect(fx, fy, 1, 1); }
    }
    // Cave mouth above, stone wall and gate below.
    for (var a = 0; a < BW; a += 8) { var h = 8 + (rnd() * 8 | 0); x.fillStyle = '#3a324f'; x.fillRect(a, 0, 8, h); x.fillStyle = '#524869'; x.fillRect(a, h - 3, 8, 2); x.fillStyle = '#241e36'; x.fillRect(a, h - 1, 8, 1); }
    x.fillStyle = '#0b0714'; x.fillRect(BW / 2 - 20, 0, 40, TOP + 2); x.fillRect(BW / 2 - 16, TOP + 2, 32, 2);
    for (var b = 0; b < BW; b += 10) { var wy = BH - 8; x.fillStyle = '#6d7396'; x.fillRect(b, wy, 10, 8); x.fillStyle = '#8e96bd'; x.fillRect(b + 1, wy - (b / 10 % 2 ? 0 : 3), 8, 3); x.fillStyle = '#454a69'; x.fillRect(b, wy + 7, 10, 1); x.fillRect(b + 9, wy, 1, 8); }
    x.fillStyle = '#4a2f22'; x.fillRect(BW / 2 - 9, BH - 8, 18, 8); x.fillStyle = '#d99a24'; x.fillRect(BW / 2 - 1, BH - 6, 2, 3);
    return c;
  }

  function create(view) {
    var rocks = [], frost = 0, party = 0, won = false, quake = 0, out = view.getContext('2d'), low = canvas(BW, BH), x = low.getContext('2d'), land = ground(), scale = 1, ox = 0, oy = 0, dpr = 1, time = 0, at = {}, bits = [], shots = [], shake = 0, hurt = 0, built = {};
    var drops = {}, landed = {};
    var PX = function (v) { return Math.round(v * S); }, PY = function (v) { return Math.round(TOP + v * S); };
    function resize(w, h, d) {
      dpr = d; view.width = w * d; view.height = h * d;
      // Whole-number steps where there is room for them, so every pixel stays square.
      var fit = Math.min(view.width / BW, view.height / BH); scale = fit >= 2 ? Math.floor(fit * 2) / 2 : fit; ox = Math.floor((view.width - BW * scale) / 2); oy = Math.floor((view.height - BH * scale) / 2);
    }
    function burst(px, py, color, n, speed) { for (var i = 0; i < n; i++) { var a = Math.random() * 6.28, v = speed * (0.3 + Math.random()); bits.push({ x: px, y: py, vx: Math.cos(a) * v, vy: Math.sin(a) * v - speed * 0.5, t: 0, life: 0.3 + Math.random() * 0.3, c: color, s: Math.random() < 0.3 ? 2 : 1 }); } }
    var TINT = { bolt: '#ffd35a', boom: '#ff8a45', frost: '#bdeeff', zap: '#d98bff', mite: '#7ee06a', dash: '#ffd35a', swarm: '#bdeeff', shell: '#5fa8ff', moth: '#d98bff', mend: '#5ff0d8', ox: '#ff8a45', titan: '#ff4d6d' };
    function shot(e) { shots.push({ e: e, t: 0 }); }
    var flung = [], rings = [];
    function meteor(e) { rocks.push({ x: PX(e.x), y: PY(e.y), t: 0 }); }
    function impact(e) { var x0 = PX(e.x), y0 = PY(e.y); burst(x0, y0, '#ff8a45', 60, 110); burst(x0, y0, '#ffef9a', 30, 70); burst(x0, y0, '#a81f45', 20, 60); rings.push({ x: x0, y: y0, r: L.POWERS.meteor.radius * S * 1.4, t: 0, c: '#ffef9a' }); shake = 0.6; }
    function nova() { frost = 1.2; rings.push({ x: BW / 2, y: BH / 2, r: BH * 0.6, t: 0, c: '#bdeeff' }); }
    function pop(e) { var big = e.k === 'ox' || e.k === 'titan';
      flung.push({ k: e.k, x: PX(e.x), y: PY(e.y), vx: (Math.random() - 0.5) * 60, t: 0, turn: Math.random() < 0.5 ? 1 : -1 }); burst(PX(e.x), PY(e.y), TINT[e.k], big ? 30 : 9, big ? 70 : 40); burst(PX(e.x), PY(e.y), '#ffffff', big ? 10 : 3, 30); if (big) shake = 0.35; }
    function leak(e) { hurt = 1; shake = 0.4; burst(PX(e.x), BH - 8, '#ff4d6d', 24, 60); }
    function reset() { at = {}; bits = []; shots = []; built = {}; rocks = []; flung = []; rings = []; frost = 0; party = 0; }

    function frame(dt, s) {
      time += dt; shake = Math.max(0, shake - dt); hurt = Math.max(0, hurt - dt * 2);
      var p = s.g.players[s.view];
      x.drawImage(land, 0, 0);
      for (var n = 0; n < 5; n++) { var gy = (time * 18 + n * 7) % 30; x.fillStyle = n % 2 ? '#a56bff' : '#ff6bd0'; x.globalAlpha = 1 - gy / 30; x.fillRect(BW / 2 - 14 + n * 7, TOP + 2 - gy / 2, 2, 2); } x.globalAlpha = 1;
      function ring(cx, cy, r, color) { x.strokeStyle = color; x.setLineDash([2, 3]); x.lineDashOffset = -time * 8; x.beginPath(); x.arc(cx, cy, r, 0, 7); x.stroke(); x.setLineDash([]); }
      // Towers and creatures together, top to bottom, so the nearer one is in front.
      var things = [];
      for (var key in p.towers) (function (key, t) {
        var tx = key % W, ty = key / W | 0;
        if (built[key] !== t.k + t.lv) { if (built[key] !== undefined || s.g.t > 1) burst(PX(tx + 0.5), PY(ty + 0.5), TINT[t.k], 10, 35); built[key] = t.k + t.lv; }
        var born = drops[key] === undefined ? (drops[key] = s.g.t > 0.3 || time > 0 ? 0 : 1) : (drops[key] = Math.min(1, drops[key] + dt * 3.5)), lift = Math.round((1 - born * born) * 26);
        if (born >= 1 && !landed[key]) { landed[key] = 1; rings.push({ x: PX(tx + 0.5), y: PY(ty + 0.9), r: 12, t: 0, c: '#d8c9a0' }); }
        things.push({ y: ty + 0.9, draw: function () { x.fillStyle = '#0005'; x.fillRect(tx * S + 2, TOP + ty * S + 13, 13, 3); x.drawImage(tower(t.k, t.lv), tx * S - 1, TOP + ty * S - 2 - lift); if (t.k === 'zap' && Math.random() < 0.12) { x.fillStyle = '#fff'; x.fillRect(tx * S + 3 + (Math.random() * 9 | 0), TOP + ty * S - 1 + (Math.random() * 5 | 0), 1, 2); } } });
      })(+key, p.towers[key]);
      var seen = {}, follow = 1 - Math.exp(-dt * 14);
      p.creeps.forEach(function (c) {
        var a = at[c.id] || (at[c.id] = { x: c.x, y: c.y, face: 1 }); var mx = (c.x - a.x) * follow; a.x += mx; a.y += (c.y - a.y) * follow; if (Math.abs(mx) > 0.003) a.face = mx > 0 ? 1 : -1; seen[c.id] = a;
        if (a.y < -0.4) return;
        things.push({ y: a.y, draw: function () {
          var img = creep(c.k, (time * (c.k === 'dash' || c.k === 'swarm' ? 12 : c.k === 'ox' || c.k === 'titan' ? 4 : 7) + c.id) % 2 < 1 ? 0 : 1), air = c.flies ? 8 : c.k === 'mend' ? 3 : 0, bob = c.flies || c.k === 'mend' || c.k === 'swarm' ? Math.round(Math.sin(time * 5 + c.id) * 1.5) : 0;
          var px = PX(a.x), py = PY(a.y), w = img.width, h = img.height;
          x.fillStyle = '#0006'; x.fillRect(px - (w >> 2), py + (h >> 1) - 3, w >> 1, 2);
          x.save(); x.translate(px, py - air + bob); if (a.face < 0) x.scale(-1, 1); x.drawImage(img, -(w >> 1), -(h >> 1)); x.restore();
          if (c.slow > 0) { x.fillStyle = '#bdeeff'; for (var q = 0; q < 3; q++) x.fillRect(px - 5 + q * 5, py + (h >> 1) - 2 + ((time * 8 + q) % 2 | 0), 2, 2); }
          if (c.hp < c.max) { var f = Math.max(0, c.hp / c.max), bw = Math.max(8, w - 4); x.fillStyle = '#0b0918'; x.fillRect(px - (bw >> 1) - 1, py - (h >> 1) - air - 4, bw + 2, 4); x.fillStyle = f > 0.5 ? '#7ee06a' : f > 0.25 ? '#ffd35a' : '#ff4d6d'; x.fillRect(px - (bw >> 1), py - (h >> 1) - air - 3, Math.ceil(bw * f), 2); }
        } });
      });
      at = seen;
      if (s.view === s.me && s.chosen !== null && p.towers[s.chosen]) { var t = p.towers[s.chosen]; ring(PX(s.chosen % W + 0.5), PY((s.chosen / W | 0) + 0.5), L.TOWERS[t.k].range[t.lv] * S, '#ffffff'); }
      else if (s.view === s.me && s.hover && s.tab === 'build' && !p.towers[s.hover.y * W + s.hover.x]) { ring(PX(s.hover.x + 0.5), PY(s.hover.y + 0.5), L.TOWERS[s.picked].range[0] * S, '#bdeeff'); x.globalAlpha = 0.55; x.drawImage(tower(s.picked, 0), s.hover.x * S - 1, TOP + s.hover.y * S - 2); x.globalAlpha = 1; }
      things.sort(function (a, b) { return a.y - b.y; }).forEach(function (t) { t.draw(); });

      function dotted(ax, ay, bx, by, color, size, jag) { var d = Math.hypot(bx - ax, by - ay), n = Math.max(1, d / 2 | 0); x.fillStyle = color; for (var i = 0; i <= n; i++) x.fillRect(Math.round(ax + (bx - ax) * i / n + (Math.random() - 0.5) * jag), Math.round(ay + (by - ay) * i / n + (Math.random() - 0.5) * jag), size, size); }
      shots = shots.filter(function (sh) {
        var e = sh.e, dur = e.k === 'boom' ? 0.22 : 0.12; sh.t += dt; var f = sh.t / dur, ax = PX(e.x), ay = PY(e.y) - 6, bx = PX(e.tx), by = PY(e.ty);
        if (f >= 1) { if (e.k === 'boom') { burst(bx, by, '#ff8a45', 16, 55); burst(bx, by, '#ffef9a', 8, 30); shake = Math.max(shake, 0.08); } else burst(bx, by, TINT[e.k], 3, 28); return false; }
        if (e.k === 'zap') { dotted(ax, ay - 4, bx, by, '#d98bff', 2, 7); dotted(ax, ay - 4, bx, by, '#ffffff', 1, 4); }
        else if (e.k === 'frost') dotted(ax, ay, bx, by, '#bdeeff', 2, 1);
        else { var mx = ax + (bx - ax) * f, my = ay + (by - ay) * f - (e.k === 'boom' ? Math.sin(f * Math.PI) * 18 : 0); if (e.k === 'boom') { x.fillStyle = '#141126'; x.fillRect(mx - 2, my - 2, 5, 5); x.fillStyle = '#ff8a45'; x.fillRect(mx - 1, my - 1, 3, 3); } else { x.fillStyle = '#ffef9a'; x.fillRect(mx - 1, my - 1, 3, 3); x.fillStyle = '#d99a24'; x.fillRect(mx - (bx - ax) * 0.12, my - (by - ay) * 0.12, 2, 2); } }
        return true;
      });
      flung = flung.filter(function (f) { f.t += dt; if (f.t > 0.4) return false; var img = creep(f.k, 0), q = f.t / 0.4; x.save(); x.translate(f.x + f.vx * f.t, f.y - Math.sin(q * 2.4) * 22); x.rotate(f.turn * q * 7); x.scale(1 - q * q, 1 - q * q); x.drawImage(img, -(img.width >> 1), -(img.height >> 1)); x.restore(); return true; });
      rocks = rocks.filter(function (r) { r.t += dt; var q = r.t / L.POWERS.meteor.fall; if (q >= 1) return false; ring(r.x, r.y, L.POWERS.meteor.radius * S * (1.4 - q * 0.4), '#ff4d6d'); var mx = r.x - 70 * (1 - q * q), my = r.y - 210 * (1 - q * q); x.fillStyle = '#141126'; x.fillRect(mx - 7, my - 7, 14, 14); x.fillStyle = '#c3521f'; x.fillRect(mx - 5, my - 5, 10, 10); x.fillStyle = '#ffef9a'; x.fillRect(mx - 1, my - 1, 5, 5); burst(mx - 4, my - 8, q > 0.5 ? '#ff8a45' : '#ffd35a', 2, 18); return true; });
      rings = rings.filter(function (r) { r.t += dt; var q = r.t / 0.4; if (q >= 1) return false; x.globalAlpha = 1 - q; x.strokeStyle = r.c; x.lineWidth = 2; x.beginPath(); x.arc(r.x, r.y, 2 + r.r * q, 0, 7); x.stroke(); x.globalAlpha = 1; x.lineWidth = 1; return true; });
      if (frost > 0) { frost -= dt; x.fillStyle = '#ffffff'; for (var sn = 0; sn < 60; sn++) x.fillRect((sn * 53 + time * 20 | 0) % BW, (sn * 97 + time * 130 | 0) % BH, 2, 2); }
      if (party > 0) { party -= dt; if (won && Math.random() < dt * 7) { var fx = 20 + Math.random() * (BW - 40), fy = 30 + Math.random() * BH * 0.55; burst(fx, fy, ['#ffd35a', '#ff4d6d', '#5ff0d8', '#d98bff', '#7ee06a'][Math.random() * 5 | 0], 34, 75); burst(fx, fy, '#ffffff', 8, 35); } if (!won && Math.random() < dt * 8) burst(BW / 2, BH - 8, '#ff4d6d', 10, 70); }
      if (quake > 0) { quake -= dt; shake = Math.max(shake, 0.25); }
      if (s.aiming && s.hover) ring(PX(s.hover.x + 0.5), PY(s.hover.y + 0.5), L.POWERS.meteor.radius * S, '#ff8a45');
      bits = bits.filter(function (b) { b.t += dt; if (b.t > b.life) return false; b.vy += 120 * dt; b.x += b.vx * dt; b.y += b.vy * dt; x.fillStyle = b.c; x.fillRect(Math.round(b.x), Math.round(b.y), b.s, b.s); return true; });
      if (hurt > 0) { x.globalAlpha = hurt * 0.35; x.fillStyle = '#ff2050'; x.fillRect(0, BH - 60, BW, 60); x.globalAlpha = 1; }

      out.setTransform(1, 0, 0, 1, 0, 0); out.clearRect(0, 0, view.width, view.height); out.imageSmoothingEnabled = false;
      var jx = shake > 0 ? Math.round((Math.random() - 0.5) * shake * 12) * scale : 0, jy = shake > 0 ? Math.round((Math.random() - 0.5) * shake * 12) * scale : 0;
      out.drawImage(low, ox + jx, oy + jy, BW * scale, BH * scale);
    }
    function cell(cx, cy) { var b = view.getBoundingClientRect(), px = ((cx - b.left) * dpr - ox) / scale, py = ((cy - b.top) * dpr - oy) / scale - TOP, i = Math.floor(px / S), j = Math.floor(py / S); return i >= 0 && j >= 0 && i < W && j < H ? { x: i, y: j } : null; }
    function where(i, j) { var b = view.getBoundingClientRect(); return [b.left + (ox + (i + 0.5) * S * scale) / dpr, b.top + (oy + (TOP + (j + 0.5) * S) * scale) / dpr]; }
    return { resize: resize, frame: frame, shot: shot, pop: pop, leak: leak, reset: reset, meteor: meteor, impact: impact, nova: nova, quake: function () { quake = 1; }, celebrate: function (yes) { won = yes; party = 6; }, cell: cell, where: where };
  }

  var pics = {};
  function icon(kind, lv) {
    var key = kind + (lv || 0); if (pics[key]) return pics[key];
    var src = CREEPS[kind] ? creep(kind, 0) : tower(kind, lv || 0), c = canvas(96, 96), x = c.getContext('2d'), s = Math.floor(96 / Math.max(src.width, src.height));
    x.imageSmoothingEnabled = false; x.drawImage(src, (96 - src.width * s) / 2, (96 - src.height * s) / 2, src.width * s, src.height * s); return pics[key] = c.toDataURL();
  }

  window.LanefallPixel = { create: create, icon: icon };
})();

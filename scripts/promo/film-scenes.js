// The films, inside one page: each scene runs one of the app's pages (or shows its own pictures), and the film puts
// frames, phone bodies, a camera and a few words around it.
const BPM = 124, B = 60 / BPM, FPS = 30, c = document.getElementById('c'), g = c.getContext('2d');
let W, H, film; window.sockets = {}; window.joined = 0; const heard = [], cuts = [];
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), lerp = (a, b, k) => a + (b - a) * k, part = (t, a, b) => clamp((t - a) / (b - a));
const io = k => k < .5 ? 4 * k * k * k : 1 - (-2 * k + 2) ** 3 / 2, out = k => 1 - (1 - k) ** 3, back = k => 1 + 2.7 * (k - 1) ** 3 + 1.7 * (k - 1) ** 2;
const rnd = i => { const s = Math.sin(i * 127.1 + 311.7) * 43758.5453; return s - Math.floor(s); };
/** A camera that goes from one place to the next: [beat, x, y, zoom, turn]. */
function glide(keys, beat) { let i = 0; while (i < keys.length - 2 && beat > keys[i + 1][0]) i++; const a = keys[i], b = keys[i + 1], k = io(part(beat, a[0], b[0])); return a.slice(1).map((v, j) => lerp(v, b[j + 1], k)); }
async function page(src, w, h) { const f = document.createElement('iframe'); f.style.width = w + 'px'; f.style.height = h + 'px'; f.src = src; document.body.append(f); await new Promise(ok => f.onload = ok); return f.contentWindow; }
const picture = async src => { const i = new Image(); i.src = src; await i.decode(); return i; };
const until = async f => { for (let i = 0; i < 6000 && !f(); i++) await new Promise(ok => window.setTimeout(ok, 10)); if (!f()) throw new Error('never happened: ' + f); };

// ---- shared pictures ----
function space(t, hue = 0) {
  g.fillStyle = '#05040F'; g.fillRect(0, 0, W, H);
  for (let i = 0; i < 3; i++) { const x = W * (.5 + .45 * Math.sin(t * .23 + i * 2.1 + hue)), y = H * (.5 + .4 * Math.cos(t * .19 + i * 1.7)), q = g.createRadialGradient(x, y, 0, x, y, Math.max(W, H) * .55); q.addColorStop(0, ['rgba(142,124,255,.2)', 'rgba(94,234,212,.13)', 'rgba(255,107,170,.11)'][i]); q.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = q; g.fillRect(0, 0, W, H); }
  g.fillStyle = '#fff'; for (let i = 0; i < 90; i++) { g.globalAlpha = .12 + .3 * Math.abs(Math.sin(t * (.4 + rnd(i)) + i)); g.beginPath(); g.arc(rnd(i) * W, (rnd(i + 99) * H + H * 4 - t * 12 * (.4 + rnd(i + 7))) % H, .7 + rnd(i + 3) * 1.4, 0, 7); g.fill(); } g.globalAlpha = 1;
}
const round = (x, y, w, h, r) => { g.beginPath(); g.roundRect(x, y, w, h, r); };
function body(x, y, w, h, r, edge, inside) {
  g.save(); g.shadowColor = 'rgba(120,110,255,.6)'; g.shadowBlur = 50; g.fillStyle = '#0B0B16'; round(x - edge, y - edge, w + 2 * edge, h + 2 * edge, r + edge); g.fill(); g.shadowBlur = 0; g.lineWidth = 2; g.strokeStyle = 'rgba(196,208,255,.55)'; g.stroke();
  round(x, y, w, h, r); g.clip(); inside(); g.restore();
}
/** Big words that spring in, [age] seconds old; [gone] 0..1 lets them fade. */
function words(text, x, y, size, age, gone = 0, shade = true) {
  if (age < 0 || gone >= 1) return; g.save(); g.globalAlpha = clamp(age * 9) * (1 - gone); g.font = `700 ${size}px Outfit`; g.textAlign = 'center'; g.textBaseline = 'middle';
  if (shade) { const q = g.createLinearGradient(0, y - size * 1.5, 0, y + size * 1.5); q.addColorStop(0, 'rgba(5,4,15,0)'); q.addColorStop(.5, 'rgba(5,4,15,.72)'); q.addColorStop(1, 'rgba(5,4,15,0)'); g.fillStyle = q; if (W > H && x !== W / 2) { } else g.fillRect(0, y - size * 1.5, W, size * 3); }
  g.translate(x, y + (1 - out(clamp(age * 4))) * 26); const k = .86 + .14 * back(clamp(age * 3.2)); g.scale(k, k);
  const lines = text.split('\n'); lines.forEach((l, i) => { const w = g.measureText(l).width, q = g.createLinearGradient(-w / 2, 0, w / 2, 0); q.addColorStop(0, '#fff'); q.addColorStop(.55, '#fff'); q.addColorStop(1, '#8CF2E4'); g.fillStyle = q; g.shadowColor = 'rgba(5,4,15,.9)'; g.shadowBlur = 24; g.fillText(l, 0, (i - (lines.length - 1) / 2) * size * 1.08); }); g.restore();
}
function alfie(x, y, r, t, happy) {
  g.save(); g.translate(x, y); const glow = g.createRadialGradient(0, 0, r * .6, 0, 0, r * 2.2); glow.addColorStop(0, 'rgba(142,124,255,.55)'); glow.addColorStop(1, 'rgba(142,124,255,0)'); g.fillStyle = glow; g.fillRect(-r * 3, -r * 3, r * 6, r * 6);
  const q = g.createRadialGradient(-r * .35, -r * .4, r * .1, 0, 0, r); q.addColorStop(0, '#8E7CFF'); q.addColorStop(1, '#1B1244'); g.fillStyle = q; g.beginPath(); g.arc(0, 0, r, 0, 7); g.fill(); g.fillStyle = g.strokeStyle = '#fff'; g.lineCap = 'round';
  for (const s of [-1, 1]) { g.beginPath(); if (happy) { g.lineWidth = r * .09; g.moveTo(s * r * .31 - r * .17, 0); g.quadraticCurveTo(s * r * .31, -r * .3, s * r * .31 + r * .17, 0); g.stroke(); } else { g.ellipse(s * r * .31, -r * .07, r * .17, r * .2 * ((t % 2.9) < .12 ? .15 : 1), 0, 0, 7); g.fill(); } }
  g.lineWidth = r * .06; g.beginPath(); g.moveTo(-r * .15, r * .27); g.quadraticCurveTo(0, r * .42, r * .15, r * .27); g.stroke(); g.restore();
}

// ---- One Glass: three phones, one of them the first ----
async function glass() {
  const PW = 286, PH = 610, STEP = 320, frames = [];
  const host = await page('/glass.html?role=host', PW, PH); window.host = host;
  const all = [host]; for (let i = 0; i < 2; i++) { const w = await page('/glass.html?role=client', PW, PH); w.document.getElementById('join').click(); all.push(w); }
  let clock = 0; const step = () => { for (const w of all) w.__step(1000 / FPS); };
  for (let i = 0; i < 20; i++) step();
  const world = host.eval('world'); if (world.ds.length !== 3) throw new Error('phones: ' + world.ds.length);
  const lay = () => { for (const d of world.ds) Object.assign(d, {a: 0, x: d.seat * STEP, y: 0, lined: true}); world.settle(); };
  /** The page only spreads its balls over the first phone; here they start on all three. */
  const spread = () => { world.b.forEach((b, i) => { if (!i) return; const d = world.ds[i % 3]; b.x = d.x + 40 + rnd(i * 3) * (PW - 80); b.y = 80 + rnd(i * 5) * (PH - 160); b.vx = rnd(i) * 80 - 40; b.vy = rnd(i + 40) * 80 - 40; }); };
  lay(); world.begin(); spread(); const him = () => world.b[0];
  Object.assign(him(), {x: 150, y: 380, vx: 700, vy: -200});
  const plain = world.tell.bind(world); world.tell = (e, x, y, p, more) => { plain(e, x, y, p, more); if (e !== 'join') heard.push({e: 'g-' + e, t: clock, p}); };
  for (let i = 0; i < 8; i++) step();

  // A real finger on whichever screen he is on: down on him, four quick steps, up.
  let flick = null; const touch = (kind, w, x, y) => w.document.getElementById('gl').dispatchEvent(new w.PointerEvent(kind, {pointerId: 7, clientX: x, clientY: y, bubbles: true, cancelable: true}));
  function swipe(dx, dy) { const b = him(), d = world.ds.find(d => b.x >= d.x - 20 && b.x < d.x + PW + 20) || world.ds[1], x = clamp(b.x - d.x, 90, 196), y = clamp(b.y, 150, 460); flick = {w: all[d.id], x, y, dx, dy, k: 0}; touch('pointerdown', flick.w, x, y); heard.push({e: 'flick', t: clock, p: 1}); }
  const at = new Map(), when = (beat, f) => at.set(Math.round(beat * B * FPS), f);
  when(4, () => swipe(-30, -12)); when(8, () => swipe(31, 8));
  when(12, () => { world.pick('ripple'); spread(); Object.assign(him(), {x: STEP + 143, y: 270, vx: 0, vy: 0}); });
  when(13, () => world.thump(45, 470, 1)); when(15, () => world.thump(STEP * 2 + 240, 150, 1)); when(17, () => world.thump(STEP + 143, 560, 1));
  when(20, () => { world.pick('pour'); world.fall = [-.25, 1]; });
  when(21, () => { world.fall = [1, .34]; heard.push({e: 'tip', t: clock, p: 1}); }); when(24.5, () => { world.fall = [-1, .34]; heard.push({e: 'tip', t: clock, p: 1}); });
  let n = 0, phone = 0, cam = null;
  return {
    step() {
      clock = n / FPS; at.get(n)?.();
      if (flick) { flick.k++; if (flick.k <= 4) touch('pointermove', flick.w, flick.x + flick.dx * flick.k, flick.y + flick.dy * flick.k); else { touch('pointerup', flick.w, flick.x + flick.dx * 4, flick.y + flick.dy * 4); flick = null; } }
      step(); n++;
      const now = Math.floor(clamp(him().x / STEP, 0, 2)); if (now !== phone && world.mode === 'space') heard.push({e: 'cross', t: clock, p: 1}); phone = now;
    },
    draw(beat, t) {
      space(t);
      // Close on him as he jumps the gap, then back to see all three.
      const b = him(), fx = clamp(b.x, 170, 756), fy = clamp(b.y, 180, 430), reveal = io(part(beat, 2.6, 5.2));
      let x = lerp(fx, 463, reveal), y = lerp(fy, 286, reveal), z = lerp(1.75, .93, reveal), turn = 0;
      cam = cam && beat < 2.6 ? [lerp(cam[0], x, .28), lerp(cam[1], y, .28)] : [x, y]; [x, y] = cam;
      if (beat >= 12) [x, y, z, turn] = glide([[12, 390, 290, 1.02, 0], [13, 390, 290, 1.02, 0], [15.5, 463, 286, .93, 0], [20, 463, 286, .97, 0]], beat);
      if (beat >= 20) [x, y, z, turn] = glide([[20, 320, 300, .95, 0], [21, 320, 300, .95, 0], [23.5, 463, 308, .87, .08], [24.5, 463, 308, .88, .08], [27, 463, 310, .88, -.08], [28, 463, 310, .89, -.08]], beat);
      let punch = 0; for (const k of [0, 4, 8, 12, 13, 17, 20, 21, 24.5]) if (beat >= k) punch += .022 * Math.exp(-(beat - k) * 3.2);
      g.save(); g.translate(W / 2, H / 2 + 40 * reveal); g.rotate(turn); g.scale(z * (1 + punch), z * (1 + punch)); g.translate(-x, -y);
      for (const d of world.ds) body(d.x, d.y, PW, PH, 34, 10, () => { const doc = all[d.id].document; for (const id of ['gl', 'top']) g.drawImage(doc.getElementById(id), d.x, d.y, PW, PH); });
      g.restore();
    }
  };
}

// ---- Beat Blades: the app's own song, hard, two hands that a robot holds ----
async function blades(w, h) {
  const win = await page('/blades.html?role=blades', w, h), say = id => win.document.getElementById(id);
  say('go').click(); await until(() => win.eval('scene') === 'play');
  const play = win.eval('play'), song = win.eval('song'), Bl = win.eval('Blades'), t = () => win.eval('ac.currentTime - startAt');
  const T0 = song.beats.reduce((a, q) => Math.abs(q - (.5 + 32 * B)) < Math.abs(a - (.5 + 32 * B)) ? q : a);
  let clock = 0; const plain = play.tell.bind(play); play.tell = (e, n, more) => { plain(e, n, more); if (t() > T0 - .05) { heard.push({e: 'b-' + e, t: t() - T0, p: n.h}); if (e === 'cut') cuts.push({block: n.t, cut: t(), song: T0}); } };
  // Where each hand is: each block is crossed, the way its arrow points, just after its beat; between, the hand winds up.
  const hands = [0, 1].map(hand => play.n.filter(q => q.h === hand).map((q, i) => { const a = q.a === -1 ? (i % 2 ? Math.PI / 2 : -Math.PI / 2) : q.a, v = [Math.cos(a), Math.sin(a)]; let bx = -v[1], by = v[0]; if ((hand ? -1 : 1) * bx + .2 * by < 0) { bx = -bx; by = -by; } return {t: q.t + .045, c: [q.x + .5, q.y + .5], v, blade: Math.atan2(by + .25, bx)}; }));
  const SPEED = 12, FROM = -.75, TO = .7;
  function where(list, st) {
    const end = (s, u) => ({p: [s.c[0] + s.v[0] * u, s.c[1] + s.v[1] * u], blade: s.blade});
    let i = list.findIndex(s => s.t + TO / SPEED >= st); if (i < 0) return end(list[list.length - 1], TO);
    const s = list[i], start = s.t + FROM / SPEED; if (st >= start) return end(s, (st - s.t) * SPEED);
    const a = i ? end(list[i - 1], TO) : end(s, FROM), b = end(s, FROM), from = i ? list[i - 1].t + TO / SPEED : start - 1, k = io(part(st, from, start)), wind = Math.sin(k * Math.PI) * .35;
    let turn = Math.atan2(Math.sin(b.blade - a.blade), Math.cos(b.blade - a.blade));
    return {p: [lerp(a.p[0], b.p[0], k) - s.v[0] * wind, lerp(a.p[1], b.p[1], k) - s.v[1] * wind], blade: a.blade + turn * k};
  }
  const step = () => {
    win.__t += 1000 / FPS; const st = t();
    win.bladesHands(hands.map((l, i) => { const q = where(l, st), d = [Math.cos(q.blade), Math.sin(q.blade)], hilt = [q.p[0] - d[0] * 1.55, q.p[1] - d[1] * 1.55]; return [(hilt[0] - 2) / 6.4 + .5, .5 - (hilt[1] - 1.6) / 5.4, d[0], -d[1]]; }), 0, 1);
    win.__step(0); clock = st - T0;
  };
  while (t() < T0 - 1 / FPS - .001) step();
  return {
    step, T0,
    draw(cx, cy, zoom, turn = 0) {
      g.save(); g.fillStyle = '#05040F'; g.fillRect(0, 0, W, H); g.translate(W / 2, H / 2); g.rotate(turn); g.scale(zoom, zoom); g.translate(-cx * W, -cy * H);
      for (const id of ['gl', 'top']) g.drawImage(say(id), 0, 0, W, H); g.restore();
    },
    /** The page's score and run, which it keeps in the page and not in the picture. */
    hud() {
      const k = W / w; g.save(); g.textAlign = 'center'; g.textBaseline = 'top'; g.shadowColor = '#05040F'; g.shadowBlur = 20; g.fillStyle = '#F4F1FF'; g.font = `700 ${36 * k}px Outfit`; g.fillText(say('score').textContent, W / 2, 16 * k);
      g.font = `700 ${16 * k}px Outfit`; g.fillStyle = '#D6CDF2'; g.fillText(say('combo').textContent, W / 2, 56 * k); g.shadowBlur = 0; const bw = 180 * k; g.fillStyle = 'rgba(255,255,255,.14)'; round(W / 2 - bw / 2, 82 * k, bw, 5 * k, 3 * k); g.fill();
      const q = g.createLinearGradient(W / 2 - bw / 2, 0, W / 2 + bw / 2, 0); q.addColorStop(0, '#FF5C8A'); q.addColorStop(1, '#4FC3FF'); g.fillStyle = q; round(W / 2 - bw / 2, 82 * k, bw * play.life, 5 * k, 3 * k); g.fill(); g.restore();
    }
  };
}

// ---- Skate: the big screen's page, fed by the app's own game (film-engines.kt) ----
async function skate() {
  const lines = (await (await fetch('/data/skate.jsonl')).text()).split('\n'), win = await page('/skate.html?role=skate', 640, 360), $ = i => win.document.getElementById(i);
  let n = 0, was = 0, clock = 0; const START = Math.round(2.4 * FPS);
  const step = () => { const data = lines[n++]; win.__phone.onmessage({data}); const S = JSON.parse(data); for (const [i, b] of S.e) if (i > was) { was = i; if (n > START) heard.push({e: 's-' + b, t: (n - START) / FPS, p: 1}); } win.__step(1000 / FPS); };
  while (n < START) step();
  return {
    step,
    draw(zoom, t) {
      g.save(); g.translate(W / 2, H * .95); g.scale(zoom, zoom); g.translate(-W / 2, -H * .95); g.drawImage($('gl'), 0, 0, W, H);
      const m = /translate\(([-\d.]+)px, *([-\d.]+)px\) rotate\(([-\d.]+)deg\) scale\(([\d.]+)\)/.exec($('him').style.transform);
      if (m) { const k = W / 640; g.translate(m[1] * k, m[2] * k); g.rotate(m[3] * Math.PI / 180); g.scale(m[4] * k, m[4] * k); g.drawImage($('him'), -220, -220, 440, 440); } g.restore();
      const k = W / 640; g.save(); g.textBaseline = 'top'; g.fillStyle = '#F4F1FF'; g.shadowColor = '#05040F'; g.shadowBlur = 16; g.font = `700 ${28 * k}px Outfit`; g.textAlign = 'left'; g.fillText($('score').textContent, 26 * k, 14 * k); g.textAlign = 'right'; g.fillText($('left').textContent, W - 26 * k, 14 * k);
      if ($('said').classList.contains('on')) { g.textAlign = 'center'; g.font = `700 ${30 * k}px Outfit`; g.fillStyle = $('said').classList.contains('win') ? '#7DF3E6' : '#F4F1FF'; g.fillText($('said').textContent, W / 2, 68 * k); } g.restore();
    }
  };
}

// ---- Cymatics: the app's own plate and sand (film-engines.kt), drawn as PlateScene.draw does ----
async function sand() {
  const buf = await (await fetch('/data/sand.bin')).arrayBuffer(), hz = (await (await fetch('/data/sand.bin.hz')).text()).split(' ').map(Number), v = new DataView(buf), SIZE = 45000;
  let n = -1;
  return {
    step() { n++; },
    draw(x, y, side) {
      const k = n / FPS < 2 * B ? 0 : Math.min(hz.length - 1, 1 + Math.floor((n / FPS - 2 * B) / (3 * B))), hue = ((Math.log2(hz[k] / 261.63) % 1 + 1) % 1 * 360 + 190) % 360, colour = a => `hsla(${hue},100%,70%,${a})`;
      const glow = g.createRadialGradient(x, y, 0, x, y, side * .86); glow.addColorStop(0, colour(.36)); glow.addColorStop(1, colour(0)); g.fillStyle = glow; g.fillRect(x - side, y - side, side * 2, side * 2);
      body(x - side / 2, y - side / 2, side, side, side * .035, 3, () => {
        const q = g.createLinearGradient(x - side / 2, y - side / 2, x + side / 2, y + side / 2); q.addColorStop(0, '#1B2030'); q.addColorStop(.5, '#0B0E18'); q.addColorStop(1, '#171B29'); g.fillStyle = q; g.fillRect(x - side / 2, y - side / 2, side, side);
        const base = Math.min(n, buf.byteLength / SIZE - 1) * SIZE, dot = side / 300, colours = ['#FFE9C4', colour(1), colour(.55)];
        for (const kind of [2, 1, 0]) { g.fillStyle = colours[kind]; const s = dot * (kind ? 1.1 : 1.3); for (let i = 0; i < 9000; i++) { const o = base + i * 5; if (v.getUint8(o + 4) !== kind) continue; g.fillRect(x - side / 2 + v.getInt16(o, true) / 30000 * side - s / 2, y - side / 2 + v.getInt16(o + 2, true) / 30000 * side - s / 2, s, s); } }
      });
    }
  };
}

// ---- the watch: its real screens, as the app's tests draw them ----
async function watch() {
  const faces = await Promise.all(['watch-face-galaxy', 'watch-pulse', 'watch-face-liquid'].map(n => picture(`/shots/${n}.png`)));
  return {
    step() {},
    draw(beat) {
      faces.forEach((im, i) => {
        const k = back(part(beat, i * .5 - .2, i * .5 + 1.3)), big = i === 1, r = (big ? 196 : 148) * (1 + (big ? .035 * Math.exp(-(beat % 1) * 5) : 0)), x = W / 2 + (i - 1) * 372 + (i - 1) * (1 - k) * 300, y = 318 + (1 - k) * 420 + Math.sin(beat * .9 + i) * 6;
        g.save(); g.translate(x, y); g.rotate((i - 1) * .07); g.fillStyle = '#17152B'; round(-r * .48, -r * 1.75, r * .96, r * 3.5, r * .3); g.fill(); g.restore();
        body(x - r, y - r, r * 2, r * 2, r, 16, () => { g.fillStyle = '#000'; g.fillRect(x - r, y - r, r * 2, r * 2); g.drawImage(im, x - r, y - r, r * 2, r * 2); });
      });
    }
  };
}

// ---- the three films ----
const FILMS = {
  async glass() {
    const a = await glass(), lines = [[0, 11.4, 'Three phones. One screen.'], [12.6, 19.5, 'One tap. Every phone.'], [20.6, 29, 'Tip them. It pours.']];
    return {w: 1280, h: 720, beats: 28, frame(beat, t) { a.step(); a.draw(beat, t); for (const [from, to, s] of lines) if (beat >= from && beat < to) words(s, W / 2, 60, 56, (beat - from) * B + .12, part(beat, to - .5, to)); }};
  },
  async blades() {
    W = 720; H = 1280; const a = await blades(360, 640);
    // A new view on every other beat of the bar: wide, one hand close, wide, the other close.
    const shots = [[.5, .5, 1], [.5, .54, 1.34], [.5, .51, 1.08], [.36, .55, 1.55], [.5, .5, 1], [.64, .55, 1.55], [.5, .54, 1.3]];
    return {w: 720, h: 1280, beats: 23.9, frame(beat) {
      a.step(); const bar = Math.floor(beat / 4), half = beat % 4 >= 2, s = shots[(bar * 2 + half) % shots.length], into = beat % 2, punch = 1 + .05 * Math.exp(-(beat % 1) * 6) + into * .018, roll = (s[0] - .5) * .25 * (1 - into * .12);
      a.draw(s[0], s[1], s[2] * punch, roll); a.hud();
      if (beat < 7.5) words('Slice to the beat', W / 2, 1150, 66, beat * B + .1, part(beat, 7, 7.5));
      if (beat >= 16) words('Your hands\nare the blades', W / 2, 1130, 66, (beat - 16) * B);
    }};
  },
  async trailer() {
    W = 1280; H = 720; const gl = await glass(), bl = await blades(640, 360), sk = await skate(), sa = await sand(), wa = await watch();
    // The second One Glass shot comes later in that scene: it is wound on unseen, and what was heard meanwhile is dropped.
    let wound = false; const wind = beat => { if (wound) return; wound = true; const n = heard.length; for (let i = Math.round(8 * B * FPS); i < Math.round(beat * B * FPS); i++) gl.step(); heard.length = n; };
    // [from, to (beats), what is shown, words]. u counts beats within the shot.
    const shots = [
      [0, 8, (u, t) => { gl.step(); gl.draw(u, t); }, 'Three phones. One screen.'],
      [8, 14, (u, t) => { wind(21); gl.step(); gl.draw(21 + u, t); }, 'Tip them. It pours.'],
      [14, 26, u => { bl.step(); const s = [[.5, .5, 1], [.46, .52, 1.16], [.5, .5, 1.04], [.54, .52, 1.16]][Math.floor(u / 3) % 4]; bl.draw(s[0], s[1], s[2] * (1 + .04 * Math.exp(-(u % 1) * 6) + (u % 3) * .012)); }, 'Slice to the beat.'],
      [26, 38, (u, t) => { sk.step(); sk.draw(1.14 + .006 * u + .03 * Math.exp(-(u % 4) * 4), t); }, 'Your phone is the board.'],
      [38, 48, (u, t) => { sa.step(); space(t, 2); const k = back(part(u, 0, 1.2)); sa.draw(W * .66, H / 2, 560 * (.9 + .1 * k) + u * 4); words('Sound draws\nin sand.', W * .21, H / 2, 72, u * B, part(u, 9.6, 10), false); }, ''],
      [48, 56, (u, t) => { space(t, 4); wa.draw(u); }, 'And on your wrist.'],
      [56, 64, (u, t) => { space(t, 1); const k = back(part(u, 0, 1.6)), hop = Math.abs(Math.sin(u * Math.PI / 2)) * 26 * Math.exp(-u * .25); alfie(W / 2, lerp(-200, 270, k) - hop, 118 + 3 * Math.exp(-(u % 1) * 5), t, u > 3); words('Ultimate', W / 2, 505, 132, (u - 1) * B, 0, false); words('Meet Alfie.', W / 2, 615, 46, (u - 3) * B, 0, false); }, '']];
    return {w: 1280, h: 720, beats: 64, marks: shots.map(s => s[0]), frame(beat, t) {
      const shot = shots.find(s => beat < s[1] - 1e-6) || shots[shots.length - 1], [from, to, draw, text] = shot, u = Math.max(0, beat - from);
      const mark = heard.length; draw(u, t);
      for (let i = mark; i < heard.length; i++) heard[i].t = t;
      if (text) words(text, W / 2, from === 26 ? 678 : from === 48 ? 650 : from === 14 ? 648 : 60, from === 26 ? 52 : 60, u * B, part(u, to - from - .4, to - from));
    }};
  }
};
async function prepare(name) {
  await document.fonts.load('700 100px Outfit'); [W, H] = name === 'blades' ? [720, 1280] : [1280, 720]; c.width = W; c.height = H;
  film = await FILMS[name](); film.name = name; return {frames: Math.round(film.beats * B * FPS)};
}
function frame(i, keep) {
  const t = i / FPS, n = heard.length; film.frame(t / B, t);
  if (film.name === 'glass') for (let k = n; k < heard.length; k++) heard[k].t = t;
  return keep ? c.toDataURL('image/jpeg', .95) : null;
}
const report = () => ({bpm: BPM, frames: film ? Math.round(film.beats * B * FPS) : 0, marks: film.marks || [], heard, cuts});

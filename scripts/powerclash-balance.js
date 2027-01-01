// Computer against computer, many times: do matches end, and does a better level win?
const C = require('../app/src/main/assets/powerclash-core.js');
for (const [a, b] of [['hard', 'easy'], ['easy', 'hard'], ['normal', 'normal'], ['hard', 'normal']]) {
  let w = [0, 0], unfinished = 0, secs = 0, clashes = 0, morphs = 0;
  for (let n = 0; n < 30; n++) {
    const m = C.match(0, 1), mem = [{}, {}];
    while (m.over == null && m.t < 400) {
      C.step(m, [C.think(m, 0, a, mem[0]), C.think(m, 1, b, mem[1])]);
      for (const e of m.events) { if (e.k === 'clash') clashes++; if (e.k === 'morph') morphs++; }
      m.events.length = 0;
      for (const f of m.f) if (![f.x, f.y, f.hp, f.ki].every(Number.isFinite)) throw new Error('bad number');
    }
    if (m.over == null) unfinished++; else w[m.over]++;
    secs += m.t;
  }
  console.log(a, 'v', b, 'wins', w.join('/'), 'unfinished', unfinished, 'avg', Math.round(secs / 30) + 's', 'clashes', (clashes / 30).toFixed(1), 'transforms', (morphs / 30).toFixed(1));
}

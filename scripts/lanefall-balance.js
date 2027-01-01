const L = require('../app/src/main/assets/lanefall-core.js');
function play(levels, seed) { const g = L.newGame(levels, seed); const n = Math.round(1200 / L.DT); let i = 0; for (; i < n && g.winner < 0; i++) { levels.forEach((l, p) => l !== 'idle' && L.think(g, p, l)); L.step(g); g.events.length = 0; } return g; }
for (const m of [['normal','idle'], ['easy','easy'], ['normal','normal'], ['hard','hard'], ['hard','easy'], ['normal','easy'], ['hard','normal'], ['normal','normal','normal','normal']]) {
  const wins = m.map(() => 0); let time = 0, over = 0, N = 12, last;
  for (let s = 1; s <= N; s++) { const g = play(m, s * 7919); if (g.winner >= 0) { wins[g.winner]++; over++; } time += g.t; last = g; }
  console.log(m.join(' v '), 'wins', wins.join('/'), 'finished', over + '/' + N, 'avg min', (time / N / 60).toFixed(1), 'lives', last.players.map(p => p.lives).join('/'), 'income', last.players.map(p => p.income).join('/'));
}

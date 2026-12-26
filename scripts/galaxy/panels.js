// The README's wide pictures: the app's own screens (docs/screenshots) standing in its galaxy. node scripts/galaxy/panels.js [name]
const { chromium } = require('playwright'); const fs = require('fs'); const path = require('path'); const { execFileSync } = require('child_process');
const { pictures } = require('./galaxy.js'); const root = path.join(__dirname, '../..'); const D = path.join(root, 'docs/screenshots/'), O = path.join(root, 'docs/readme/');
const W = 1600, H = 900;
const PANELS = {
  home: { t: 40, shots: ['galaxy-home', 'start-menu', 'toy-honey', 'day-thread'] },
  alfie: { t: 210, shots: ['helper-outfits', 'play-pool-break', 'voice-answer', 'glow-plugged-in'] },
  tools: { t: 520, shots: ['capture-camera', 'shade', 'drive_signs', 'storage'] },
  senses: { t: 300, shots: ['echo-hand', 'echo-dial', 'echo-play', 'room-backpack'] },
  watch: { t: 90, round: true, shots: ['watch-face-galaxy', 'watch-face-orbit', 'watch-face-liquid', 'watch-app'] },
};
(async () => {
  const names = process.argv[2] ? [process.argv[2]] : Object.keys(PANELS); const h = n => PANELS[n].round ? 560 : H;
  const skies = await pictures(names.map(n => ({ w: W, h: h(n), px: 2, t: PANELS[n].t }))); const b = await chromium.launch();
  for (const [k, n] of names.entries()) {
    const q = PANELS[n]; const p = await b.newPage({ viewport: { width: W, height: h(n) } }); const url = f => 'data:image/png;base64,' + (Buffer.isBuffer(f) ? f : fs.readFileSync(f)).toString('base64');
    const lift = [18, -14, 14, -18];
    await p.setContent(`<style>*{margin:0;box-sizing:border-box}body{width:${W}px;height:${h(n)}px;overflow:hidden;background:url(${url(skies[k])});display:flex;align-items:center;justify-content:center;gap:${q.round ? 36 : 44}px}
      .f{position:relative;flex:none;overflow:hidden;background:#05070f;box-shadow:0 30px 70px #000b,0 0 0 2px #ffffff2e,0 0 60px #6e8cff40}.f img{display:block;width:100%;height:100%;object-fit:cover;object-position:top}
      .p{width:336px;height:728px;border-radius:44px;border:9px solid #0a0d18}.p img{border-radius:34px}.c{width:352px;height:388px;border-radius:44px;border:9px solid #0a0d18}.w{width:344px;height:344px;border-radius:50%;border:12px solid #0a0d18}.w img{border-radius:50%}</style>` +
      q.shots.map((s, i) => `<div class="f ${q.round ? 'w' : s.startsWith('echo-') ? 'c' : 'p'}" style="transform:translateY(${lift[i]}px)"><img src="${url(D + s + '.png')}"></div>`).join(''));
    await p.evaluate(() => Promise.all([...document.images].map(i => i.decode()))); const t = O + n + '.png'; await p.screenshot({ path: t }); await p.close();
    execFileSync('python3', ['-c', 'import sys\nfrom PIL import Image\nImage.open(sys.argv[1]).convert("RGB").save(sys.argv[2],quality=84,method=6)', t, O + n + '.webp']); fs.unlinkSync(t);
  }
  await b.close();
})();

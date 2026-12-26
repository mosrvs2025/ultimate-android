// The moving banner at the top of the README: Alfie in the app's own galaxy, sending out rings. node scripts/galaxy/hero.js docs/readme/hero.webp
const { chromium } = require('playwright'); const fs = require('fs'); const os = require('os'); const path = require('path'); const { execFileSync } = require('child_process');
const { pictures } = require('./galaxy.js'); const root = path.join(__dirname, '../..'); const out = process.argv[2]; const still = process.argv[3];
const W = 1200, H = 520, N = still ? 1 : 60, SEC = 5, AX = W * 0.5, AY = 196;
(async () => {
  const at = i => 40 + 9 * i / N; // seconds of sky
  const rings = i => { const t = SEC * i / N; return [0, 2.5].map(s => { const a = (t - s + SEC) % SEC; return a < 1.8 ? [AX, AY, a, 1] : [0, 0, 0, 0]; }); };
  const how = (i, t) => ({ w: W, h: H, px: 1.6, t, rings: rings(i), lean: [0.5 * Math.sin(6.2832 * i / N), 0.3 * Math.cos(6.2832 * i / N)] });
  const list = []; for (let i = 0; i < N; i++) list.push(how(still ? 20 : i, at(still ? 20 : i))); const fade = still ? 0 : 14; for (let k = 0; k < fade; k++) list.push(how(N - fade + k, at(k - fade)));
  const skies = await pictures(list);
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: W, height: H } });
  const font = f => fs.readFileSync(path.join(root, 'app/src/main/res/font/' + f), 'base64');
  await p.setContent(`<style>@font-face{font-family:O;font-weight:700;src:url(data:font/ttf;base64,${font('outfit_bold.ttf')})}@font-face{font-family:O;font-weight:500;src:url(data:font/ttf;base64,${font('outfit_medium.ttf')})}
  *{margin:0}body{width:${W}px;height:${H}px;overflow:hidden;position:relative;font-family:O;color:#fff;text-align:center;background:#060912}img{position:absolute;inset:0;width:100%;height:100%}#dim{position:absolute;inset:0;background:radial-gradient(ellipse 62% 40% at 50% 80%,rgba(4,6,16,.62),transparent 75%)}
  svg{position:absolute;left:${AX - 105}px;top:${AY - 105}px;width:210px;height:210px;overflow:visible;filter:drop-shadow(0 0 34px rgba(110,140,255,.75))}
  h1{position:absolute;top:312px;width:100%;font-size:92px;letter-spacing:-1px;line-height:1;background:linear-gradient(90deg,#7df3e6,#fff 45%,#b9adff);-webkit-background-clip:text;color:transparent;filter:drop-shadow(0 4px 18px rgba(0,0,0,.55))}p{position:absolute;top:416px;width:100%;font-size:27px;font-weight:500;color:#dce6ff;text-shadow:0 2px 12px #000a}</style>
  <img id=a><img id=b style="opacity:0"><div id=dim></div><svg id=s viewBox="24 24 60 60"><defs><linearGradient id=g x1=0 y1=0 x2=1 y2=1><stop offset=0 stop-color="#3FE0CC"/><stop offset=.5 stop-color="#4F8DFF"/><stop offset=1 stop-color="#9A6BFF"/></linearGradient><radialGradient id=d cx=.36 cy=.26 r=.75><stop offset=0 stop-color="#2A3754"/><stop offset=.6 stop-color="#0E1424"/><stop offset=1 stop-color="#080B15"/></radialGradient></defs>
  <circle cx=54 cy=54 r=29 fill="url(#d)" stroke="url(#g)" stroke-width=2.4 /><path d="M34,41 Q38.5,32.5 47,29.5" fill=none stroke="#fff" stroke-opacity=.4 stroke-width=2.6 stroke-linecap=round /><g id=e fill="#fff"><rect id=l x=41 width=11.5 rx=5.75 /><rect id=r x=56.5 width=11.5 rx=5.75 /></g><path d="M48,64.5 Q54.5,71.5 61,64.5" fill=none stroke="#fff" stroke-width=3 stroke-linecap=round /></svg>
  <h1>Ultimate</h1><p>Your phone, alive.</p>`);
  await p.evaluate(() => document.fonts.ready); const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'hero')); const url = d => 'data:image/png;base64,' + d.toString('base64');
  for (let i = 0; i < N; i++) {
    const k = i - (N - fade); await p.evaluate(async ({ a, b, o, t }) => {
      const A = document.getElementById('a'), B = document.getElementById('b'); A.src = a; await A.decode(); if (b) { B.src = b; await B.decode(); } B.style.opacity = b ? o : 0;
      const w = 6.2832 * t, lid = Math.min(1, Math.max(0.1, Math.abs(((t + 0.35) % 0.5) - 0.42) * 26)), h = 19 * lid, y = 50 - h / 2 + 1.2 * Math.cos(w), x = 1.6 * Math.sin(w);
      for (const id of ['l', 'r']) { const n = document.getElementById(id); n.setAttribute('height', h); n.setAttribute('y', y); n.setAttribute('transform', 'translate(' + x + ' 0)'); }
      document.getElementById('s').style.transform = 'translateY(' + (6 * Math.sin(w)) + 'px)';
    }, { a: url(skies[i]), b: fade && k >= 0 ? url(skies[N + k]) : null, o: fade ? (k + 1) / (fade + 1) : 0, t: still ? 0.3 : i / N });
    await p.screenshot({ path: path.join(dir, String(i).padStart(3, '0') + '.png') });
  }
  await b.close(); fs.mkdirSync(path.dirname(out), { recursive: true });
  execFileSync('python3', ['-c', `import sys,glob\nfrom PIL import Image\nf=[Image.open(x).convert('RGB') for x in sorted(glob.glob(sys.argv[1]+'/*.png'))]\nf[0].save(sys.argv[2],save_all=True,append_images=f[1:],duration=${Math.round(1000 * SEC / 60)},loop=0,quality=62,method=4)`, dir, out]); fs.rmSync(dir, { recursive: true });
})();

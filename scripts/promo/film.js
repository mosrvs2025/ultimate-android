// node scripts/promo/film.js glass|blades|trailer OUT_DIR [seconds,seconds,...]
// Plays the app's real pages in a browser, one picture at a time, and pipes the pictures into ffmpeg. With seconds,
// only those pictures are kept, as stills. OUT_DIR holds skate.jsonl and sand.bin (see film-engines.kt).
const {chromium} = require('playwright'), fs = require('fs'), path = require('path'), {spawn} = require('child_process');
const [, , name, out, stills] = process.argv, root = path.join(__dirname, '../..'), read = f => fs.readFileSync(path.join(root, f));
(async () => {
  const browser = await chromium.launch({args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader']});
  const context = await browser.newContext({viewport: {width: 1280, height: 1280}, deviceScaleFactor: 2});
  await context.addInitScript({path: path.join(__dirname, 'film-clock.js')});
  await context.route('http://app.local/**', route => {
    const p = new URL(route.request().url()).pathname.slice(1), file = p.startsWith('shots/') ? 'docs/screenshots/' + p.slice(6) : p === 'font.ttf' ? 'app/src/main/res/font/outfit_bold.ttf' : 'app/src/main/assets/' + (p === 'core.js' ? 'glass-core.js' : p);
    if (p === 'film') return route.fulfill({contentType: 'text/html', body: '<style>@font-face{font-family:Outfit;src:url(/font.ttf)}body{margin:0;background:#000}iframe{position:absolute;border:0;left:0;top:0}canvas{position:relative;z-index:1}</style><canvas id=c></canvas>'});
    if (p.startsWith('data/')) return route.fulfill({body: fs.readFileSync(path.join(out, p.slice(5)))});
    return fs.existsSync(path.join(root, file)) ? route.fulfill({body: read(file), contentType: {html: 'text/html', js: 'text/javascript', png: 'image/png', ttf: 'font/ttf'}[file.split('.').pop()]}) : route.fulfill({status: 404, body: ''});
  });
  const page = await context.newPage(); page.on('pageerror', e => console.log('page:', e.message)); page.on('console', m => m.type() === 'error' && !/404|vibrate/.test(m.text()) && console.log('console:', m.text()));
  await page.goto('http://app.local/film'); await page.addScriptTag({path: path.join(__dirname, 'film-scenes.js')});
  const info = await page.evaluate(n => prepare(n), name), frames = info.frames, want = stills && stills.split(',').map(s => Math.min(frames - 1, Math.round(s * 30)));
  const video = !want && spawn('ffmpeg', ['-v', 'error', '-y', '-f', 'image2pipe', '-framerate', '30', '-i', '-', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '14', '-pix_fmt', 'yuv420p', '-threads', '2', path.join(out, name + '-raw.mp4')], {stdio: ['pipe', 'inherit', 'inherit']});
  const t0 = Date.now(), last = want ? Math.max(...want) : frames - 1;
  for (let i = 0; i <= last; i++) {
    const url = await page.evaluate(([i, keep]) => frame(i, keep), [i, !want || want.includes(i)]);
    if (url) { const jpg = Buffer.from(url.slice(23), 'base64'); if (want) fs.writeFileSync(path.join(out, `${name}-${(i / 30).toFixed(2)}.jpg`), jpg); else if (!video.stdin.write(jpg)) await new Promise(ok => video.stdin.once('drain', ok)); }
    if (i % 60 === 0) console.log(name, i, '/', frames, Math.round((Date.now() - t0) / 1000) + 's');
  }
  if (video) { video.stdin.end(); await new Promise(ok => video.on('close', ok)); }
  fs.writeFileSync(path.join(out, name + (want ? '-stills' : '') + '.json'), JSON.stringify(await page.evaluate(() => report())));
  await browser.close();
})();

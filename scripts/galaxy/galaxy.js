// Draws the galaxy (shared/java/app/ultimate/sky/GalaxyShader.kt) without a phone, in a browser's graphics:
//   node scripts/galaxy/galaxy.js still out.png '{"w":1280,"h":640,"px":1.5,"t":40}'   one still picture, transparent where asked ("only":"stars_far")
//   node scripts/galaxy/galaxy.js face                                                    the watch face's three layers
// Needs Playwright with Chromium. The face's layers are then dimmed under the time by scripts/galaxy/face-layers.py.
const { chromium } = require('playwright'); const fs = require('fs'); const path = require('path');
const root = path.join(__dirname, '../..');
const kt = fs.readFileSync(path.join(root, 'shared/java/app/ultimate/sky/GalaxyShader.kt'), 'utf8').split('"""')[1];
const base = kt.replace(/float([234])/g, 'vec$1').replace(/half([34])/g, 'vec$1').replace('vec4 main(vec2 q)', 'vec4 sky(vec2 q)');
const gas = base.split('\n').filter(l => !/col \+= stars\(/.test(l)).join('\n').replace('vec2(0.5, 0.46)', 'vec2(0.5, 0.5)').replace('0.85 * exp(-r * r * 70.0)', '0.40 * exp(-r * r * 40.0)');
const stars = args => `${base.slice(0, base.indexOf('vec4 sky('))} vec4 sky(vec2 q) { vec3 c = stars(q + ${args}, 40.0); float a = clamp(max(c.r, max(c.g, c.b)) * 1.25, 0., 1.); return vec4(c / max(a, .001) * 1.1, a); }`;
const texts = { all: base, galaxy: gas, stars_far: stars('31.0, 14.0, 0.42, 0.85'), stars_near: stars('211.0, 62.0, 0.42, 1.7') };

async function pictures(list) {
  const b = await chromium.launch({ args: ['--use-gl=swiftshader', '--enable-webgl', '--ignore-gpu-blocklist', '--enable-unsafe-swiftshader'] });
  const p = await b.newPage(); const out = [];
  for (const v of list) out.push(Buffer.from((await p.evaluate(({ src, v }) => {
    const c = document.createElement('canvas'); c.width = v.w; c.height = v.h; const g = c.getContext('webgl', { preserveDrawingBuffer: true, premultipliedAlpha: false });
    const sh = (t, s) => { const x = g.createShader(t); g.shaderSource(x, s); g.compileShader(x); if (!g.getShaderParameter(x, g.COMPILE_STATUS)) throw new Error(g.getShaderInfoLog(x)); return x; };
    const pr = g.createProgram(); g.attachShader(pr, sh(g.VERTEX_SHADER, 'attribute vec2 a; void main() { gl_Position = vec4(a, 0., 1.); }'));
    g.attachShader(pr, sh(g.FRAGMENT_SHADER, 'precision highp float;\n' + src + `\nvoid main() { gl_FragColor = sky(vec2(gl_FragCoord.x, ${v.h}. - gl_FragCoord.y)); }`));
    g.bindAttribLocation(pr, 0, 'a'); g.linkProgram(pr); g.useProgram(pr); g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer());
    g.bufferData(g.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), g.STATIC_DRAW); g.enableVertexAttribArray(0); g.vertexAttribPointer(0, 2, g.FLOAT, false, 0, 0);
    const u = (n, ...a) => { const l = g.getUniformLocation(pr, n); if (l) g['uniform' + a.length + 'f'](l, ...a); };
    u('size', v.w, v.h); u('time', v.t); u('px', v.px); u('light', ...(v.light || [-9999, -9999])); u('glow', v.light ? 1 : 0); u('lean', ...(v.lean || [0, 0])); u('quiet', v.quiet || 0);
    u('tintA', ...(v.a || [.24, .86, .82])); u('tintB', ...(v.b || [.56, .49, 1])); (v.rings || []).forEach((r, i) => u('r' + i, ...r)); (v.glass || []).forEach((r, i) => u('glass' + i, ...r)); u('glassR', ...(v.glassR || [0, 0])); u('spin', ...(v.spin || [0, 0]));
    g.viewport(0, 0, v.w, v.h); g.drawArrays(g.TRIANGLES, 0, 3); return c.toDataURL('image/png');
  }, { src: texts[v.only || 'all'], v })).split(',')[1], 'base64'));
  await b.close(); return out;
}
module.exports = { pictures };
if (require.main === module) (async () => {
  const [what, to, how] = process.argv.slice(2);
  if (what === 'still') fs.writeFileSync(to, (await pictures([JSON.parse(how)]))[0]);
  else { const names = ['galaxy', 'stars_far', 'stars_near']; (await pictures(names.map(only => ({ only, w: 480, h: 480, px: 1.5, t: 60, quiet: 0.42 })))).forEach((d, i) => fs.writeFileSync(path.join(to || '.', names[i] + '.png'), d)); }
})();

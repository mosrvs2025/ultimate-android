const {chromium}=require('playwright'),fs=require('fs');const [,,a,b,out,mode]=process.argv;const D='docs/screenshots/';
(async()=>{const br=await chromium.launch();const p=await br.newPage();p.on('pageerror',e=>console.log('ERR',e.message));const F='app/src/main/res/font/outfit_bold.ttf';
await p.setContent(`<style>@font-face{font-family:Outfit;font-weight:700;src:url(data:font/ttf;base64,${fs.readFileSync(F,'base64')})}</style>`+fs.readFileSync(__dirname+'/page.html','utf8'));
const m={};for(const n of ['home-dial','play-pool-break','play-bowling-hit','play-hoops','glow-plugged-in','identity-scan-blueprint','toy-honey','toy-cube-turning','toy-shelf','toy-bubbles-thrown','scene-morning'])m[n]='data:image/png;base64,'+fs.readFileSync(D+(n=='home-dial'?'galaxy-home':n)+'.png','base64') // the home of 3.57;
await p.evaluate(async m=>{await document.fonts.load('700 100px Outfit');await load(m);T.scanY=236*528/528*(T['identity-scan-blueprint'].width/528)},m);
if(process.env.LINES){await p.addScriptTag({path:__dirname+'/short.js'});await p.evaluate(q=>setTL(q),JSON.parse(fs.readFileSync(process.env.LINES,'utf8')))}
const ts=mode=='stills'?a.split(',').map(Number):Array.from({length:b-a},(_,i)=>(+a+i)/30);
for(let i=0;i<ts.length;i++){const u=await p.evaluate(t=>{draw(t);return c.toDataURL('image/jpeg',.93)},ts[i]);fs.writeFileSync(`${out}/${mode=='stills'?String(i).padStart(2,'0'):String(+a+i).padStart(5,'0')}.jpg`,Buffer.from(u.slice(23),'base64'))}
await br.close()})()

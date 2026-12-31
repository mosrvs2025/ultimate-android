// Put into every page of the app before its own scripts: time stands still until the film asks for the next picture,
// and the phone, the sound and the network the page expects are stood in for.
(() => {
  if (window === top) return;
  let raf = [], timers = [], ids = 0, seed = 12345; window.__t = 1000;
  performance.now = () => __t; Date.now = () => 17e11 + __t;
  Math.random = () => (seed = seed * 16807 % 2147483647) / 2147483647;
  window.requestAnimationFrame = f => raf.push(f);
  window.setTimeout = (f, ms = 0, ...a) => { timers.push({id: ++ids, at: __t + ms, f: () => f(...a)}); return ids; };
  window.clearTimeout = id => { timers = timers.filter(q => q.id !== id); };
  window.__step = ms => { __t += ms; for (;;) { timers.sort((a, b) => a.at - b.at); if (!timers.length || timers[0].at > __t) break; timers.shift().f(); } const l = raf; raf = []; for (const f of l) f(__t); };

  const role = new URLSearchParams(location.search).get('role');
  // One Glass: the first phone's bridge to the app, and the others' web socket to it, joined up inside one page.
  if (role === 'host') window.GlassPhone = {send(to, text) { for (const [id, s] of Object.entries(top.sockets)) if (!to || +id === to) s.onmessage({data: text}); }, mode() {}, people() {}};
  if (role === 'client') { window.AudioContext = window.webkitAudioContext = undefined; window.WebSocket = class { constructor() { this.readyState = 1; this.id = ++top.joined; top.sockets[this.id] = this; window.setTimeout(() => this.onopen(), 0); } send(text) { top.host.glassHear(this.id, text); } }; }
  // Beat Blades: hands in the air, and a sound clock that runs with ours. The film's sound is made apart.
  if (role === 'blades') {
    localStorage.setItem('blades.level', 'hard'); localStorage.setItem('blades.way', 'air');
    window.BladesPhone = {ready() {}, hands() {}, buzz() {}, playing() {}, cut() {}, finished() {}, pick() {}};
    window.Worker = undefined;
    const param = () => ({value: 0, setValueAtTime() {}, linearRampToValueAtTime() {}, exponentialRampToValueAtTime() {}, cancelScheduledValues() {}});
    const node = () => ({gain: param(), frequency: param(), Q: param(), connect: x => x, disconnect() {}, start() {}, stop() {}});
    window.AudioContext = class { get currentTime() { return __t / 1000; } constructor() { this.sampleRate = 44100; this.state = 'running'; this.destination = node(); }
      createBuffer(c, n, rate) { let d = new Float32Array(n); return {duration: n / rate, sampleRate: rate, numberOfChannels: 1, copyToChannel(x) { d = x; }, getChannelData: () => d}; }
      createGain() { return node(); } createOscillator() { return node(); } createBufferSource() { return node(); } createBiquadFilter() { return node(); } createDynamicsCompressor() { return node(); } resume() {} suspend() {} };
  }
  // Skate on a big screen: what the phone would send comes from the film.
  if (role === 'skate') window.EventSource = class { constructor() { window.__phone = this; } };
})();

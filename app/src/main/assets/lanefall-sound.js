/* Lanefall's sound: every effect and the music are made here from oscillators and noise. No files. */
(function () {
  'use strict';
  var ctx = null, out = null, music = null, noise = null, on = true, last = {}, beat = 0, next = 0, tense = 0, playing = false;
  try { on = localStorage.getItem('lanefall-sound') !== 'off'; } catch (e) {}
  function wake() {
    if (!on) return;
    if (!ctx) {
      var A = window.AudioContext || window.webkitAudioContext; if (!A) return;
      ctx = new A(); out = ctx.createGain(); out.gain.value = 0.5; var comp = ctx.createDynamicsCompressor(); out.connect(comp); comp.connect(ctx.destination);
      music = ctx.createGain(); music.gain.value = 0.22; music.connect(out);
      noise = ctx.createBuffer(1, ctx.sampleRate, ctx.sampleRate); var d = noise.getChannelData(0); for (var i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
    }
    if (ctx.state === 'suspended') ctx.resume();
  }
  function tone(type, from, to, len, vol, when, bus) {
    var t = ctx.currentTime + (when || 0), o = ctx.createOscillator(), g = ctx.createGain(); o.type = type; o.frequency.setValueAtTime(from, t); if (to) o.frequency.exponentialRampToValueAtTime(Math.max(20, to), t + len);
    g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(vol, t + 0.008); g.gain.exponentialRampToValueAtTime(0.0001, t + len); o.connect(g); g.connect(bus || out); o.start(t); o.stop(t + len + 0.02);
  }
  function hiss(len, vol, from, to, when, bus, type) {
    var t = ctx.currentTime + (when || 0), s = ctx.createBufferSource(), f = ctx.createBiquadFilter(), g = ctx.createGain(); s.buffer = noise; f.type = type || 'lowpass'; f.frequency.setValueAtTime(from, t); f.frequency.exponentialRampToValueAtTime(Math.max(40, to), t + len);
    g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(0.0001, t + len); s.connect(f); f.connect(g); g.connect(bus || out); s.start(t, Math.random() * 0.5); s.stop(t + len + 0.02);
  }
  var FX = {
    bolt: function () { tone('square', 900, 320, 0.07, 0.05); },
    boom: function () { hiss(0.35, 0.4, 900, 70); tone('sine', 130, 40, 0.3, 0.3); },
    frost: function () { tone('sine', 1800, 2600, 0.18, 0.04); tone('triangle', 2400, 1600, 0.2, 0.025, 0.04); },
    zap: function () { tone('sawtooth', 1400, 90, 0.16, 0.09); hiss(0.12, 0.12, 6000, 1500, 0, null, 'highpass'); },
    pop: function () { tone('triangle', 420 + Math.random() * 200, 90, 0.11, 0.12); hiss(0.07, 0.08, 2500, 300); },
    coin: function () { tone('square', 988, 0, 0.07, 0.04); tone('square', 1319, 0, 0.16, 0.04, 0.06); },
    build: function () { tone('sine', 180, 55, 0.16, 0.35); hiss(0.1, 0.15, 1200, 200); },
    up: function () { [523, 659, 784, 1047].forEach(function (f, i) { tone('triangle', f, 0, 0.14, 0.09, i * 0.06); }); },
    send: function () { tone('sawtooth', 160, 640, 0.18, 0.08); },
    leak: function () { tone('sawtooth', 300, 80, 0.4, 0.2); tone('square', 220, 60, 0.4, 0.1, 0.05); },
    boss: function () { [0, 0.34].forEach(function (w) { tone('sawtooth', 98, 92, 0.5, 0.22, w); tone('sawtooth', 147, 139, 0.5, 0.14, w); }); },
    meteor: function () { tone('sine', 2200, 200, 0.72, 0.12); hiss(0.72, 0.1, 300, 4000, 0, null, 'bandpass'); },
    impact: function () { hiss(0.9, 0.7, 2000, 50); tone('sine', 90, 28, 0.8, 0.5); tone('square', 60, 30, 0.5, 0.15); },
    nova: function () { hiss(0.8, 0.25, 500, 7000, 0, null, 'highpass'); [1568, 2093, 2637].forEach(function (f, i) { tone('sine', f, f * 0.7, 0.7, 0.07, i * 0.05); }); },
    streak: function () { [784, 988, 1319].forEach(function (f, i) { tone('square', f, 0, 0.12, 0.06, i * 0.05); }); },
    count: function () { tone('square', 440, 0, 0.12, 0.08); }, go: function () { tone('square', 880, 0, 0.4, 0.1); tone('square', 1320, 0, 0.4, 0.06); },
    say: function () { tone('sine', 600, 900, 0.1, 0.1); },
    win: function () { [523, 659, 784, 1047, 784, 1047].forEach(function (f, i) { tone('square', f, 0, i > 3 ? 0.5 : 0.18, 0.09, i * 0.14); tone('triangle', f / 2, 0, 0.3, 0.1, i * 0.14); }); },
    lose: function () { [392, 370, 349, 262].forEach(function (f, i) { tone('triangle', f, f * 0.96, i > 2 ? 0.9 : 0.3, 0.16, i * 0.3); }); }
  };
  var QUIET = { bolt: 70, frost: 160, zap: 120, boom: 110, pop: 55, coin: 90 };
  function play(name) { if (!on || !ctx || !FX[name]) return; var now = performance.now(); if (QUIET[name] && now - (last[name] || 0) < QUIET[name]) return; last[name] = now; FX[name](); }
  // A loop in A minor: bass, a climbing figure and a drum. It picks up when you are in trouble.
  var BASS = [110, 110, 87.3, 98], ARP = [[440, 523, 659, 880], [440, 523, 659, 784], [349, 440, 523, 698], [392, 494, 587, 784]];
  function tick() {
    if (!on || !ctx || !playing || ctx.state !== 'running') return;
    var step = tense ? 0.125 : 0.15; if (next < ctx.currentTime) next = ctx.currentTime + 0.05;
    while (next < ctx.currentTime + 0.25) {
      var bar = (beat >> 4) % 4, n = beat % 16, w = next - ctx.currentTime;
      if (n % 4 === 0) { tone('triangle', BASS[bar], 0, step * 3, 0.5, w, music); tone('sine', 140, 45, 0.12, 0.6, w, music); }
      if (n % 8 === 4) hiss(0.08, 0.22, 3500, 900, w, music);
      if (n % 2 === 1 || tense) hiss(0.025, 0.1, 9000, 7000, w, music, 'highpass');
      if (n % 2 === 0) tone('square', ARP[bar][(n / 2) % 4] * (n >= 8 ? 1 : 0.5), 0, step * 1.4, 0.06, w, music);
      next += step; beat++;
    }
  }
  setInterval(tick, 80);
  window.LanefallSound = { wake: wake, play: play, music: function (yes, worried) { playing = yes; tense = worried ? 1 : 0; },
    on: function () { return on; }, toggle: function () { on = !on; try { localStorage.setItem('lanefall-sound', on ? 'on' : 'off'); } catch (e) {} if (on) wake(); else if (ctx) ctx.suspend(); return on; } };
})();

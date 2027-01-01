/* Lanefall's picture, in three.js (bundled as lanefall-three.js by scripts/fetch-three.sh). It only draws what the rules
   say; if it cannot start, the page falls back to a flat drawing. One cell of the lane is one unit. */
(function () {
  'use strict';
  var T = window.LF3; if (!T) return;
  var THREE = T.THREE, L = window.Lanefall, W = L.W, H = L.H, V = THREE.Vector3;
  var X = function (x) { return x - W / 2; }, Z = function (y) { return y - H / 2; };
  var COL = { bolt: 0xffc94a, boom: 0xff7a3d, frost: 0x6fd8ff, zap: 0xb388ff, mite: 0x6ee05a, dash: 0xffc93c, swarm: 0xbfd0ff, shell: 0x3f8cff, moth: 0xd873ff, mend: 0x4ff0d8, ox: 0xff8a45, titan: 0xff3d57 };

  /* ---------- shared pieces ---------- */
  var geo = {
    ball: new THREE.SphereGeometry(1, 20, 14), low: new THREE.IcosahedronGeometry(1, 0), box: new T.RoundedBoxGeometry(1, 1, 1, 3, 0.16),
    cyl: new THREE.CylinderGeometry(1, 1, 1, 20), cone: new THREE.ConeGeometry(1, 1, 16), hex: new THREE.CylinderGeometry(1, 1.14, 1, 6),
    torus: new THREE.TorusGeometry(1, 0.09, 10, 40), dome: new THREE.SphereGeometry(1, 22, 12, 0, Math.PI * 2, 0, Math.PI / 2), capsule: new THREE.CapsuleGeometry(1, 1, 6, 14)
  };
  var mats = {};
  function std(color, o) { var key = color + JSON.stringify(o || {}); return mats[key] || (mats[key] = new THREE.MeshStandardMaterial(Object.assign({ color: color, roughness: 0.45, metalness: 0.15 }, o))); }
  function skin(color) { return std(color, { roughness: 0.34, metalness: 0.1, emissive: color, emissiveIntensity: 0.12 }); }
  function glow(color, k) { return std(color, { emissive: color, emissiveIntensity: (k || 2.2) * 0.6, roughness: 0.3 }); }
  function metal(color) { return std(color, { roughness: 0.28, metalness: 0.85 }); }
  function mesh(g, m, sx, sy, sz, x, y, z, parent) { var o = new THREE.Mesh(g, m); o.scale.set(sx, sy, sz); o.position.set(x || 0, y || 0, z || 0); o.castShadow = true; o.receiveShadow = true; if (parent) parent.add(o); return o; }
  function group(name, parent, x, y, z) { var g = new THREE.Group(); g.name = name; g.position.set(x || 0, y || 0, z || 0); if (parent) parent.add(g); return g; }
  function dot(soft) {
    var c = document.createElement('canvas'); c.width = c.height = 64; var x = c.getContext('2d'), r = x.createRadialGradient(32, 32, 0, 32, 32, 32);
    r.addColorStop(0, '#fff'); r.addColorStop(soft, 'rgba(255,255,255,.55)'); r.addColorStop(1, 'rgba(255,255,255,0)'); x.fillStyle = r; x.fillRect(0, 0, 64, 64); var t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
  }
  var SPARK = dot(0.25);
  function flare(color, size, parent, y) { var s = new THREE.Sprite(new THREE.SpriteMaterial({ map: SPARK, color: color, blending: THREE.AdditiveBlending, depthWrite: false, transparent: true })); s.scale.set(size, size, 1); s.position.y = y || 0; if (parent) parent.add(s); return s; }

  /* ---------- the creatures: original beasts built from simple shapes ---------- */
  function eyes(p, y, z, gap, r, iris) {
    [-1, 1].forEach(function (s) { mesh(geo.ball, std(0xffffff, { roughness: 0.15 }), r, r, r, s * gap, y, z, p); mesh(geo.ball, std(0x0a0c1c, { roughness: 0.05 }), r * 0.55, r * 0.55, r * 0.4, s * gap, y, z + r * 0.75, p); if (iris) mesh(geo.ball, glow(iris), r * 0.16, r * 0.16, r * 0.16, s * gap + r * 0.2, y + r * 0.25, z + r * 1.12, p); });
  }
  function leg(p, x, z, len, thick, color, phase, side) {
    var hip = group('leg', p, x, len * 0.95, z); hip.userData.phase = phase;
    var up = mesh(geo.capsule, std(color, { roughness: 0.5 }), thick, len * 0.34, thick, side * len * 0.22, -len * 0.22, 0, hip); up.rotation.z = side * 0.85;
    var lo = mesh(geo.capsule, std(color, { roughness: 0.5 }), thick * 0.75, len * 0.34, thick * 0.75, side * len * 0.46, -len * 0.66, 0, hip); lo.rotation.z = -side * 0.12;
  }
  var MAKE = {
    mite: function () {
      var g = group('mite'), b = group('body', g, 0, 0.24, 0);
      mesh(geo.ball, skin(COL.mite), 0.2, 0.16, 0.25, 0, 0, -0.03, b); mesh(geo.ball, skin(0x3fa83a), 0.205, 0.165, 0.09, 0, 0.012, -0.08, b);
      mesh(geo.ball, skin(0x8cff70), 0.14, 0.13, 0.13, 0, 0.02, 0.2, b); eyes(b, 0.06, 0.29, 0.07, 0.052);
      [-1, 1].forEach(function (s) { var a = mesh(geo.capsule, std(0x245c22), 0.012, 0.11, 0.012, s * 0.07, 0.19, 0.24, b); a.rotation.set(0.55, 0, -s * 0.45); mesh(geo.ball, glow(0xcaffb0), 0.028, 0.028, 0.028, s * 0.115, 0.27, 0.31, b); });
      [-1, 0, 1].forEach(function (i) { leg(g, -0.14, i * 0.15, 0.24, 0.027, 0x276b25, i * 2.1, -1); leg(g, 0.14, i * 0.15, 0.24, 0.027, 0x276b25, i * 2.1 + Math.PI, 1); });
      return g;
    },
    dash: function () {
      var g = group('dash'), b = group('body', g, 0, 0.25, 0);
      mesh(geo.capsule, skin(COL.dash), 0.12, 0.2, 0.11, 0, 0, -0.02, b).rotation.x = Math.PI / 2;
      mesh(geo.cone, skin(0xffa62b), 0.12, 0.28, 0.1, 0, 0.04, 0.3, b).rotation.x = Math.PI / 2;
      eyes(b, 0.1, 0.23, 0.08, 0.043, 0xff5522);
      var tail = group('tail', b, 0, 0, -0.22); mesh(geo.cone, skin(0xffa62b), 0.08, 0.42, 0.08, 0, 0.02, -0.2, tail).rotation.x = -Math.PI / 2;
      for (var i = 0; i < 4; i++) mesh(geo.cone, std(0xff6b2b, { emissive: 0xff4a10, emissiveIntensity: 0.6 }), 0.035, 0.13, 0.035, 0, 0.13, 0.1 - i * 0.1, b).rotation.x = -0.5;
      [[-1, 0.13, 0], [1, 0.13, Math.PI], [-1, -0.15, Math.PI], [1, -0.15, 0]].forEach(function (l) { leg(g, l[0] * 0.09, l[1], 0.26, 0.03, 0xc87a18, l[2], l[0]); });
      return g;
    },
    swarm: function () {
      var g = group('swarm'), b = group('body', g, 0, 0.42, 0);
      mesh(geo.ball, glow(COL.swarm, 1.1), 0.08, 0.075, 0.095, 0, 0, 0, b); eyes(b, 0.015, 0.075, 0.034, 0.027);
      var w = std(0xdfe8ff, { transparent: true, opacity: 0.5, roughness: 0.1, metalness: 0.6, side: THREE.DoubleSide });
      [-1, 1].forEach(function (s) { var h = group('wing', b, s * 0.05, 0.05, 0); h.userData.side = s; mesh(geo.ball, w, 0.12, 0.006, 0.06, s * 0.11, 0, -0.02, h); });
      flare(0x8fa8ff, 0.32, b);
      return g;
    },
    shell: function () {
      var g = group('shell'), b = group('body', g, 0, 0.22, 0);
      mesh(geo.dome, metal(0x2c6be0), 0.31, 0.3, 0.34, 0, 0, -0.02, b);
      mesh(geo.torus, metal(0x9cc4ff), 0.31, 0.34, 0.5, 0, 0.01, -0.02, b).rotation.x = Math.PI / 2;
      [[0, 0.29, -0.02], [-0.18, 0.21, 0.08], [0.18, 0.21, 0.08], [-0.16, 0.21, -0.17], [0.16, 0.21, -0.17], [0, 0.22, 0.17], [0, 0.22, -0.22]].forEach(function (p) { mesh(geo.low, glow(0x59c8ff, 1.3), 0.05, 0.045, 0.05, p[0], p[1], p[2], b); });
      mesh(geo.ball, skin(0x7fb4ff), 0.14, 0.12, 0.14, 0, 0.02, 0.34, b); eyes(b, 0.07, 0.43, 0.065, 0.046);
      [[-1, 0.17, 0], [1, 0.17, Math.PI], [-1, -0.2, Math.PI], [1, -0.2, 0]].forEach(function (l) { leg(g, l[0] * 0.23, l[1], 0.22, 0.058, 0x1f4fa8, l[2], l[0]); });
      return g;
    },
    moth: function () {
      var g = group('moth'), b = group('body', g, 0, 0.95, 0);
      mesh(geo.capsule, skin(0x8a3fd0), 0.085, 0.16, 0.085, 0, 0, -0.04, b).rotation.x = Math.PI / 2;
      mesh(geo.ball, skin(COL.moth), 0.125, 0.12, 0.11, 0, 0.03, 0.17, b); eyes(b, 0.05, 0.26, 0.065, 0.048, 0xff9cff);
      var w = std(0xd873ff, { transparent: true, opacity: 0.82, side: THREE.DoubleSide, emissive: 0x7a1fb8, emissiveIntensity: 0.9, roughness: 0.3 });
      [-1, 1].forEach(function (s) { var h = group('wing', b, s * 0.07, 0.02, 0); h.userData.side = s; mesh(geo.ball, w, 0.31, 0.008, 0.19, s * 0.28, 0, 0.07, h).rotation.y = s * 0.45; mesh(geo.ball, w, 0.21, 0.008, 0.14, s * 0.2, 0, -0.16, h).rotation.y = -s * 0.55; mesh(geo.ball, glow(0xfff0a0, 1.6), 0.055, 0.012, 0.055, s * 0.36, 0.006, 0.1, h); });
      [-1, 1].forEach(function (s) { var a = mesh(geo.capsule, std(0x5a2590), 0.01, 0.13, 0.01, s * 0.06, 0.2, 0.22, b); a.rotation.set(0.7, 0, -s * 0.5); });
      return g;
    },
    mend: function () {
      var g = group('mend'), b = group('body', g, 0, 0.55, 0);
      mesh(geo.dome, std(0x4ff0d8, { transparent: true, opacity: 0.72, emissive: 0x13a894, emissiveIntensity: 0.9, roughness: 0.1 }), 0.28, 0.27, 0.28, 0, 0, 0, b);
      mesh(geo.ball, glow(0xeafffb, 2.4), 0.09, 0.09, 0.09, 0, 0.1, 0, b); eyes(b, 0.04, 0.23, 0.085, 0.05);
      for (var i = 0; i < 7; i++) { var a = i / 7 * Math.PI * 2, t = group('tentacle', b, Math.cos(a) * 0.18, 0, Math.sin(a) * 0.18); t.userData.phase = a; mesh(geo.capsule, glow(0x35d6c0, 0.9), 0.022, 0.25, 0.022, 0, -0.17, 0, t); }
      var halo = mesh(geo.torus, glow(0x9dffb8, 2), 0.24, 0.24, 0.24, 0, 0.4, 0, b); halo.rotation.x = Math.PI / 2; halo.name = 'halo';
      return g;
    },
    ox: function () {
      var g = group('ox'), b = group('body', g, 0, 0.42, 0);
      mesh(geo.box, skin(0xd9641f), 0.52, 0.42, 0.6, 0, 0.02, -0.07, b); mesh(geo.ball, skin(COL.ox), 0.31, 0.26, 0.27, 0, 0.17, 0.08, b);
      mesh(geo.box, skin(0xff9d5c), 0.34, 0.3, 0.26, 0, 0.02, 0.34, b); mesh(geo.box, std(0x5a2a14), 0.2, 0.11, 0.08, 0, -0.06, 0.47, b); eyes(b, 0.09, 0.47, 0.1, 0.045, 0xffe14a);
      [-1, 1].forEach(function (s) { var h = mesh(geo.cone, metal(0xf4e6c8), 0.065, 0.32, 0.065, s * 0.25, 0.22, 0.34, b); h.rotation.set(0.45, 0, -s * 1.05); mesh(geo.box, metal(0x8a4a2a), 0.16, 0.14, 0.34, s * 0.29, 0.18, -0.08, b); });
      for (var i = 0; i < 4; i++) mesh(geo.cone, glow(0xffb020, 1.4), 0.05, 0.16, 0.05, 0, 0.3 - i * 0.015, 0.02 - i * 0.12, b);
      [[-1, 0.18, 0], [1, 0.18, Math.PI], [-1, -0.28, Math.PI], [1, -0.28, 0]].forEach(function (l) { leg(g, l[0] * 0.17, l[1], 0.36, 0.085, 0x8a3d14, l[2], l[0] * 0.5); });
      return g;
    },
    titan: function () {
      var g = group('titan'), b = group('body', g, 0, 0.72, 0), rock = std(0x7a4452, { roughness: 0.85, metalness: 0.1, flatShading: true });
      mesh(geo.low, rock, 0.44, 0.48, 0.36, 0, 0.05, 0, b); mesh(geo.low, glow(0xff3d20, 3), 0.17, 0.2, 0.08, 0, 0.06, 0.31, b);
      mesh(geo.low, rock, 0.23, 0.22, 0.22, 0, 0.58, 0.08, b); [-1, 1].forEach(function (s) {
        mesh(geo.ball, glow(0xffd23d, 3), 0.043, 0.03, 0.03, s * 0.085, 0.61, 0.28, b); var h = mesh(geo.cone, std(0x16101a, { roughness: 0.4 }), 0.075, 0.36, 0.075, s * 0.21, 0.79, 0.04, b); h.rotation.z = -s * 0.65;
        var arm = group('arm', b, s * 0.46, 0.22, 0); arm.userData.side = s; mesh(geo.low, rock, 0.2, 0.2, 0.2, s * 0.05, 0.06, 0, arm); mesh(geo.low, rock, 0.13, 0.24, 0.13, s * 0.13, -0.24, 0.02, arm); mesh(geo.low, rock, 0.18, 0.17, 0.18, s * 0.15, -0.53, 0.05, arm); mesh(geo.low, glow(0xff5a1f, 2.2), 0.06, 0.06, 0.06, s * 0.15, -0.53, 0.2, arm);
        leg(g, s * 0.18, 0, 0.42, 0.12, 0x5a3040, s > 0 ? Math.PI : 0, s * 0.3); mesh(geo.low, glow(0xff5a1f, 2), 0.04, 0.16, 0.04, s * 0.27, 0.12, 0.28, b).rotation.z = s * 0.6;
      });
      return g;
    }
  };

  /* ---------- the towers ---------- */
  function makeTower(k, lv) {
    var g = group(k), c = COL[k], s = 1 + lv * 0.06;
    mesh(geo.hex, metal(0x2b3360), 0.4, 0.16, 0.4, 0, 0.08, 0, g); mesh(geo.hex, metal(0x49548f), 0.31, 0.12, 0.31, 0, 0.21, 0, g);
    var ring = mesh(geo.torus, glow(c, 0.8), 0.34, 0.34, 0.16, 0, 0.17, 0, g); ring.rotation.x = Math.PI / 2;
    for (var i = 0; i < lv; i++) { var a = i * 2.4 + 0.6; mesh(geo.low, glow(c, 2.4), 0.055, 0.1, 0.055, Math.cos(a) * 0.37, 0.24, Math.sin(a) * 0.37, g); }
    var h = group('head', g, 0, 0.27, 0); h.scale.setScalar(s);
    if (k === 'bolt') {
      mesh(geo.box, metal(0xc99b2e), 0.3, 0.2, 0.32, 0, 0.14, -0.02, h); var gun = group('gun', h, 0, 0.17, 0);
      (lv > 1 ? [-0.1, 0, 0.1] : lv ? [-0.08, 0.08] : [0]).forEach(function (x) { mesh(geo.cyl, metal(0xe9d9a8), 0.042, 0.36, 0.042, x, 0, 0.27, gun).rotation.x = Math.PI / 2; mesh(geo.ball, glow(c, 2.6), 0.043, 0.043, 0.043, x, 0, 0.46, gun); });
      mesh(geo.ball, glow(c, 2), 0.075, 0.075, 0.075, 0, 0.28, -0.06, h);
    } else if (k === 'boom') {
      mesh(geo.ball, metal(0x8a3a1c), 0.23, 0.18, 0.23, 0, 0.13, 0, h); var m = group('gun', h, 0, 0.22, 0);
      var tube = group('tube', m); tube.rotation.x = -0.75; mesh(geo.cyl, metal(0x3a2c2c), 0.14 + lv * 0.012, 0.36, 0.14 + lv * 0.012, 0, 0, 0.17, tube).rotation.x = Math.PI / 2;
      var lip = mesh(geo.torus, glow(c, 1.8), 0.145 + lv * 0.012, 0.145 + lv * 0.012, 0.25, 0, 0, 0.35, tube); lip.name = 'lip';
    } else if (k === 'frost') {
      mesh(geo.cyl, metal(0x3a6a8a), 0.12, 0.14, 0.12, 0, 0.08, 0, h); var ice = std(0x9be7ff, { transparent: true, opacity: 0.86, emissive: 0x2aa8e0, emissiveIntensity: 1.1, roughness: 0.05, metalness: 0.4, flatShading: true });
      var core = group('float', h, 0, 0.48, 0); mesh(geo.low, ice, 0.16 + lv * 0.02, 0.32 + lv * 0.04, 0.16 + lv * 0.02, 0, 0, 0, core);
      var orbit = group('orbit', h, 0, 0.42, 0); for (var n = 0; n < 3 + lv; n++) { var o = n / (3 + lv) * Math.PI * 2; mesh(geo.low, ice, 0.045, 0.1, 0.045, Math.cos(o) * 0.3, Math.sin(o * 2) * 0.05, Math.sin(o) * 0.3, orbit); }
    } else {
      mesh(geo.cyl, metal(0x4a3a7a), 0.085, 0.62 + lv * 0.08, 0.085, 0, 0.31 + lv * 0.04, 0, h);
      for (var r = 0; r < 3 + lv; r++) mesh(geo.torus, metal(0xc6b4ff), 0.19 - r * 0.022, 0.19 - r * 0.022, 0.3, 0, 0.12 + r * 0.13, 0, h).rotation.x = Math.PI / 2;
      var orb = group('float', h, 0, 0.74 + lv * 0.08, 0); mesh(geo.ball, glow(c, 2.8), 0.11, 0.11, 0.11, 0, 0, 0, orb); flare(c, 0.45 + lv * 0.12, orb);
    }
    return g;
  }

  /* ---------- the world around the lane ---------- */
  function world(scene) {
    var sky = new THREE.Mesh(new THREE.SphereGeometry(90, 32, 20), new THREE.ShaderMaterial({ side: THREE.BackSide, depthWrite: false, uniforms: { t: { value: 0 } },
      vertexShader: 'varying vec3 p; void main(){ p = normalize(position); gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0); }',
      fragmentShader: 'uniform float t; varying vec3 p;' +
        'float h(vec3 q){ return fract(sin(dot(q, vec3(12.9898,78.233,37.719)))*43758.5453); }' +
        'float n(vec3 q){ vec3 i=floor(q), f=fract(q); f=f*f*(3.0-2.0*f); return mix(mix(mix(h(i),h(i+vec3(1,0,0)),f.x), mix(h(i+vec3(0,1,0)),h(i+vec3(1,1,0)),f.x), f.y), mix(mix(h(i+vec3(0,0,1)),h(i+vec3(1,0,1)),f.x), mix(h(i+vec3(0,1,1)),h(i+vec3(1,1,1)),f.x), f.y), f.z); }' +
        'float fbm(vec3 q){ float a=0.5, s=0.0; for(int i=0;i<4;i++){ s+=a*n(q); q*=2.1; a*=0.5; } return s; }' +
        'void main(){ vec3 q = p*2.6 + vec3(t*0.012, 0.0, t*0.007); float c = fbm(q + fbm(q*1.4)); vec3 col = vec3(0.012,0.014,0.04);' +
        ' col += vec3(0.22,0.06,0.34)*smoothstep(0.48,0.9,c); col += vec3(0.02,0.2,0.28)*smoothstep(0.55,0.95,fbm(q*1.7+4.0));' +
        ' float s = step(0.9972, h(floor(p*240.0))); col += s*(0.6+0.4*sin(t*2.0+h(floor(p*240.0)+1.0)*6.28)); gl_FragColor = vec4(col,1.0); }' }));
    scene.add(sky);
    var slab = mesh(new T.RoundedBoxGeometry(W + 0.7, 0.9, H + 0.7, 4, 0.22), std(0x1a1f3d, { roughness: 0.75, metalness: 0.35 }), 1, 1, 1, 0, -0.52, 0, scene);
    slab.castShadow = false;
    var under = mesh(new THREE.ConeGeometry(W * 0.62, 6, 7), std(0x120f24, { roughness: 1, flatShading: true }), 1, 1, H / W * 0.92, 0, -4, 0, scene); under.rotation.x = Math.PI; under.castShadow = false;
    var tile = new THREE.InstancedMesh(new T.RoundedBoxGeometry(0.95, 0.16, 0.95, 2, 0.05), new THREE.MeshStandardMaterial({ roughness: 0.62, metalness: 0.3 }), W * H), m = new THREE.Matrix4(), col = new THREE.Color();
    for (var y = 0; y < H; y++) for (var x = 0; x < W; x++) { var i = y * W + x, r = (Math.sin(i * 91.7) * 43758.5) % 1; m.makeTranslation(X(x + 0.5), -0.08 + r * 0.012, Z(y + 0.5)); tile.setMatrixAt(i, m);
      col.setHex(y === 0 ? 0x27143d : y === H - 1 ? 0x331424 : (x + y) % 2 ? 0x2a335e : 0x202850).offsetHSL(0, 0, r * 0.025); tile.setColorAt(i, col); }
    tile.receiveShadow = true; scene.add(tile);
    [-1, 1].forEach(function (s) {
      mesh(geo.box, glow(0x35e0ff, 1.0), 0.04, 0.04, H + 0.3, s * (W / 2 + 0.16), 0.0, 0, scene).castShadow = false;
      for (var k = 0; k < 6; k++) { var z = -H / 2 + 1 + k * (H - 2) / 5;
        mesh(geo.hex, metal(0x2a3160), 0.17, 0.55, 0.17, s * (W / 2 + 0.52), 0.05, z, scene); var cr = mesh(geo.low, glow(k % 2 ? 0x35e0ff : 0xa56bff, 2), 0.1, 0.22, 0.1, s * (W / 2 + 0.52), 0.62, z, scene); cr.userData.bob = k + s; cr.name = 'crystal'; }
    });
    var rocks = [];
    for (var n = 0; n < 16; n++) { var rk = mesh(geo.low, std(0x231c40, { roughness: 1, flatShading: true }), 0.3 + (n % 5) * 0.2, 0.25 + (n % 3) * 0.2, 0.3 + (n % 4) * 0.18, (n % 2 ? 1 : -1) * (W / 2 + 2 + (n * 7 % 5)), -2.5 - (n * 3 % 4), -H / 2 - 3 + (n * 11 % 20), scene); rk.castShadow = false; rk.userData.y = rk.position.y; rocks.push(rk); }
    var motes = new Float32Array(240 * 3); for (var p = 0; p < 240; p++) { motes[p * 3] = (Math.random() - 0.5) * 20; motes[p * 3 + 1] = Math.random() * 6 - 2; motes[p * 3 + 2] = (Math.random() - 0.5) * 24; }
    var mg = new THREE.BufferGeometry(); mg.setAttribute('position', new THREE.BufferAttribute(motes, 3));
    var dust = new THREE.Points(mg, new THREE.PointsMaterial({ map: SPARK, size: 0.12, color: 0x9fb8ff, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false })); scene.add(dust);
    // The portal they come out of.
    var portal = group('portal', scene, 0, 0, -H / 2 - 0.15);
    var swirl = new THREE.Mesh(new THREE.CircleGeometry(1.35, 48), new THREE.ShaderMaterial({ transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, side: THREE.DoubleSide, uniforms: { t: { value: 0 } },
      vertexShader: 'varying vec2 u; void main(){ u = uv*2.0-1.0; gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0); }',
      fragmentShader: 'uniform float t; varying vec2 u; void main(){ float r=length(u), a=atan(u.y,u.x); float s=0.5+0.5*sin(a*5.0+r*13.0-t*4.0); vec3 c=mix(vec3(0.25,0.05,0.75),vec3(1.0,0.35,0.85),s); float f=smoothstep(1.0,0.72,r); gl_FragColor=vec4(c*(0.35+s*0.9)+vec3(1.0,0.8,1.0)*smoothstep(0.45,0.0,r), f); }' }));
    swirl.position.y = 0.85; portal.add(swirl);
    var arch = mesh(geo.torus, metal(0x6a4aa8), 1.4, 1.4, 2.4, 0, 0.85, 0, portal), rim = mesh(geo.torus, glow(0xd06bff, 2.4), 1.26, 1.26, 0.7, 0, 0.85, 0.05, portal);
    var pl = new THREE.PointLight(0xc060ff, 14, 7, 1.6); pl.position.set(0, 1.2, 0.7); portal.add(pl);
    // The heart behind your door: what they are after.
    var heart = group('heart', scene, 0, 0, H / 2 + 0.75);
    mesh(geo.hex, metal(0x3a2a55), 0.75, 0.4, 0.75, 0, -0.1, 0, heart);
    var gem = mesh(new THREE.OctahedronGeometry(1), std(0xff5d8a, { emissive: 0xff2060, emissiveIntensity: 1.8, roughness: 0.08, metalness: 0.5, flatShading: true }), 0.34, 0.55, 0.34, 0, 0.85, 0, heart);
    var aura = flare(0xff4a80, 2, heart, 0.85), hl = new THREE.PointLight(0xff4a80, 9, 6, 1.6); hl.position.set(0, 1.1, -0.3); heart.add(hl);
    return { tick: function (t, hurt) {
      sky.material.uniforms.t.value = t; swirl.material.uniforms.t.value = t; rim.rotation.z = t * 0.7; arch.rotation.z = -t * 0.08;
      gem.rotation.y = t * 1.2; gem.position.y = 0.85 + Math.sin(t * 2) * 0.08; aura.position.y = gem.position.y; aura.scale.setScalar(1.8 + Math.sin(t * 4) * 0.15 + hurt * 3); hl.intensity = 9 + hurt * 60;
      scene.traverse(function (o) { if (o.name === 'crystal') { o.rotation.y = t + o.userData.bob; o.position.y = 0.62 + Math.sin(t * 2 + o.userData.bob) * 0.06; } });
      rocks.forEach(function (r, i) { r.position.y = r.userData.y + Math.sin(t * 0.5 + i) * 0.25; r.rotation.y = t * 0.05 * (i % 3 - 1); }); dust.rotation.y = t * 0.015;
    } };
  }

  /* Small ones are drawn larger than life, or they are lost on a phone. */
  var BIG = { mite: 1.55, dash: 1.55, swarm: 1.6, titan: 1.35, ox: 1.4 };

  /* ---------- the view ---------- */
  function renderer(canvas, alpha) {
    var r = new THREE.WebGLRenderer({ canvas: canvas, antialias: true, alpha: !!alpha, powerPreference: 'high-performance' });
    r.toneMapping = THREE.ACESFilmicToneMapping; r.toneMappingExposure = 0.98; return r;
  }
  function lit(scene, r) {
    var pm = new THREE.PMREMGenerator(r); scene.environment = pm.fromScene(new T.RoomEnvironment(), 0.04).texture; scene.environmentIntensity = 0.28; pm.dispose();
    scene.add(new THREE.HemisphereLight(0x8fa8ff, 0x2a1030, 0.75));
    var sun = new THREE.DirectionalLight(0xfff0d8, 2.8); sun.position.set(-6, 12, 5); scene.add(sun); return sun;
  }

  function create(canvas) {
    var r = renderer(canvas); r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFSoftShadowMap;
    var scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(36, 1, 0.5, 200), sun = lit(scene, r);
    sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024); var sc = sun.shadow.camera; sc.left = -9; sc.right = 9; sc.top = 11; sc.bottom = -11; sc.far = 40; sun.shadow.bias = -0.002;
    var env = world(scene);
    var composer = new T.EffectComposer(r, new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType, samples: 4 })), bloom = new T.UnrealBloomPass(new THREE.Vector2(256, 256), 0.3, 0.22, 1.05);
    composer.addPass(new T.RenderPass(scene, camera)); composer.addPass(bloom); composer.addPass(new T.OutputPass());
    var intro = 0, party = 0, won = false, quake = 0, towers = {}, beasts = {}, effects = [], time = 0, shake = 0, hurt = 0, home = new V(), look = new V(0, 0, 0.2), shown = null;
    var ring = new THREE.Mesh(new THREE.RingGeometry(0.97, 1, 72), new THREE.MeshBasicMaterial({ color: 0x9fe8ff, transparent: true, opacity: 0.8, side: THREE.DoubleSide, depthWrite: false }));
    var disc = new THREE.Mesh(new THREE.CircleGeometry(1, 72), new THREE.MeshBasicMaterial({ color: 0x6fd8ff, transparent: true, opacity: 0.1, depthWrite: false }));
    ring.rotation.x = disc.rotation.x = -Math.PI / 2; ring.position.y = disc.position.y = 0.03; scene.add(ring, disc);
    var ghost = null, ghostKind = '';

    function resize(w, h, dpr) {
      if (w < 2 || h < 2) return;
      r.setPixelRatio(dpr); r.setSize(w, h, false); composer.setPixelRatio(Math.min(dpr, 2)); composer.setSize(w, h); bloom.setSize(w / 2, h / 2);
      camera.aspect = w / h; camera.updateProjectionMatrix();
      // Come as close as lets the whole lane, the portal and the heart show. A tall screen looks down more steeply.
      var tilt = camera.aspect < 0.75 ? 1.02 : 0.9, dir = new V(0, Math.sin(tilt), Math.cos(tilt));
      var pts = [[-W / 2 - 0.35, 0, -H / 2], [W / 2 + 0.35, 0, -H / 2], [-1.3, 1.9, -H / 2 - 0.2], [-W / 2 - 0.35, 0, H / 2], [W / 2 + 0.35, 0, H / 2], [0, 0.6, H / 2 + 1.3]];
      var lo = 8, hi = 90;
      for (var i = 0; i < 24; i++) { var d = (lo + hi) / 2; camera.position.copy(dir).multiplyScalar(d).add(look); camera.lookAt(look); camera.updateMatrixWorld();
        var fits = pts.every(function (p) { var v = new V(p[0], p[1], p[2]).project(camera); return Math.abs(v.x) < 0.98 && Math.abs(v.y) < 0.98; }); if (fits) hi = d; else lo = d; }
      camera.position.copy(dir).multiplyScalar(hi).add(look); camera.lookAt(look); home.copy(camera.position);
    }

    function add(obj, life, step, done) { scene.add(obj); effects.push({ o: obj, t: 0, life: life, step: step, done: done }); return obj; }
    function burst(at, color, n, speed, size) {
      var pos = new Float32Array(n * 3), vel = [];
      for (var i = 0; i < n; i++) { pos[i * 3] = at.x; pos[i * 3 + 1] = at.y; pos[i * 3 + 2] = at.z; var a = Math.random() * 6.28, u = Math.random(); vel.push(Math.cos(a) * speed * u, speed * (0.4 + Math.random()), Math.sin(a) * speed * u); }
      var g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.BufferAttribute(pos, 3));
      var pts = new THREE.Points(g, new THREE.PointsMaterial({ map: SPARK, size: size || 0.22, color: color, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }));
      add(pts, 0.6, function (f, dt) { for (var i = 0; i < n; i++) { vel[i * 3 + 1] -= 7 * dt; pos[i * 3] += vel[i * 3] * dt; pos[i * 3 + 1] = Math.max(0.03, pos[i * 3 + 1] + vel[i * 3 + 1] * dt); pos[i * 3 + 2] += vel[i * 3 + 2] * dt; } g.attributes.position.needsUpdate = true; pts.material.opacity = 1 - f; }, function () { g.dispose(); pts.material.dispose(); });
    }
    function bolt3(a, b, color, jag, width, life) {
      var holder = new THREE.Group(), m = new THREE.MeshBasicMaterial({ color: new THREE.Color(color).multiplyScalar(2.2), transparent: true, blending: THREE.AdditiveBlending, depthWrite: false }), prev = a.clone(), n = jag ? 6 : 1;
      for (var i = 1; i <= n; i++) { var p = a.clone().lerp(b, i / n); if (i < n) p.add(new V(Math.random() - 0.5, Math.random() - 0.5, Math.random() - 0.5).multiplyScalar(jag));
        var seg = new THREE.Mesh(geo.cyl, m), d = p.clone().sub(prev); seg.scale.set(width, d.length(), width); seg.position.copy(prev).addScaledVector(d, 0.5); seg.quaternion.setFromUnitVectors(new V(0, 1, 0), d.normalize()); holder.add(seg); prev = p; }
      add(holder, life, function (f) { m.opacity = 1 - f; }, function () { m.dispose(); });
    }
    function shot(e) {
      var key = String(Math.floor(e.y) * W + Math.floor(e.x)), tw = towers[key], from = new V(X(e.x), e.k === 'zap' ? 1.15 : e.k === 'frost' ? 0.8 : 0.5, Z(e.y)), to = new V(X(e.tx), 0.3, Z(e.ty)), c = COL[e.k];
      var target = null; for (var id in beasts) { var b = beasts[id]; if (Math.abs(b.sx - e.tx) < 0.4 && Math.abs(b.sy - e.ty) < 0.4) { target = b; break; } }
      if (target) to.set(target.o.position.x, target.fly, target.o.position.z);
      if (tw) { tw.aim = Math.atan2(to.x - from.x, to.z - from.z); tw.kick = 1; }
      var dir = to.clone().sub(from).normalize(), muzzle = from.clone().addScaledVector(dir, e.k === 'bolt' ? 0.45 : 0.15);
      if (e.k === 'zap') { bolt3(muzzle, to, c, 0.35, 0.028, 0.2); bolt3(muzzle, to, 0xffffff, 0.2, 0.012, 0.14); burst(to, c, 10, 1.6); }
      else if (e.k === 'frost') { bolt3(muzzle, to, c, 0, 0.035, 0.22); burst(to, 0xbdeeff, 12, 1.1, 0.18); }
      else if (e.k === 'bolt') { var s = flare(0xffe08a, 0.34); s.position.copy(muzzle); var tail = flare(c, 0.24); add(tail, 0.1, function (f) { tail.position.lerpVectors(muzzle, to, Math.max(0, f - 0.25)); }); add(s, 0.1, function (f) { s.position.lerpVectors(muzzle, to, f); }, function () { burst(to, c, 5, 1.2, 0.15); }); }
      else { var ball = new THREE.Mesh(geo.ball, glow(0xff9040, 3)); ball.scale.setScalar(0.11); add(ball, 0.22, function (f) { ball.position.lerpVectors(muzzle, to, f); ball.position.y += Math.sin(f * Math.PI) * 0.9; }, function () { boom(to); }); }
    }
    function boom(at) {
      burst(at, 0xffa040, 26, 2.6, 0.34); burst(at, 0xfff0b0, 10, 1.5, 0.28);
      var f1 = flare(0xffa850, 0.5); f1.position.copy(at); add(f1, 0.22, function (f) { f1.scale.setScalar(0.5 + f * 1.4); f1.material.opacity = (1 - f) * 0.8; });
      var wave = new THREE.Mesh(new THREE.RingGeometry(0.9, 1, 48), new THREE.MeshBasicMaterial({ color: 0xffb060, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide })); wave.rotation.x = -Math.PI / 2; wave.position.set(at.x, 0.06, at.z);
      add(wave, 0.3, function (f) { wave.scale.setScalar(0.2 + f * L.TOWERS.boom.splash * 0.65); wave.material.opacity = (1 - f) * 0.22; }, function () { wave.geometry.dispose(); wave.material.dispose(); });
      shake = Math.max(shake, 0.05);
    }
    function pillar(at, color) {
      var m = new THREE.MeshBasicMaterial({ color: color, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide }), c = new THREE.Mesh(new THREE.CylinderGeometry(0.42, 0.42, 3, 24, 1, true), m); c.position.set(at.x, 1.5, at.z);
      add(c, 0.5, function (f) { c.scale.set(1 - f * 0.7, 0.2 + f * 1.1, 1 - f * 0.7); m.opacity = (1 - f) * 0.7; c.rotation.y = f * 4; }, function () { c.geometry.dispose(); m.dispose(); });
    }
    function wave(x, z, color, size, life, y) {
      var m = new THREE.MeshBasicMaterial({ color: color, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide }), r = new THREE.Mesh(new THREE.RingGeometry(0.86, 1, 64), m); r.rotation.x = -Math.PI / 2; r.position.set(x, y || 0.07, z);
      add(r, life, function (f) { r.scale.setScalar(0.1 + (1 - Math.pow(1 - f, 2)) * size); m.opacity = (1 - f) * 0.7; }, function () { r.geometry.dispose(); m.dispose(); });
    }
    function dust(at, color) { wave(at.x, at.z, color, 0.75, 0.3); burst(new V(at.x, 0.08, at.z), color, 6, 0.9, 0.16); }
    function chunks(at, color, n, size, power) {
      for (var i = 0; i < n; i++) (function () {
        var m = new THREE.Mesh(geo.low, skin(color)), a = Math.random() * 6.28, v = power * (0.4 + Math.random()), vx = Math.cos(a) * v, vz = Math.sin(a) * v, vy = power * (1 + Math.random()), sz = size * (0.5 + Math.random());
        m.position.copy(at); m.scale.setScalar(sz);
        add(m, 0.75, function (f, dt) { vy -= 11 * dt; m.position.x += vx * dt; m.position.z += vz * dt; m.position.y += vy * dt; if (m.position.y < 0.06) { m.position.y = 0.06; vy = -vy * 0.45; vx *= 0.7; vz *= 0.7; } m.rotation.x += dt * 12; m.rotation.z += dt * 9; m.scale.setScalar(sz * (f > 0.7 ? (1 - f) / 0.3 : 1)); });
      })();
    }
    function fling(e) {
      var best = null, bd = 0.8; for (var id in beasts) { var b = beasts[id], d = Math.hypot(b.sx - e.x, b.sy - e.y); if (b.kind === e.k && d < bd) { bd = d; best = id; } }
      if (best === null) return;
      var o = beasts[best].o, y0 = o.position.y, s0 = o.scale.x, spin = (Math.random() - 0.5) * 22, dx = (Math.random() - 0.5) * 1.2; scene.remove(beasts[best].bar); delete beasts[best];
      add(o, 0.42, function (f, dt) { o.position.y = y0 + Math.sin(f * Math.PI * 0.75) * 1.1; o.position.x += dx * dt; o.rotation.y += spin * dt; o.rotation.z += spin * 0.5 * dt; o.scale.setScalar(s0 * (f < 0.25 ? 1 + f * 1.4 : 1.35 * (1 - (f - 0.25) / 0.75))); }, function () { burst(o.position, COL[e.k], 8, 1.4, 0.18); });
    }
    function meteor(e) {
      var at = new V(X(e.x), 0, Z(e.y)), from = at.clone().add(new V(-4, 9, -3)), rock = new THREE.Group(), fall = L.POWERS.meteor.fall;
      mesh(geo.low, std(0x3a1c18, { roughness: 0.9, flatShading: true }), 0.45, 0.45, 0.45, 0, 0, 0, rock); mesh(geo.low, glow(0xff6a20, 3), 0.33, 0.33, 0.33, 0.12, -0.08, 0.14, rock); flare(0xff8a30, 2.2, rock);
      rock.position.copy(from);
      add(rock, fall, function (f, dt) { rock.position.lerpVectors(from, at, f * f); rock.rotation.x += dt * 9; rock.rotation.y += dt * 7; burst(rock.position, 0xff8a30, 3, 0.5, 0.35); });
      var mark = new THREE.Mesh(new THREE.RingGeometry(0.9, 1, 64), new THREE.MeshBasicMaterial({ color: 0xff5a2a, transparent: true, depthWrite: false, side: THREE.DoubleSide })); mark.rotation.x = -Math.PI / 2; mark.position.set(at.x, 0.08, at.z);
      add(mark, fall, function (f) { mark.scale.setScalar(L.POWERS.meteor.radius * (1.5 - f * 0.5)); mark.material.opacity = 0.3 + 0.7 * Math.abs(Math.sin(f * 16)); }, function () { mark.geometry.dispose(); mark.material.dispose(); });
    }
    function impact(e) {
      var at = new V(X(e.x), 0.2, Z(e.y)), R = L.POWERS.meteor.radius;
      burst(at, 0xff9030, 90, 5.5, 0.45); burst(at, 0xfff0b0, 40, 3, 0.4); burst(at, 0xff3d20, 40, 4, 0.5); chunks(at, 0x6a3026, 14, 0.14, 3);
      wave(at.x, at.z, 0xffb060, R * 2.2, 0.55); wave(at.x, at.z, 0xff5a2a, R * 1.5, 0.75, 0.1); pillar(at, 0xff8030);
      var f1 = flare(0xffc070, 1); f1.position.copy(at); add(f1, 0.4, function (f) { f1.scale.setScalar(1 + f * 6); f1.material.opacity = 1 - f; });
      var light = new THREE.PointLight(0xff8030, 80, 9, 1.4); light.position.set(at.x, 1.4, at.z); add(light, 0.6, function (f) { light.intensity = 80 * (1 - f); });
      var scorch = new THREE.Mesh(new THREE.CircleGeometry(R * 0.8, 32), new THREE.MeshBasicMaterial({ color: 0x050308, transparent: true, depthWrite: false })); scorch.rotation.x = -Math.PI / 2; scorch.position.set(at.x, 0.045, at.z);
      add(scorch, 3, function (f) { scorch.material.opacity = 0.6 * (1 - f); }, function () { scorch.geometry.dispose(); scorch.material.dispose(); });
      shake = 0.55;
    }
    function nova() {
      for (var i = 0; i < 3; i++) wave(0, Z(H * 0.5), i ? 0x6fd8ff : 0xffffff, H * (0.75 - i * 0.14), 0.6 + i * 0.2, 0.1 + i * 0.05);
      for (var n = 0; n < 46; n++) (function () { var m = new THREE.Mesh(geo.low, glow(0x9be7ff, 2)), x = (Math.random() - 0.5) * W, z = (Math.random() - 0.5) * H, y = 2.5 + Math.random() * 2.5; m.scale.set(0.05, 0.16, 0.05); m.position.set(x, y, z); add(m, 0.9 + Math.random() * 0.5, function (f, dt) { m.position.y = Math.max(0.05, y - f * y * 1.4); m.rotation.y += dt * 6; }); })();
    }
    function firework() {
      var at = new V((Math.random() - 0.5) * W, 2 + Math.random() * 3, (Math.random() - 0.5) * H * 0.7), c = [0xffd166, 0xff5d8a, 0x7df3e6, 0xc4a5ff, 0x7df3a0][Math.random() * 5 | 0];
      burst(at, c, 60, 3.2, 0.3); burst(at, 0xffffff, 14, 1.4, 0.2);
    }
    function pop(e) { var big = e.k === 'titan' || e.k === 'ox', at = new V(X(e.x), e.k === 'moth' ? 0.95 : 0.35, Z(e.y)); fling(e); chunks(at, COL[e.k], big ? 16 : 4, big ? 0.13 : 0.06, big ? 2.6 : 1.7); if (big) wave(at.x, at.z, COL[e.k], 1.8, 0.3); burst(at, COL[e.k], big ? 60 : 18, big ? 3.4 : 2, big ? 0.4 : 0.22); var s = flare(COL[e.k], 0.4); s.position.copy(at); add(s, 0.25, function (f) { s.scale.setScalar(0.4 + f * (big ? 3.5 : 1.3)); s.material.opacity = 1 - f; }); if (big) shake = 0.2; }
    function leak(e) { hurt = 1; shake = Math.max(shake, 0.28); chunks(new V(X(e.x), 0.7, H / 2 + 0.4), 0xff5d8a, 10, 0.1, 2); wave(0, H / 2 + 0.6, 0xff3060, 2.4, 0.5); burst(new V(X(e.x), 0.5, H / 2), 0xff3060, 30, 2.8, 0.3); }

    function bar() {
      var s = new THREE.Group(), back = new THREE.Sprite(new THREE.SpriteMaterial({ color: 0x05060f, depthTest: false })), front = new THREE.Sprite(new THREE.SpriteMaterial({ color: 0x6dff9e, depthTest: false }));
      back.scale.set(0.54, 0.075, 1); back.renderOrder = 10; front.renderOrder = 11; front.center.set(0, 0.5); front.position.x = -0.25; front.scale.set(0.5, 0.045, 1); s.add(back, front); s.userData.front = front; return s;
    }
    function towerFor(key, t) {
      var o = makeTower(t.k, t.lv); o.position.set(X(key % W + 0.5), 0, Z(Math.floor(key / W) + 0.5)); o.scale.setScalar(0.01); scene.add(o);
      return { o: o, sig: t.k + t.lv, born: 0, aim: 0, kick: 0, head: o.getObjectByName('head'), landed: false };
    }
    function reset() { for (var k in towers) scene.remove(towers[k].o); for (var id in beasts) { scene.remove(beasts[id].o); scene.remove(beasts[id].bar); } effects.forEach(function (f) { scene.remove(f.o); if (f.done) f.done = null; }); towers = {}; beasts = {}; effects = []; party = 0; }

    function frame(dt, s) {
      time += dt; hurt = Math.max(0, hurt - dt * 2.5); shake = Math.max(0, shake - dt * 0.8);
      var p = s.g.players[s.view];
      if (shown !== s.view) { shown = s.view; reset(); }
      for (var key in p.towers) { var t = p.towers[key], have = towers[key];
        if (!have || have.sig !== t.k + t.lv) { var raised = !!have; if (have) scene.remove(have.o); have = towers[key] = towerFor(+key, t); if (raised) { have.born = 1; have.landed = true; have.cheer = 1; pillar(have.o.position, COL[t.k]); burst(have.o.position.clone().setY(0.4), COL[t.k], 30, 2.6, 0.2); } }
        have.born = Math.min(1, have.born + dt * 2.8); var b = have.born, drop = b < 0.55 ? 1 - Math.pow(b / 0.55, 2) : 0, squash = b > 0.55 && b < 1 ? Math.sin((b - 0.55) / 0.45 * Math.PI * 2) * (1 - b) * 0.7 : 0;
        have.cheer = Math.max(0, (have.cheer || 0) - dt * 1.6);
        have.o.position.y = drop * 3; have.o.scale.set(1 + squash, 1 - squash, 1 + squash).multiplyScalar(1 + Math.sin(have.cheer * Math.PI) * 0.22);
        if (!have.landed && b >= 0.55) { have.landed = true; dust(have.o.position, COL[t.k]); shake = Math.max(shake, 0.05); }
        have.kick = Math.max(0, have.kick - dt * 6);
        var head = have.head, k = t.k;
        if (k === 'bolt' || k === 'boom') { var turn = Math.atan2(Math.sin(have.aim - head.rotation.y), Math.cos(have.aim - head.rotation.y)); head.rotation.y += turn * Math.min(1, dt * 18); var gun = head.getObjectByName('gun'); if (gun) gun.position.z = -have.kick * 0.09; }
        var fl = head.getObjectByName('float'); if (fl) { fl.rotation.y = time * 1.4; fl.children[0].position.y = Math.sin(time * 2.4 + +key) * 0.05; fl.scale.setScalar(1 + have.kick * 0.3); }
        var orbit = head.getObjectByName('orbit'); if (orbit) orbit.rotation.y = -time * 2.2;
      }
      for (var gone in towers) if (!p.towers[gone]) { burst(towers[gone].o.position.clone().setY(0.3), 0xffd166, 20, 2); scene.remove(towers[gone].o); delete towers[gone]; }

      var seen = {}, follow = 1 - Math.exp(-dt * 14);
      p.creeps.forEach(function (c) {
        var b = beasts[c.id];
        if (!b) {
          var o = MAKE[c.k](); o.scale.setScalar(BIG[c.k] || 1.45); scene.add(o); var hp = bar(); hp.visible = false; scene.add(hp);
          b = beasts[c.id] = { kind: c.k, o: o, bar: hp, x: c.x, y: c.y, face: 0, walk: Math.random() * 6, fly: c.k === 'moth' ? 1.05 : c.k === 'mend' ? 0.65 : c.k === 'swarm' ? 0.48 : c.k === 'titan' ? 0.85 : 0.32, parts: { leg: [], wing: [], arm: [], tentacle: [], body: null, tail: null, halo: null }, born: 0, hp: c.hp, wince: 0 };
          if (c.y < 1.5) burst(new V(X(c.x), 0.6, -H / 2), 0xd06bff, 7, 1.4, 0.2);
          o.traverse(function (n) { if (Array.isArray(b.parts[n.name])) b.parts[n.name].push(n); else if (n.name in b.parts) b.parts[n.name] = n; }); b.base = b.parts.body.position.y;
        }
        seen[c.id] = 1; b.sx = c.x; b.sy = c.y;
        var px = b.x, py = b.y; b.x += (c.x - b.x) * follow; b.y += (c.y - b.y) * follow;
        var mx = b.x - px, my = b.y - py, moved = Math.hypot(mx, my);
        if (moved > 0.002) { var want = Math.atan2(mx, my); b.face += Math.atan2(Math.sin(want - b.face), Math.cos(want - b.face)) * Math.min(1, dt * 10); }
        var pace = c.k === 'dash' ? 17 : c.k === 'mite' ? 15 : c.k === 'titan' || c.k === 'ox' ? 7 : 11; b.walk += dt * pace * (c.slow > 0 ? 0.5 : 1);
        b.born = Math.min(1, b.born + dt * 2.2);
        if (c.hp < b.hp - 0.5) b.wince = 1; b.hp = c.hp; b.wince = Math.max(0, b.wince - dt * 7);
        b.o.position.set(X(b.x), Math.sin(b.born * Math.PI) * 0.5, Z(b.y)); b.o.rotation.y = b.face; b.o.visible = b.y > 0; var big = (BIG[c.k] || 1.45) * (0.3 + 0.7 * b.born), wn = b.wince * 0.16; b.o.scale.set(big * (1 + wn), big * (1 - wn), big * (1 + wn));
        if (c.k === 'titan' || c.k === 'ox') { var foot = Math.sin(b.walk) > 0; if (foot !== b.foot) { b.foot = foot; dust(b.o.position, 0x8a6aa8); if (c.k === 'titan') shake = Math.max(shake, 0.04); } }
        var P = b.parts, w = b.walk;
        P.body.position.y = b.base + (c.flies || c.k === 'mend' || c.k === 'swarm' ? Math.sin(w * 0.45) * 0.08 : Math.abs(Math.sin(w)) * 0.035);
        P.leg.forEach(function (l) { var ph = w + l.userData.phase; l.rotation.x = Math.sin(ph) * 0.55; l.position.z += 0; l.rotation.z = Math.max(0, Math.cos(ph)) * 0.18; });
        P.wing.forEach(function (n) { n.rotation.z = n.userData.side * Math.sin(w * (c.k === 'swarm' ? 5 : 1.7)) * 0.75; });
        P.arm.forEach(function (n) { n.rotation.x = Math.sin(w + (n.userData.side > 0 ? 0 : Math.PI)) * 0.5; });
        P.tentacle.forEach(function (n) { n.rotation.x = Math.sin(w * 0.4 + n.userData.phase) * 0.35; n.rotation.z = Math.cos(w * 0.4 + n.userData.phase) * 0.35; });
        if (P.tail) P.tail.rotation.y = Math.sin(w * 0.8) * 0.5;
        if (P.halo) { P.halo.scale.setScalar(0.24 + Math.sin(time * 5) * 0.03); }
        if (c.slow > 0 && Math.random() < dt * 14) burst(b.o.position.clone().setY(0.25), 0x9fe8ff, 2, 0.5, 0.14);
        b.bar.visible = b.o.visible && c.hp < c.max; if (b.bar.visible) { var f = Math.max(0.001, c.hp / c.max); b.bar.position.set(b.o.position.x, b.fly * 1.35 + (c.k === 'titan' ? 1.2 : 0.5), b.o.position.z); b.bar.userData.front.scale.x = 0.5 * f; b.bar.userData.front.material.color.setHSL(f * 0.36, 0.9, 0.6); }
      });
      for (var id in beasts) if (!seen[id]) { scene.remove(beasts[id].o); scene.remove(beasts[id].bar); delete beasts[id]; }

      // Where a tower would reach.
      var at = null, range = 0, want = '';
      if (s.aiming && s.hover) { at = [s.hover.x + 0.5, s.hover.y + 0.5]; range = L.POWERS.meteor.radius; }
      else if (s.view === s.me && s.chosen !== null && p.towers[s.chosen]) { at = [s.chosen % W + 0.5, Math.floor(s.chosen / W) + 0.5]; range = L.TOWERS[p.towers[s.chosen].k].range[p.towers[s.chosen].lv]; }
      else if (s.view === s.me && s.hover && s.tab === 'build' && !p.towers[s.hover.y * W + s.hover.x]) { at = [s.hover.x + 0.5, s.hover.y + 0.5]; range = L.TOWERS[s.picked].range[0]; want = s.picked; }
      ring.visible = disc.visible = !!at; if (at) { ring.position.x = disc.position.x = X(at[0]); ring.position.z = disc.position.z = Z(at[1]); ring.scale.setScalar(range); disc.scale.setScalar(range); }
      if (want !== ghostKind) { if (ghost) scene.remove(ghost); ghost = null; ghostKind = want; if (want) { ghost = makeTower(want, 0); ghost.traverse(function (n) { if (n.isMesh) { n.material = n.material.clone(); n.material.transparent = true; n.material.opacity = 0.45; n.castShadow = false; } }); scene.add(ghost); } }
      if (ghost && at) ghost.position.set(X(at[0]), 0, Z(at[1]));

      // One effect ending can start another (a shell landing), so the list is rebuilt rather than filtered in place.
      var live = effects; effects = [];
      live.forEach(function (e) { e.t += dt; var f = e.t / e.life; if (f >= 1) { scene.remove(e.o); if (e.done) e.done(); if (e.o.isSprite) e.o.material.dispose(); return; } e.step(f, dt); effects.push(e); });
      env.tick(time, hurt);
      if (party > 0) { party -= dt; if (Math.random() < dt * (won ? 7 : 0)) firework(); if (!won && Math.random() < dt * 6) chunks(new V(0, 0.9, H / 2 + 0.7), 0xff5d8a, 4, 0.12, 2.4); }
      if (quake > 0) { quake -= dt; shake = Math.max(shake, 0.12 * Math.abs(Math.sin(quake * 14))); }
      // A swoop down to the board at the start.
      intro = Math.max(0, intro - dt / 2.4); var k2 = intro * intro * intro;
      camera.position.copy(home); camera.position.x += Math.sin(k2 * 2.6) * 16; camera.position.y += k2 * 9; camera.position.z += k2 * 5; camera.lookAt(look);
      if (shake > 0) { camera.position.x += (Math.random() - 0.5) * shake; camera.position.y += (Math.random() - 0.5) * shake; }
      composer.render();
    }

    var ray = new THREE.Raycaster(), ground = new THREE.Plane(new V(0, 1, 0), -0.1);
    function cell(cx, cy) {
      var b = canvas.getBoundingClientRect(); ray.setFromCamera(new THREE.Vector2((cx - b.left) / b.width * 2 - 1, -(cy - b.top) / b.height * 2 + 1), camera);
      var p = ray.ray.intersectPlane(ground, new V()); if (!p) return null;
      var x = Math.floor(p.x + W / 2), y = Math.floor(p.z + H / 2); return x >= 0 && y >= 0 && x < W && y < H ? { x: x, y: y } : null;
    }
    /** Where a cell is on the screen (for tests). */
    function where(x, y) { var b = canvas.getBoundingClientRect(), v = new V(X(x + 0.5), 0.1, Z(y + 0.5)).project(camera); return [b.left + (v.x + 1) / 2 * b.width, b.top + (1 - v.y) / 2 * b.height]; }
    return { resize: resize, frame: frame, pending: function () { return effects.length; }, shot: shot, pop: pop, leak: leak, reset: reset, meteor: meteor, impact: impact, nova: nova, intro: function () { intro = 1; }, quake: function () { quake = 1.1; }, celebrate: function (yes) { won = yes; party = 6; }, cell: cell, where: where, quality: function (low) { bloom.enabled = !low; r.shadowMap.enabled = !low; } };
  }

  /* ---------- pictures for the buttons, drawn from the same models ---------- */
  var booth = null, pics = {};
  function icon(kind, lv) {
    var key = kind + (lv || 0); if (pics[key]) return pics[key];
    if (!booth) { var cv = document.createElement('canvas'), r = renderer(cv, true); r.setSize(144, 144, false); var sc = new THREE.Scene(); lit(sc, r); booth = { cv: cv, r: r, scene: sc, cam: new THREE.PerspectiveCamera(30, 1, 0.1, 50) }; }
    var o = MAKE[kind] ? MAKE[kind]() : makeTower(kind, lv || 0); o.rotation.y = MAKE[kind] ? 0.55 : -0.6; if (kind === 'bolt' || kind === 'boom') o.getObjectByName('head').rotation.y = 1.2; booth.scene.add(o);
    var box = new THREE.Box3(); o.updateMatrixWorld(true); o.traverse(function (n) { if (n.isMesh) box.expandByObject(n); });
    var c = box.getCenter(new V()), s = box.getSize(new V()), d = Math.max(s.x, s.y, s.z) * 1.85;
    booth.cam.position.set(c.x, c.y + d * 0.42, c.z + d * 0.92); booth.cam.lookAt(c); booth.r.render(booth.scene, booth.cam); pics[key] = booth.cv.toDataURL(); booth.scene.remove(o); return pics[key];
  }

  window.Lanefall3D = { create: create, icon: icon };
})();

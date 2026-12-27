package app.ultimate.sky

/**
 * The galaxy behind Ultimate, on the phone and on the watch: gas swirling round a bright core, dust in front of it, three depths of stars that
 * move apart when you tilt, rings of water where you touch, and now and then a shooting star. In Android's shader language (Android 13 and up);
 * the phone and the watch each have a plain picture for when that can't be drawn.
 *
 * size and origin: the window and where this part of it is, in pixels. px: pixels per dp. time: seconds it has been moving. light and glow: the
 * light under the finger. lean: how the device is held, -1 to 1. quiet: 0 at full strength to 1, dimmer behind text. tintA and tintB: the two
 * colours of the gas. r0 to r3: rings of water (x, y, age, strength). glass0 and glass1: panes of glass the sky is seen through (middle, half the width
 * and height; nothing when that is 0), with glassR their round corners. The sky bends towards their edges, and the edges catch the light.
 * spin: how far it has been swung round, and how tightly it is wound up at this moment, both in radians.
 */
object GalaxyShader {
    const val TEXT = """
uniform float2 size; uniform float2 origin; uniform float time; uniform float px; uniform float2 light; uniform float glow; uniform float2 lean; uniform float quiet; uniform float3 tintA; uniform float3 tintB;
uniform float4 r0; uniform float4 r1; uniform float4 r2; uniform float4 r3;
uniform float4 glass0; uniform float4 glass1; uniform float2 glassR; uniform float2 spin;
float hash(float2 p) { float3 q = fract(float3(p.x, p.y, p.x) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float2 wave(float2 p, float4 r) {
  if (r.w <= 0.0) return float2(0.0);
  float2 d = p - r.xy; float l = length(d); float x = (l / px - r.z * 300.0) / 30.0;
  return d / max(l, 1.0) * exp(-x * x) * sin(x * 2.6) * r.w * exp(-r.z * 1.9);
}
float noise(float2 p) { float2 i = floor(p); float2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y); }
float fbm(float2 p) { return noise(p) * 0.53 + noise(p * 2.07 + 3.3) * 0.30 + noise(p * 4.21 + 7.9) * 0.17; }
float3 stars(float2 p, float cell, float many, float big, float t) {
  float2 g = p / cell; float2 k = floor(g); float h = hash(k);
  if (h > many) return float3(0.0);
  float2 o = float2(hash(k + 17.0), hash(k + 41.0)) * 0.7 + 0.15; float d = length(g - k - o) * cell;
  float b = 0.35 + 0.65 * hash(k + 71.0); float tw = 0.72 + 0.28 * sin(t * (0.6 + 1.8 * hash(k + 5.0)) + h * 900.0);
  float s = big * (0.55 + 0.9 * b * b); float core = exp(-d * d / (s * s)); float halo = 0.16 * b * b * exp(-d / (s * 3.2));
  return (core + halo) * b * tw * mix(float3(1.0, 0.86, 0.74), float3(0.74, 0.86, 1.0), hash(k + 29.0));
}
float4 pane(float2 p, float4 g, float r) {
  if (g.z <= 0.0) return float4(0.0);
  float2 k = p - g.xy; float2 b = abs(k) - g.zw + r; float2 o = max(b, float2(0.0)); float far = length(o); float d = far + min(max(b.x, b.y), 0.0) - r;
  if (d >= 0.0) return float4(0.0);
  float e = clamp(1.0 + d / (24.0 * px), 0.0, 1.0); float2 n = (far > 0.001 ? o / far : (b.x > b.y ? float2(1.0, 0.0) : float2(0.0, 1.0))) * sign(k); float s = e * e * e;
  return float4(-n * s * 44.0 * px - k * 0.10, s * 0.5 * (1.0 + dot(n, float2(-0.6, -0.8))), s * dot(n, float2(0.8, -0.6)));
}
half4 main(float2 q) {
  float2 p = q + origin; float2 w = wave(p, r0) + wave(p, r1) + wave(p, r2) + wave(p, r3); float4 lens = pane(p, glass0, glassR.x) + pane(p, glass1, glassR.y); p += w * px * 26.0 + lens.xy;
  float m = min(size.x, size.y); float2 c = (p - size * mix(float2(0.66, 0.30), float2(0.5, 0.46), step(abs(size.x - size.y), 2.0))) / m + lean * 0.018; float t = time * 0.02;
  float2 e2 = float2(c.x * 0.86 + c.y * 0.50, (c.y * 0.86 - c.x * 0.50) * 1.75); float r = length(e2);
  float turn = 2.6 * exp(-r * 1.5) + 0.9 * log(r + 0.12) + t + spin.x + spin.y * exp(-r * 2.2); float cs = cos(turn); float sn = sin(turn);
  float2 n = float2(e2.x * cs - e2.y * sn, e2.x * sn + e2.y * cs) * 2.4;
  float2 bend = float2(fbm(n + float2(t * 1.7, 3.1)), fbm(n + float2(5.2, -t * 1.4))) - 0.5;
  float a = fbm(n * 1.25 + bend * 2.6 + float2(0.0, t * 2.2)); float b = fbm(n * 1.6 - bend * 2.2 + float2(9.7, 1.3 - t * 1.8));
  float arm = 0.5 + 0.5 * cos(2.0 * atan(n.y, n.x + 0.0001) + bend.x * 3.0); arm = mix(1.0, arm, smoothstep(0.05, 0.5, r)) * exp(-r * r * 0.42);
  float gas = smoothstep(0.30, 0.86, a); float gas2 = smoothstep(0.32, 0.88, b); float dust = smoothstep(0.50, 0.80, fbm(n * 2.3 + bend * 3.4 + 21.0)) * (0.35 + 0.65 * arm);
  float3 rose = float3(0.78, 0.20, 0.52);
  float3 col = float3(0.008, 0.011, 0.026) + tintB * tintB * 0.045 * b + tintA * tintA * 0.022 * a;
  col += (tintA * tintA * gas * 0.62 + tintB * tintB * gas2 * 0.95 + rose * gas * gas2 * 0.62) * (0.10 + 0.95 * arm) * (1.0 - 0.80 * dust);
  float lip = pow(clamp(1.0 - abs(a - 0.56) * 7.0, 0.0, 1.0), 3.0); col += mix(tintA, float3(0.85, 0.96, 1.0), 0.35) * lip * arm * 0.20 * (1.0 - dust);
  col += (float3(1.0, 0.86, 0.72) * 0.85 * exp(-r * r * 70.0) + mix(tintB, float3(1.0, 0.8, 0.8), 0.5) * 0.36 * exp(-r * r * 9.0)) * (1.0 - 0.55 * dust);
  float2 here = p; float2 l = lean * px;
  if (spin.x != 0.0 || spin.y != 0.0) { float2 k = p - size * mix(float2(0.66, 0.30), float2(0.5, 0.46), step(abs(size.x - size.y), 2.0)); float v = spin.x * 0.22 + spin.y * 0.5 * exp(-length(k) / m * 2.0); float vc = cos(v); float vs = sin(v); p += float2(k.x * vc - k.y * vs, k.x * vs + k.y * vc) - k; }
  col += stars(p + l * 5.0 + 31.0, 13.0 * px, 0.30 + 0.38 * arm, 0.50 * px, time) * 0.50;
  col += stars(p + l * 12.0 + 97.0, 34.0 * px, 0.34, 0.85 * px, time) * 0.85;
  col += stars(p + l * 24.0 + 211.0, 96.0 * px, 0.26, 1.35 * px, time) * 1.15;
  p = here; float cyc = time / 17.0; float id = floor(cyc); float f = fract(cyc) * 17.0;
  if (f < 0.9 && quiet < 0.5) {
    float2 a = size * float2(0.15 + 0.7 * hash(float2(id, 3.0)), 0.06 + 0.3 * hash(float2(id, 8.0))); float2 dir = normalize(float2(hash(float2(id, 5.0)) > 0.5 ? 1.0 : -1.0, 0.42)); float2 e = p - a - dir * f * 520.0 * px;
    float along = dot(e, dir); float off = abs(dot(e, float2(-dir.y, dir.x)));
    col += float3(0.85, 0.95, 1.0) * step(along, 0.0) * exp(along / (70.0 * px)) * exp(-off * off / (1.1 * px * px)) * sin(f / 0.9 * 3.14159) * 0.9;
  }
  float g = length(p - light) / px; col += mix(tintA, float3(0.31, 0.76, 0.97), 0.5) * 0.20 * glow * exp(-g * g / 9000.0);
  col += mix(tintA, float3(0.8, 1.0, 1.0), 0.3) * (0.16 * length(w) + 0.42 * pow(max(dot(w, float2(-0.6, -0.8)), 0.0), 1.5));
  col = max(col * (1.0 + lens.w * float3(0.55, 0.0, -0.55)) + mix(tintA, float3(1.0), 0.5) * 0.16 * lens.z, float3(0.0));
  col *= 1.0 - 0.55 * quiet;
  col = col / (1.0 + 0.35 * col); col = pow(col, float3(0.92)); col += (hash(q) - 0.5) / 160.0;
  return half4(half3(col), 1.0);
}
"""
}

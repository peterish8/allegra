// Liked songs' light: black above, then two waves of colour and white at the foot, each blurred and slowly moving.
// Rows are read back top first, so gl_FragCoord.y counts down the picture from its top.
precision highp float;
uniform vec2 uSize;
uniform float uTime, uFoot;
uniform vec3 uA, uB;       // the cover's colour and its neighbour

float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * .1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float noise(vec2 p) {
  vec2 i = floor(p), f = fract(p); vec2 u = f * f * f * (f * (f * 6. - 15.) + 10.);
  return mix(mix(hash(i), hash(i + vec2(1, 0)), u.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), u.x), u.y);
}
// How much of a layer covers this point: its top edge is a slow wave, and [soft] is how far it is blurred.
float layer(vec2 p, float base, float soft, float t, float seed) {
  float edge = base
    + .055 * sin(p.x * 4.2 + t * .62 + seed)
    + .030 * sin(p.x * 7.3 - t * .41 + seed * 2.3)
    + (noise(vec2(p.x * 1.8 + seed + t * .16, t * .12)) - .5) * .09;
  return smoothstep(edge - soft, edge + soft * .62, p.y);
}

// Black above, then the colour, then its brighter neighbour, then white added on top: blurred by 100, 80 and 50.
void main() {
  vec2 uv = gl_FragCoord.xy / uSize;
  float t = uTime;
  vec2 p = vec2(uv.x, uv.y / uFoot * (uFoot < .99 ? 1.10 : 1.));
  vec3 out3 = mix(vec3(.055, .063, .075), uA * .10, smoothstep(0., .6, p.y));
  out3 = mix(out3, uA, layer(p, .60, .30, t, 0.));
  out3 = mix(out3, uB, layer(p, .79, .19, t * 1.15, 2.1));
  out3 += vec3(.90) * layer(p, .925, .11, t * 1.35, 4.4);
  out3 = min(out3, vec3(1));
  out3 *= 1. - smoothstep(uFoot - .17, uFoot, uv.y) * step(uFoot, .99);
  // A grain too fine to see, so the dark has no steps in it.
  out3 += (hash(gl_FragCoord.xy) - .5) / 140.;
  gl_FragColor = vec4(out3, 1);
}

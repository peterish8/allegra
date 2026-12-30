# Particles

## Selection

Prefer GPU compute for large supported pools; CPU sprites are fine for small emitters.

## Techniques

### GPU particles

Integrate age, velocity and seeded spawn in buffers; compact dead particles, avoid CPU readback.

### Flipbooks

Pack consistent time samples and interpolate frames; check atlas padding and camera-facing artifacts.

### Emitter rate integration

Accumulate fractional spawn counts using timestep, seed particle identity and keep bounded lifetimes; compare emission at different frame rates.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)

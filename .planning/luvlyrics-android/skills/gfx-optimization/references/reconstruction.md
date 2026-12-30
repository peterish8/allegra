# Reconstruction

## Selection

Tune temporal reconstruction at the actual output resolution; record native comparison.

## Techniques

### Dynamic resolution

Control render scale using smoothed GPU timing and hysteresis; keep HUD at native resolution.

### Temporal upscaling

Jitter projection, use accurate motion and reactive masks; inspect thin geometry, particles and disocclusion.

### Reactive mask

Mark transparencies, emissive changes and disocclusions for reduced history weight; inspect detail loss and trails during motion.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

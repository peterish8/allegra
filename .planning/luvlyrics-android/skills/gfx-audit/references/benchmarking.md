# Benchmarking

## Selection

Avoid single FPS snapshots; report missing instrumentation rather than estimated improvements.

## Techniques

### Frame capture

Fix camera path, seed, resolution, render scale and warm-up; record per-pass GPU metrics and CPU separately.

### Regression gate

Compare image tolerances and temporal sequence with performance budget, retain screenshots and failure logs.

### Controlled A/B capture

Lock camera, output resolution, exposure, asset seed and warm-up; store feature toggles and p50/p95 frame times with images.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

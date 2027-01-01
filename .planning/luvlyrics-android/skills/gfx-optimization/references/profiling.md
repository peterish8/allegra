# Profiling

## Selection

Use per-pass timestamp queries only when supported; avoid synchronous readback.

## Techniques

### GPU timestamp queries

Bracket passes, resolve asynchronously and check capability; avoid timing only CPU calls.

### Overdraw visualization

Identify fragment waste, sort opaque front-to-back, reduce transparent coverage. Separate opaque depth rejects from blended fragments that must still shade.

### Resolution-scaling probe

Run same scene at two internal resolutions with identical CPU state; compare GPU pass timings to identify fill/bandwidth-sensitive work.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

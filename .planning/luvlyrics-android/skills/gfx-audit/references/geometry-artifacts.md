# Geometry Artifacts

## Selection

Distinguish shadow-map bias from true geometry overlap; choose fix at root cause.

## Techniques

### Z-fighting

Inspect coplanar surfaces, near/far and depth precision; use reversed Z where possible and eliminate overlap.

### Shadow acne/peter-panning

Calibrate slope/normal bias, resolution and cascade fit; compare contact gap and self-shadow.

### Depth precision audit

Check near/far ratio, reversed-Z convention, coplanar overlaps and slope bias; reproduce at near and far range before increasing depth resolution.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

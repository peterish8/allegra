# Sampling

## Selection

Use MIS where BSDF and light sampling overlap; avoid weighting delta events incorrectly.

## Techniques

### Stratified and low-discrepancy sampling

Distribute sample dimensions consistently per pixel and frame; compare variance at equal samples.

### Russian roulette

Terminate after minimum depth with throughput-based survival and divide surviving throughput by probability; check mean over seeds.

### Next-event estimation

At non-delta hits sample emitter, trace visibility and weight by BSDF, geometry and sampling PDF; compare estimator variance using deterministic seeds.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

# Submission

## Selection

Instance identical mesh/material; indirect draws help only when feature support and work distribution warrant.

## Techniques

### Instancing

Batch same mesh/material with transforms and per-instance data; compare draw overhead and culling granularity.

### Indirect drawing

Compact visible instance/cluster lists on GPU; synchronize writes and avoid readback. Bound generated draw counts, initialize counters and validate argument buffer layout.

### Draw sorting

Sort opaque draws by pipeline/material and coarse depth; compare CPU submission overhead and GPU overdraw before choosing ordering.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

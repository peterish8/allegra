# Denoising

## Selection

Denoise noisy transport, not missing geometry or biased lighting; retain raw reference buffer.

## Techniques

### Temporal reprojection

Reproject using motion vectors and reject depth/normal discontinuities; inspect disocclusion ghosting. Store previous-frame matrices and linear depth; invalidate history on camera cuts and dynamic-resolution changes.

### À-trous filtering

Use increasing stride with normal/albedo/depth weights; preserve edges and compare against high-sample reference.

### Variance-guided filtering

Estimate luminance moments and local variance to choose spatial filter strength; inspect texture preservation and temporal lag at different samples.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

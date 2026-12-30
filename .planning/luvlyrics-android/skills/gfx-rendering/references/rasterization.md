# Rasterization

## Selection

Forward+ helps many lights and transparency; deferred trades bandwidth for decoupled geometry and lighting.

## Techniques

### Forward vs deferred

Use forward-plus for transparent or MSAA-heavy scenes, deferred for many opaque lights; budget G-buffer bandwidth.

### Depth prepass

Use only when expensive fragment shading and overdraw outweigh duplicate geometry; compare GPU counters.

### Clustered lighting

Partition view into tiles/depth slices, bin lights by conservative bounds and evaluate lists in shading; test overflow with dense lights.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

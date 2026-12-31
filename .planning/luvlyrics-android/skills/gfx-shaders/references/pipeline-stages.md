# Pipeline Stages

## Selection

Compute only where API exposes it; raster ping-pong can substitute selected algorithms.

## Techniques

### Vertex/fragment pipeline

Pass only needed interpolants, preserve perspective correction and normal matrix; test nonuniform scales.

### Compute shader

Assign workgroups to independent tiles; avoid divergent barriers and out-of-bounds writes. Use dispatch bounds guards and size groups against actual device limits and occupancy.

### Workgroup tiling

Load reusable tile data into shared memory, synchronize all active threads uniformly and guard global bounds; compare occupancy and bandwidth.

## Further reading (optional)

- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
- [Khronos Vulkan documentation](https://docs.vulkan.org/spec/latest/)
- [Apple Metal](https://developer.apple.com/metal/)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)

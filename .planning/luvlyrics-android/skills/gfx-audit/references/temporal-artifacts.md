# Temporal Artifacts

## Selection

Freeze motion, then disable AA/history to establish whether flicker originates in geometry, shading or reconstruction.

## Techniques

### Ghosting

Inspect motion vectors and history rejection at disocclusion; test camera cut and animated geometry.

### Shimmer

Investigate undersampled texture, alpha coverage and specular aliasing; compare mips and temporal reconstruction.

### Disocclusion stress test

Record slow pan, fast pan and camera cut with frame history visible; compare rejection around moving foreground edges and thin features.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)

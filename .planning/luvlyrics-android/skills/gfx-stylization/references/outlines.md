# Outlines

## Selection

Use inverted hull for clean mesh silhouettes; screen-space outlines capture creases but need depth handling.

## Techniques

### Inverted hull

Expand mesh along normals and render backfaces; clamp width by screen scale and handle open meshes.

### Screen-space outlines

Detect depth and normal discontinuities with threshold relative to distance; test intersections and aliasing.

### Depth-aware line width

Set outline width in target pixels and adjust normal/depth thresholds by distance; test overlapping near/far silhouettes.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

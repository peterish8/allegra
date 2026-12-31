# Terrain Lod

## Selection

Use skirts only to hide small cracks; large discontinuities require shared samples.

## Techniques

### Geometry clipmaps

Nested grids centered on camera with morph transitions; update only exposed strips and align edges.

### Heightfield tiles

Store shared borders and min/max bounds, blend normal calculations; stress tile seams and camera teleports.

### Geomorphing

Blend height/vertex positions across fine/coarse LOD with synchronized boundary samples; test camera moving across chunk edge.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)

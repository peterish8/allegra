# Vegetation Lod

## Selection

Choose representation by projected area and silhouette, not absolute distance alone.

## Techniques

### Billboards/impostors

Capture multiple views with normal/depth data, blend angles and fade; test horizon transitions.

### GPU vegetation instancing

Cull tile groups and instances, use distance-specific meshes; measure overdraw. Update instance bounds with wind displacement and inspect camera teleports for transient density holes.

### Dither transition

Crossfade mesh and impostor at bounded distance using temporally stable coverage; monitor flicker and alpha fill rate.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)

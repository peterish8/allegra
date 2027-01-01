# Foliage Shading

## Selection

Use alpha coverage-aware mips; prioritize stable canopy silhouette over oversaturated translucency.

## Techniques

### Leaf transmission

Add thin diffuse transmission based on light behind leaf; retain veins via thickness maps.

### Alpha-tested foliage

Preserve alpha coverage in mips and use stable dither or MSAA where supported; check shimmering.

### Two-sided normal handling

Flip or orient leaf shading normals consistently for backside and feed thickness into transmission approximation; compare front/backlit leaves.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)

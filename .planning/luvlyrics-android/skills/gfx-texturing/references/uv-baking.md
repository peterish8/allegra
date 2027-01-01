# Uv Baking

## Selection

Use consistent tangent basis and padding; check color spaces and normal handedness at import.

## Techniques

### UV unwrapping

Allocate texel density by importance; separate charts and pad for full mip chain.

### Normal bake

Use matched tangent basis and projection cage; test mirrored UVs and hard-edge splits.

### Cage projection

Construct bake cage with adequate ray reach and avoid intersection with neighbors; compare high/low normals at seam and mirrored UVs.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [Khronos glTF 2.0 specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)

# Procedural Textures

## Selection

Triplanar for UV-less world surfaces, stochastic blending for tiles; measure additional texture samples.

## Techniques

### Triplanar mapping

Blend three world-space projections by normal weights; reorient sampled normals correctly. Preserve world scale across objects and use derivative-aware filtering for each projection.

### Stochastic texturing

Transform and blend patches to break tiling, preserve derivatives; inspect repeated terrain from high camera.

### Texture bombing

Sample seeded variants at bounded offsets, blend by edge masks and retain derivative continuity; inspect repetition from aerial and ground views.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [Khronos glTF 2.0 specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)

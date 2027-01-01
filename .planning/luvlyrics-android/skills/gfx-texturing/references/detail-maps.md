# Detail Maps

## Selection

Use POM when relief is visually resolved but silhouette unchanged; use geometry when silhouette matters.

## Techniques

### Parallax occlusion mapping

March height in tangent space with refined hit; fade at distance and avoid silhouette claims.

### Detail normals

Combine base/detail using reoriented normal mapping, not RGB interpolation; inspect macro and grazing views.

### Reoriented normal mapping

Compose base and detail normals in consistent tangent space, normalize and compare against flat base and detail-only reference.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [Khronos glTF 2.0 specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)

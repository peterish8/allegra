# Planet Surfaces

## Selection

Use double precision world state and local float transforms; never place all astronomical coordinates directly in float vertices.

## Techniques

### Cube-sphere terrain

Tessellate six faces, normalize onto sphere and stitch LOD edges; check poles and seams.

### Floating origin

Rebase camera-relative world at safe threshold without breaking physics or motion vectors.

### Geodetic scale mapping

Map lat/lon or cube-face local coordinates consistently into camera-relative positions; test seams, pole behavior and origin shifts.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Sébastien Hillaire, A Scalable and Production Ready Sky and Atmosphere Rendering Technique (2020)](https://doi.org/10.1111/cgf.14050)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)

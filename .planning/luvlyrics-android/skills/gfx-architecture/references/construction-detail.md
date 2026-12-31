# Construction Detail

## Selection

Use actual bevel geometry where silhouette/reflection changes; bake fine wear otherwise.

## Techniques

### Bevels

Use real edge radii or normal approximations by projected size; check highlight continuity.

### Weathering

Derive drip, dirt and joint masks from gravity, water exposure and material, not uniform noise.

### Contact grime

Derive grime from cavities, runoff paths and exposure masks, then blend by material permeability. Inspect corners and avoid uniform black edges.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

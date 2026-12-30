# Strand Grooming

## Selection

Generate clumps from guide structure then add seeded flyaways; density alone is not realism.

## Techniques

### Guide strands

Seed roots on scalp, interpolate neighboring curves with stable IDs; ensure roots remain attached to deformation.

### Hair clump generation

Cluster guide roots, interpolate toward center by normalized strand length, vary clump scale and flyaways.

### Root binding

Store scalp triangle and barycentric weights per guide/strand; interpolate local frame and preserve parting direction as surface deforms.

## Implementation detail

Represent each guide as a root binding (triangle plus barycentric coordinates), rest curve and per-control-point arc-length parameter. Generate child roots using area-weighted scalp sampling. Interpolate nearby guide offsets in root-local frames, then add clump attraction using a root-to-tip ramp, plus twist, width and seeded noise at distinct length scales. Preserve root tangency; apply secondary flyaways selectively rather than randomizing every fiber. Keep IDs deterministic for motion and temporal AA. Export guides, density, width and direction separately; inspect sparse patches and scalp parting when LOD reduces child count.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

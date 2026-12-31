---
name: gfx-geometry
description: "Implement and troubleshoot mesh topology, adaptive tessellation, virtualized geometry, Nanite-like LOD, meshlets, displacement and mesh culling."
---

# Geometry

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; check silhouette, normal continuity and screen-space error; choose offline LOD or dynamic cluster system only after measuring; validate shared edges.
- **Image/visual brief:** For stills, ask for crisp silhouettes, layered geological geometry, micro-bevels and scale-appropriate relief, not claims of runtime tessellation.

## Decision

On WebGL use prebuilt LOD, instancing and CPU culling; native mesh shaders and tessellation need verified features. Bound page cache and cluster count.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- silhouette/patch cracks: [adaptive-tessellation](references/adaptive-tessellation.md)
- dense scene: [virtualized-geometry](references/virtualized-geometry.md)
- deformation/simplify: [topology](references/topology.md)
- invisible geometry: [culling](references/culling.md)

## Acceptance

For implementation: Force LOD changes and grazing views, check cracks and popping; assess triangle throughput, VRAM and upload stalls. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

---
name: gfx-vegetation
description: "Design and render trees, foliage, leaves, grass, procedural plants, canopy, wind, instancing, vegetation LOD and leaf translucency."
---

# Vegetation

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; choose species/growth rules, branching and phyllotaxis; separate wind tiers; budget canopy alpha coverage before scattering.
- **Image/visual brief:** Specify species-specific leaves, irregular canopy, ground litter, translucent backlit leaf edges, and plausible density.

## Decision

Cards reduce geometry but increase overdraw; mesh/instance LOD and alpha coverage matter more than raw triangle count for dense foliage.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- growth: [plant-architecture](references/plant-architecture.md)
- leaves: [foliage-shading](references/foliage-shading.md)
- motion: [wind-deformation](references/wind-deformation.md)
- distance: [vegetation-lod](references/vegetation-lod.md)

## Acceptance

For implementation: Inspect silhouette, vegetation shadows, wind response and aliasing; test dense stands and distant canopy. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

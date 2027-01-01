---
name: gfx-grooming
description: "Design strand-based hair simulation, fur direction maps, hair clump generation, melanin hair color, feathers, flyaways and groom shading."
---

# Grooming

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; bind roots to surface, establish guide flow and density, derive clumps and child curves, animate guides, then shade fibers; check collision and silhouette.
- **Image/visual brief:** Specify directional fur flow, natural strand clumping, fine flyaways, wetness, anisotropic highlights and pigment variation.

## Decision

Curve counts, alpha overdraw and collision constraints dominate; cards are often better for distant interactive characters, not for macro shots.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- parting/clumps: [strand-grooming](references/strand-grooming.md)
- flow/density: [fur-direction](references/fur-direction.md)
- motion/collision: [strand-simulation](references/strand-simulation.md)
- pigment/highlights: [hair-shading](references/hair-shading.md)

## Acceptance

For implementation: Compare silhouette, root attachment, directional highlights, wind motion and GPU cost across LODs. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

---
name: gfx-water
description: "Render and simulate water, shallow pools, ocean waves, ripples, foam, caustics, refraction, FFT ocean and fluid simulation."
---

# Water

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; select wave/flow model from scale; keep surface displacement/normals coherent; derive depth/tint/foam from geometry and motion.
- **Image/visual brief:** Describe shallow clear water, submerged texture, damp contact, small ripples, depth-dependent color and reflected sky.

## Decision

Use Gerstner for cheap local waves, FFT for broad ocean, shallow-water grid for shoreline interaction and offline FLIP for hero shots.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- shape: [waves](references/waves.md)
- reflection/absorption: [water-optics](references/water-optics.md)
- contact: [foam-shorelines](references/foam-shorelines.md)
- flow: [fluids](references/fluids.md)

## Acceptance

For implementation: Inspect shore interaction, horizon, underwater color and motion; measure wave update and transparency cost. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

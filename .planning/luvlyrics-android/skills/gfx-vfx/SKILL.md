---
name: gfx-vfx
description: "Design and simulate particles, smoke, fire, dust, sparks, destruction, explosions, shockwaves and effects compositing."
---

# Vfx

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; define source, energy direction, lifetime, motion and lighting; use bounded simulation/pools and isolate transparent layers.
- **Image/visual brief:** Describe scale, directional flow, particulate density, glow with extinction and interaction with surfaces.

## Decision

Use bounded pools, low-res volumes and LOD before expensive full fluid solve; control transparent overlap and shadow sampling.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- emissions: [particles](references/particles.md)
- volumes: [smoke-fire](references/smoke-fire.md)
- fragments: [destruction](references/destruction.md)
- edges/distortion: [effects-compositing](references/effects-compositing.md)

## Acceptance

For implementation: Check silhouette evolution, loop seams, overdraw, temporal stability and interactions with scene. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

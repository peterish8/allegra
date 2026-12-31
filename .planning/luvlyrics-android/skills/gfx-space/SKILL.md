---
name: gfx-space
description: "Design and render planets, astronomical environments, starfields, nebulae, orbital scale, eclipses, accretion disks and gravitational lensing."
---

# Space

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; separate world coordinates from camera-relative draws; derive celestial directions from scene scale; avoid false physical claims for illustrative approximations.
- **Image/visual brief:** Describe scale cues, coherent illumination, limb/terminator, dark adaptation, and distinct dust or emission structures.

## Decision

Use camera-relative coordinates/double precision in world state; never require single-precision geometry at astronomical distance. Treat relativistic approximations as illustrative unless validated.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- curvature/precision: [planet-surfaces](references/planet-surfaces.md)
- phase/eclipses: [celestial-lighting](references/celestial-lighting.md)
- volumes/stars: [nebulae](references/nebulae.md)
- disks/lensing: [extreme-objects](references/extreme-objects.md)

## Acceptance

For implementation: Verify ground-to-orbit continuity, phase, terminator, exposure and scale; test coordinate precision. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

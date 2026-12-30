---
name: gfx-creatures
description: "Design and render original realistic animals, alien creatures, anatomy, scales, feathers, exoskeletons, gait and wings."
---

# Creatures

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; start with ecological niche and skeletal mechanics; place muscles and joint limits; choose covering by habitat and anatomy; test silhouette and locomotion.
- **Image/visual brief:** Describe locomotor anatomy, load-bearing joints, surface structure, eye placement and environmental interaction; preserve original design.

## Decision

Choose actual joint topology before advanced skin; bake microstructure to textures when it does not change silhouette.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- body plan: [anatomy](references/anatomy.md)
- coverings: [surfaces](references/surfaces.md)
- fine structure: [feathers](references/feathers.md)
- movement: [locomotion](references/locomotion.md)

## Acceptance

For implementation: Test turntable silhouettes, gait, deformation and material continuity at close and distant ranges. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

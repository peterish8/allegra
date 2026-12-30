---
name: gfx-physics
description: "Implement and stabilize muscle simulation, FEM, cloth, rigid-body, soft-body, deformable objects, collisions, XPBD and stability."
---

# Physics

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; use fixed timestep and unit-consistent mass/compliance; select solver by visible deformation; verify constraints, contacts and time-step sensitivity.
- **Image/visual brief:** Show believable tissue tension, cloth drape, weight and contact, without claiming numerical simulation on an image.

## Decision

FEM requires solver/material calibration and compute; prefer XPBD or pose correctives when visual plausibility is enough. Never equate more iterations with clinical biomechanical accuracy.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- tissue: [muscle-simulation](references/muscle-simulation.md)
- fabric: [cloth](references/cloth.md)
- contacts: [rigid-bodies](references/rigid-bodies.md)
- deformation: [soft-bodies](references/soft-bodies.md)

## Acceptance

For implementation: Measure constraint residual, volume change, penetration and energy under extreme time steps. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

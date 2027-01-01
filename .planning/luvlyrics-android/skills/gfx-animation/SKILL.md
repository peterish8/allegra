---
name: gfx-animation
description: "Plan, implement and debug character motion, retargeting, IK, foot sliding, stiff joints, motion matching and animation blending."
---

# Animation

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; separate root motion from local pose; map skeleton rest transforms and units; preserve planted feet through transitions.
- **Image/visual brief:** For stills, choose readable weight transfer, asymmetrical posture and convincing joint compression; do not claim simulated motion.

## Decision

Favor authored motion and lightweight IK before costly search or procedural solvers; bound animation update rates per LOD.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- pinching/twist: [rigging](references/rigging.md)
- unreachable or drifting limbs: [inverse-kinematics](references/inverse-kinematics.md)
- transitions/gait: [motion-synthesis](references/motion-synthesis.md)
- jitter/looping: [temporal-animation](references/temporal-animation.md)

## Acceptance

For implementation: Check foot sliding, joint limits, loops, retargeted poses and frame rate independence. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

---
name: gfx-automotive
description: "Design and render realistic vehicles, car bodywork, automotive paint, metallic flakes, clear coat, headlamps, tires and wheel motion."
---

# Automotive

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; inspect surface curvature and highlight lines before paint; model panel gaps and wheel contact at real scale; reserve layered paint for hero assets.
- **Image/visual brief:** Specify flake scale, deep clear coat, continuous body reflections, rubber sidewalls and plausible suspension posture.

## Decision

Reflection quality and silhouette usually dominate; limit costly layered flakes to hero view and filter scale-dependent sparkle.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- shape/seams: [bodywork](references/bodywork.md)
- finish: [car-paint](references/car-paint.md)
- glazing/lights: [glass-lamps](references/glass-lamps.md)
- tires/rotation: [wheels-motion](references/wheels-motion.md)

## Acceptance

For implementation: Inspect turntable reflection lines, wheel contact, paint flakes and highlights; test day/night driving. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

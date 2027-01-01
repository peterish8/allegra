---
name: gfx-lighting
description: "Design and debug natural light, global illumination, shadow softness, bounce light, IES, contact shadows, reflections and ray tracing lighting."
---

# Lighting

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; separate direct, indirect and reflection contributions; establish physically scaled sources and exposure; inspect shadow contact and offscreen reflection fallback.
- **Image/visual brief:** Specify motivated lights, spatial falloff, bounce tint, shadow penumbra and coherent reflections rather than generic cinematic glow.

## Decision

Baked GI is cheap at runtime but static; screen-space misses offscreen data; ray/probe updates trade accuracy for time.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- emitters: [direct-lighting](references/direct-lighting.md)
- bounce: [global-illumination](references/global-illumination.md)
- contact/penumbra: [shadows](references/shadows.md)
- mirror/gloss: [reflections](references/reflections.md)

## Acceptance

For implementation: Test light motion and roughness ramps; compare shadow penumbra, light leakage and performance. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

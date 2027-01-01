---
name: gfx-stylization
description: "Design and implement cel shading, toon rendering, pixel art, graphic outlines, palette quantization, hatching and illustrative shaders."
---

# Stylization

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; lock style rules, screen/world width, value bands and palette; disable conflicting AA/bloom; test stable silhouettes in motion.
- **Image/visual brief:** Describe explicit line weight, palette, tone bands and texture language; avoid photorealism unless requested.

## Decision

Preserve intentionally hard bands and pixel alignment; blindly enabling TAA or bloom can destroy the style.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- bands: [toon-shading](references/toon-shading.md)
- silhouettes: [outlines](references/outlines.md)
- pixel stability: [pixel-rendering](references/pixel-rendering.md)
- graphic texture: [illustrative-effects](references/illustrative-effects.md)

## Acceptance

For implementation: Verify silhouette and readability at target resolution, motion stability and consistent palette across assets. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

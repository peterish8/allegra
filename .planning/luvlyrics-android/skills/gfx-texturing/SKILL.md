---
name: gfx-texturing
description: "Author and debug UV, texture baking, normal maps, texel density, triplanar, POM, procedural textures, tiling and mip compression."
---

# Texturing

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; verify UV/tangent conventions and color spaces first; separate macro/micro frequencies; check mips and seam under moving light.
- **Image/visual brief:** Specify material variation, scale of scratches/pores/grime, directional wear and natural nonrepetition.

## Decision

Prefer measured texture density and mip chains over large unique maps; budget compressed bytes, not just texture dimensions.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- seams/bakes: [uv-baking](references/uv-baking.md)
- tiling: [procedural-textures](references/procedural-textures.md)
- depth/normal: [detail-maps](references/detail-maps.md)
- mips/memory: [texture-streaming](references/texture-streaming.md)

## Acceptance

For implementation: Inspect nearest/far mips and seams under rotating light; compare memory and filtering stability. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

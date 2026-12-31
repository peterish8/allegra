---
name: gfx-character
description: "Render and repair digital humans, faces, realistic skin, pores, eyes, corneal refraction, wrinkles, uncanny faces and subsurface scattering."
---

# Character

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; validate facial proportions and eyelid contact first; separate skin diffusion, specular and microdetail; inspect neutral and expression views.
- **Image/visual brief:** Use human-scale pores, uneven roughness, moist tearline and iris depth; avoid airbrushed symmetry.

## Decision

Use screen-space diffusion and simplified eye materials for mid-distance; reserve multilayer scattering and high-frequency geometry for closeups.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- waxy/plastic skin: [skin](references/skin.md)
- glassy eyes: [eyes](references/eyes.md)
- proportions/expressions: [facial-anatomy](references/facial-anatomy.md)
- fine variation: [skin-details](references/skin-details.md)

## Acceptance

For implementation: Inspect closeups in varied illumination, eyelid closure, expression extremes and specular lobe stability. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

---
name: gfx-materials
description: "Author and debug PBR, BRDF, BSDF, metallic roughness, anisotropy, clearcoat, iridescence, transmission and subsurface scattering."
---

# Materials

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; use linear material inputs, correct metallic/dielectric separation and energy-consistent lobes; test roughness under multiple lights.
- **Image/visual brief:** Specify physical surface class, micro-roughness, normal-scale detail, coating and thickness contrast; avoid universal gloss.

## Decision

Prefer a small shared BSDF library; reserve stochastic scattering and expensive refraction for hero materials.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- lobe/material: [microfacet](references/microfacet.md)
- glass/liquid: [transmission](references/transmission.md)
- coating/film: [layered-materials](references/layered-materials.md)
- wax/skin/fabric: [subsurface](references/subsurface.md)

## Acceptance

For implementation: White furnace energy test; check roughness/metalness ramps and consistency across exposures. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

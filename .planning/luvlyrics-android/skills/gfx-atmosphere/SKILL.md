---
name: gfx-atmosphere
description: "Implement or visually specify sky, fog, haze, clouds, rain, weather, volumetric lighting, dusk, Rayleigh and Mie scattering."
---

# Atmosphere

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; choose atmosphere scale, sun direction and weather; solve sky/air before clouds; use bounds and history rejection for volumes.
- **Image/visual brief:** Describe sun angle, cloud layers, light shafts, haze by distance and weather density; avoid arbitrary fog.

## Decision

LUT reuse and lower-res temporal volumes reduce cost; full multi-scattering per ray step is expensive. Sample count and history must survive camera movement.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- sky color/horizon: [sky-scattering](references/sky-scattering.md)
- physical sky performance: [atmosphere-luts](references/atmosphere-luts.md)
- cloud volume: [clouds](references/clouds.md)
- local haze: [fog-weather](references/fog-weather.md)

## Acceptance

For implementation: Check horizon, altitude transition, sun movement and temporal noise; budget volume ray steps and resolution. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

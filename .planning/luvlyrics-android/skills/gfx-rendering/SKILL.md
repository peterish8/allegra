---
name: gfx-rendering
description: "Implement and debug rasterization, path tracing, ray tracing, BVH, samples, multiple importance sampling, render pipelines and denoising."
---

# Rendering

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; choose raster versus progressive/integrated ray transport from supported backend and frame budget; establish linear HDR/depth and reference convergence before shortcuts.
- **Image/visual brief:** Describe observable indirect light, coherent shadows and reflections; image generation does not prove a numerical renderer was used.

## Decision

Use raster for interactive baseline; path tracing is progressive unless hardware and denoising meet budget. Avoid promising native RT in WebGPU.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- interactive passes: [rasterization](references/rasterization.md)
- transport: [path-tracing](references/path-tracing.md)
- variance: [sampling](references/sampling.md)
- noisy history: [denoising](references/denoising.md)

## Acceptance

For implementation: Compare a white furnace, moving camera and static convergence; record GPU milliseconds and sample variance. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

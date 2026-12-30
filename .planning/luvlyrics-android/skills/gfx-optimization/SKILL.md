---
name: gfx-optimization
description: "Profile and improve GPU bottlenecks, FPS, GPU frame time, VRAM, draw calls, instancing, upscaling and render budgets."
---

# Optimization

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; capture warm baseline p50/p95 and CPU/GPU split, isolate bottleneck by pass or resolution, change one variable; compare same shot/settings.
- **Image/visual brief:** For a still-only brief do not apply runtime optimizations; use this skill only for measured execution/asset budgets.

## Decision

A 60 FPS total frame budget is 16.67 ms; 120 FPS is 8.33 ms. GPU and CPU may overlap; don't sum arbitrary traces or promise target without device measurement.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- CPU/GPU cause: [profiling](references/profiling.md)
- draws/instances: [submission](references/submission.md)
- pixels/upscale: [reconstruction](references/reconstruction.md)
- residency: [memory](references/memory.md)

## Acceptance

For implementation: Report p50/p95 frame time and VRAM at same resolution and scene; check visual regressions and fallback. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

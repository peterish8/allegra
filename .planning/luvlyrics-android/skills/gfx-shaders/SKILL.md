---
name: gfx-shaders
description: "Implement and debug WGSL, GLSL, HLSL, compute shaders, shader math, bindings, shader variants and procedural shader errors."
---

# Shaders

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; check backend capabilities and data layout, isolate math with debug outputs, verify compile variants and bounds; profile stages independently.
- **Image/visual brief:** Only activate for shader implementation; translate shader jargon into visual result when assisting image prompts.

## Decision

Prefer pipeline-native features and verified extensions; WebGL2 has no general compute shaders, WebGPU uses WGSL compute but not core hardware RT.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- shader stages: [pipeline-stages](references/pipeline-stages.md)
- SDF/noise: [shader-math](references/shader-math.md)
- memory/layout: [resource-bindings](references/resource-bindings.md)
- compile/debug: [variants](references/variants.md)

## Acceptance

For implementation: Test edge values, shader compilation on target backend and GPU timing per pass. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

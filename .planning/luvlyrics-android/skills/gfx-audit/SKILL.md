---
name: gfx-audit
description: "Diagnose and verify ugly, plastic, noisy, flickering or slow graphics; audit rendering quality, artifacts, realism and performance."
---

# Audit

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; reproduce at fixed camera/time; disable post, isolate buffer or pass, rank hypotheses by evidence, change one variable. Do not prescribe effects before diagnosis.
- **Image/visual brief:** For still images, inspect scale, anatomy, lighting, materials, lens and compositional cues separately; identify visible defects, not unverifiable engine causes.

## Decision

Use captures and actual timings rather than anecdotal FPS. If no renderer is runnable, mark unverified findings and give reproduction steps.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- lighting/material artifacts: [visual-diagnostics](references/visual-diagnostics.md)
- moving instability: [temporal-artifacts](references/temporal-artifacts.md)
- mesh/shadow defects: [geometry-artifacts](references/geometry-artifacts.md)
- evidence: [benchmarking](references/benchmarking.md)

## Acceptance

For implementation: Return before/after plus artifact checklist, hardware and settings, p50/p95 timings and unresolved defects. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

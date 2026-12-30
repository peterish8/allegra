---
name: gfx-postprocessing
description: "Design and debug tone mapping, bloom, glare, color grading, TAA, sharpening, image finishing and depth-of-field compositing."
---

# Postprocessing

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; verify scene-linear input and one output transform; apply passes in compatible spaces; compare raw versus graded, then inspect history/edges.
- **Image/visual brief:** Describe restrained photographic response, natural highlight rolloff and intended grade; preserve detail, avoid fake HDR.

## Decision

Budget full-resolution passes and bandwidth; combine passes only if their color-space and ordering requirements agree.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- exposure/color: [color-pipeline](references/color-pipeline.md)
- glare: [bloom-lens](references/bloom-lens.md)
- aliasing/ghosting: [temporal-aa](references/temporal-aa.md)
- alpha/blur: [compositing](references/compositing.md)

## Acceptance

For implementation: Test gray ramps, highlights, motion, edge cases and pass timing; compare with effects disabled. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

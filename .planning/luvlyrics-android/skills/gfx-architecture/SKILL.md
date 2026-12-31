---
name: gfx-architecture
description: "Design and render believable interiors, buildings, urban streets, facade systems, architectural visualization and city scale."
---

# Architecture

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; establish floor heights, structure, circulation and modular facade rhythm before decoration; verify street-level human scale.
- **Image/visual brief:** For stills, specify architectural period, building massing, material weathering, street furniture and photographic scale.

## Decision

Instance repeated modules; bake static indirect lighting where possible; reserve real-time GI for moving light/time-of-day needs.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- mass/structure: [building-massing](references/building-massing.md)
- daylight/space: [interiors](references/interiors.md)
- streets/districts: [urbanism](references/urbanism.md)
- close surfaces: [construction-detail](references/construction-detail.md)

## Acceptance

For implementation: Inspect eye-level and plan views for scale, seams, daylight and repetitive modules; budget unique meshes and lightmaps. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

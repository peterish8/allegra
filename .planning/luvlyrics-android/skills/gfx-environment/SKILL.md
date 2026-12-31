---
name: gfx-environment
description: "Design and implement terrain, mountains, alien planets, landscapes, erosion, biome placement, rocks, world scale and procedural geography."
---

# Environment

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; set geological and biome logic first; match terrain sampling to camera; scatter objects using slope/moisture and size hierarchy; stream rather than repeat.
- **Image/visual brief:** Describe plausible geological strata, drainage, scale markers and irregular vegetation; make distinct foreground/midground/background.

## Decision

Heightfields cannot represent overhangs; use meshes/SDFs for caves. Stream chunks and cap active props by distance.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- landform erosion: [terrain](references/terrain.md)
- seams/streaming: [terrain-lod](references/terrain-lod.md)
- placement: [biomes](references/biomes.md)
- rock forms: [geology](references/geology.md)

## Acceptance

For implementation: Compare aerial and ground views, verify traversability, seams, repeated patterns and streaming cost. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

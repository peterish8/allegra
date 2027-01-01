---
name: gfx-cinematography
description: "Design and evaluate camera optics, lens language, depth of field, diaphragm bokeh, exposure, camera paths, framing and cinematic shots."
---

# Cinematography

## Select the mode

- **Implementation:** inspect the actual engine, device and assets; set sensor/focal length and camera distance separately; set focus plane, aperture and shutter before post; motivate camera movement by subject.
- **Image/visual brief:** For images, specify viewpoint, focal length feel, focus distance, depth cues, and exposure; do not overuse blur.

## Decision

Raster DOF/blur is faster but suffers occlusion artifacts; integrate aperture/shutter samples for offline reference.

For simple visual briefs, stop at the cues above. Otherwise open one matching reference; expand only for a concrete dependency.

- perspective/bokeh: [camera-optics](references/camera-optics.md)
- tracking: [camera-movement](references/camera-movement.md)
- sensor/shutter: [exposure](references/exposure.md)
- framing: [shot-design](references/shot-design.md)

## Acceptance

For implementation: Check subject readability, focus pulls, bokeh, framing across aspect ratios and temporal motion. Keep baseline settings fixed; report measured deltas or unverified limits. For an image brief: check the visible cues; do not claim that prompting executes a renderer or simulation.

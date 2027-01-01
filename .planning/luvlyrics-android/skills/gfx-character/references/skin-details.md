# Skin Details

## Selection

Keep wrinkle amplitudes pose dependent and region specific; avoid procedural noise that ignores anatomy.

## Techniques

### Blood perfusion

Modulate diffuse absorption subtly with region masks; preserve natural variation without baked shadows.

### Wrinkle maps

Blend normal/displacement textures from joint or expression weights, preserve temporal coherence. Use neutral and extreme expressions to calibrate layer strength, and mask wrinkles against overlapping corrective shapes.

### Micro-normal layering

Combine meso wrinkle normal and fine pore normal using reoriented normal mapping; mip-filter pores to avoid sparkling in movement.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

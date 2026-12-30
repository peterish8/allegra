# Fur Direction

## Selection

Choose shells/cards/curves by screen footprint, not arbitrary density; keep directional texture consistent.

## Techniques

### Fur direction map

Encode surface tangent flow and density separately, transform from UV tangent into world space; check seams.

### Shell/fins and hair cards

Use alpha coverage and directional normals; choose only where projected fibers are too small for curves.

### Tangent flow combing

Encode normalized surface tangent flow in UV or per-root frame and rotate into world after skinning. Inspect whorls and mirrored UV seams.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

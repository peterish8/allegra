# Interiors

## Selection

Portal sampling is an offline transport aid; real-time windows need actual lighting or a baked solution.

## Techniques

### Daylight portal

Prioritize window geometry, sky and area illumination; use portal sampling only in renderers supporting it.

### Lightmap UVs

Unwrap interior shells separately and pad charts; inspect corners for leakage. Check bake resolution relative to smallest features and ensure chart dilation survives runtime mips.

### Window reveal

Model window opening depth, sill and frame recess to produce correct daylight edge shadows. Compare direct sun and overcast scenes.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

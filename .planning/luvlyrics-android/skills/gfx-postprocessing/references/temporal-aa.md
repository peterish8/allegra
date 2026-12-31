# Temporal Aa

## Selection

Use velocity plus depth-based disocclusion checks; sharpening cannot restore lost transient detail.

## Techniques

### TAA

Jitter samples, reproject history, clamp and reject disocclusions; check thin moving lines and stationary detail.

### Sharpening

Apply contrast-adaptive amount after reconstruction, guard noise and ringing; compare native-resolution reference.

### Neighborhood clipping

Constrain reprojected history to current neighborhood color range in a stable color representation; inspect moving edges and history resets.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

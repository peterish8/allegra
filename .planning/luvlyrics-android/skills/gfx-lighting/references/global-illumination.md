# Global Illumination

## Selection

Bake static geometry when possible; probe updates trade latency and memory for dynamic response.

## Techniques

### Lightmaps

Unwrap separate non-overlapping UVs, bake indirect transport, pad chart edges; static-only unless rebaked.

### Probe GI

Update irradiance with spatial interpolation and visibility; inspect leaks through thin walls and probe lag.

### Irradiance probe leakage

Use visibility-weighted interpolation and placement offsets away from walls; test adjacent bright/dark rooms and dynamic occluders.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

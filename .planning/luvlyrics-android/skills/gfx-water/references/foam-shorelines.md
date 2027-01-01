# Foam Shorelines

## Selection

Inspect shoreline motion and foam scale against surface velocity, avoid painted stationary outlines.

## Techniques

### Whitecaps

Derive foam source from wave Jacobian compression, advect and decay temporally. Accumulate foam with a finite lifetime so whitecaps persist as waves travel, not as fixed screen patterns.

### Shore foam

Use bathymetry/depth intersection with flow noise and dissipation; avoid camera-dependent white outline.

### Foam persistence

Transport foam mask with flow and decay over finite lifetime; inject at breaking waves/contact based on compression and depth, not fixed white borders.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)

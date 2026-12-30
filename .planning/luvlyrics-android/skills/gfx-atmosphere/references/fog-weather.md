# Fog Weather

## Selection

Use bounded froxel grids for local lighting; analytic height fog is cheaper when local shadows are unnecessary.

## Techniques

### Froxel volumetrics

Inject density and lights into camera-aligned grid, integrate extinction and in-scattering; handle history rejection.

### Height fog

Use exponential vertical density with stable integral for horizontal rays; check relative camera altitude.

### Henyey-Greenstein phase

Choose anisotropy parameter g in (-1,1), evaluate normalized phase and test forward/backward light directions; keep numerical epsilon near extremes.

## Further reading (optional)

- [Sébastien Hillaire, A Scalable and Production Ready Sky and Atmosphere Rendering Technique (2020)](https://doi.org/10.1111/cgf.14050)
- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

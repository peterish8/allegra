# Atmosphere Luts

## Selection

Separate transmittance from scattering storage; avoid rebuilding static LUTs each frame.

## Techniques

### Transmittance LUT

Integrate optical depth along ray through atmosphere, parameterize altitude and direction; avoid horizon singularity.

### Multiple scattering approximation

Precompute or approximate indirect atmospheric energy; compare against high-step reference. Compare zenith and horizon luminance across solar angles before applying exposure or grade.

### Sky-view LUT

Parameterize view zenith and azimuth relative to solar direction; regenerate only when camera altitude or sun state requires. Compare horizon continuity.

## Further reading (optional)

- [Sébastien Hillaire, A Scalable and Production Ready Sky and Atmosphere Rendering Technique (2020)](https://doi.org/10.1111/cgf.14050)
- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

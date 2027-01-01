# Clouds

## Selection

Use temporal reprojection at low resolution only with cloud motion and disocclusion rejection.

## Techniques

### Volumetric cloud ray marching

Sample bounded density field, accumulate transmittance and single scattering with early exit.

### Weather map

Modulate cloud base/type/coverage spatially; derive shape from low frequency and erosion from high frequency.

### Beer-shadow marching

Trace short light rays through cloud density or cache optical depth; evaluate lit rims versus dark cores when sun moves.

## Further reading (optional)

- [Sébastien Hillaire, A Scalable and Production Ready Sky and Atmosphere Rendering Technique (2020)](https://doi.org/10.1111/cgf.14050)
- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)

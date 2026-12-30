# Smoke Fire

## Selection

Preserve buoyancy and density transport; fire emission requires exposure calibration.

## Techniques

### Volumetric smoke

Advect density/temperature and solve buoyancy; render through extinction and scattering. Apply pressure projection for incompressible flow and choose simulation resolution by visible plume scale.

### Fire emission

Map temperature to approximate blackbody emission, add smoke extinction separately; check bright cores and exposure.

### Vorticity confinement

Estimate curl and gradient of curl magnitude, add bounded restoring force to compensate grid diffusion; inspect plume stability at varying resolution.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)

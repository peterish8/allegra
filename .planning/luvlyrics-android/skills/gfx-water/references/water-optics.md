# Water Optics

## Selection

Treat screen caustics as approximation, path tracing or photon methods as deeper transport alternatives.

## Techniques

### Fresnel reflectance

Blend reflection/transmission by view angle with water IOR; verify grazing reflection. Use Schlick with F0 derived from IOR, and ensure underwater rays handle total internal reflection.

### Absorption and scattering

Apply depth-dependent Beer-Lambert attenuation and in-scattering; compare shallow and deep water. Use actual world-space water path length rather than raw nonlinear depth buffer values.

### Underwater caustic projection

Approximate refracted light convergence by displaced surface normals/Jacobian projected onto bottom; modulate by depth and attenuation.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
